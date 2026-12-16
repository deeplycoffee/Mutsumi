package io.github.deeplycoffee.mutsumi.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import io.github.deeplycoffee.mutsumi.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Margin = 20.dp
internal val Section = 24.dp
internal val Peacock = Color(0xFF286259)
internal val CoverInk = Color(0xFF163B38)
internal val Amber = Color(0xFFD8B576)
internal val Mist = Color(0xFFB8ACCE)
internal val DisplayFigures = FontFamily(Font(R.font.figures))
internal val MortisLettering = FontFamily(Font(R.font.signature))
internal val BookLettering = FontFamily(Font(R.font.brush))
internal val LedgerHeading = FontFamily(Font(R.font.wenkai))
internal val AmountStyle = TextStyle(
    fontFamily = FontFamily.Serif, fontSize = 34.sp, fontFeatureSettings = "tnum"
)

private val Day = lightColorScheme(
    primary = Peacock, onPrimary = Color.White,
    primaryContainer = Color(0xFFE0ECE8), onPrimaryContainer = Color(0xFF28584F),
    surface = Color(0xFFFBFCFB), onSurface = Color(0xFF202C29),
    onSurfaceVariant = Color(0xFF52646C), outlineVariant = Color(0xFFDCE4E6),
    secondaryContainer = Color(0xFFE0ECE8), onSecondaryContainer = CoverInk,
    surfaceContainerHigh = Color(0xFFFBFCFB), surfaceContainer = Color(0xFFEDF3F2),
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
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = if (large) 29.sp else 26.sp, fontWeight = FontWeight.Medium),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = if (large) 22.sp else 21.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontFamily = LedgerHeading, fontSize = if (large) 19.sp else 18.sp, fontWeight = FontWeight.Normal),
    bodyLarge = TextStyle(fontSize = if (large) 18.sp else 16.sp),
    bodyMedium = TextStyle(fontSize = if (large) 15.sp else 14.sp),
    labelLarge = TextStyle(fontSize = if (large) 16.sp else 14.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = if (large) 14.sp else 13.sp)
)

internal val LocalStyle = androidx.compose.runtime.staticCompositionLocalOf { "若葉·日常" }
internal val sceneInk: Color @Composable get() = when (LocalStyle.current) {
    "雨音" -> Color(0xFF192B47)
    "Mortis·舞台" -> Color(0xFF321F31)
    else -> CoverInk
}
internal val sceneAccent: Color @Composable get() = when (LocalStyle.current) {
    "雨音" -> Color(0xFF456281)
    "Mortis·舞台" -> Color(0xFF864258)
    else -> Peacock
}

@Composable
internal fun BookTheme(dark: Boolean?, style: String = "若葉·日常", content: @Composable () -> Unit) {
    val night = dark ?: isSystemInDarkTheme()
    val base = if (night) Night else Day
    val rain = style == "雨音"
    val palette = if (!rain && style != "Mortis·舞台") base else {
        fun tone(dayBlue: Long, nightBlue: Long, dayWine: Long, nightWine: Long) =
            Color(if (rain) { if (night) nightBlue else dayBlue } else if (night) nightWine else dayWine)
        val primary = tone(0xFF405F82,0xFFB6D3F3,0xFF79374E,0xFFF1B6C7)
        val layer = tone(0xFFDFEAF9,0xFF273D59,0xFFF4DFE6,0xFF502D40)
        val ink = tone(0xFF192B47,0xFFE4EDFF,0xFF382131,0xFFF8E6EC)
        val surface = tone(0xFFF4F7FC,0xFF131C2D,0xFFFDFBFC,0xFF211923)
        val raised = tone(0xFFEAF0F9,0xFF1E2B40,0xFFF5EBEE,0xFF302330)
        base.copy(primary = primary, onPrimary = if (night) surface else Color.White,
            primaryContainer = layer, onPrimaryContainer = ink, secondaryContainer = layer,
            onSecondaryContainer = ink, secondary = primary, surface = surface, onSurface = ink,
            background = surface, onBackground = ink, surfaceTint = primary,
            onSurfaceVariant = androidx.compose.ui.graphics.lerp(ink,surface,.24f),
            outlineVariant = androidx.compose.ui.graphics.lerp(ink,surface,.84f),
            surfaceContainer = raised, surfaceContainerHigh = raised,
            surfaceContainerLowest = if (night) raised else Color.White)
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalStyle provides style) {
        MaterialTheme(palette, typography = typography(roomy()), content = content)
    }
}
