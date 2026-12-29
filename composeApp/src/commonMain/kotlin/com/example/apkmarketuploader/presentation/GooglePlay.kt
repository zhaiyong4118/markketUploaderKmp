package com.example.apkmarketuploader.presentation

data class PlayRelease(val name: String?, val status: String, val versionCodes: List<String>, val notes: String?)
data class PlayState(val loading: Boolean = false, val publishing: Boolean = false, val uploadOnly: Boolean = false,
    val releases: List<PlayRelease> = emptyList(), val message: String? = null, val retryLocked: Boolean = false,
    val confirmPublish: Boolean = false, val confirmUnlock: Boolean = false)
data class PlayResult(val message: String, val uncertain: Boolean = false)
interface GooglePlay {
    suspend fun query(profile: AppProfile): List<PlayRelease>
    suspend fun publish(profile: AppProfile, aab: PackageInfo, notes: String, uploadOnly: Boolean): PlayResult
    fun close()
}
