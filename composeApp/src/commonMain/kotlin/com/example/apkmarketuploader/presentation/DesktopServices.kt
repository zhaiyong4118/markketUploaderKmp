package com.example.apkmarketuploader.presentation

interface DesktopServices {
    suspend fun inspectPackage(path: String, aab: Boolean): PackageInfo
    suspend fun choosePackage(aab: Boolean): PackageInfo?
    suspend fun readCredentialFile(path: String, market: Market): String
    suspend fun chooseImport(): String?
    suspend fun export(profile: AppProfile): Boolean
    suspend fun chooseCredentialFile(market: Market): String?
    suspend fun validateCredentials(market: Market, fields: Map<String, String>): Map<String, String>
}
