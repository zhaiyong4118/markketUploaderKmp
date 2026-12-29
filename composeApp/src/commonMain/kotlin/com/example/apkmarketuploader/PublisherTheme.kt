package com.example.apkmarketuploader

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight

internal val PageBackground = Color(0xFFF5F7FA)
internal val MutedSurface = Color(0xFFF8F9FB)
internal val BorderColor = Color(0xFFE4E9F0)
internal val SecondaryText = Color(0xFF738095)
@Composable
internal fun PublisherTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF4368CF), onPrimary = Color.White,
        primaryContainer = Color(0xFFF0F4FE), onPrimaryContainer = Color(0xFF4368CF),
        surface = Color.White, background = PageBackground, onSurface = Color(0xFF243147),
        error = Color(0xFFDC2626), outline = Color(0xFFD6DAE4), outlineVariant = BorderColor),
        typography = Typography().let { base -> base.copy(
            titleLarge = base.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
            titleMedium = base.titleMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
            bodyLarge = base.bodyLarge.copy(fontSize = 14.sp, lineHeight = 21.sp),
            bodyMedium = base.bodyMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
            bodySmall = base.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
            labelLarge = base.labelLarge.copy(fontSize = 13.sp, lineHeight = 18.sp)) },
        shapes = Shapes(small = RoundedCornerShape(4.dp), medium = RoundedCornerShape(6.dp), large = RoundedCornerShape(8.dp)),
        content = { CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) { content() } })
}
