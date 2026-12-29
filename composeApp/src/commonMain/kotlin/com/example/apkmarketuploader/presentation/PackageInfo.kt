package com.example.apkmarketuploader.presentation

data class PackageInfo(val path: String, val fileName: String, val size: Long,
    val packageName: String? = null, val versionCode: String? = null,
    val versionName: String? = null, val parseFailed: Boolean = false, val iconBytes: ByteArray? = null)
