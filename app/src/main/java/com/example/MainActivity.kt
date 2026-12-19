package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import com.example.ui.screens.AllTransactionsModal
import com.example.ui.screens.AnimatedStarterOverlay
import com.example.ui.screens.ArrivalAlertBanner
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.InAppPaymentBrowserModal
import com.example.ui.screens.MapScreen
import com.example.ui.screens.NonIranIpBlocker
import com.example.ui.screens.OtpLoginSheet
import com.example.ui.screens.QrPassModal
import com.example.ui.screens.WalletChargeSheet
import com.example.ui.theme.IsfahanBusTheme
import com.example.ui.theme.obsidianPalette
import com.example.ui.viewmodel.AppScreen
import com.example.ui.viewmodel.BusViewModel
import com.example.ui.viewmodel.IpGuardViewModel
import com.example.ui.viewmodel.WalletViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: BusViewModel by viewModels()
    private val walletViewModel: WalletViewModel by viewModels()
    private val ipGuardViewModel: IpGuardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            val walletState by walletViewModel.uiState.collectAsState()
            val ipGuardState by ipGuardViewModel.uiState.collectAsState()
            val palette = obsidianPalette(uiState.isDarkTheme)
            var showStarter by rememberSaveable { mutableStateOf(true) }

            var wasNonIranBlocked by remember { mutableStateOf(false) }
            LaunchedEffect(ipGuardState.isBlockedNonIran) {
                if (wasNonIranBlocked && !ipGuardState.isBlockedNonIran) {
                    viewModel.retryConnection()
                    viewModel.retryArrivals()
                    if (walletState.isSignedIn) {
                        walletViewModel.refreshWalletData()
                    }
                }
                wasNonIranBlocked = ipGuardState.isBlockedNonIran
            }

            val barController = remember { WindowCompat.getInsetsController(window, window.decorView) }
            SideEffect {
                val forceLightBarContent = !uiState.isDarkTheme && !walletState.isQrModalOpen && !showStarter
                barController.isAppearanceLightStatusBars = forceLightBarContent
                barController.isAppearanceLightNavigationBars = forceLightBarContent
            }

            IsfahanBusTheme(darkTheme = uiState.isDarkTheme) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Crossfade(
                                targetState = uiState.appScreen,
                                label = "top_level_screen_crossfade"
                            ) { screen ->
                                when (screen) {
                                    AppScreen.FAVORITES -> HomeDashboardScreen(
                                        busViewModel = viewModel,
                                        walletViewModel = walletViewModel
                                    )
                                    AppScreen.MAP -> MapScreen(viewModel = viewModel)
                                }
                            }

                            AllTransactionsModal(
                                state = walletState,
                                palette = palette,
                                onSelectFilter = { walletViewModel.setTxFilter(it) },
                                onSelectPage = { walletViewModel.setTxPage(it) },
                                onClose = { walletViewModel.closeAllTransactions() }
                            )

                            QrPassModal(
                                state = walletState,
                                onRefreshNow = { walletViewModel.refreshQrNow() },
                                onClose = { walletViewModel.closeQrModal() },
                                onReLogin = { walletViewModel.reLoginAfterExpiry() }
                            )

                            OtpLoginSheet(
                                state = walletState,
                                palette = palette,
                                onRequestOtp = { walletViewModel.requestOtp(it) },
                                onVerifyOtp = { walletViewModel.verifyOtp(it) },
                                onEditPhone = { walletViewModel.resetOtpStep() },
                                onSignOut = { walletViewModel.signOut() },
                                onDismiss = { walletViewModel.closeOtpSheet() }
                            )

                            WalletChargeSheet(
                                state = walletState,
                                palette = palette,
                                onStartTopUp = { amountToman, gateway ->
                                    walletViewModel.startTopUp(amountToman, gateway)
                                },
                                onDismiss = { walletViewModel.closeChargeSheet() },
                                onReLogin = { walletViewModel.reLoginAfterExpiry() }
                            )

                            InAppPaymentBrowserModal(
                                url = walletState.paymentWebUrl,
                                palette = palette,
                                onPaymentFinished = { success ->
                                    walletViewModel.onPaymentFinished(success)
                                }
                            )

                            ArrivalAlertBanner(
                                message = uiState.triggeredAlertMessage,
                                onDismiss = { viewModel.dismissTriggeredAlert() },
                                modifier = Modifier.align(Alignment.TopCenter)
                            )

                            val ipReady = ipGuardState.hasCompletedInitialCheck
                            val blockedFastExit = ipReady && ipGuardState.isBlockedNonIran
                            val isStartupDataReady = blockedFastExit || (
                                ipReady &&
                                    uiState.isLocalStartupReady &&
                                    uiState.isOnlineStartupReady &&
                                    walletState.isStartupReady
                                )
                            val startupStatusText = when {
                                !uiState.isLocalStartupReady -> "در حال آماده‌سازی ایستگاه‌ها و نقشه..."
                                !ipReady -> "در حال بررسی آی‌پی و وضعیت شبکه..."
                                blockedFastExit -> "بررسی دسترسی شبکه انجام شد"
                                !uiState.isOnlineStartupReady -> "در حال بررسی اطلاعیه‌ها و به‌روزرسانی..."
                                !walletState.isStartupReady -> "در حال همگام‌سازی کیف پول شهروندی..."
                                else -> "همه‌چیز آماده است"
                            }

                            AnimatedStarterOverlay(
                                visible = showStarter,
                                isDataReady = isStartupDataReady,
                                isDarkTheme = true,
                                statusText = startupStatusText,
                                onFinished = { showStarter = false }
                            )

                            NonIranIpBlocker(
                                state = ipGuardState,
                                palette = palette,
                                enabled = !showStarter,
                                onRetry = { ipGuardViewModel.recheckNow(force = true) }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.setAppResumed(true)
        ipGuardViewModel.onAppResumed()
    }

    override fun onPause() {
        super.onPause()
        viewModel.setAppResumed(false)
    }
}
