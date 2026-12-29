package com.example.apkmarketuploader.presentation

data class SavedProfiles(val profiles: List<AppProfile>, val selectedPackage: String?)

interface ProfileRepository {
    suspend fun load(): SavedProfiles
    suspend fun save(profiles: List<AppProfile>, selectedPackage: String?)
}
