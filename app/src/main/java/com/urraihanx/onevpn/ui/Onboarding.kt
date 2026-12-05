package com.urraihanx.onevpn.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.vpn.Stage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PAGES = 3

/**
 * First-run intro: three short pages. The VPN permission itself is requested by Android the
 * first time the user connects, so the last page only explains it.
 */
@Composable
fun Onboarding(onDone: () -> Unit) {
    val pager = rememberPagerState(pageCount = { PAGES })
    val scope = rememberCoroutineScope()
    val animate = LocalAnimations.current
    val last = pager.currentPage == PAGES - 1

    val goTo: (Int) -> Unit = { page ->
        scope.launch {
            if (animate) pager.animateScrollToPage(page) else pager.scrollToPage(page)
        }
    }

    BackHandler(enabled = pager.currentPage > 0) { goTo(pager.currentPage - 1) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Ov.bg)
            .background(LocalPalette.current.backdrop())
            .windowInsetsPadding(WindowInsets.systemBars),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = Touch.min).padding(horizontal = Space.sm), horizontalArrangement = Arrangement.End) {
            if (!last) {
                TextButton(onClick = onDone) {
                    Text(stringResource(R.string.ob_skip), color = Ov.dim, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        HorizontalPager(state = pager, modifier = Modifier.weight(1f), pageSpacing = 0.dp) { page ->
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .widthIn(max = OvLayout.maxPageWidth)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Space.xxxl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                when (page) {
                    0 -> HeroTile(Icons.Filled.Shield)
                    1 -> Box(Modifier.clearAndSetSemantics { }) {
                        ConnectDial(stage = Stage.IDLE, onClick = { }, size = 200.dp)
                    }
                    else -> HeroTile(Icons.Filled.Notifications)
                }
                Spacer(Modifier.height(Space.xxxl))
                Text(
                    stringResource(
                        when (page) {
                            0 -> R.string.ob1_title
                            1 -> R.string.ob2_title
                            else -> R.string.ob3_title
                        },
                    ),
                    color = Ov.text,
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Space.md))
                Text(
                    stringResource(
                        when (page) {
                            0 -> R.string.ob1_body
                            1 -> R.string.ob2_body
                            else -> R.string.ob3_body
                        },
                    ),
                    color = Ov.dim,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
          }
        }

        val pageDesc = stringResource(R.string.ob_page_of, pager.currentPage + 1, PAGES)
        Row(
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(vertical = Space.lg)
                .semantics { contentDescription = pageDesc },
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(PAGES) { index ->
                val on = index == pager.currentPage
                val width = animateDpAsState(
                    targetValue = if (on) 24.dp else 8.dp,
                    animationSpec = tween(motionMs(Motion.base)),
                    label = "dot",
                )
                Box(
                    Modifier
                        .size(width = width.value, height = 8.dp)
                        .clip(CircleShape)
                        .background(if (on) Ov.accent else Ov.faint.copy(alpha = 0.45f)),
                )
            }
        }

        PrimaryButton(
            label = stringResource(if (last) R.string.ob_start else R.string.ob_next),
            onClick = { if (last) onDone() else goTo(pager.currentPage + 1) },
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = OvLayout.maxPageWidth)
                .fillMaxWidth()
                .padding(horizontal = Space.gutter)
                .padding(bottom = Space.xxl),
        )
    }
}

@Composable
private fun HeroTile(icon: ImageVector) {
    val p = LocalPalette.current
    Box(
        Modifier
            .size(200.dp)
            .softGlow(p.accent, 130.dp, alpha = 0.28f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(128.dp)
                .clip(OvShape.xl)
                .background(p.accentBrush()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = p.onAccent, modifier = Modifier.size(64.dp))
        }
    }
}

/**
 * Brand moment on a cold start. Always dark navy so it matches the window background that shows
 * before Compose draws, then fades into the app. With motion off it is a short still frame.
 */
@Composable
fun SplashOverlay(onFinished: () -> Unit) {
    val animate = LocalAnimations.current
    val p = LocalPalette.current
    val intro = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        if (animate) {
            intro.animateTo(1f, tween(Motion.hero, easing = Motion.enter))
            delay(200)
            exit.animateTo(1f, tween(Motion.slow, easing = Motion.exit))
        } else {
            delay(200)
        }
        onFinished()
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - exit.value }
            .background(Color(0xFF060B18))
            .pointerInput(Unit) { },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(180.dp)
                    .softGlow(p.accent, 120.dp, alpha = 0.30f)
                    .graphicsLayer { alpha = if (animate) intro.value else 1f },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(96.dp)
                        .graphicsLayer {
                            val s = if (animate) 0.82f + 0.18f * intro.value else 1f
                            scaleX = s
                            scaleY = s
                        },
                )
            }
            Spacer(Modifier.height(Space.lg))
            Text(
                stringResource(R.string.app_name),
                color = Color(0xFFE8F0FF),
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.graphicsLayer { alpha = if (animate) intro.value else 1f },
            )
        }
    }
}
