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
    private var importDirectory: String? = null
    private var exportDirectory: String? = null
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
    override suspend fun chooseImport(): String? {
        val path = choose(false, "导入应用配置 JSON") ?: return null
        return withContext(Dispatchers.IO) { Files.readString(path) }
    }
    override suspend fun export(profile: AppProfile): Boolean {
        val path = choose(true, "导出应用配置 JSON", "${profile.packageName}.json") ?: return false
        withContext(Dispatchers.IO) {
            val text = ProfileTransfer.encode(profile)
            Files.writeString(path, text)
            check(Files.readString(path) == text) { "导出回读校验失败" }
        }
        return true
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
                require(obj["token_uri"]?.jsonPrimitive?.content == "https://oauth2.googleapis.com/token") { "服务账号授权地址不符合要求" }
            }
        }
        clean
    }
    private fun normalizePublicKey(bytes: ByteArray): String {
        val text = bytes.toString(Charsets.UTF_8)
        val der = if (text.contains("-----BEGIN")) Base64.getMimeDecoder().decode(
            text.replace(Regex("-----[^-]+-----"), "").replace(Regex("\\s"), "")) else bytes
        val key = runCatching { KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der)) }
            .getOrElse { CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()).publicKey }
        require(key.algorithm == "RSA")
        return "-----BEGIN PUBLIC KEY-----\n" + Base64.getMimeEncoder(64, byteArrayOf(10)).encodeToString(key.encoded) + "\n-----END PUBLIC KEY-----"
    }
}
