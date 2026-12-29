package com.example.apkmarketuploader

import com.example.apkmarketuploader.presentation.*
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

/** No raw credentials, token bodies or authorization failures are logged. */
class JvmMarketQueries : MarketQueries {
    private val client = HttpClient(CIO) {
        install(HttpTimeout) { connectTimeoutMillis = 20_000; requestTimeoutMillis = 120_000; socketTimeoutMillis = 120_000 }
    }
    override fun close() = client.close()
    override suspend fun query(market: Market, profile: AppProfile): MarketStatus {
        SessionLogs.record("query", "${market.title}：开始查询")
        return try { (if (market == Market.Huawei) huawei(profile) else OtherMarketQueries(client).query(market, profile)).also {
            SessionLogs.record("query", "${market.title}：${it.error ?: it.status}")
        } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { SessionLogs.record("query", "${market.title}：查询失败，请检查网络与凭证"); MarketStatus(error = "${market.title}查询失败，请检查网络、代理及凭证") }
    }
    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
    private suspend fun huawei(profile: AppProfile): MarketStatus {
        val fields = profile.markets[Market.Huawei].orEmpty()
        val base = "https://connect-api.cloud.huawei.com/api"
        val tokenResponse = client.post("$base/oauth2/v1/token") {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("client_id", fields["clientId"]); put("client_secret", fields["clientSecret"])
                put("grant_type", "client_credentials")
            }.toString())
        }
        fun failure(code: Int) = MarketStatus(error = if (code == 403)
            "华为接口返回 403：请使用开发者级 API 客户端，项目保持 N/A，角色包含管理员或 APP 管理员" else "华为接口请求失败（HTTP $code）")
        if (!tokenResponse.status.isSuccess()) return failure(tokenResponse.status.value)
        val token = Json.parseToJsonElement(tokenResponse.bodyAsText()).jsonObject.text("access_token")
            ?: return MarketStatus(error = "华为鉴权失败，请核对 Client ID 与 Client Secret")
        val response = client.get("$base/publish/v2/app-info") {
            bearerAuth(token); header("client_id", fields["clientId"])
            parameter("appId", fields["appId"]); parameter("lang", "zh-CN")
        }
        if (!response.status.isSuccess()) return failure(response.status.value)
        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        val ret = when (val raw = body["ret"]) {
            is JsonObject -> raw
            is JsonPrimitive -> runCatching { Json.parseToJsonElement(raw.content).jsonObject }.getOrNull()
            else -> null
        }
        val code = ret?.text("code") ?: body.text("code")
        if (code != null && code != "0") return MarketStatus(error = "华为查询返回业务错误（$code），请核对应用和凭证")
        val info = body["appInfo"] as? JsonObject ?: body
        val language = (body["languages"] as? JsonArray)?.filterIsInstance<JsonObject>()?.let { list ->
            list.firstOrNull { it.text("lang") == "zh-CN" } ?: list.firstOrNull()
        }
        val status = when (info.text("releaseState")?.toIntOrNull()) {
            0, 6, 11 -> "已上架"
            1, 8, 9, 13 -> "审核不通过"
            3 -> "待上架"
            4, 5, 12 -> "审核中"
            7 -> "草稿"
            2, 10 -> "未上架 / 未创建"
            else -> "未知"
        }
        return MarketStatus(versionName = info.text("versionNumber") ?: info.text("onShelfVersionNumber"),
            versionCode = info.text("versionCode"), status = status,
            updatedAt = info.text("updateTime") ?: info.text("releaseTime"),
            notes = language?.text("newFeatures"), opinion = (body["auditInfo"] as? JsonObject)?.text("auditOpinion"))
    }
}
