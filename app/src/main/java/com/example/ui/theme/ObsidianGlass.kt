package com.example.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.viewmodel.CurrencyUnit
import com.example.util.PersianUtils
import java.text.NumberFormat
import java.util.Locale

@Immutable
data class ObsidianPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val ambientSapphire: Color,
    val ambientCyan: Color,
    val glassFill: Color,
    val glassStrongFill: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color,
    val dockFill: Color,
    val dockCutoutBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val sapphireAccent: Color,
    val cyanAccent: Color,
    val amberAccent: Color,
    val amberFill: Color,
    val greenLive: Color,
    val danger: Color
)

fun obsidianPalette(isDark: Boolean): ObsidianPalette = if (isDark) {
    ObsidianPalette(
        isDark = true,
        bgTop = Color(0xFF0B101B),
        bgBottom = Color(0xFF070A12),
        ambientSapphire = Color(0x332D6CFF),
        ambientCyan = Color(0x1C38BDF8),
        glassFill = Color(0xD9131B2D),
        glassStrongFill = Color(0xF0182238),
        glassBorderTop = Color(0x33FFFFFF),
        glassBorderBottom = Color(0x0DFFFFFF),
        dockFill = Color(0xF20E1525),
        dockCutoutBorder = Color(0xFF090E18),
        textPrimary = Color(0xFFF8FAFC),
        textSecondary = Color(0xFFCBD5E1),
        textMuted = Color(0xFF7D8DA6),
        sapphireAccent = Color(0xFF3B82F6),
        cyanAccent = Color(0xFF38BDF8),
        amberAccent = Color(0xFFFBBF24),
        amberFill = Color(0x29F59E0B),
        greenLive = Color(0xFF22C55E),
        danger = Color(0xFFF43F5E)
    )
} else {
    ObsidianPalette(
        isDark = false,
        bgTop = Color(0xFFF3F6FC),
        bgBottom = Color(0xFFE7EEF9),
        ambientSapphire = Color(0x202563EB),
        ambientCyan = Color(0x140EA5E9),
        glassFill = Color(0xF2FFFFFF),
        glassStrongFill = Color(0xFAFFFFFF),
        glassBorderTop = Color(0x241D4ED8),
        glassBorderBottom = Color(0x140F172A),
        dockFill = Color(0xFAFFFFFF),
        dockCutoutBorder = Color(0xFFEAF0FA),
        textPrimary = Color(0xFF0F172A),
        textSecondary = Color(0xFF334155),
        textMuted = Color(0xFF64748B),
        sapphireAccent = Color(0xFF2563EB),
        cyanAccent = Color(0xFF0284C7),
        amberAccent = Color(0xFFD97706),
        amberFill = Color(0x1AF59E0B),
        greenLive = Color(0xFF16A34A),
        danger = Color(0xFFDC2626)
    )
}

@Composable
fun ObsidianBackdrop(
    palette: ObsidianPalette,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val baseBrush = remember(palette.bgTop, palette.bgBottom) {
        Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom))
    }
    val glowBrush = remember(palette.ambientSapphire, palette.ambientCyan) {
        Brush.verticalGradient(listOf(palette.ambientSapphire, palette.ambientCyan, Color.Transparent))
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBrush)
    ) {
        // Static top ambient tint — avoids per-frame shader reallocations during keyboard/scroll
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .background(glowBrush)
        )
        content()
    }
}

@Composable
fun GlassSurface(
    palette: ObsidianPalette,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    fillColor: Color = palette.glassFill,
    content: @Composable () -> Unit
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val borderBrush = remember(palette.glassBorderTop, palette.glassBorderBottom) {
        Brush.verticalGradient(listOf(palette.glassBorderTop, palette.glassBorderBottom))
    }
    Surface(
        shape = shape,
        color = fillColor,
        border = BorderStroke(
            width = 1.dp,
            brush = borderBrush
        ),
        modifier = modifier,
        content = content
    )
}

@Composable
fun SapphireHeroSurface(
    palette: ObsidianPalette,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val cardBrush = remember(palette.isDark) {
        val startColor = if (palette.isDark) Color(0x882563EB) else Color(0xFF1D4ED8)
        val midColor = if (palette.isDark) Color(0x991E2958) else Color(0xFF1E3A8A)
        val endColor = if (palette.isDark) Color(0xE80F172A) else Color(0xFF172554)
        Brush.linearGradient(
            colors = listOf(startColor, midColor, endColor),
            start = Offset(0f, 0f),
            end = Offset(900f, 450f)
        )
    }
    val borderBrush = remember {
        Brush.verticalGradient(listOf(Color(0x6693C5FD), Color(0x1F60A5FA)))
    }

    Surface(
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, borderBrush),
        modifier = modifier
            .clip(shape)
            .background(cardBrush)
    ) {
        Box(content = content)
    }
}

@Composable
fun PulseGreenDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size + 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(size + 5.dp)
                .background(color.copy(alpha = 0.24f), CircleShape)
        )
        Box(
            modifier = Modifier
                .size(size)
                .background(color, CircleShape)
        )
    }
}

fun formatWalletMoney(amountRial: Long, unit: CurrencyUnit): String {
    val display = if (unit == CurrencyUnit.TOMAN) amountRial / 10L else amountRial
    val formatted = NumberFormat.getNumberInstance(Locale.US).format(display)
    return PersianUtils.toPersianDigits(formatted)
}

fun currencyUnitLabel(unit: CurrencyUnit): String =
    if (unit == CurrencyUnit.TOMAN) "تومان" else "ریال"
