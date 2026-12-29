package com.example.apkmarketuploader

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
actual fun Modifier.packageDropTarget(onFiles: (List<String>) -> Unit): Modifier = dragAndDropTarget(
    shouldStartDragAndDrop = { it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) },
    target = object : DragAndDropTarget {
        override fun onDrop(event: DragAndDropEvent): Boolean {
            val files = runCatching {
                (event.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>)
                    ?.filterIsInstance<File>()?.filter { it.isFile }?.map { it.absolutePath }.orEmpty()
            }.getOrDefault(emptyList())
            if (files.isEmpty()) return false
            onFiles(files)
            return true
        }
    })

actual fun decodePackageIcon(bytes: ByteArray): ImageBitmap? = runCatching {
    Image.makeFromEncoded(bytes).toComposeImageBitmap()
}.getOrNull()
