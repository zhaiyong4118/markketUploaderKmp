package com.example.apkmarketuploader.presentation

interface DesktopServices {
    suspend fun chooseImport(): String?
    suspend fun export(profile: AppProfile): Boolean
    suspend fun chooseCredentialFile(market: Market): String?
    suspend fun validateCredentials(market: Market, fields: Map<String, String>): Map<String, String>
}
