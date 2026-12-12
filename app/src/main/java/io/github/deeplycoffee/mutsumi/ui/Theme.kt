package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Margin = 20.dp
internal val Section = 24.dp
internal val Peacock = Color(0xFF386B63)
internal val CoverInk = Color(0xFF163B38)
internal val Amber = Color(0xFFD8B576)
internal val Mist = Color(0xFFB8ACCE)
internal val AmountStyle = TextStyle(
    fontFamily = FontFamily.Serif, fontSize = 34.sp, fontFeatureSettings = "tnum"
)

private val Day = lightColorScheme(
    primary = Peacock, onPrimary = Color.White,
    primaryContainer = Color(0xFFE0ECE8), onPrimaryContainer = Color(0xFF28584F),
    surface = Color(0xFFF6F8FA), onSurface = Color(0xFF203243),
    onSurfaceVariant = Color(0xFF52646C), outlineVariant = Color(0xFFDCE4E6),
    secondaryContainer = Color(0xFFE0ECE8), onSecondaryContainer = CoverInk,
    surfaceContainerHigh = Color(0xFFF6F8FA), surfaceContainer = Color(0xFFEDF3F2),
    surfaceContainerLowest = Color.White
)
private val Night = darkColorScheme(
    primary = Color(0xFFB8D2C3), onPrimary = Color(0xFF113833),
    primaryContainer = Color(0xFF234440), onPrimaryContainer = Color(0xFFC5E5D8),
    surface = Color(0xFF122125), onSurface = Color(0xFFE7F1EF),
    onSurfaceVariant = Color(0xFFB0C2C6), outlineVariant = Color(0xFF304346),
    secondaryContainer = Color(0xFF234440), onSecondaryContainer = Color(0xFFE7F1EF),
    surfaceContainerHigh = Color(0xFF203B3C), surfaceContainer = Color(0xFF1B3034),
    surfaceContainerLowest = Color(0xFF1B3034)
)
@Composable
internal fun roomy(): Boolean {
    val window = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) {
        window.width.toDp() >= 380.dp && window.height.toDp() >= 740.dp
    }
}

private fun typography(large: Boolean) = Typography(
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = if (large) 29.sp else 26.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = if (large) 22.sp else 20.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = if (large) 18.sp else 16.sp),
    bodyMedium = TextStyle(fontSize = if (large) 15.sp else 14.sp),
    labelMedium = TextStyle(fontSize = if (large) 14.sp else 13.sp)
)

@Composable
internal fun BookTheme(dark: Boolean?, content: @Composable () -> Unit) {
    MaterialTheme(if (dark ?: isSystemInDarkTheme()) Night else Day, typography = typography(roomy()), content = content)
}
