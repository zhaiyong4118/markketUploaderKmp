package com.example.apkmarketuploader

import com.example.apkmarketuploader.presentation.*
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal class OtherMarketQueries(private val client: HttpClient) {
    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.obj(key: String) = get(key) as? JsonObject ?: buildJsonObject {}
    private suspend fun body(response: HttpResponse): JsonObject {
        check(response.status.isSuccess()) { "市场接口请求失败（HTTP ${response.status.value}）" }
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject
    }
    private fun hmac(values: Map<String, String>, secret: String): String {
        val joined = values.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
        return Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
            doFinal(joined.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }
    suspend fun query(market: Market, profile: AppProfile): MarketStatus = when (market) {
        Market.Honor -> honor(profile)
        Market.Oppo -> oppo(profile)
        Market.Vivo -> vivo(profile)
        Market.Xiaomi -> xiaomi(profile)
        else -> MarketStatus(error = "该市场由独立发布面板处理")
    }
    private suspend fun honor(profile: AppProfile): MarketStatus {
        val credentials = profile.markets[Market.Honor].orEmpty()
        val token = body(client.submitForm("https://iam.developer.honor.com/auth/token", Parameters.build {
            append("grant_type", "client_credentials"); append("client_id", credentials.getValue("clientId"))
            append("client_secret", credentials.getValue("clientSecret"))
        })).text("access_token") ?: error("荣耀鉴权失败，请核对凭证")
        val base = "https://appmarket-openapi-drcn.cloud.honor.com/openapi/v1/publish"
        suspend fun get(path: String, params: Map<String, String>): JsonObject {
            val response = body(client.get("$base/$path") {
                bearerAuth(token); params.forEach { (key, value) -> parameter(key, value) }
            })
            check(response.text("code") == "0") { "荣耀业务请求失败（${response.text("code") ?: "未知"}）" }
            return response
        }
        val ids = get("get-app-id", mapOf("pkgName" to profile.packageName))["data"] as? JsonArray
        val id = (ids?.firstOrNull() as? JsonObject)?.text("appId") ?: error("荣耀未找到应用，请先在后台创建并绑定包名")
        val info = get("get-app-current-release", mapOf("appId" to id)).obj("data")
        val audit = info.text("auditResult") ?: return MarketStatus(status = "未上架 / 未创建")
        val extras = try { get("get-app-detail", mapOf("appId" to id)).obj("data") }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { buildJsonObject {} }
        val languages = (extras["languageInfo"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        val language = languages.firstOrNull { it.text("languageId") == "zh-CN" } ?: languages.firstOrNull()
        return MarketStatus(versionName = info.text("versionName"), versionCode = info.text("versionCode"),
            status = when (audit) { "0" -> "审核中"; "1" -> "审核通过"; "2" -> "审核不通过"; "4" -> "草稿"; else -> "未知" },
            updatedAt = extras.obj("publishInfo").text("releaseTime"), opinion = info.text("auditMessage"),
            notes = info.text("updateDesc") ?: info.text("newFeature") ?: info.text("releaseNote") ?: language?.text("newFeature"))
    }
    private suspend fun oppo(profile: AppProfile): MarketStatus {
        val credentials = profile.markets[Market.Oppo].orEmpty()
        val base = "https://oop-openapi-cn.heytapmobi.com"
        val tokenBody = body(client.get("$base/developer/v1/token") {
            parameter("client_id", credentials.getValue("clientId")); parameter("client_secret", credentials.getValue("clientSecret"))
        })
        val token = tokenBody.obj("data").text("access_token") ?: error("OPPO 鉴权失败：当前 Client ID 为 ${credentials.getValue("clientId").length} 位，请核对服务端应用分配的 19 位 Client ID")
        val params = mapOf("pkg_name" to profile.packageName, "access_token" to token,
            "timestamp" to (System.currentTimeMillis() / 1000).toString())
        val response = body(client.get("$base/resource/v1/app/info") {
            params.forEach { (key, value) -> parameter(key, value) }
            parameter("api_sign", hmac(params, credentials.getValue("clientSecret")))
        })
        check(response.text("errno") == "0") { "OPPO 查询失败（${response.text("errno") ?: "未知"}）" }
        val info = response.obj("data")
        val name = info.text("audit_status_name").orEmpty()
        val status = when (info.text("audit_status")) {
            "1", "4", "00" -> "审核中"
            "2", "6", "7", "11" -> "审核通过"
            "111" -> "已上架"
            "3", "5", "-11", "22", "444" -> "审核不通过"
            "0" -> "草稿"
            "222" -> "未上架 / 未创建"
            else -> when {
                "审核中" in name -> "审核中"
                listOf("不通过", "打回", "驳回").any { it in name } -> "审核不通过"
                "通过" in name -> "审核通过"
                "上线" in name || info.text("state") == "1" -> "已上架"
                info.text("state") == "2" -> "未上架 / 未创建"
                else -> "未知"
            }
        }
        return MarketStatus(versionName = info.text("version_name"), versionCode = info.text("version_code"), status = status,
            updatedAt = info.text("update_time"), notes = info.text("update_desc"),
            opinion = info.text("refuse_advice") ?: info.text("refuse_reason") ?: name.takeIf { status == "审核不通过" })
    }
    private suspend fun vivo(profile: AppProfile): MarketStatus {
        val credentials = profile.markets[Market.Vivo].orEmpty()
        val params = mapOf("method" to "app.query.details", "access_key" to credentials.getValue("accessKey"),
            "timestamp" to System.currentTimeMillis().toString(), "format" to "json", "v" to "1.0",
            "sign_method" to "hmac", "target_app_key" to "developer", "packageName" to profile.packageName)
        val response = body(client.submitForm("https://developer-api.vivo.com.cn/router/rest", Parameters.build {
            params.forEach { (key, value) -> append(key, value) }
            append("sign", hmac(params, credentials.getValue("accessSecret")))
        }))
        check(response.text("code") == "0" && (response.text("subCode") == null || response.text("subCode") == "0")) {
            "vivo 查询失败（${response.text("subCode") ?: response.text("code") ?: "未知"}）"
        }
        val info = response.obj("data")
        val status = when (info.text("status")) {
            "1", "5" -> "草稿"
            "2" -> "审核中"
            "3" -> when (info.text("saleStatus")) { "1" -> "已上架"; "2" -> "未上架 / 未创建"; else -> "审核通过" }
            "4" -> "审核不通过"
            else -> "未知"
        }
        return MarketStatus(versionName = info.text("versionName"), versionCode = info.text("versionCode"), status = status,
            updatedAt = info.text("updateTime") ?: info.text("scheOnlineTime"), notes = info.text("updateDesc"), opinion = info.text("unPassReason"))
    }
    private suspend fun xiaomi(profile: AppProfile): MarketStatus {
        val credentials = profile.markets[Market.Xiaomi].orEmpty()
        val data = buildJsonObject { put("userName", credentials.getValue("userName")); put("packageName", profile.packageName) }.toString()
        val md5 = MessageDigest.getInstance("MD5").digest(data.toByteArray()).joinToString("") { "%02x".format(it) }
        val payload = buildJsonObject {
            put("password", credentials.getValue("privateKey"))
            put("sig", buildJsonArray { add(buildJsonObject { put("name", "RequestData"); put("hash", md5) }) })
        }.toString().toByteArray()
        val pem = credentials.getValue("publicKey").replace(Regex("-----[^-]+-----"), "").replace(Regex("\\s"), "")
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(pem))) as RSAPublicKey
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        val chunkSize = (key.modulus.bitLength() + 7) / 8 - 11
        val signature = payload.asList().chunked(chunkSize).flatMap { chunk ->
            cipher.init(Cipher.ENCRYPT_MODE, key); cipher.doFinal(chunk.toByteArray()).asList()
        }.joinToString("") { "%02x".format(it) }
        val response = body(client.post("https://api.developer.xiaomi.com/devupload/dev/query") {
            setBody(MultiPartFormDataContent(formData { append("RequestData", data); append("SIG", signature) }))
        })
        check(response.text("result") == "0") { "小米查询失败（${response.text("result") ?: "未知"}）" }
        val info = response.obj("packageInfo")
        val reviewing = info.isNotEmpty() && response.text("updateVersion").equals("false", true)
        return MarketStatus(versionName = info.text("versionName"), versionCode = info.text("versionCode"),
            status = if (info.isEmpty()) "未上架 / 未创建" else if (reviewing) "审核中" else "已上架",
            warning = if (reviewing) "小米接口不返回审核中版本，此版本号为线上版本，审核版本请到后台手动核实" else null)
    }
}
