package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.obsidianPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lightweight animated startup overlay in Obsidian Glass style.
 * Uses GPU-accelerated graphicsLayer transforms and preallocated Canvas geometry
 * so the main thread stays stutter-free while initial map/stops data loads behind it.
 */
@Composable
fun AnimatedStarterOverlay(
    visible: Boolean,
    isDataReady: Boolean,
    isDarkTheme: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    statusText: String = "در حال آماده‌سازی..."
) {
    val latestIsDataReady by rememberUpdatedState(isDataReady)
    val latestOnFinished by rememberUpdatedState(onFinished)

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)) +
            scaleOut(
                targetScale = 1.04f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
            ),
        modifier = modifier
    ) {
        StarterContent(
            isDarkTheme = isDarkTheme,
            isDataReady = isDataReady,
            statusText = statusText,
            isDataReadyProvider = { latestIsDataReady },
            onComplete = { latestOnFinished() }
        )
    }
}

@Composable
private fun StarterContent(
    isDarkTheme: Boolean,
    isDataReady: Boolean,
    statusText: String,
    isDataReadyProvider: () -> Boolean,
    onComplete: () -> Unit
) {
    val palette = obsidianPalette(isDark = isDarkTheme)

    val badgeProgress = remember { Animatable(0f) }
    val routeProgress = remember { Animatable(0f) }
    val textProgress = remember { Animatable(0f) }
    var dismissed by remember { mutableStateOf(false) }

    fun finishOnce() {
        if (!dismissed) {
            dismissed = true
            onComplete()
        }
    }

    LaunchedEffect(Unit) {
        launch {
            badgeProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
        launch {
            delay(140L)
            routeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(260L)
            textProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing)
            )
        }

        // Minimum showcase duration (~1150ms), then wait behind the curtain until startup checks settle (capped at 5200ms).
        delay(1150L)
        var elapsed = 1150L
        while (!isDataReadyProvider() && elapsed < 5200L) {
            delay(60L)
            elapsed += 60L
        }
        finishOnce()
    }

    val infiniteTransition = rememberInfiniteTransition(label = "starter_pulse")
    val sonarPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "starter_sonar"
    )
    val shimmerDotPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "starter_dots"
    )

    val titleColor = if (isDarkTheme) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val subtitleColor = if (isDarkTheme) Color(0xFF94A3B8) else Color(0xFF475569)
    val hintColor = if (isDarkTheme) Color(0xFF64748B) else Color(0xFF64748B)

    val badgeGradient = remember(isDarkTheme) {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF2563EB),
                Color(0xFF0284C7),
                Color(0xFF0EA5E9)
            )
        )
    }
    val ribbonGradient = remember {
        Brush.horizontalGradient(
            colors = listOf(
                Color(0xFF38BDF8),
                Color(0xFF3B82F6),
                Color(0xFF10B981)
            )
        )
    }
    val haloColor = Color(0xFF38BDF8)

    // Preallocated paths & size cache for zero per-frame allocations/state writes inside Canvas
    val routePath = remember { Path() }
    val segmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }
    val cachedCanvasSize = remember { floatArrayOf(-1f, -1f) }
    val tapInteraction = remember { MutableInteractionSource() }

    ObsidianBackdrop(
        palette = palette,
        modifier = Modifier
            .fillMaxSize()
            .semantics { contentDescription = "صفحه شروع اتوبوس اصفهان" }
            .clickable(
                interactionSource = tapInteraction,
                indication = null,
                onClick = {
                    if (isDataReadyProvider()) {
                        finishOnce()
                    }
                }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp)
        ) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Hero emblem + sonar pulse + animated route ribbon
                Box(
                    modifier = Modifier.size(width = 240.dp, height = 148.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val center = Offset(w * 0.5f, h * 0.44f)

                        // Soft expanding sonar ring around emblem
                        val ringRadius = (42.dp.toPx()) + (32.dp.toPx() * sonarPhase)
                        val ringAlpha = ((1f - sonarPhase) * 0.34f).coerceIn(0f, 1f)
                        drawCircle(
                            color = haloColor.copy(alpha = ringAlpha),
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = 1.6.dp.toPx())
                        )

                        // Rebuild route curve geometry only if Canvas dimensions changed
                        if (w != cachedCanvasSize[0] || h != cachedCanvasSize[1]) {
                            cachedCanvasSize[0] = w
                            cachedCanvasSize[1] = h
                            routePath.reset()
                            routePath.moveTo(w * 0.12f, h * 0.84f)
                            routePath.quadraticTo(
                                w * 0.50f,
                                h * 0.98f,
                                w * 0.88f,
                                h * 0.78f
                            )
                            pathMeasure.setPath(routePath, false)
                        }

                        // Subtle muted track under active route ribbon
                        drawPath(
                            path = routePath,
                            color = haloColor.copy(alpha = if (isDarkTheme) 0.14f else 0.18f),
                            style = Stroke(
                                width = 3.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )

                        val progress = routeProgress.value.coerceIn(0f, 1f)
                        if (progress > 0.01f && pathMeasure.length > 0f) {
                            segmentPath.reset()
                            val stopDistance = pathMeasure.length * progress
                            pathMeasure.getSegment(0f, stopDistance, segmentPath, true)
                            drawPath(
                                path = segmentPath,
                                brush = ribbonGradient,
                                style = Stroke(
                                    width = 3.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                            val headPos = pathMeasure.getPosition(stopDistance)
                            drawCircle(
                                color = Color(0xFF34D399).copy(alpha = 0.28f),
                                radius = 7.dp.toPx(),
                                center = headPos
                            )
                            drawCircle(
                                color = Color(0xFF34D399),
                                radius = 3.5.dp.toPx(),
                                center = headPos
                            )
                        }
                    }

                    // Glowing circular Obsidian Sapphire emblem
                    val scaleValue = (0.72f + 0.28f * badgeProgress.value).coerceAtLeast(0.01f)
                    Box(
                        modifier = Modifier
                            .padding(bottom = 18.dp)
                            .size(86.dp)
                            .graphicsLayer {
                                scaleX = scaleValue
                                scaleY = scaleValue
                                alpha = badgeProgress.value.coerceIn(0f, 1f)
                            }
                            .clip(CircleShape)
                            .background(badgeGradient)
                            .border(
                                width = 1.5.dp,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.55f),
                                        Color.White.copy(alpha = 0.10f)
                                    )
                                ),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DirectionsBus,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val textAlpha = textProgress.value.coerceIn(0f, 1f)
                val textShiftPx = (1f - textAlpha) * 26f

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.graphicsLayer {
                        alpha = textAlpha
                        translationY = textShiftPx
                    }
                ) {
                    Text(
                        text = "اتوبوس اصفهان",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.3).sp
                        ),
                        color = titleColor
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (isDarkTheme) {
                                    Color.White.copy(alpha = 0.06f)
                                } else {
                                    Color(0xFF0F172A).copy(alpha = 0.06f)
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = if (isDarkTheme) {
                                    Color.White.copy(alpha = 0.10f)
                                } else {
                                    Color(0xFF0F172A).copy(alpha = 0.08f)
                                },
                                shape = RoundedCornerShape(50)
                            )
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "زمان‌بندی زنده • نقشه خطوط • کارت شهروندی",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = subtitleColor
                        )
                    }
                }
            }

            // Bottom startup check status, loading shimmer dots & skip hint
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Crossfade(
                    targetState = statusText,
                    animationSpec = tween(durationMillis = 220),
                    label = "starter_status_crossfade"
                ) { currentStatus ->
                    Text(
                        text = currentStatus,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        ),
                        maxLines = 1,
                        color = subtitleColor.copy(alpha = 0.88f * textProgress.value.coerceIn(0f, 1f))
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (index in 0..2) {
                        val distance = kotlin.math.abs(shimmerDotPhase - index.toFloat())
                        val active = (1f - distance).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .width((7f + 10f * active).dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    Color(0xFF38BDF8).copy(alpha = 0.28f + 0.72f * active)
                                )
                        )
                    }
                }

                Text(
                    text = if (isDataReady) "برای ورود لمس کنید" else "لطفاً کمی صبر کنید...",
                    style = MaterialTheme.typography.labelSmall,
                    color = hintColor.copy(alpha = 0.75f * textProgress.value.coerceIn(0f, 1f))
                )
            }
        }
    }
}
