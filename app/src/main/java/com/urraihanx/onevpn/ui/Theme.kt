package com.urraihanx.onevpn.ui

import android.content.Context
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.ThemeMode

/** Every color the UI uses. Swapped at runtime by Appearance settings. */
data class Palette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val raised: Color,
    val line: Color,
    val text: Color,
    val dim: Color,
    val faint: Color,
    val accent: Color,
    /** Gradient partner of [accent]. Used for brushes and glows, never for text. */
    val accent2: Color,
    val onAccent: Color,
    val emerald: Color,
    val amber: Color,
    val alert: Color,
    /** Dimmer behind sheets and dialogs. */
    val scrim: Color,
)

/**
 * One selectable accent. [pairDark] and [pairLight] are the second stop of the accent gradient.
 * Light values are darkened until text and white-on-fill both reach 4.5:1 (see docs/DESIGN_SYSTEM.md).
 */
class AccentOption(
    val key: String,
    val label: String,
    val onDark: Color,
    val onLight: Color,
    val pairDark: Color,
    val pairLight: Color,
)

val accentOptions = listOf(
    AccentOption("cyan", "Cyan", Color(0xFF22D3EE), Color(0xFF0E7490), Color(0xFF3B82F6), Color(0xFF1D4ED8)),
    AccentOption("blue", "Blue", Color(0xFF60A5FA), Color(0xFF1D4ED8), Color(0xFF22D3EE), Color(0xFF0E7490)),
    AccentOption("violet", "Violet", Color(0xFFA78BFA), Color(0xFF6D28D9), Color(0xFF60A5FA), Color(0xFF1D4ED8)),
    AccentOption("pink", "Pink", Color(0xFFF472B6), Color(0xFFBE185D), Color(0xFFA78BFA), Color(0xFF6D28D9)),
    AccentOption("amber", "Amber", Color(0xFFFBBF24), Color(0xFFB45309), Color(0xFFFB923C), Color(0xFFC2410C)),
    AccentOption("lime", "Lime", Color(0xFFB8F04A), Color(0xFF4D7C0F), Color(0xFF34D399), Color(0xFF047857)),
)

fun accentFor(key: String): AccentOption = accentOptions.firstOrNull { it.key == key } ?: accentOptions.first()

private fun navy(accent: Color, accent2: Color) = Palette(
    isDark = true,
    bg = Color(0xFF060B18),
    surface = Color(0xFF0C1424),
    raised = Color(0xFF131D36),
    line = Color(0xFF22304F),
    text = Color(0xFFE8F0FF),
    dim = Color(0xFF93A4C8),
    faint = Color(0xFF7A8CB2),
    accent = accent,
    accent2 = accent2,
    onAccent = Color(0xFF04101C),
    emerald = Color(0xFF34D399),
    amber = Color(0xFFFBBF24),
    alert = Color(0xFFFB7185),
    scrim = Color(0xCC02050D),
)

private fun amoled(accent: Color, accent2: Color) = navy(accent, accent2).copy(
    bg = Color(0xFF000000),
    surface = Color(0xFF0B0B0D),
    raised = Color(0xFF16161A),
    line = Color(0xFF26262C),
    dim = Color(0xFFA0A0AA),
    faint = Color(0xFF85858F),
    scrim = Color(0xE6000000),
)

private fun light(accent: Color, accent2: Color) = Palette(
    isDark = false,
    bg = Color(0xFFF3F6FC),
    surface = Color(0xFFFFFFFF),
    raised = Color(0xFFE9EFFA),
    line = Color(0xFFD3DCEE),
    text = Color(0xFF0B1426),
    dim = Color(0xFF445271),
    faint = Color(0xFF54638A),
    accent = accent,
    accent2 = accent2,
    onAccent = Color(0xFFFFFFFF),
    emerald = Color(0xFF047857),
    amber = Color(0xFFB45309),
    alert = Color(0xFFBE123C),
    scrim = Color(0x990B1426),
)

fun isDarkTheme(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.AMOLED -> true
}

fun paletteFor(mode: ThemeMode, accentKey: String, systemDark: Boolean): Palette {
    val a = accentFor(accentKey)
    return when {
        mode == ThemeMode.AMOLED -> amoled(a.onDark, a.pairDark)
        isDarkTheme(mode, systemDark) -> navy(a.onDark, a.pairDark)
        else -> light(a.onLight, a.pairLight)
    }
}

