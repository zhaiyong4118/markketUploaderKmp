package com.example.apkmarketuploader

import com.example.apkmarketuploader.presentation.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Separate from Flutter support data; I/O never runs on the Compose dispatcher. */
class FileProfileRepository(
    private val directory: Path = Path.of(System.getProperty("user.home"), "Library", "Application Support", "apk_market_uploader_kmp"),
) : ProfileRepository {
    private val file get() = directory.resolve("app_profiles.json")
    private val selection get() = directory.resolve("last_selected_package.txt")
    override suspend fun load(): SavedProfiles = withContext(Dispatchers.IO) {
        val profiles = if (!Files.exists(file)) emptyList() else
            Json.parseToJsonElement(Files.readString(file)).jsonArray.map { value ->
                val obj = value.jsonObject
                ProfileTransfer.decodeProfile(obj)
            }
        val secretFile = directory.resolve("market_credentials.json")
        val secrets = if (Files.exists(secretFile)) Json.parseToJsonElement(Files.readString(secretFile)).jsonObject else buildJsonObject {}
        val merged = profiles.map { profile -> profile.copy(markets = profile.markets.mapValues { (market, fields) ->
            val values = secrets["${profile.packageName}::${market.storageKey}"] as? JsonObject
            fields + market.fields.filter { it.secret }.mapNotNull { field ->
                (values?.get(field.key) as? JsonPrimitive)?.content?.let { field.key to it }
            }.toMap()
        }) }
        val prefsFile = directory.resolve("publish_preferences.json")
        val prefs = if (Files.exists(prefsFile)) Json.parseToJsonElement(Files.readString(prefsFile)).jsonObject else buildJsonObject {}
        fun notes(key: String) = (prefs[key] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content }.orEmpty()
        val mode = if ((prefs["upload_only"] as? JsonPrimitive)?.booleanOrNull == true) UploadMode.UploadOnly else UploadMode.UploadAndSubmit
        SavedProfiles(merged, if (Files.exists(selection)) Files.readString(selection) else null,
            PublishPreferences(mode, notes("domesticNotes"), notes("googleNotes")))
    }

    override suspend fun savePreferences(preferences: PublishPreferences) = withContext(Dispatchers.IO) {
        Files.createDirectories(directory)
        val json = buildJsonObject {
            put("upload_only", preferences.mode == UploadMode.UploadOnly)
            put("domesticNotes", buildJsonObject { preferences.domesticNotes.forEach { (name, text) -> put(name, text) } })
            put("googleNotes", buildJsonObject { preferences.googleNotes.forEach { (name, text) -> put(name, text) } })
        }
        atomicWrite(directory.resolve("publish_preferences.json"), json.toString())
    }

    override suspend fun save(profiles: List<AppProfile>, selectedPackage: String?) = withContext(Dispatchers.IO) {
        Files.createDirectories(directory)
        val data = buildJsonArray { profiles.forEach { add(ProfileTransfer.profileJson(it, secret = false)) } }
        val secrets = buildJsonObject {
            profiles.forEach { profile -> profile.markets.forEach { (market, fields) ->
                put("${profile.packageName}::${market.storageKey}", buildJsonObject {
                    market.fields.filter { it.secret }.forEach { field -> fields[field.key]?.let { put(field.key, it) } }
                })
            } }
        }
        atomicWrite(directory.resolve("market_credentials.json"), secrets.toString())
        atomicWrite(file, data.toString())
        atomicWrite(selection, selectedPackage.orEmpty())
    }

    private fun atomicWrite(target: Path, text: String) {
        val temporary = Files.createTempFile(directory, ".profile-", ".tmp")
        try {
            Files.writeString(temporary, text)
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally { Files.deleteIfExists(temporary) }
    }
}
