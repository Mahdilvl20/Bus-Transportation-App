package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AddCard
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.WalletChartPoint
import com.example.model.WalletTransactionItem
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.ObsidianPalette
import com.example.ui.theme.PulseGreenDot
import com.example.ui.theme.SapphireHeroSurface
import com.example.ui.theme.currencyUnitLabel
import com.example.ui.theme.formatWalletMoney
import com.example.ui.viewmodel.TxFilter
import com.example.ui.viewmodel.WalletUiState
import com.example.util.PersianUtils

@Composable
fun WalletScreen(
    state: WalletUiState,
    palette: ObsidianPalette,
    onBackToStations: () -> Unit,
    onOpenQr: () -> Unit,
    onOpenCharge: () -> Unit,
    onDismissPaymentResult: () -> Unit,
    onOpenLogin: () -> Unit,
    onRefresh: () -> Unit,
    onSelectFilter: (TxFilter) -> Unit,
    onOpenAllTransactions: () -> Unit,
    onReLogin: () -> Unit = onOpenLogin,
    modifier: Modifier = Modifier
) {

    if (!state.isSignedIn) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SapphireHeroSurface(
                palette = palette,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreditCard,
                        contentDescription = null,
                        tint = Color(0xFF93C5FD),
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "اتصال کیف پول و کارت شهروندی",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "با یک‌بار ورود با شماره موبایل، موجودی، کارت‌های اتوبوس و بلیت سریع QR را همین‌جا ببینید.",
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.5.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onOpenLogin,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.sapphireAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("ورود با شماره موبایل", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    val filteredTransactions = remember(state.transactions, state.txFilter) {
        filterWalletTransactions(state.transactions, state.txFilter)
    }
    val previewTransactions = remember(filteredTransactions) { filteredTransactions.take(5) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "کیف پول شهروندی",
                    color = palette.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassSurface(
                        palette = palette,
                        cornerRadius = 14.dp,
                        modifier = Modifier.clickable(onClick = onRefresh)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(38.dp)
                        ) {
                            if (state.isRefreshingWallet) {
                                CircularProgressIndicator(
                                    color = palette.cyanAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "بروزرسانی",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    GlassSurface(
                        palette = palette,
                        cornerRadius = 14.dp,
                        modifier = Modifier.clickable(onClick = onBackToStations)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = "ایستگاه‌ها",
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.ArrowBackIosNew,
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // Payment feedback banner
        if (!state.paymentResultMessage.isNullOrBlank()) {
            item {
                val isSuccess = state.paymentResultMessage.contains("موفقیت")
                val accent = if (isSuccess) palette.greenLive else palette.amberAccent
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = accent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = state.paymentResultMessage,
                                color = palette.textPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "بستن",
                            tint = palette.textMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable(onClick = onDismissPaymentResult)
                        )
                    }
                }
            }
        }

        // Wallet / network / auth error banner
        if (!state.walletError.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.danger.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = palette.danger,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = state.walletError,
                                color = palette.textPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = palette.sapphireAccent,
                                modifier = Modifier.clickable(enabled = !state.isRefreshingWallet, onClick = onRefresh)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "تلاش مجدد",
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (state.isSessionExpired) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.White.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.5f)),
                                    modifier = Modifier.clickable(onClick = onReLogin)
                                ) {
                                    Text(
                                        text = "ورود مجدد به حساب",
                                        color = palette.textPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Balance Hero & Quick Actions
        item {
            SapphireHeroSurface(palette = palette, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "موجودی قابل استفاده",
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PulseGreenDot(color = palette.greenLive, size = 7.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "متصل به اصفهان من",
                                color = Color(0xFF86EFAC),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    AnimatedContent(
                        targetState = state.balanceRial to state.currencyUnit,
                        transitionSpec = {
                            (slideInVertically { -it / 2 } + fadeIn()) togetherWith
                                (slideOutVertically { it / 2 } + fadeOut())
                        },
                        label = "wallet_balance_anim"
                    ) { (bal, unit) ->
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = bal?.let { formatWalletMoney(it, unit) } ?: "...",
                                color = Color.White,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                text = currencyUnitLabel(unit),
                                color = Color(0xFFCBD5E1),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(bottom = 5.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WalletQuickActionButton(
                            icon = Icons.Rounded.QrCode2,
                            label = "بلیت QR بزرگ",
                            highlighted = true,
                            onClick = onOpenQr,
                            modifier = Modifier.weight(1f)
                        )
                        WalletQuickActionButton(
                            icon = Icons.Rounded.AddCard,
                            label = "شارژ حساب",
                            highlighted = false,
                            onClick = onOpenCharge,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 3D Flippable Citizen Card + Disabled Physical Card Action
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlippableCitizenCard(state = state, palette = palette)

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.glassFill.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, palette.glassBorderBottom.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AddCard,
                                contentDescription = null,
                                tint = palette.textMuted.copy(alpha = 0.55f),
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "افزودن کارت فیزیکی",
                                color = palette.textMuted.copy(alpha = 0.7f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.textMuted.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "به‌زودی",
                                color = palette.textMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        // Usage Chart
        if (state.chartPoints.isNotEmpty() || state.transactions.isNotEmpty()) {
            item {
                UsageChartCard(
                    points = state.chartPoints,
                    transactions = state.transactions,
                    unit = state.currencyUnit,
                    palette = palette
                )
            }
        }

        // Transactions Section Header & Filter Pills
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "تراکنش‌های اخیر",
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TxFilterPill("همه", state.txFilter == TxFilter.ALL, palette) {
                        onSelectFilter(TxFilter.ALL)
                    }
                    TxFilterPill("سفرها", state.txFilter == TxFilter.DEDUCT, palette) {
                        onSelectFilter(TxFilter.DEDUCT)
                    }
                    TxFilterPill("شارژ", state.txFilter == TxFilter.CHARGE, palette) {
                        onSelectFilter(TxFilter.CHARGE)
                    }
                }
            }
        }

        if (previewTransactions.isEmpty()) {
            item {
                if (state.isRefreshingWallet) {
                    GlassSurface(palette = palette, cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "در حال دریافت تراکنش‌ها...",
                            color = palette.textMuted,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                } else if (!state.transactionsError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.danger.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = palette.danger,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = state.transactionsError,
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = palette.sapphireAccent,
                                modifier = Modifier.clickable(onClick = onRefresh)
                            ) {
                                Text(
                                    text = "تلاش مجدد",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                } else {
                    GlassSurface(palette = palette, cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "تراکنشی ثبت نشده است",
                            color = palette.textMuted,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            }
        } else {
            items(previewTransactions) { tx ->
                TransactionRowCard(tx = tx, unit = state.currencyUnit, palette = palette)
            }

            if (filteredTransactions.size > 5) {
                item {
                    GlassSurface(
                        palette = palette,
                        cornerRadius = 16.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenAllTransactions)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "مشاهده همه تراکنش‌ها (${PersianUtils.toPersianDigits(filteredTransactions.size)} مورد)",
                                color = palette.cyanAccent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = Icons.Rounded.ArrowBackIosNew,
                                contentDescription = null,
                                tint = palette.cyanAccent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WalletQuickActionButton(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(15.dp),
        color = if (highlighted) Color(0x523B82F6) else Color.White.copy(alpha = 0.1f),
        border = BorderStroke(
            1.dp,
            if (highlighted) Color(0x9993C5FD) else Color.White.copy(alpha = 0.16f)
        ),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun FlippableCitizenCard(state: WalletUiState, palette: ObsidianPalette) {
    val haptic = LocalHapticFeedback.current
    var flipped by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "citizen_card_flip"
    )
    val session = state.session

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(162.dp)
            .graphicsLayer {
                rotationY = rotation
                cameraDistance = 14f * density
            }
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    if (rotation <= 90f) {
                        listOf(Color(0xFF101C38), Color(0xFF172554), Color(0xFF0F172A))
                    } else {
                        listOf(Color(0xFF0F172A), Color(0xFF1E293B))
                    }
                )
            )
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                flipped = !flipped
            }
            .padding(18.dp)
    ) {
        if (rotation <= 90f) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "کارت شهروندی اصفهان",
                        color = Color(0xFF93C5FD),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0x2814B8A6),
                        border = BorderStroke(1.dp, Color(0x665EEAD4))
                    ) {
                        val activeCount = state.medias.size
                        val isVerified = state.authorities?.authorityState?.equals("APPROVED", ignoreCase = true) == true
                        val badgeLabel = when {
                            isVerified && activeCount > 0 ->
                                "تاییدشده ✓ • ${PersianUtils.toPersianDigits(activeCount)} کارت"
                            isVerified -> "احراز هویت تاییدشده ✓"
                            activeCount > 0 -> "${PersianUtils.toPersianDigits(activeCount)} کارت فعال"
                            else -> "کارت شهروندی"
                        }
                        Text(
                            text = badgeLabel,
                            color = Color(0xFF5EEAD4),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }

                Column {
                    val liveFullName = listOfNotNull(
                        state.profile?.firstName?.takeIf { it.isNotBlank() },
                        state.profile?.lastName?.takeIf { it.isNotBlank() }
                    ).joinToString(" ").trim().takeIf { it.isNotBlank() }
                    Text(
                        text = liveFullName ?: session?.fullName ?: "شهروند اصفهان",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    val primaryUid = state.medias.firstOrNull()?.uId
                    if (!primaryUid.isNullOrBlank()) {
                        Text(
                            text = "شماره کارت: $primaryUid",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp
                        )
                    }
                    val natCode = state.profile?.nationalCode?.takeIf { it.isNotBlank() }
                        ?: session?.nationalCode?.takeIf { it.isNotBlank() }
                    if (!natCode.isNullOrBlank()) {
                        Text(
                            text = "کد ملی: ${PersianUtils.toPersianDigits(natCode)}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = session?.uniqueCode?.takeIf { it.isNotBlank() }?.let { "کد اشتراک: $it" } ?: "",
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp
                    )
                    Text(
                        text = "لمس برای مشاهده کارت‌ها ↻",
                        color = Color(0xFF7DD3FC),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        } else {
            // Back side rotated cleanly so RTL text is readable
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationY = 180f },
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "کارت‌های فیزیکی متصل به حساب شما",
                    color = Color(0xFF93C5FD),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.medias.isEmpty()) {
                        Text(
                            text = "کارت فیزیکی ثبت‌شده‌ای یافت نشد.",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp
                        )
                    } else {
                        state.medias.take(3).forEachIndexed { index, media ->
                            val stateText = when (media.mediaState?.uppercase()) {
                                "NORMAL", "ACTIVE", null -> "فعال"
                                "BLOCKED" -> "مسدود"
                                else -> "فعال"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "کارت ${PersianUtils.toPersianDigits(index + 1)} • ${media.uId.orEmpty()}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stateText,
                                    color = if (stateText == "مسدود") Color(0xFFF87171) else Color(0xFF4ADE80),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "برای بازگشت لمس کنید ↻",
                    color = palette.textMuted,
                    fontSize = 11.sp
                )
            }
        }
    }
}

private data class ChartDayEntry(
    val epochMs: Long,
    val jalali: com.example.util.JalaliDate,
    val count: Int,
    val spentRial: Long
)

@Composable
private fun UsageChartCard(
    points: List<WalletChartPoint>,
    transactions: List<WalletTransactionItem>,
    unit: com.example.ui.viewmodel.CurrencyUnit,
    palette: ObsidianPalette
) {
    var rangeDays by remember { mutableIntStateOf(7) }

    val allDays = remember(points, transactions) {
        val rideTx = transactions.filter {
            it.transactionType == "DEDUCT" || it.transactionType == "QR_CITIZEN_WALLET"
        }
        val txCountByDay = HashMap<String, Int>()
        val txFareByDay = HashMap<String, Long>()
        val txEpochByDay = HashMap<String, Long>()
        for (tx in rideTx) {
            val ms = tx.transactionDate ?: 0L
            if (ms <= 0L) continue
            val j = PersianUtils.toJalali(ms)
            txCountByDay[j.dayKey] = (txCountByDay[j.dayKey] ?: 0) + 1
            txFareByDay[j.dayKey] = (txFareByDay[j.dayKey] ?: 0L) + (tx.transactionAmount ?: 0L)
            txEpochByDay[j.dayKey] = maxOf(txEpochByDay[j.dayKey] ?: 0L, ms)
        }

        val dayMap = linkedMapOf<String, ChartDayEntry>()
        for (pt in points.sortedBy { it.transactionDate ?: 0L }) {
            val ms = pt.transactionDate ?: 0L
            if (ms <= 0L) continue
            val j = PersianUtils.toJalali(ms)
            val mergedCount = maxOf(pt.transactionCount ?: 0, txCountByDay[j.dayKey] ?: 0)
            dayMap[j.dayKey] = ChartDayEntry(
                epochMs = ms,
                jalali = j,
                count = mergedCount,
                spentRial = txFareByDay[j.dayKey] ?: 0L
            )
        }
        // Append any newer ride day from transactions not yet present in chartPoints
        for ((key, ms) in txEpochByDay) {
            if (!dayMap.containsKey(key)) {
                val j = PersianUtils.toJalali(ms)
                dayMap[key] = ChartDayEntry(
                    epochMs = ms,
                    jalali = j,
                    count = txCountByDay[key] ?: 0,
                    spentRial = txFareByDay[key] ?: 0L
                )
            }
        }
        dayMap.values.sortedBy { it.epochMs }
    }

    val visibleDays = remember(allDays, rangeDays) { allDays.takeLast(rangeDays) }
    val totalCount = remember(visibleDays) { visibleDays.sumOf { it.count } }
    val totalSpent = remember(visibleDays) { visibleDays.sumOf { it.spentRial } }
    val maxCount = remember(visibleDays) {
        (visibleDays.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1)
    }
    var selectedDayIndex by remember(rangeDays, visibleDays.size) {
        val lastActive = visibleDays.indexOfLast { it.count > 0 }
        mutableIntStateOf(if (lastActive >= 0) lastActive else (visibleDays.lastIndex).coerceAtLeast(0))
    }

    GlassSurface(palette = palette, cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "نمودار ترددهای اخیر",
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = buildString {
                            append("${PersianUtils.toPersianDigits(totalCount)} سفر")
                            if (totalSpent > 0L) {
                                append(" • ${formatWalletMoney(totalSpent, unit)} ${currencyUnitLabel(unit)}")
                            }
                        },
                        color = palette.cyanAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(7, 14, 30).forEach { days ->
                        val active = rangeDays == days
                        Surface(
                            shape = CircleShape,
                            color = if (active) palette.sapphireAccent.copy(alpha = 0.25f) else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (active) palette.sapphireAccent else palette.glassBorderTop
                            ),
                            modifier = Modifier.clickable { rangeDays = days }
                        ) {
                            Text(
                                text = "${PersianUtils.toPersianDigits(days)} روز",
                                color = if (active) palette.textPrimary else palette.textMuted,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (visibleDays.isEmpty()) {
                Text(
                    text = "داده‌ای برای این بازه ثبت نشده است",
                    color = palette.textMuted,
                    fontSize = 12.sp
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(94.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (rangeDays <= 7) 8.dp else 3.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    visibleDays.forEachIndexed { idx, day ->
                        val isSelected = idx == selectedDayIndex
                        val barFraction = if (day.count <= 0) 0f
                        else (day.count.toFloat() / maxCount.toFloat()).coerceIn(0.22f, 1f)
                        val animatedFraction by animateFloatAsState(
                            targetValue = barFraction,
                            animationSpec = spring(dampingRatio = 0.8f),
                            label = "chart_bar"
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                            modifier = Modifier
                                .weight(1f)
                                .height(94.dp)
                                .clickable { selectedDayIndex = idx }
                        ) {
                            if (day.count > 0 && (rangeDays <= 14 || isSelected)) {
                                Text(
                                    text = PersianUtils.toPersianDigits(day.count),
                                    color = if (isSelected) palette.amberAccent else palette.textSecondary,
                                    fontSize = if (rangeDays <= 7) 10.5.sp else 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (day.count <= 0) 4.dp else (58 * animatedFraction).dp)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                    .background(
                                        when {
                                            day.count <= 0 && isSelected -> Brush.verticalGradient(
                                                listOf(palette.amberAccent.copy(alpha = 0.55f), palette.amberAccent.copy(alpha = 0.25f))
                                            )
                                            day.count <= 0 -> Brush.verticalGradient(
                                                listOf(palette.textMuted.copy(alpha = 0.25f), palette.textMuted.copy(alpha = 0.15f))
                                            )
                                            isSelected -> Brush.verticalGradient(
                                                listOf(palette.amberAccent, palette.sapphireAccent)
                                            )
                                            else -> Brush.verticalGradient(
                                                listOf(palette.cyanAccent, palette.sapphireAccent.copy(alpha = 0.5f))
                                            )
                                        }
                                    )
                            )

                            Spacer(modifier = Modifier.height(5.dp))
                            val showLabel = when {
                                rangeDays <= 7 -> true
                                rangeDays == 14 -> idx % 2 == 0 || isSelected
                                else -> idx == 0 || idx == visibleDays.lastIndex || idx == visibleDays.size / 2 || isSelected
                            }
                            Text(
                                text = if (showLabel) PersianUtils.toPersianDigits(day.jalali.day) else "",
                                color = if (isSelected) palette.textPrimary else palette.textMuted,
                                fontSize = 9.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    }
                }

                visibleDays.getOrNull(selectedDayIndex)?.let { selected ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.sapphireAccent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, palette.glassBorderTop),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val dateLabel = "${selected.jalali.weekdayFull} ${PersianUtils.toPersianDigits(selected.jalali.day)} ${selected.jalali.monthName}"
                        val detailLabel = if (selected.count <= 0) {
                            "بدون سفر ثبت‌شده"
                        } else {
                            buildString {
                                append("${PersianUtils.toPersianDigits(selected.count)} سفر")
                                if (selected.spentRial > 0L) {
                                    append(" • ${formatWalletMoney(selected.spentRial, unit)} ${currencyUnitLabel(unit)}")
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dateLabel,
                                color = palette.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = detailLabel,
                                color = if (selected.count > 0) palette.cyanAccent else palette.textMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TxFilterPill(
    label: String,
    selected: Boolean,
    palette: ObsidianPalette,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (selected) palette.sapphireAccent.copy(alpha = 0.24f) else palette.glassFill,
        border = BorderStroke(
            1.dp,
            if (selected) palette.sapphireAccent.copy(alpha = 0.65f) else palette.glassBorderTop
        ),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) palette.textPrimary else palette.textMuted,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun TransactionRowCard(
    tx: WalletTransactionItem,
    unit: com.example.ui.viewmodel.CurrencyUnit,
    palette: ObsidianPalette
) {
    val type = tx.transactionType.orEmpty()
    val amount = tx.transactionAmount ?: 0L
    val isCharge = type == "TOPUP" || type == "ACCOUNT_CHARGE"
    val title = when (type) {
        "DEDUCT" -> "کسر کرایه کارت • دستگاه ${PersianUtils.toPersianDigits(tx.deviceCode ?: "-")}"
        "QR_CITIZEN_WALLET" -> "پرداخت کرایه با بلیت QR • دستگاه ${PersianUtils.toPersianDigits(tx.deviceCode ?: "-")}"
        "TOPUP" -> "شارژ حضوری کارت"
        "ACCOUNT_CHARGE" -> "افزایش اعتبار آنلاین"
        else -> "تراکنش کیف پول"
    }

    GlassSurface(palette = palette, cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                val dateText = tx.transactionDate?.takeIf { it > 0L }?.let {
                    PersianUtils.formatJalaliDateTime(it)
                }
                val remText = tx.remainingBalance?.let {
                    "مانده: ${formatWalletMoney(it, unit)} ${currencyUnitLabel(unit)}"
                }
                val cardText = tx.mediaUid?.takeIf { it.isNotBlank() }?.let { "کارت $it" }
                val subText = listOfNotNull(dateText, remText, cardText).joinToString(" • ")
                if (subText.isNotBlank()) {
                    Text(
                        text = subText,
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${if (isCharge) "+" else "-"}${formatWalletMoney(amount, unit)} ${currencyUnitLabel(unit)}",
                color = if (isCharge) palette.greenLive else palette.danger,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

private fun filterWalletTransactions(
    items: List<WalletTransactionItem>,
    filter: TxFilter
): List<WalletTransactionItem> = when (filter) {
    TxFilter.ALL -> items
    TxFilter.DEDUCT -> items.filter {
        it.transactionType == "DEDUCT" || it.transactionType == "QR_CITIZEN_WALLET"
    }
    TxFilter.CHARGE -> items.filter {
        it.transactionType == "TOPUP" || it.transactionType == "ACCOUNT_CHARGE"
    }
}

/**
 * Full-screen paginated transactions view displaying 15 items per page with numbered
 * page navigation (1, 2, 3...) and category filters.
 */
@Composable
fun AllTransactionsModal(
    state: WalletUiState,
    palette: ObsidianPalette,
    onSelectFilter: (TxFilter) -> Unit,
    onSelectPage: (Int) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(enabled = state.isAllTransactionsOpen) { onClose() }

    AnimatedVisibility(
        visible = state.isAllTransactionsOpen,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        val filtered = remember(state.transactions, state.txFilter) {
            filterWalletTransactions(state.transactions, state.txFilter)
        }
        val pageSize = 15
        val totalPages = remember(filtered.size) {
            ((filtered.size + pageSize - 1) / pageSize).coerceAtLeast(1)
        }
        val currentPage = state.txPage.coerceIn(1, totalPages)
        val pageItems = remember(filtered, currentPage) {
            filtered.drop((currentPage - 1) * pageSize).take(pageSize)
        }
        val listState = rememberLazyListState()

        LaunchedEffect(currentPage, state.txFilter) {
            listState.scrollToItem(0)
        }

        com.example.ui.theme.ObsidianBackdrop(palette = palette) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlassSurface(
                            palette = palette,
                            cornerRadius = 14.dp,
                            modifier = Modifier
                                .size(40.dp)
                                .clickable(onClick = onClose)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = "بازگشت",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "همه تراکنش‌ها",
                            color = palette.textPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Text(
                        text = "${PersianUtils.toPersianDigits(filtered.size)} تراکنش",
                        color = palette.cyanAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TxFilterPill("همه", state.txFilter == TxFilter.ALL, palette) {
                        onSelectFilter(TxFilter.ALL)
                    }
                    TxFilterPill("سفرها", state.txFilter == TxFilter.DEDUCT, palette) {
                        onSelectFilter(TxFilter.DEDUCT)
                    }
                    TxFilterPill("شارژ", state.txFilter == TxFilter.CHARGE, palette) {
                        onSelectFilter(TxFilter.CHARGE)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    if (pageItems.isEmpty()) {
                        item {
                            GlassSurface(palette = palette, cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "تراکنشی در این دسته یافت نشد",
                                    color = palette.textMuted,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(18.dp)
                                )
                            }
                        }
                    } else {
                        items(pageItems) { tx ->
                            TransactionRowCard(tx = tx, unit = state.currencyUnit, palette = palette)
                        }
                    }
                }

                if (totalPages > 1) {
                    GlassSurface(
                        palette = palette,
                        cornerRadius = 18.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { if (currentPage > 1) onSelectPage(currentPage - 1) },
                                enabled = currentPage > 1,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "صفحه قبل",
                                    tint = if (currentPage > 1) palette.textPrimary else palette.textMuted.copy(alpha = 0.4f)
                                )
                            }

                            LazyRow(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items((1..totalPages).toList()) { page ->
                                    val selected = page == currentPage
                                    Surface(
                                        shape = CircleShape,
                                        color = if (selected) palette.sapphireAccent else Color.Transparent,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) palette.sapphireAccent else palette.glassBorderTop
                                        ),
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clickable { onSelectPage(page) }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = PersianUtils.toPersianDigits(page),
                                                color = if (selected) Color.White else palette.textSecondary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            IconButton(
                                onClick = { if (currentPage < totalPages) onSelectPage(currentPage + 1) },
                                enabled = currentPage < totalPages,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronLeft,
                                    contentDescription = "صفحه بعد",
                                    tint = if (currentPage < totalPages) palette.textPrimary else palette.textMuted.copy(alpha = 0.4f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
