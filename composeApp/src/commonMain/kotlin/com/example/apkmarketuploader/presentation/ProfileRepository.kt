package com.example.apkmarketuploader.presentation

data class SavedProfiles(val profiles: List<AppProfile>, val selectedPackage: String?, val preferences: PublishPreferences = PublishPreferences())

interface ProfileRepository {
    suspend fun savePreferences(preferences: PublishPreferences)
    suspend fun load(): SavedProfiles
    suspend fun save(profiles: List<AppProfile>, selectedPackage: String?)
}
