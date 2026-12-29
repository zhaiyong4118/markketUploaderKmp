package com.example.apkmarketuploader.presentation

enum class UploadMode { UploadAndSubmit, UploadOnly }
enum class UploadPhase { Uploading, Uploaded, Submitting, Success, Failed }
data class UploadTask(val phase: UploadPhase, val message: String = "")
data class PublishPreferences(val mode: UploadMode = UploadMode.UploadAndSubmit,
    val domesticNotes: Map<String, String> = emptyMap(), val googleNotes: Map<String, String> = emptyMap())

val AppState.selectableMarkets: Set<Market> get() {
    val profile = profiles.firstOrNull { it.packageName == selectedPackage } ?: return emptySet()
    return Market.entries.filter { it != Market.GooglePlay && it.configured(profile.markets[it].orEmpty()) &&
        (uploadMode != UploadMode.UploadOnly || it != Market.Xiaomi) }.toSet()
}