/** Applies Android 12+ Material You dynamic accent colors on top of [base] when enabled. */
fun paletteWithDynamic(base: Palette, dynamicColor: Boolean, context: Context): Palette {
    if (!dynamicColor || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return base
    val scheme = if (base.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    return base.copy(
        accent = scheme.primary,
        accent2 = scheme.secondary,
        onAccent = scheme.onPrimary,
    )
}

/**
 * Not static on purpose: the palette cross-fades when the theme changes, and only the
 * composables that read a color should recompose on each frame of that fade.
 */
val LocalPalette = compositionLocalOf { accentOptions.first().let { navy(it.onDark, it.pairDark) } }

/**
 * When false, the connect dial, graph and Settings motion render still frames.
 * Off when the user turned Animations off, or Android's "Remove animations" is on.
 */
val LocalAnimations = staticCompositionLocalOf { true }

/** Reads the active palette. `Ov.accent`, `Ov.text` and so on, inside composables only. */
object Ov {
    val isDark: Boolean @Composable @ReadOnlyComposable get() = LocalPalette.current.isDark
    val bg: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.bg
    val surface: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.surface
    val raised: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.raised
    val line: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.line
    val text: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.text
    val dim: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.dim
    val faint: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.faint
    val accent: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accent
    val accent2: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accent2
    val scrim: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.scrim
    val onAccent: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.onAccent
    val emerald: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.emerald
    val amber: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.amber
    val alert: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.alert
}

/** Display, headlines and titles. Geometric, confident. */
val Manrope = FontFamily(
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold),
)

/** Body, labels and numbers. Has no Bengali glyphs, so Bengali text falls back to the system font. */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

/** Hostnames, IP addresses and logs only. Not for UI chrome. */
val Mono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

/** Tabular figures so timers and speeds do not jitter as digits change. */
object OvType {
    val numericLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp, fontFeatureSettings = "tnum")
    val numericMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, fontFeatureSettings = "tnum")
    val numericSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum")
}

private fun schemeOf(p: Palette): ColorScheme {
    val base = if (p.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p.accent,
        onPrimary = p.onAccent,
        secondary = p.emerald,
        onSecondary = p.onAccent,
        tertiary = p.amber,
        background = p.bg,
        onBackground = p.text,
        surface = p.surface,
        onSurface = p.text,
        surfaceVariant = p.raised,
        onSurfaceVariant = p.dim,
        outline = p.line,
        error = p.alert,
        onError = p.onAccent,
    )
}

private val typography = Typography(
    displayLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 44.sp, lineHeight = 50.sp, letterSpacing = (-0.5).sp),
    displayMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.4).sp),
    displaySmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.3).sp),
    headlineLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.1).sp),
    titleLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
)

/** True when Android's animator scale is 0, which is what "Remove animations" sets. */
private fun systemAnimationsOff(context: android.content.Context): Boolean =
    runCatching {
        AndroidSettings.Global.getFloat(context.contentResolver, AndroidSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

@Composable
private fun fade(target: Color): Color =
    animateColorAsState(target, tween(PALETTE_FADE_MS), label = "palette").value

/** Cross-fades every color toward [target]. Only runs while the theme or accent changes. */
@Composable
private fun animatedPalette(target: Palette): Palette = Palette(
    isDark = target.isDark,
    bg = fade(target.bg),
    surface = fade(target.surface),
    raised = fade(target.raised),
    line = fade(target.line),
    text = fade(target.text),
    dim = fade(target.dim),
    faint = fade(target.faint),
    accent = fade(target.accent),
    accent2 = fade(target.accent2),
    onAccent = fade(target.onAccent),
    emerald = fade(target.emerald),
    amber = fade(target.amber),
    alert = fade(target.alert),
    scrim = fade(target.scrim),
)

private const val PALETTE_FADE_MS = 280

@Composable
fun OneVpnTheme(
    palette: Palette,
    animations: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var systemOff by remember { mutableStateOf(systemAnimationsOff(context)) }
    // The accessibility setting can change while the app is open, so look again on resume.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { systemOff = systemAnimationsOff(context) }
    val motion = animations && !systemOff
    val shown = if (motion) animatedPalette(palette) else palette

    CompositionLocalProvider(
        LocalPalette provides shown,
        LocalAnimations provides motion,
    ) {
        MaterialTheme(colorScheme = schemeOf(shown), typography = typography, content = content)
    }
}
