package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ObsidianPalette
import com.example.ui.viewmodel.DashboardTab
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Tangent-continuous curved notch dock shape that carves an empty U-shaped cradle around
 * the elevated central QR circle so the backdrop shows cleanly behind the orb.
 */
private class CurvedNotchDockShape(
    private val cornerRadius: Dp = 26.dp,
    private val cradleRadius: Dp = 38.dp,
    private val shoulderRadius: Dp = 14.dp,
    private val orbCenterYInsideDock: Dp = 6.dp
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val w = size.width
        val h = size.height
        val cx = w / 2f

        val cr = with(density) { cornerRadius.toPx() }.coerceAtMost(h / 2f)
        val r = with(density) { cradleRadius.toPx() }
        val s = with(density) { shoulderRadius.toPx() }
        val cy = with(density) { orbCenterYInsideDock.toPx() }

        val centerDist = r + s
        val dy = (s - cy).coerceIn(-centerDist * 0.9f, centerDist * 0.9f)
        val dx = sqrt((centerDist * centerDist - dy * dy).coerceAtLeast(1f))
        val alphaDeg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()

        val path = Path().apply {
            moveTo(0f, cr)
            quadraticTo(0f, 0f, cr, 0f)
            lineTo((cx - dx).coerceAtLeast(cr), 0f)

            // Left shoulder fillet curving down into the circular cradle
            arcTo(
                rect = Rect(cx - dx - s, 0f, cx - dx + s, 2f * s),
                startAngleDegrees = -90f,
                sweepAngleDegrees = 90f - alphaDeg,
                forceMoveTo = false
            )

            // Central concentric circular cradle around the floating QR button
            arcTo(
                rect = Rect(cx - r, cy - r, cx + r, cy + r),
                startAngleDegrees = 180f - alphaDeg,
                sweepAngleDegrees = -(180f - 2f * alphaDeg),
                forceMoveTo = false
            )

            // Right shoulder fillet curving back up to the top edge
            arcTo(
                rect = Rect(cx + dx - s, 0f, cx + dx + s, 2f * s),
                startAngleDegrees = 180f + alphaDeg,
                sweepAngleDegrees = 90f - alphaDeg,
                forceMoveTo = false
            )

            lineTo((w - cr).coerceAtLeast(cx + dx), 0f)
            quadraticTo(w, 0f, w, cr)
            lineTo(w, h - cr)
            quadraticTo(w, h, w - cr, h)
            lineTo(cr, h)
            quadraticTo(0f, h, 0f, h - cr)
            close()
        }

        return Outline.Generic(path)
    }
}

@Composable
fun GlassBottomDock(
    activeTab: DashboardTab,
    palette: ObsidianPalette,
    onSelectTab: (DashboardTab) -> Unit,
    onOpenQr: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val fabInteraction = remember { MutableInteractionSource() }
    val isPressed by fabInteraction.collectIsPressedAsState()
    val fabScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "qr_fab_press"
    )
    val dockShape = remember { CurvedNotchDockShape() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .height(92.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Curved Notched Frosted Dock (transparent behind the QR circle!)
        Surface(
            shape = dockShape,
            color = palette.dockFill,
            border = BorderStroke(
                1.dp,
                Brush.verticalGradient(listOf(palette.glassBorderTop, palette.glassBorderBottom))
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DockTabItem(
                    label = "ایستگاه‌ها",
                    icon = Icons.Rounded.DirectionsBus,
                    selected = activeTab == DashboardTab.STATIONS,
                    palette = palette,
                    onClick = { onSelectTab(DashboardTab.STATIONS) }
                )

                Spacer(modifier = Modifier.width(86.dp))

                DockTabItem(
                    label = "کیف پول",
                    icon = Icons.Rounded.AccountBalanceWallet,
                    selected = activeTab == DashboardTab.WALLET,
                    palette = palette,
                    onClick = { onSelectTab(DashboardTab.WALLET) }
                )
            }
        }

        // Soft glowing aura concentrically hugging the elevated QR orb (center at y=30dp)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-4).dp)
                .size(68.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            palette.cyanAccent.copy(alpha = 0.42f),
                            palette.sapphireAccent.copy(alpha = 0.16f),
                            Color.Transparent
                        )
                    ),
                    CircleShape
                )
        )

        // Elevated Floating Circular QR Button centered inside the carved U-notch
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(60.dp)
                .graphicsLayer {
                    scaleX = fabScale
                    scaleY = fabScale
                }
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF67E8F9),
                            Color(0xFF38BDF8),
                            Color(0xFF3B82F6),
                            Color(0xFF4F46E5)
                        )
                    )
                )
                .clickable(
                    interactionSource = fabInteraction,
                    indication = null
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOpenQr()
                }
        ) {
            Icon(
                imageVector = Icons.Rounded.QrCode2,
                contentDescription = "بلیت سریع QR",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun DockTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    palette: ObsidianPalette,
    onClick: () -> Unit
) {
    val activeIndicator by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(180),
        label = "dock_active"
    )
    val contentColor = if (selected) palette.textPrimary else palette.textMuted

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        // Subtle glowing top bar matching the reference design
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(28.dp)
                .height(3.dp)
                .graphicsLayer { alpha = activeIndicator }
                .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                .background(palette.sapphireAccent)
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = contentColor,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .graphicsLayer {
                        scaleX = activeIndicator
                        scaleY = activeIndicator
                    }
                    .background(palette.sapphireAccent, CircleShape)
            )
        }
    }
}
