package com.example.apkmarketuploader.presentation

import kotlinx.serialization.json.*

object ProfileTransfer {
    private val json = Json { prettyPrint = true }
    fun profileJson(profile: AppProfile, secret: Boolean? = null): JsonObject = buildJsonObject {
        put("packageName", profile.packageName)
        put("displayName", profile.displayName)
        put("markets", buildJsonObject {
            Market.entries.forEach { market ->
                profile.markets[market]?.let { values ->
                    put(market.storageKey, buildJsonObject {
                        put("fields", buildJsonObject {
                            market.fields.filter { secret == null || it.secret == secret }.forEach { field ->
                                values[field.key]?.takeIf { it.isNotBlank() }?.let { put(field.key, it) }
                            }
                        })
                    })
                }
            }
        })
    }
    fun encode(profile: AppProfile): String = json.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("version", 1); put("profile", profileJson(profile))
    })
    fun decode(text: String): AppProfile {
        val root = json.parseToJsonElement(text).jsonObject
        return decodeProfile(root["profile"]?.jsonObject ?: error("缺少 profile 节点"))
    }
    fun decodeProfile(obj: JsonObject): AppProfile {
        val name = obj["packageName"]?.jsonPrimitive?.content?.trim().orEmpty()
        require(Regex("[A-Za-z][\\w.]*").matches(name)) { "包名格式不合法" }
        val markets = buildMap {
            Market.entries.forEach { market ->
                val fields = (obj["markets"] as? JsonObject)?.get(market.storageKey)
                    ?.let { it as? JsonObject }?.get("fields") as? JsonObject
                if (fields != null) put(market, buildMap {
                    market.fields.forEach { field ->
                        (fields[field.key] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
                            ?.let { put(field.key, it) }
                    }
                })
            }
        }
        return AppProfile(name, obj["displayName"]?.jsonPrimitive?.content?.trim().orEmpty(), markets)
    }
}
