package com.example.apkmarketuploader

import com.example.apkmarketuploader.presentation.*
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.jvm.javaio.*
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Each market owns a session; only digest preparation is shared across parallel targets. */
class JvmDomesticPublisher : DomesticPublisher {
    private val client = HttpClient(CIO) {
        install(HttpTimeout) { connectTimeoutMillis = 20_000; socketTimeoutMillis = 120_000; requestTimeoutMillis = 120_000 }
    }
    override fun close() = client.close()
    private class PublishFailure(message: String) : Exception(message)
    private fun fail(message: String): Nothing = throw PublishFailure(message)
    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.obj(key: String) = get(key) as? JsonObject ?: buildJsonObject {}
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    private fun digest(path: Path, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm)
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return hex(digest.digest())
    }
    override suspend fun publish(profile: AppProfile, apk: PackageInfo, markets: Set<Market>, mode: UploadMode,
        notes: String, onTask: (Market, UploadTask) -> Unit) = coroutineScope {
        fun report(market: Market, task: UploadTask) {
            SessionLogs.record("upload", "${market.title}：${task.message}")
            onTask(market, task)
        }
        require(apk.path.endsWith(".apk", true))
        require(markets.isNotEmpty() && Market.GooglePlay !in markets)
        require(mode != UploadMode.UploadOnly || Market.Xiaomi !in markets)
        require(markets.all { it.configured(profile.markets[it].orEmpty()) })
        val path = Path.of(apk.path)
        val hashes = withContext(Dispatchers.IO) { digest(path, "MD5") to digest(path, "SHA-256") }
        markets.map { market -> launch {
            try {
                report(market, UploadTask(UploadPhase.Uploading, "正在上传"))
                val session = Session(profile, apk, market, hashes.first, hashes.second, notes)
                session.run(mode) { phase, message -> report(market, UploadTask(phase, message)) }
                report(market, UploadTask(UploadPhase.Success, if (mode == UploadMode.UploadOnly) "已上传（未提交审核）" else "已提交审核"))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                report(market, UploadTask(UploadPhase.Failed, if (error is PublishFailure) error.message.orEmpty()
                    else "操作失败，结果可能不确定；请先在市场后台核实再重试"))
            }
        } }.joinAll()
    }
    private inner class Session(val profile: AppProfile, val apk: PackageInfo, val market: Market,
        val md5: String, val sha256: String, val notes: String) {
        val fields = profile.markets.getValue(market)
        val path = Path.of(apk.path)
        suspend fun request(url: String, method: HttpMethod = HttpMethod.Get, params: Map<String, String> = emptyMap(),
            headers: Map<String, String> = emptyMap(), json: JsonElement? = null, form: Map<String, String>? = null,
            multipart: MultiPartFormDataContent? = null): JsonObject {
            val response = client.request(url) {
                this.method = method
                params.forEach { (key, value) -> parameter(key, value) }
                headers.forEach { (key, value) -> header(key, value) }
                when {
                    json != null -> { contentType(ContentType.Application.Json); setBody(json.toString()) }
                    form != null -> setBody(FormDataContent(Parameters.build { form.forEach { (key, value) -> append(key, value) } }))
                    multipart != null -> setBody(multipart)
                }
            }
            if (!response.status.isSuccess()) fail("${market.title}接口失败（HTTP ${response.status.value}）；请核对后台状态和账号权限")
            return Json.parseToJsonElement(response.bodyAsText()).jsonObject
        }
        fun multipart(values: Map<String, String>, fileKey: String = "file") = MultiPartFormDataContent(formData {
            values.forEach { (key, value) -> append(key, value) }
            append(fileKey, ChannelProvider(Files.size(path)) { Files.newInputStream(path).toByteReadChannel() }, Headers.build {
                append(HttpHeaders.ContentType, "application/vnd.android.package-archive")
                append(HttpHeaders.ContentDisposition, "filename=\"${apk.fileName.replace("\"", "").replace("\r", "").replace("\n", "")}\"")
            })
        })
        fun checked(body: JsonObject, codeKey: String = "code"): JsonObject {
            val code = body.text(codeKey)
            if (code != "0") fail("${market.title}业务请求失败（${code ?: "未知返回码"}）；请核对后台状态")
            return body
        }
        fun signed(values: Map<String, String>, secret: String, key: String): Map<String, String> {
            val data = values.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
            val mac = Mac.getInstance("HmacSHA256"); mac.init(SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
            return values + (key to hex(mac.doFinal(data.toByteArray())))
        }
        suspend fun run(mode: UploadMode, progress: (UploadPhase, String) -> Unit) {
            when (market) {
                Market.Huawei -> huawei(mode, progress)
                Market.Honor -> honor(mode, progress)
                Market.Oppo -> oppo(mode, progress)
                Market.Vivo -> vivo(mode, progress)
                Market.Xiaomi -> xiaomi()
                else -> fail("不支持的发布市场")
            }
        }
        fun submitting(progress: (UploadPhase, String) -> Unit) {
            progress(UploadPhase.Uploaded, "上传完成")
            progress(UploadPhase.Submitting, "正在提交审核")
        }
        suspend fun huawei(mode: UploadMode, progress: (UploadPhase, String) -> Unit) {
            val base = "https://connect-api.cloud.huawei.com/api"
            val token = request("$base/oauth2/v1/token", HttpMethod.Post, json = buildJsonObject {
                put("client_id", fields.getValue("clientId")); put("client_secret", fields.getValue("clientSecret")); put("grant_type", "client_credentials")
            }).text("access_token") ?: fail("华为鉴权失败")
            val headers = mapOf("Authorization" to "Bearer $token", "client_id" to fields.getValue("clientId"))
            val params = mapOf("appId" to fields.getValue("appId"), "releaseType" to "1")
            fun code(body: JsonObject): String? {
                val ret = when (val raw = body["ret"]) { is JsonObject -> raw; is JsonPrimitive -> Json.parseToJsonElement(raw.content).jsonObject; else -> buildJsonObject {} }
                return ret.text("code") ?: body.text("code")
            }
            fun verify(body: JsonObject) { code(body)?.let { if (it != "0") fail("华为业务请求失败（$it）") } }
            val upload = request("$base/publish/v2/upload-url/for-obs", params = params + mapOf(
                "fileName" to apk.fileName, "contentLength" to Files.size(path).toString(), "sha256" to sha256), headers = headers)
            verify(upload)
            val info = upload.obj("urlInfo")
            val url = info.text("url") ?: fail("华为未返回上传地址")
            val objectId = info.text("objectId") ?: fail("华为未返回文件引用")
            val response = client.put(url) {
                info.obj("headers").forEach { (key, value) -> if (key.lowercase() !in setOf("host", "content-length", "content-type")) header(key, value.jsonPrimitive.content) }
                setBody(object : OutgoingContent.ReadChannelContent() {
                    override val contentLength = Files.size(path)
                    override val contentType = ContentType.Application.OctetStream
                    override fun readFrom(): ByteReadChannel = Files.newInputStream(path).toByteReadChannel()
                })
            }
            if (!response.status.isSuccess()) fail("华为文件上传失败（HTTP ${response.status.value}）")
            verify(request("$base/publish/v2/app-file-info", HttpMethod.Put, params, headers, buildJsonObject {
                put("fileType", 5); put("files", buildJsonArray { add(buildJsonObject { put("fileName", apk.fileName); put("fileDestUrl", objectId) }) })
            }))
            if (mode == UploadMode.UploadOnly) return
            submitting(progress)
            if (notes.isNotBlank()) verify(request("$base/publish/v2/app-language-info", HttpMethod.Put, params, headers,
                buildJsonObject { put("lang", "zh-CN"); put("newFeatures", notes.trim()) }))
            repeat(9) { attempt ->
                val result = request("$base/publish/v2/app-submit", HttpMethod.Post, mapOf("appid" to fields.getValue("appId")), headers)
                val resultCode = code(result)
                if (resultCode == null || resultCode == "0") return
                if (resultCode != "204144735" || attempt == 8) fail("华为提交失败（$resultCode）；文件可能仍在安全检测，请到后台核实")
                progress(UploadPhase.Submitting, "文件安全检测中，15 秒后重试")
                delay(15_000)
            }
        }
        suspend fun honor(mode: UploadMode, progress: (UploadPhase, String) -> Unit) {
            val token = request("https://iam.developer.honor.com/auth/token", HttpMethod.Post, form = mapOf(
                "grant_type" to "client_credentials", "client_id" to fields.getValue("clientId"), "client_secret" to fields.getValue("clientSecret")))
                .text("access_token") ?: fail("荣耀鉴权失败")
            val base = "https://appmarket-openapi-drcn.cloud.honor.com/openapi/v1/publish"
            val headers = mapOf("Authorization" to "Bearer $token")
            suspend fun call(name: String, method: HttpMethod = HttpMethod.Get, params: Map<String, String>, json: JsonElement? = null,
                file: MultiPartFormDataContent? = null) = checked(request("$base/$name", method, params, headers, json, multipart = file))
            val ids = call("get-app-id", params = mapOf("pkgName" to profile.packageName))["data"] as? JsonArray
            val appId = (ids?.firstOrNull() as? JsonObject)?.text("appId") ?: fail("荣耀未找到应用，请先在后台创建并绑定包名")
            val params = mapOf("appId" to appId)
            val upload = call("get-file-upload-url", HttpMethod.Post, params, buildJsonArray { add(buildJsonObject {
                put("fileName", apk.fileName); put("fileType", 100); put("fileSize", Files.size(path)); put("fileSha256", sha256)
            }) })["data"] as? JsonArray
            val objectId = (upload?.firstOrNull() as? JsonObject)?.text("objectId") ?: fail("荣耀未返回文件引用")
            call("file-upload", HttpMethod.Post, params + ("objectId" to objectId), file = multipart(emptyMap()))
            call("update-file-info", HttpMethod.Post, params, buildJsonObject { put("bindingFileList", buildJsonArray { add(buildJsonObject {
                put("objectId", objectId.toLongOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(objectId))
            }) }) })
            if (mode == UploadMode.UploadOnly) return
            submitting(progress)
            if (notes.isNotBlank()) {
                val detail = call("get-app-detail", params = params).obj("data")
                val languages = (detail["languageInfo"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
                val language = languages.firstOrNull { it.text("languageId") == "zh-CN" } ?: languages.firstOrNull()
                if (language != null) call("update-language-info", HttpMethod.Post, params, buildJsonObject {
                    put("languageInfoList", buildJsonArray { add(JsonObject(language + ("newFeature" to JsonPrimitive(notes.trim())))) }); put("setAll", 0)
                })
            }
            call("submit-audit", HttpMethod.Post, params, buildJsonObject { put("releaseType", 1) })
        }
        suspend fun vivo(mode: UploadMode, progress: (UploadPhase, String) -> Unit) {
            val base = "https://developer-api.vivo.com.cn/router/rest"
            fun params(method: String, biz: Map<String, String>) = signed(mapOf("method" to method, "access_key" to fields.getValue("accessKey"),
                "timestamp" to System.currentTimeMillis().toString(), "format" to "json", "v" to "1.0", "sign_method" to "hmac", "target_app_key" to "developer") + biz,
                fields.getValue("accessSecret"), "sign")
            fun verify(body: JsonObject): JsonObject {
                checked(body); if (body.text("subCode")?.let { it != "0" } == true) fail("vivo 业务请求失败（${body.text("subCode")}）")
                return body
            }
            val uploaded = verify(request(base, HttpMethod.Post, multipart = multipart(params("app.upload.apk.app",
                mapOf("packageName" to profile.packageName, "fileMd5" to md5)))))
            val serial = uploaded.obj("data").text("serialnumber") ?: fail("vivo 未返回上传流水号")
            if (mode == UploadMode.UploadOnly) return
            submitting(progress)
            val version = apk.versionCode ?: fail("缺少 versionCode，无法提交 vivo 审核")
            val biz = mutableMapOf("packageName" to profile.packageName, "apk" to serial, "fileMd5" to md5, "versionCode" to version, "onlineType" to "1")
            if (notes.isNotBlank()) biz["updateDesc"] = notes.trim()
            verify(request(base, HttpMethod.Post, form = params("app.sync.update.app", biz)))
        }
        suspend fun oppo(mode: UploadMode, progress: (UploadPhase, String) -> Unit) {
            val base = "https://oop-openapi-cn.heytapmobi.com"
            var token: String? = null
            var expires = 0L
            suspend fun signedParams(biz: Map<String, String> = emptyMap()): Map<String, String> {
                val now = System.currentTimeMillis() / 1000
                if (token == null || now >= expires - 60) {
                    val data = request("$base/developer/v1/token", params = mapOf("client_id" to fields.getValue("clientId"), "client_secret" to fields.getValue("clientSecret"))).obj("data")
                    token = data.text("access_token") ?: fail("OPPO 鉴权失败")
                    expires = data.text("expire_in")?.toLongOrNull() ?: now
                }
                return signed(biz + mapOf("access_token" to token!!, "timestamp" to now.toString()), fields.getValue("clientSecret"), "api_sign")
            }
            val config = checked(request("$base/resource/v1/upload/get-upload-url", params = signedParams()), "errno").obj("data")
            val url = config.text("upload_url") ?: fail("OPPO 未返回上传地址")
            val sign = config.text("sign") ?: fail("OPPO 未返回上传签名")
            val uploaded = checked(request(url, HttpMethod.Post, multipart = multipart(mapOf("type" to "apk", "sign" to sign))), "errno").obj("data")
            val fileUrl = uploaded.text("url") ?: fail("OPPO 未返回文件 URL")
            if (mode == UploadMode.UploadOnly) return
            submitting(progress)
            val info = checked(request("$base/resource/v1/app/info", params = signedParams(mapOf("pkg_name" to profile.packageName))), "errno").obj("data")
            val biz = mutableMapOf<String, String>()
            val copyKeys = listOf("app_name", "second_category_id", "third_category_id", "summary", "detail_desc", "privacy_source_url", "icon_url", "pic_url", "landscape_pic_url", "video_url", "copyright_url", "icp_url", "age_level", "adaptive_equipment", "adaptive_type", "business_username", "business_email", "business_mobile", "game_type", "ascription_type", "authorize_type", "authorize_url", "authorize_desc", "approval_doc_number", "approval_doc_type", "approval_doc_start_time", "approval_doc_end_time", "approval_doc_url", "record_identification_code", "record_identification_image", "culture_record_number", "culture_record_url", "operation_license_url", "absolve_declare_url")
            copyKeys.forEach { key -> info.text(key)?.takeIf { it.isNotBlank() }?.let { biz[key] = it } }
            biz["pkg_name"] = profile.packageName
            biz["version_code"] = apk.versionCode ?: info.text("version_code") ?: fail("缺少版本号，无法提交 OPPO 审核")
            biz["apk_url"] = buildJsonArray { add(buildJsonObject { put("url", fileUrl); put("md5", uploaded.text("md5") ?: md5); put("cpu_code", 0) }) }.toString()
            biz["online_type"] = "1"; biz["update_desc"] = notes.takeIf { it.isNotBlank() } ?: info.text("update_desc") ?: "问题修复与优化"
            biz["test_desc"] = info.text("test_desc") ?: "无"
            checked(request("$base/resource/v1/app/upd", HttpMethod.Post, form = signedParams(biz)), "errno")
        }
        suspend fun xiaomi() {
            val data = buildJsonObject {
                put("userName", fields.getValue("userName")); put("synchroType", 1)
                put("appInfo", buildJsonObject { put("appName", profile.packageName); put("packageName", profile.packageName)
                    apk.versionName?.let { put("versionName", it) }; if (notes.isNotBlank()) put("desc", notes) })
            }.toString()
            val payload = buildJsonObject {
                put("password", fields.getValue("privateKey")); put("sig", buildJsonArray {
                    add(buildJsonObject { put("name", "RequestData"); put("hash", hex(MessageDigest.getInstance("MD5").digest(data.toByteArray()))) })
                    add(buildJsonObject { put("name", "apk"); put("hash", md5) })
                })
            }.toString().toByteArray()
            val pem = fields.getValue("publicKey").replace(Regex("-----[^-]+-----"), "").replace(Regex("\\s"), "")
            val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(pem))) as RSAPublicKey
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            val size = (key.modulus.bitLength() + 7) / 8 - 11
            val sig = hex(payload.asList().chunked(size).flatMap { chunk -> cipher.init(Cipher.ENCRYPT_MODE, key); cipher.doFinal(chunk.toByteArray()).asList() }.toByteArray())
            val result = request("https://api.developer.xiaomi.com/devupload/dev/push", HttpMethod.Post,
                multipart = multipart(mapOf("RequestData" to data, "SIG" to sig), "apk"))
            if (result.text("result") != "0" && result.text("result")?.uppercase() != "SUCC") fail("小米推送失败（${result.text("result") ?: "未知"}）；请核对后台状态")
        }
    }
}
