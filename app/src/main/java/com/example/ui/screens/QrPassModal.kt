package com.example.ui.screens

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.currencyUnitLabel
import com.example.ui.theme.formatWalletMoney
import com.example.ui.viewmodel.WalletUiState
import com.example.util.PersianUtils
import com.example.util.QrMatrixEncoder
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Full-screen high-contrast QR pass modal.
 * Renders the QR across nearly the full screen width with 100% screen brightness during
 * its 20-second validity window, then blurs and stops until the user manually refreshes.
 */
@Composable
fun QrPassModal(
    state: WalletUiState,
    onRefreshNow: () -> Unit,
    onClose: () -> Unit,
    onReLogin: () -> Unit = {}
) {
    BackHandler(enabled = state.isQrModalOpen) { onClose() }

    AnimatedVisibility(
        visible = state.isQrModalOpen,
        enter = fadeIn(tween(180)) + scaleIn(
            initialScale = 0.88f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
        ),
        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.92f)
    ) {
        val context = LocalContext.current
        DisposableEffect(state.isQrExpired) {
            val window = (context as? Activity)?.window
            val previousBrightness = window?.attributes?.screenBrightness
            if (window != null) {
                window.attributes = window.attributes.apply {
                    screenBrightness = if (state.isQrExpired) {
                        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    } else {
                        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
                    }
                }
            }
            onDispose {
                if (window != null && previousBrightness != null) {
                    window.attributes = window.attributes.apply {
                        screenBrightness = previousBrightness
                    }
                }
            }
        }

        val progress = remember { Animatable(1f) }
        LaunchedEffect(state.qrCycleToken, state.qrPayload, state.isQrExpired) {
            if (state.isQrExpired) {
                progress.snapTo(0f)
            } else if (!state.qrPayload.isNullOrBlank()) {
                progress.snapTo(1f)
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = state.qrTotalDurationMs.toInt().coerceAtLeast(1000),
                        easing = LinearEasing
                    )
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF605080F))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Slim Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier
                            .size(40.dp)
                            .clickable(onClick = onClose)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "بستن",
                                tint = Color.White
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "بلیت QR کیف پول شهروندی",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        val balText = state.balanceRial?.let {
                            "${formatWalletMoney(it, state.currencyUnit)} ${currencyUnitLabel(state.currencyUnit)}"
                        } ?: "در حال دریافت..."
                        Text(
                            text = "موجودی: $balText",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.5.sp
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (state.isQrExpired) Color(0x2894A3B8) else Color(0x28FBBF24),
                        border = BorderStroke(
                            1.dp,
                            if (state.isQrExpired) Color(0x6094A3B8) else Color(0x70FBBF24)
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = null,
                                tint = if (state.isQrExpired) Color(0xFFCBD5E1) else Color(0xFFFDE68A),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (state.isQrExpired) "منقضی" else "۱۰۰٪",
                                color = if (state.isQrExpired) Color(0xFFCBD5E1) else Color(0xFFFDE68A),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // MAX-SIZE EDGE-TO-EDGE QR PAD
                val qrMatrix = remember(state.qrPayload) {
                    state.qrPayload?.takeIf { it.isNotBlank() }?.let { QrMatrixEncoder.encode(it) }
                }

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.White,
                    shadowElevation = 24.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            qrMatrix != null -> {
                                val blurMod = if (state.isQrExpired && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    Modifier.blur(14.dp)
                                } else {
                                    Modifier
                                }
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(blurMod)
                                        .graphicsLayer {
                                            alpha = if (state.isQrExpired) 0.16f else 1f
                                        }
                                ) {
                                    val quiet = 1
                                    val totalModules = qrMatrix.size + quiet * 2
                                    val cell = size.minDimension / totalModules.toFloat()
                                    val originX = (size.width - size.minDimension) / 2f
                                    val originY = (size.height - size.minDimension) / 2f

                                    for (y in 0 until qrMatrix.size) {
                                        for (x in 0 until qrMatrix.size) {
                                            if (qrMatrix.isDark(x, y)) {
                                                val left = floor(originX + (x + quiet) * cell)
                                                val top = floor(originY + (y + quiet) * cell)
                                                val right = ceil(originX + (x + quiet + 1) * cell)
                                                val bottom = ceil(originY + (y + quiet + 1) * cell)
                                                drawRect(
                                                    color = Color.Black,
                                                    topLeft = Offset(left, top),
                                                    size = Size(right - left, bottom - top)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (state.isQrExpired) {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = Color(0xEC0B1324),
                                        border = BorderStroke(1.dp, Color(0x6638BDF8)),
                                        modifier = Modifier.padding(20.dp)
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.LockClock,
                                                contentDescription = null,
                                                tint = Color(0xFFFBBF24),
                                                modifier = Modifier.size(36.dp)
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "اعتبار این کد تمام شد",
                                                color = Color.White,
                                                fontSize = 15.5.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "برای جلوگیری از درخواست اضافه، کد پس از ۲۰ ثانیه تار می‌شود.",
                                                color = Color(0xFFCBD5E1),
                                                fontSize = 11.5.sp,
                                                textAlign = TextAlign.Center
                                            )
                                            Spacer(modifier = Modifier.height(14.dp))
                                            Button(
                                                onClick = onRefreshNow,
                                                shape = RoundedCornerShape(14.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "تازه‌سازی و دریافت کد جدید",
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            state.isQrLoading -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = Color(0xFF2563EB))
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "در حال دریافت کد عبور...",
                                        color = Color(0xFF334155),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            else -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(22.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = Color(0xFFDC2626),
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = state.qrError ?: "دریافت کد QR ناموفق بود",
                                        color = Color(0xFF1E293B),
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Button(
                                        onClick = onRefreshNow,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("تلاش مجدد", fontWeight = FontWeight.Bold)
                                    }
                                    if (state.isSessionExpired) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        OutlinedButton(
                                            onClick = onReLogin,
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, Color(0xFFDC2626))
                                        ) {
                                            Text(
                                                text = "ورود مجدد به حساب",
                                                color = Color(0xFFDC2626),
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom 20-Second Countdown & Manual Refresh Strip
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (state.isQrExpired) {
                                    "کد منقضی شده است"
                                } else {
                                    "اعتبار کد فعلی: ${PersianUtils.toPersianDigits(state.qrSecondsRemaining)} ثانیه"
                                },
                                color = if (state.isQrExpired) Color(0xFFFBBF24) else Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0x2E38BDF8),
                                border = BorderStroke(1.dp, Color(0x7038BDF8)),
                                modifier = Modifier.clickable(enabled = !state.isQrLoading, onClick = onRefreshNow)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = Color(0xFF7DD3FC),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "تازه‌سازی کد",
                                        color = Color(0xFF7DD3FC),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(9.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF22C55E), Color(0xFF38BDF8))
                                        )
                                    )
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (state.isQrExpired) {
                                "برای تولید کد جدید دکمه «تازه‌سازی کد» را بزنید"
                            } else {
                                "گوشی را مقابل اسکنر بگیرید • پس از ۲۰ ثانیه کد منقضی می‌شود"
                            },
                            color = Color(0xFF94A3B8),
                            fontSize = 10.5.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
