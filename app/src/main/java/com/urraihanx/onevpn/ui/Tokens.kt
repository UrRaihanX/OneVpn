package com.urraihanx.onevpn.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Design tokens. Values only, no behavior. Rules and reasoning: docs/DESIGN_SYSTEM.md.
 * Screens should read spacing, radii, motion and gradients from here, not use raw numbers.
 */

/** 4 dp base rhythm. */
object Space {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 20.dp
    val xxl: Dp = 24.dp
    val xxxl: Dp = 32.dp
    val huge: Dp = 48.dp

    /** Horizontal screen gutter. */
    val gutter: Dp = 20.dp
}

/** Corner radii. Nested shapes step down one level from their container. */
object Corner {
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 24.dp
}

object OvShape {
    val sm = RoundedCornerShape(Corner.sm)
    val md = RoundedCornerShape(Corner.md)
    val lg = RoundedCornerShape(Corner.lg)
    val xl = RoundedCornerShape(Corner.xl)
    val sheet = RoundedCornerShape(topStart = Corner.xl, topEnd = Corner.xl)
    val pill = RoundedCornerShape(50)
}

/** Icon boxes. Material Icons Rounded or Filled only, one style per hierarchy level. */
object IconSize {
    val sm: Dp = 16.dp
    val md: Dp = 20.dp
    val lg: Dp = 24.dp
    val xl: Dp = 32.dp
}

/** Smallest tappable area. Visual elements may be smaller, the hit area may not. */
object OvLayout {
    /** Widest the main content gets. Wider windows centre it instead of stretching rows. */
    val maxContentWidth: Dp = 840.dp

    /** Widest a full-screen intro or lock page gets. */
    val maxPageWidth: Dp = 560.dp
}

object Touch {
    val min: Dp = 48.dp
}

/** Shared alpha steps for tints made from a palette color. */
object Tint {
    const val soft = 0.12f
    const val medium = 0.20f
    const val border = 0.50f
    const val pressed = 0.10f
    const val disabled = 0.38f
}

/** Durations in ms and easing. Exits are faster than enters. Springs are for things the user moves or presses. */
object Motion {
    const val instant = 90
    const val fast = 150
    const val base = 240
    const val slow = 360
    const val hero = 600

    /** General purpose. Fast start, soft landing. */
    val standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Entering elements. */
    val enter = CubicBezierEasing(0f, 0f, 0.2f, 1f)

    /** Leaving elements. */
    val exit = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    /** Press and release. Tight, no visible overshoot loop. */
    val press: SpringSpec<Float> = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)

    /** Selection and position changes. Slight overshoot. */
    val settle: SpringSpec<Float> = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)

    /** Sheets and large surfaces. No bounce. */
    val sheet: SpringSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

    /** Delay between list items entering, ms. Cap total stagger at about 300 ms. */
    const val stagger = 30
}

/** Diagonal accent gradient for primary fills, rings and progress. */
fun Palette.accentBrush(): Brush = Brush.linearGradient(listOf(accent, accent2))

/** Success gradient for the connected state. */
fun Palette.successBrush(): Brush = Brush.linearGradient(listOf(emerald, accent))

/**
 * Screen backdrop. A faint accent bloom at the top over the base background.
 * Flat in light mode, where a glow would only look dirty.
 */
fun Palette.backdrop(): Brush =
    if (isDark) {
        Brush.verticalGradient(
            colors = listOf(accent.copy(alpha = 0.10f).compositeOver(bg), bg),
            startY = 0f,
            endY = 1100f,
        )
    } else {
        Brush.verticalGradient(listOf(bg, bg))
    }

/** Soft radial glow behind a view. Drawn, not a shadow, because shadows disappear on dark surfaces. */
fun Modifier.softGlow(color: Color, radius: Dp, alpha: Float = 0.35f): Modifier = drawBehind {
    val r = radius.toPx()
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = alpha), Color.Transparent),
            center = center,
            radius = r,
        ),
        radius = r,
        center = center,
    )
}

/**
 * Colour for text that sits on a tint of itself (status pills, badges, soft buttons).
 * The light theme darkens it so the label keeps 4.5:1; the dark themes use the colour as is.
 */
@Composable
fun Color.onTint(): Color {
    val p = LocalPalette.current
    return tintLabelColor(this, p.isDark, p.text)
}

/** The pure rule behind [onTint], kept separate so it can be unit tested. */
fun tintLabelColor(color: Color, isDark: Boolean, text: Color): Color =
    if (isDark) color else lerp(color, text, 0.35f)
