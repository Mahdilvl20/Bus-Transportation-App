package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AppFontFamily
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.ObsidianBackdrop
import com.example.ui.theme.ObsidianPalette
import com.example.ui.theme.PulseGreenDot
import com.example.ui.theme.SapphireHeroSurface
import com.example.ui.theme.currencyUnitLabel
import com.example.ui.theme.formatWalletMoney
import com.example.ui.theme.obsidianPalette
import com.example.ui.viewmodel.AppScreen
import com.example.ui.viewmodel.BusUiState
import com.example.ui.viewmodel.BusViewModel
import com.example.ui.viewmodel.DashboardTab
import com.example.ui.viewmodel.FavoriteTile
import com.example.ui.viewmodel.WalletUiState
import com.example.ui.viewmodel.WalletViewModel
import com.example.util.MunicipalContentFilter
import com.example.util.PersianUtils

@Composable
fun HomeDashboardScreen(
    busViewModel: BusViewModel,
    walletViewModel: WalletViewModel,
    modifier: Modifier = Modifier
) {
    val busState by busViewModel.uiState.collectAsState()
    val walletState by walletViewModel.uiState.collectAsState()
    val palette = obsidianPalette(busState.isDarkTheme)

    var renameTarget by remember { mutableStateOf<FavoriteTile?>(null) }
    var showNoticeDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = busState.popupStop != null) { busViewModel.closeArrivalPopup() }
    BackHandler(enabled = busState.popupStop == null && busState.isSearchActive) {
        busViewModel.closeSearch()
    }
    BackHandler(
        enabled = busState.popupStop == null &&
            !busState.isSearchActive &&
            walletState.activeTab == DashboardTab.WALLET
    ) {
        walletViewModel.selectTab(DashboardTab.STATIONS)
    }

    ObsidianBackdrop(palette = palette, modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            AnimatedContent(
                targetState = walletState.activeTab,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                label = "dashboard_tab_transition"
            ) { tab ->
                when (tab) {
                    DashboardTab.STATIONS -> StationsDashboardContent(
                        busState = busState,
                        walletState = walletState,
                        palette = palette,
                        busViewModel = busViewModel,
                        walletViewModel = walletViewModel,
                        onRenameStop = { renameTarget = it },
                        onOpenNotifications = { showNoticeDialog = true }
                    )

                    DashboardTab.WALLET -> WalletScreen(
                        state = walletState,
                        palette = palette,
                        onBackToStations = { walletViewModel.selectTab(DashboardTab.STATIONS) },
                        onOpenQr = { walletViewModel.openQrPassOrLogin() },
                        onOpenCharge = { walletViewModel.openChargeSheet() },
                        onDismissPaymentResult = { walletViewModel.dismissPaymentResult() },
                        onOpenLogin = { walletViewModel.openOtpSheet() },
                        onRefresh = { walletViewModel.refreshWalletData() },
                        onSelectFilter = { walletViewModel.setTxFilter(it) },
                        onOpenAllTransactions = { walletViewModel.openAllTransactions() },
                        onReLogin = { walletViewModel.reLoginAfterExpiry() }
                    )
                }
            }

            GlassBottomDock(
                activeTab = walletState.activeTab,
                palette = palette,
                onSelectTab = { walletViewModel.selectTab(it) },
                onOpenQr = { walletViewModel.openQrPassOrLogin() },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        renameTarget?.let { target ->
            RenameStopDialog(
                currentLabel = target.label,
                onConfirm = { label ->
                    val accepted = busViewModel.renameFavorite(target.stop, label)
                    if (accepted) renameTarget = null
                    accepted
                },
                onDelete = {
                    busViewModel.removeFavorite(target.stop)
                    renameTarget = null
                },
                onDismiss = { renameTarget = null }
            )
        }

        busState.popupStop?.let { stop ->
            ArrivalPopup(
                stop = stop,
                label = busState.favoriteTiles
                    .firstOrNull { it.stop.id == stop.id }
                    ?.label ?: stop.name,
                detail = busState.popupStopDetail,
                arrivals = busState.arrivals,
                isLoading = busState.isArrivalsLoading,
                hasError = busState.arrivalsError,
                secondsSinceUpdate = busState.secondsSinceUpdate,
                onClose = busViewModel::closeArrivalPopup,
                onShowOnMap = {
                    busViewModel.setAppScreen(AppScreen.MAP)
                    busViewModel.selectStop(stop, fromUserAction = true)
                },
                onShowRoute = { lineId -> busViewModel.showRoute(lineId) },
                isOffline = busState.isOffline,
                isAlertArmed = { arrival -> busViewModel.isAlertArmed(stop.id, arrival) },
                onToggleAlert = { arrival -> busViewModel.toggleArrivalAlert(stop, arrival) },
                errorMessage = busState.arrivalsErrorMessage,
                onRetry = busViewModel::retryArrivals
            )
        }

        if (showNoticeDialog) {
            NotificationsCenterDialog(
                busState = busState,
                walletState = walletState,
                palette = palette,
                onDismiss = { showNoticeDialog = false }
            )
        }
    }
}

