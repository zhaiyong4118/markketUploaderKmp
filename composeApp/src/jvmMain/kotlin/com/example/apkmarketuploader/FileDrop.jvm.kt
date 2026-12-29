package com.example.apkmarketuploader

import androidx.compose.runtime.*
import androidx.compose.ui.composed
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draganddrop.*
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.datatransfer.DataFlavor
import java.io.File
import org.jetbrains.skia.Image

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.packageDropTarget(onHover: (Boolean) -> Unit, onFiles: (List<String>) -> Unit): Modifier = composed {
    val hoverCallback by rememberUpdatedState(onHover)
    val filesCallback by rememberUpdatedState(onFiles)
    // Keep target identity stable when the hover feedback recomposes its parent.
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { hoverCallback(true) }
            override fun onExited(event: DragAndDropEvent) { hoverCallback(false) }
            override fun onEnded(event: DragAndDropEvent) { hoverCallback(false) }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                hoverCallback(false)
                val files = runCatching {
                    (event.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>)
                        ?.filterIsInstance<File>()?.filter { it.isFile }?.map { it.absolutePath }.orEmpty()
                }.getOrDefault(emptyList())
                if (files.isEmpty()) return false
                filesCallback(files)
                return true
            }
        }
    }
    dragAndDropTarget(
        shouldStartDragAndDrop = { it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) },
        target = target)
}

actual fun decodePackageIcon(bytes: ByteArray): ImageBitmap? = runCatching {
    Image.makeFromEncoded(bytes).toComposeImageBitmap()
}.getOrNull()

actual fun formatMarketTime(value: String?): String {
    if (value.isNullOrBlank()) return "更新时间未知"
    val output = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    return runCatching { java.time.OffsetDateTime.parse(value).atZoneSameInstant(java.time.ZoneId.systemDefault()).format(output) }
        .recoverCatching { java.time.Instant.parse(value).atZone(java.time.ZoneId.systemDefault()).format(output) }
        .recoverCatching { java.time.LocalDateTime.parse(value, java.time.format.DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm:ss")).format(output) }
        .recoverCatching { java.time.LocalDateTime.parse(value.replace('T', ' '), output).format(output) }
        .getOrDefault(value)
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@androidx.compose.runtime.Composable
actual fun marketLogo(market: com.example.apkmarketuploader.presentation.Market): androidx.compose.ui.graphics.painter.Painter? {
    val density = androidx.compose.ui.platform.LocalDensity.current
    return androidx.compose.runtime.remember(market, density) {
        runCatching {
            object {}.javaClass.getResourceAsStream("/markets/${market.storageKey}.svg")?.use {
                androidx.compose.ui.res.loadSvgPainter(it, density)
            }
        }.getOrNull()
    }
}

@androidx.compose.runtime.Composable
actual fun appLogo(): androidx.compose.ui.graphics.painter.Painter = androidx.compose.ui.res.painterResource("branding/app-icon.png")
