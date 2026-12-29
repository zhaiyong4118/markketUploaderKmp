package com.example.apkmarketuploader

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "apk_market_uploader",
    ) {
        val repository = androidx.compose.runtime.remember { FileProfileRepository() }
        val desktop = androidx.compose.runtime.remember { JvmDesktopServices() }
        val queries = androidx.compose.runtime.remember { JvmMarketQueries() }
        val publisher = androidx.compose.runtime.remember { JvmDomesticPublisher() }
        val googlePlay = androidx.compose.runtime.remember { JvmGooglePlay() }
        App(repository, desktop, queries, publisher, googlePlay)
    }
}

