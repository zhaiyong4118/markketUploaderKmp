package com.example.apkmarketuploader

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap

expect fun Modifier.packageDropTarget(onHover: (Boolean) -> Unit = {}, onFiles: (List<String>) -> Unit): Modifier
expect fun decodePackageIcon(bytes: ByteArray): ImageBitmap?

expect fun formatMarketTime(value: String?): String

@androidx.compose.runtime.Composable
expect fun marketLogo(market: com.example.apkmarketuploader.presentation.Market): androidx.compose.ui.graphics.painter.Painter?

@androidx.compose.runtime.Composable
expect fun appLogo(): androidx.compose.ui.graphics.painter.Painter
