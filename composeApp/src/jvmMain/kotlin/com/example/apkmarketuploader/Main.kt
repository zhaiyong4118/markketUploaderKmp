package com.example.apkmarketuploader

import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() {
    System.setProperty("apple.awt.application.name", "APK 发布台")
    runCatching {
        if (java.awt.Taskbar.isTaskbarSupported()) {
            val taskbar = java.awt.Taskbar.getTaskbar()
            if (taskbar.isSupported(java.awt.Taskbar.Feature.ICON_IMAGE)) {
                object {}.javaClass.getResourceAsStream("/branding/app-icon.png")?.use {
                    taskbar.iconImage = javax.imageio.ImageIO.read(it)
                }
            }
        }
    }
    application {
    var logsVisible by remember { mutableStateOf(false) }
    Window(
        onCloseRequest = ::exitApplication,
        title = "APK 发布台",
        icon = androidx.compose.ui.res.painterResource("branding/app-icon.png"),
        state = rememberWindowState(width = 1280.dp, height = 840.dp),
    ) {
        val repository = androidx.compose.runtime.remember { FileProfileRepository() }
        val desktop = androidx.compose.runtime.remember { JvmDesktopServices() }
        val queries = androidx.compose.runtime.remember { JvmMarketQueries() }
        val publisher = androidx.compose.runtime.remember { JvmDomesticPublisher() }
        val googlePlay = androidx.compose.runtime.remember { JvmGooglePlay() }
        App(repository, desktop, queries, publisher, googlePlay, onOpenLogs = { logsVisible = true })
    }
    if (logsVisible) Window(onCloseRequest = { logsVisible = false }, title = "APK 发布台 · 实时日志",
        icon = androidx.compose.ui.res.painterResource("branding/app-icon.png"),
        state = rememberWindowState(width = 900.dp, height = 560.dp)) {
        LogWindowContent()
    }
}


}