@Composable
private fun StationsDashboardContent(
    busState: BusUiState,
    walletState: WalletUiState,
    palette: ObsidianPalette,
    busViewModel: BusViewModel,
    walletViewModel: WalletViewModel,
    onRenameStop: (FavoriteTile) -> Unit,
    onOpenNotifications: () -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 114.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("favorite_grid")
    ) {
        // 1. Top Greeting + Actions Row
        item(span = { GridItemSpan(2) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { walletViewModel.openOtpSheet() }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF60A5FA), Color(0xFF2563EB))
                                )
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        val firstName = walletState.session?.firstName?.takeIf { it.isNotBlank() }
                        Text(
                            text = if (firstName != null) "سلام $firstName 👋" else "مسافر اصفهان 👋",
                            color = palette.textPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (busState.isOffline) {
                            Text(
                                text = "حالت آفلاین • داده‌های ذخیره",
                                color = palette.amberAccent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassHeaderIconButton(
                        icon = Icons.Rounded.CreditCard,
                        contentDescription = "کیف پول و کارت‌ها",
                        palette = palette,
                        onClick = { walletViewModel.selectTab(DashboardTab.WALLET) }
                    )
                    GlassHeaderIconButton(
                        icon = if (busState.isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "تغییر تم",
                        palette = palette,
                        onClick = { busViewModel.toggleTheme() }
                    )
                    GlassHeaderIconButton(
                        icon = Icons.Rounded.Notifications,
                        contentDescription = "اعلان‌ها",
                        showBadge = (busState.notice?.isActive == true) ||
                            busState.armedAlertKeys.isNotEmpty() ||
                            walletState.municipalNotifications.any {
                                MunicipalContentFilter.isTransitNotice(it.text.orEmpty())
                            },
                        palette = palette,
                        onClick = onOpenNotifications
                    )
                }
            }
        }

        // 2. Search Pill
        item(span = { GridItemSpan(2) }) {
            Column(modifier = Modifier.padding(top = 4.dp)) {
                GlassSurface(palette = palette, cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (busState.searchQuery.isEmpty()) {
                                Text(
                                    text = "کجا می‌خوای بری؟ جستجوی ایستگاه، خط...",
                                    color = palette.textMuted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = busState.searchQuery,
                                onValueChange = busViewModel::onSearchQueryChanged,
                                singleLine = true,
                                cursorBrush = SolidColor(palette.sapphireAccent),
                                textStyle = TextStyle(
                                    fontFamily = AppFontFamily,
                                    color = palette.textPrimary,
                                    fontSize = 13.5.sp
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (busState.searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "پاک کردن",
                                tint = palette.textMuted,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { busViewModel.closeSearch() }
                            )
                        }
                    }
                }

                // Inline Line & Stop Search Results
                if (busState.isSearchActive && busState.searchQuery.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    GlassSurface(
                        palette = palette,
                        cornerRadius = 18.dp,
                        fillColor = palette.glassStrongFill,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            if (busState.lineSearchResults.isEmpty() && busState.searchResults.isEmpty()) {
                                Text(
                                    text = "خط یا ایستگاهی پیدا نشد",
                                    color = palette.textMuted,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            } else {
                                busState.lineSearchResults.take(4).forEach { line ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { busViewModel.showRouteForLine(line) }
                                            .padding(horizontal = 10.dp, vertical = 9.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Route,
                                            contentDescription = null,
                                            tint = palette.cyanAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        val dirLabel = if (line.returnGid != null) "مسیر رفت و برگشت" else "مسیر خط"
                                        Text(
                                            text = "خط ${PersianUtils.toPersianDigits(line.displayNumber)} ($dirLabel)",
                                            color = palette.textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text("مسیر ←", color = palette.cyanAccent, fontSize = 11.sp)
                                    }
                                }
                                busState.searchResults.take(6).forEach { stop ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                busViewModel.closeSearch()
                                                busViewModel.openArrivalPopup(stop)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 9.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DirectionsBus,
                                            contentDescription = null,
                                            tint = palette.sapphireAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stop.name,
                                            color = palette.textPrimary,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "کد ${PersianUtils.toPersianDigits(busViewModel.getDisplayStationCode(stop))}",
                                            color = palette.textMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Offline / Update banners preserved cleanly
        if (busState.isOffline || busState.updateAvailable != null) {
            item(span = { GridItemSpan(2) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OfflineModeBanner(
                        isOffline = busState.isOffline,
                        isChecking = busState.isCheckingInternet,
                        onRetry = { busViewModel.retryConnection() }
                    )
                    busState.updateAvailable?.let {
                        UpdateBanner(
                            onDownload = busViewModel::openUpdate,
                            onDismiss = busViewModel::dismissUpdate
                        )
                    }
                }
            }
        }

        // 3. Hero Sapphire Glass Wallet Card
        item(span = { GridItemSpan(2) }) {
            HeroCitizenWalletCard(
                walletState = walletState,
                palette = palette,
                onOpenDetails = { walletViewModel.selectTab(DashboardTab.WALLET) },
                onQuickQr = { walletViewModel.openQrPassOrLogin() },
                onOpenLogin = { walletViewModel.openOtpSheet() },
                onRetryWallet = { walletViewModel.refreshWalletData() },
                onReLogin = { walletViewModel.reLoginAfterExpiry() }
            )
        }

        // 4. Quick Favorites Header + Map Jump Pill
        item(span = { GridItemSpan(2) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "ایستگاه‌های من",
                    color = palette.textPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                GlassSurface(
                    palette = palette,
                    cornerRadius = 14.dp,
                    modifier = Modifier
                        .testTag("open_map_button")
                        .clickable { busViewModel.setAppScreen(AppScreen.MAP) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Map,
                            contentDescription = null,
                            tint = palette.cyanAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "نقشه شهر ←",
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 5. 2-Column Favorite Stop Grid
        if (busState.favoriteTiles.isEmpty()) {
            item(span = { GridItemSpan(2) }) {
                GlassSurface(
                    palette = palette,
                    cornerRadius = 22.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { busViewModel.setAppScreen(AppScreen.MAP) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.sapphireAccent.copy(alpha = 0.16f))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = palette.amberAccent
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "هنوز ایستگاه منتخبی ندارید",
                                color = palette.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "روی «نقشه شهر» بزنید و ایستگاه‌های پرترددتان را ستاره‌دار کنید تا اینجا نمایش داده شوند.",
                                color = palette.textMuted,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
            }
        } else {
            itemsIndexed(
                items = busState.favoriteTiles,
                key = { _, tile -> tile.stop.id }
            ) { index, tile ->
                DashboardFavoriteCard(
                    tile = tile,
                    stationCode = busViewModel.getDisplayStationCode(tile.stop),
                    accentIndex = index,
                    palette = palette,
                    onClick = { busViewModel.openArrivalPopup(tile.stop) },
                    onRename = { onRenameStop(tile) },
                    modifier = Modifier.animateItem()
                )
            }
        }
    }
}

@Composable
private fun HeroCitizenWalletCard(
    walletState: WalletUiState,
    palette: ObsidianPalette,
    onOpenDetails: () -> Unit,
    onQuickQr: () -> Unit,
    onOpenLogin: () -> Unit,
    onRetryWallet: () -> Unit = {},
    onReLogin: () -> Unit = onOpenLogin
) {
    SapphireHeroSurface(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hasError = walletState.isSignedIn && !walletState.walletError.isNullOrBlank()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseGreenDot(
                        color = when {
                            !walletState.isSignedIn -> palette.amberAccent
                            hasError -> palette.danger
                            else -> palette.greenLive
                        },
                        size = 7.dp
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = "کیف پول شهروندی",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            if (walletState.isSignedIn) onOpenDetails() else onOpenLogin()
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (walletState.isSignedIn) "جزئیات و کارت‌ها ←" else "ورود پیامکی ←",
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (walletState.isSignedIn) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenDetails)
                    ) {
                        Text(
                            text = "موجودی کیف پول",
                            color = Color(0xFFCBD5E1),
                            fontSize = 11.5.sp
                        )
                        AnimatedContent(
                            targetState = walletState.balanceRial to walletState.currencyUnit,
                            transitionSpec = {
                                (slideInVertically { -it / 2 } + fadeIn()) togetherWith
                                    (slideOutVertically { it / 2 } + fadeOut())
                            },
                            label = "hero_balance"
                        ) { (bal, unit) ->
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = bal?.let { formatWalletMoney(it, unit) }
                                        ?: if (walletState.isRefreshingWallet) "..." else "---",
                                    color = Color.White,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = currencyUnitLabel(unit),
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 13.5.sp,
                                    modifier = Modifier.padding(bottom = 5.dp)
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenLogin)
                    ) {
                        Text(
                            text = "بلیت سریع اتوبوس و مترو",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "اتصال به اصفهان من برای نمایش موجودی و QR",
                            color = Color(0xFFCBD5E1),
                            fontSize = 11.5.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Glowing Amber Quick QR Button
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.amberFill,
                    border = BorderStroke(1.5.dp, Color(0xCCFBBF24)),
                    modifier = Modifier.clickable {
                        if (walletState.isSignedIn) onQuickQr() else onOpenLogin()
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = Color(0xFFFDE68A),
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (walletState.isSignedIn) "نمایش سریع QR" else "ورود و QR",
                            color = Color(0xFFFDE68A),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.1f))
            )
            Spacer(modifier = Modifier.height(9.dp))

            if (walletState.isSignedIn && !walletState.walletError.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = palette.amberAccent,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = walletState.walletError,
                            color = Color(0xFFFDE68A),
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.clickable {
                            if (walletState.isSessionExpired) onReLogin() else onRetryWallet()
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            if (!walletState.isSessionExpired) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = if (walletState.isSessionExpired) "ورود مجدد" else "تلاش مجدد",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                val latestTrip = walletState.latestTrip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (walletState.isSignedIn) onOpenDetails() else onOpenLogin()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = Color(0xFF93C5FD),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        val footerText = when {
                            !walletState.isSignedIn -> "بدون نیاز به کارت فیزیکی • ورود سریع با پیامک"
                            latestTrip != null -> "آخرین سفر: کسر ${
                                formatWalletMoney(latestTrip.transactionAmount ?: 0L, walletState.currencyUnit)
                            } ${currencyUnitLabel(walletState.currencyUnit)}"
                            else -> "آماده استفاده در کارت‌خوان اتوبوس و مترو"
                        }
                        Text(
                            text = footerText,
                            color = Color(0xFFCBD5E1),
                            fontSize = 11.5.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowBackIosNew,
                        contentDescription = null,
                        tint = Color(0xFF93C5FD),
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardFavoriteCard(
    tile: FavoriteTile,
    stationCode: String,
    accentIndex: Int,
    palette: ObsidianPalette,
    onClick: () -> Unit,
    onRename: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColors = listOf(
        Color(0xFF60A5FA) to Color(0x283B82F6),
        Color(0xFFFBBF24) to Color(0x28F59E0B),
        Color(0xFFC4B5FD) to Color(0x288B5CF6),
        Color(0xFF5EEAD4) to Color(0x2814B8A6)
    )
    val (fg, bg) = accentColors[accentIndex % accentColors.size]

    GlassSurface(
        palette = palette,
        cornerRadius = 20.dp,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("favorite_tile_${tile.stop.id}")
    ) {
        Column(modifier = Modifier.padding(13.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bg)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsBus,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(17.dp)
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = bg,
                    border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "کد ${PersianUtils.toPersianDigits(stationCode)}",
                        color = fg,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tile.label,
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (tile.label != tile.stop.name) tile.stop.name else "ایستگاه منتخب",
                        color = palette.textMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onRename,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("rename_${tile.stop.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "تغییر نام ایستگاه",
                        tint = palette.textMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassHeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    palette: ObsidianPalette,
    showBadge: Boolean = false,
    onClick: () -> Unit
) {
    GlassSurface(
        palette = palette,
        cornerRadius = 14.dp,
        modifier = Modifier
            .size(40.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = palette.textSecondary,
                modifier = Modifier.size(19.dp)
            )
            if (showBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(7.dp)
                        .background(palette.danger, CircleShape)
                )
            }
        }
    }
}
