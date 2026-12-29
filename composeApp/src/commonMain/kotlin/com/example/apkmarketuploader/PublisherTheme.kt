package com.example.apkmarketuploader

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

internal val PageBackground = Color(0xFFF4F5F8)
internal val MutedSurface = Color(0xFFF8F9FB)
internal val BorderColor = Color(0xFFE6E8EF)
internal val SecondaryText = Color(0xFF6B7280)
@Composable
internal fun PublisherTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF2F5BFF), onPrimary = Color.White,
        primaryContainer = Color(0xFFEEF2FF), onPrimaryContainer = Color(0xFF2F5BFF),
        surface = Color.White, background = PageBackground, onSurface = Color(0xFF1A1D26),
        error = Color(0xFFDC2626), outline = Color(0xFFD6DAE4), outlineVariant = BorderColor),
        shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(10.dp), large = RoundedCornerShape(14.dp)),
        content = content)
}
