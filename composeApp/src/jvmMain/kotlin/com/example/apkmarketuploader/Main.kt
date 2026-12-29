package com.example.apkmarketuploader

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "apk_market_uploader",
    ) {
        App()
    }
}

