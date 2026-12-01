package com.urraihanx.onevpn.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.urraihanx.onevpn.R

/** Dark navy and cyan palette, matching the shield-globe logo. */
object Ov {
    val bg = Color(0xFF060B18)
    val surface = Color(0xFF0C1424)
    val raised = Color(0xFF131D36)
    val line = Color(0xFF22304F)
    val text = Color(0xFFE8F0FF)
    val dim = Color(0xFF93A4C8)
    val faint = Color(0xFF6C7EA3)
    val cyan = Color(0xFF22D3EE)
    val emerald = Color(0xFF34D399)
    val amber = Color(0xFFFBBF24)
    val alert = Color(0xFFFB7185)
    val onAccent = Color(0xFF04101C)
}

val Mono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

private val scheme = darkColorScheme(
    primary = Ov.cyan,
    onPrimary = Ov.onAccent,
    secondary = Ov.emerald,
    onSecondary = Ov.onAccent,
    tertiary = Ov.amber,
    background = Ov.bg,
    onBackground = Ov.text,
    surface = Ov.surface,
    onSurface = Ov.text,
    surfaceVariant = Ov.raised,
    onSurfaceVariant = Ov.dim,
    outline = Ov.line,
    error = Ov.alert,
    onError = Ov.onAccent,
)

private val typography = Typography(
    headlineMedium = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = 1.5.sp),
    titleMedium = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    titleSmall = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 14.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 13.sp),
    labelMedium = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 1.sp),
    labelSmall = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 1.sp),
)

@Composable
fun OneVpnTheme(content: @Composable () -> Unit) {
    // Dark only: the brand is navy and cyan.
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
