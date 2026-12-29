package com.example.apkmarketuploader

import com.example.apkmarketuploader.presentation.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.cert.CertificateFactory
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

class JvmDesktopServices : DesktopServices {
    private val preferencesFile = Path.of(System.getProperty("user.home"), "Library", "Application Support", "apk_market_uploader_kmp", "file_dialogs.properties")
    private val preferences = java.util.Properties().apply {
        if (Files.exists(preferencesFile)) runCatching { Files.newInputStream(preferencesFile).use { load(it) } }
    }
    private var importDirectory: String? = preferences.getProperty("import_directory")
    private var exportDirectory: String? = preferences.getProperty("export_directory")
    private suspend fun rememberDirectories() = withContext(Dispatchers.IO) {
        importDirectory?.let { preferences.setProperty("import_directory", it) }
        exportDirectory?.let { preferences.setProperty("export_directory", it) }
        Files.createDirectories(preferencesFile.parent)
        Files.newOutputStream(preferencesFile).use { preferences.store(it, "File dialog directories") }
    }
    private suspend fun choose(save: Boolean, title: String, name: String? = null): Path? = withContext(Dispatchers.Main) {
        val dialog = FileDialog(null as Frame?, title, if (save) FileDialog.SAVE else FileDialog.LOAD)
        try {
            dialog.directory = if (save) exportDirectory else importDirectory
            if (name != null) dialog.file = name
            dialog.isVisible = true
            dialog.file?.let { file ->
                if (save) exportDirectory = dialog.directory else importDirectory = dialog.directory
                Path.of(dialog.directory, file)
            }
        } finally { dialog.dispose() }
    }
    override suspend fun inspectPackage(path: String, aab: Boolean): PackageInfo = withContext(Dispatchers.IO) {
        require(path.endsWith(if (aab) ".aab" else ".apk", true))
        PackageInspector.inspect(Path.of(path))
    }
    override suspend fun choosePackage(aab: Boolean): PackageInfo? {
        val extension = if (aab) ".aab" else ".apk"
        val path = choose(false, "选择 ${extension.uppercase()} 文件") ?: return null
        require(path.fileName.toString().endsWith(extension, true)) { "请选择 $extension 文件" }
        rememberDirectories()
        return withContext(Dispatchers.IO) { PackageInspector.inspect(path) }
    }
    override suspend fun chooseImport(): String? {
        val path = choose(false, "导入应用配置 JSON") ?: return null
        rememberDirectories()
        return withContext(Dispatchers.IO) { Files.readString(path) }
    }
    override suspend fun export(profile: AppProfile): Boolean {
        val path = choose(true, "导出应用配置 JSON", "${profile.packageName}.json") ?: return false
        rememberDirectories()
        withContext(Dispatchers.IO) {
            val text = ProfileTransfer.encode(profile)
            Files.writeString(path, text)
            check(Files.readString(path) == text) { "导出回读校验失败" }
        }
        return true
    }
    override suspend fun readCredentialFile(path: String, market: Market): String = withContext(Dispatchers.IO) {
        if (market == Market.GooglePlay) Files.readString(Path.of(path)) else normalizePublicKey(Files.readAllBytes(Path.of(path)))
    }
    override suspend fun chooseCredentialFile(market: Market): String? {
        val path = choose(false, if (market == Market.GooglePlay) "选择服务账号 JSON" else "选择公钥或证书") ?: return null
        return withContext(Dispatchers.IO) {
            if (market == Market.GooglePlay) Files.readString(path)
            else normalizePublicKey(Files.readAllBytes(path))
        }
    }
    override suspend fun validateCredentials(market: Market, fields: Map<String, String>): Map<String, String> = withContext(Dispatchers.Default) {
        val clean = fields.filterKeys { key -> market.fields.any { it.key == key } }
            .mapValues { it.value.trim() }.filterValues { it.isNotEmpty() }.toMutableMap()
        if (clean.isNotEmpty()) {
            val missing = market.fields.filter { clean[it.key].isNullOrBlank() }
            require(missing.isEmpty()) { "缺少凭证：${missing.joinToString { it.label }}" }
            if (market == Market.Xiaomi) {
                require(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+").matches(clean.getValue("userName"))) { "小米账号必须为邮箱" }
                clean["publicKey"] = try { normalizePublicKey(clean.getValue("publicKey").toByteArray()) }
                    catch (_: Exception) { error("小米公钥格式无效，请导入 PEM 公钥或证书") }
                clean["privateKey"] = clean.getValue("privateKey").replace(Regex("[\\r\\n\\t]"), "")
            }
            if (market == Market.GooglePlay) {
                val obj = try { Json.parseToJsonElement(clean.getValue("serviceAccountJson")).jsonObject }
                    catch (_: Exception) { error("服务账号 JSON 格式无效") }
                require(obj["type"]?.jsonPrimitive?.content == "service_account") { "请选择 service_account 类型的 JSON" }
                require(!obj["client_email"]?.jsonPrimitive?.content.isNullOrBlank() &&
                    !obj["private_key"]?.jsonPrimitive?.content.isNullOrBlank()) { "服务账号缺少邮箱或私钥" }
                require(obj["universe_domain"] == null || obj["universe_domain"]?.jsonPrimitive?.content == "googleapis.com") { "服务账号 universe_domain 不符合要求" }
                require(obj["token_uri"] == null || obj["token_uri"]?.jsonPrimitive?.content == "https://oauth2.googleapis.com/token") { "服务账号授权地址不符合要求" }
            }
        }
        clean
    }
    private fun derLength(size: Int): ByteArray = when {
        size < 128 -> byteArrayOf(size.toByte())
        size < 256 -> byteArrayOf(0x81.toByte(), size.toByte())
        else -> byteArrayOf(0x82.toByte(), (size ushr 8).toByte(), size.toByte())
    }
    private fun tagged(tag: Int, bytes: ByteArray) = byteArrayOf(tag.toByte()) + derLength(bytes.size) + bytes
    private fun normalizePublicKey(bytes: ByteArray): String {
        val text = bytes.toString(Charsets.UTF_8)
        val base64 = text.replace(Regex("-----[^-]+-----"), "").replace(Regex("\\s"), "")
        val der = if (text.contains("-----BEGIN") || base64.matches(Regex("[A-Za-z0-9+/=]+")))
            runCatching { Base64.getDecoder().decode(base64) }.getOrDefault(bytes) else bytes
        val factory = KeyFactory.getInstance("RSA")
        val key = runCatching { factory.generatePublic(X509EncodedKeySpec(der)) }.recoverCatching {
            CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()).publicKey
        }.getOrElse {
            // Wrap a PKCS#1 RSAPublicKey in the standard SubjectPublicKeyInfo envelope.
            val rsaIdentifier = byteArrayOf(0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86.toByte(), 0x48, 0x86.toByte(),
                0xf7.toByte(), 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00)
            factory.generatePublic(X509EncodedKeySpec(tagged(0x30, rsaIdentifier + tagged(0x03, byteArrayOf(0) + der))))
        }
        require(key.algorithm == "RSA")
        return "-----BEGIN PUBLIC KEY-----\n" + Base64.getMimeEncoder(64, byteArrayOf(10)).encodeToString(key.encoded) + "\n-----END PUBLIC KEY-----"
    }
}
