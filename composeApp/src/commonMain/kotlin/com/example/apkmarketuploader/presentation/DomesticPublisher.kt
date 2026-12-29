package com.example.apkmarketuploader.presentation

interface DomesticPublisher {
    suspend fun publish(profile: AppProfile, apk: PackageInfo, markets: Set<Market>, mode: UploadMode,
        notes: String, onTask: (Market, UploadTask) -> Unit)
    fun close()
}
