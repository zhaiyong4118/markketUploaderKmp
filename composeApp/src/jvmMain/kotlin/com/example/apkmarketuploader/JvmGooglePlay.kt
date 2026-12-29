package com.example.apkmarketuploader

import com.example.apkmarketuploader.presentation.*
import com.google.auth.oauth2.ServiceAccountCredentials
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile

/** One application-scoped edit lock prevents this client's queries invalidating its publishes. */
class JvmGooglePlay : GooglePlay {
    private val mutex = Mutex()
    private val client = HttpClient(CIO) {
        install(HttpTimeout) { connectTimeoutMillis = 20_000; socketTimeoutMillis = 120_000; requestTimeoutMillis = 600_000 }
    }
    private class ApiFailure(val code: Int) : Exception()
    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
    override fun close() = client.close()
    private suspend fun token(profile: AppProfile): String = withContext(Dispatchers.IO) {
        val obj = Json.parseToJsonElement(profile.markets[Market.GooglePlay]?.get("serviceAccountJson") ?: error("缺少服务账号")).jsonObject
        require(obj.text("type") == "service_account" && obj.text("client_email")?.contains('@') == true)
        require(obj.text("token_uri") == null || obj.text("token_uri") == "https://oauth2.googleapis.com/token")
        require(obj.text("universe_domain") == null || obj.text("universe_domain") == "googleapis.com")
        // Pass only trusted identity/key fields; imported endpoint overrides never reach auth library.
        val email = requireNotNull(obj.text("client_email")) { "服务账号缺少邮箱" }
        val privateKey = requireNotNull(obj.text("private_key")?.takeIf { it.isNotBlank() }) { "服务账号缺少私钥" }
        val credentials = ServiceAccountCredentials.fromPkcs8(obj.text("client_id").orEmpty(), email,
            privateKey, obj.text("private_key_id").orEmpty(), listOf("https://www.googleapis.com/auth/androidpublisher"))
        credentials.refreshAccessToken().tokenValue
    }
    private fun base(profile: AppProfile) = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${profile.packageName}/edits"
    private suspend fun call(url: String, token: String, method: HttpMethod = HttpMethod.Get, json: JsonElement? = null): JsonObject {
        val response = client.request(url) {
            this.method = method; bearerAuth(token)
            if (json != null) { contentType(ContentType.Application.Json); setBody(json.toString()) }
        }
        if (!response.status.isSuccess()) throw ApiFailure(response.status.value)
        val text = response.bodyAsText()
        return if (text.isBlank()) buildJsonObject {} else Json.parseToJsonElement(text).jsonObject
    }
    private suspend fun cleanup(url: String, token: String) {
        withContext(NonCancellable) { withTimeoutOrNull(10_000) { runCatching { call(url, token, HttpMethod.Delete) } } }
    }
    private fun releases(track: JsonObject) = (track["releases"] as? JsonArray)?.map { value ->
        val obj = value.jsonObject
        val notes = (obj["releaseNotes"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        PlayRelease(obj.text("name"), obj.text("status") ?: "unknown",
            (obj["versionCodes"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty(),
            (notes.firstOrNull { it.text("language") == "zh-CN" } ?: notes.firstOrNull())?.text("text"))
    }.orEmpty().sortedBy { if (it.status in setOf("draft", "inProgress", "halted")) 0 else 1 }
    override suspend fun query(profile: AppProfile): List<PlayRelease> = mutex.withLock {
        SessionLogs.record("google-play", "查询 production 轨道")
        val token = token(profile)
        var edit: String? = null
        try {
            edit = call(base(profile), token, HttpMethod.Post, buildJsonObject {}).text("id") ?: error("Missing edit")
            releases(call("${base(profile)}/$edit/tracks/production", token))
        } catch (error: ApiFailure) {
            if (error.code == 404) emptyList() else throw IllegalStateException(safe(error.code))
        } finally { edit?.let { cleanup("${base(profile)}/$it", token) } }
    }
    override suspend fun publish(profile: AppProfile, aab: PackageInfo, notes: String, uploadOnly: Boolean): PlayResult = mutex.withLock {
        SessionLogs.record("google-play", if (uploadOnly) "开始保存 production 草稿" else "开始提交 production 全量发布")
        var edit: String? = null
        var authToken: String? = null
        var committing = false
        var committed = false
        try {
            val path = Path.of(aab.path)
            withContext(Dispatchers.IO) {
                require(aab.path.endsWith(".aab", true))
                ZipFile(path.toFile()).use { require((it.getEntry("base/manifest/AndroidManifest.xml")?.size ?: 0) > 0) }
            }
            val auth = token(profile); authToken = auth
            edit = call(base(profile), auth, HttpMethod.Post, buildJsonObject {}).text("id") ?: error("Missing edit")
            val url = "${base(profile)}/$edit"
            val track = try { call("$url/tracks/production", auth) }
                catch (error: ApiFailure) { if (error.code == 404) buildJsonObject {} else throw error }
            if (releases(track).any { it.status in setOf("inProgress", "halted") })
                return@withLock PlayResult("正式版已有进行中或暂停的发布，请先在 Play Console 处理")
            val response = client.post("https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/${profile.packageName}/edits/$edit/bundles") {
                bearerAuth(auth); parameter("uploadType", "media")
                setBody(object : OutgoingContent.ReadChannelContent() {
                    override val contentLength = Files.size(path)
                    override val contentType = ContentType.Application.OctetStream
                    override fun readFrom(): ByteReadChannel = Files.newInputStream(path).toByteReadChannel()
                })
            }
            if (!response.status.isSuccess()) throw ApiFailure(response.status.value)
            val version = Json.parseToJsonElement(response.bodyAsText()).jsonObject.text("versionCode")
                ?.takeIf { (it.toLongOrNull() ?: 0) > 0 } ?: error("Invalid versionCode")
            call("$url/tracks/production", auth, HttpMethod.Put, buildJsonObject {
                put("track", "production"); put("releases", buildJsonArray { add(buildJsonObject {
                    put("status", if (uploadOnly) "draft" else "completed")
                    put("name", aab.versionName?.takeIf { it.isNotBlank() } ?: version)
                    put("versionCodes", buildJsonArray { add(version) })
                    if (notes.isNotEmpty()) put("releaseNotes", buildJsonArray { add(buildJsonObject { put("language", "zh-CN"); put("text", notes) }) })
                }) })
            })
            committing = true
            call("$url:commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW", auth, HttpMethod.Post)
            committed = true
            SessionLogs.record("google-play", "production commit 成功，versionCode=$version")
            PlayResult(if (uploadOnly) "已保存正式版草稿（$version）" else "已提交正式版发布（$version），审核情况请在 Play Console 核实")
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            val uncertain = committing && (error !is ApiFailure || error.code == 408 || error.code >= 500)
            SessionLogs.record("google-play", if (uncertain) "commit 结果不明，已要求人工核实" else "发布失败，未确认成功")
            PlayResult(if (uncertain) "提交结果不明，可能已成功；请先在 Play Console 核实，勿直接重试"
                else if (error is ApiFailure) safe(error.code) else "Google Play 操作失败，请核对 AAB、服务账号与应用权限", uncertain)
        } finally { if (!committed && edit != null && authToken != null) cleanup("${base(profile)}/$edit", authToken) }
    }
    private fun safe(code: Int) = when (code) {
        403 -> "Google Play 权限不足：请检查服务账号邀请、目标应用授权和 Cloud API 启用状态"
        409 -> "Google Play 存在编辑或审核冲突，请在 Console 核实；未自动取消现有审核"
        else -> "Google Play 请求失败（HTTP $code），请在 Console 核实"
    }
}
