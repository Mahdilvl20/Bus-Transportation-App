package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.auth.StoredWalletSession
import com.example.data.repository.OtpChallenge
import com.example.data.repository.WalletRepository
import com.example.model.CitizenAuthorityInfo
import com.example.model.CitizenMediaItem
import com.example.model.CitizenProfileData
import com.example.model.MunicipalNotificationItem
import com.example.model.PaymentGatewayItem
import com.example.model.WalletChartPoint
import com.example.model.WalletTransactionItem
import com.example.util.NetworkErrorMapper
import com.example.util.NetworkMonitor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class DashboardTab { STATIONS, WALLET }

enum class CurrencyUnit { TOMAN, RIAL }

enum class TxFilter { ALL, DEDUCT, CHARGE }

data class WalletUiState(
    val session: StoredWalletSession? = null,
    val isRefreshingWallet: Boolean = false,
    val walletError: String? = null,
    val transactionsError: String? = null,
    val isSessionExpired: Boolean = false,
    val isNetworkOffline: Boolean = false,
    val balanceRial: Long? = null,
    val transactions: List<WalletTransactionItem> = emptyList(),
    val chartPoints: List<WalletChartPoint> = emptyList(),
    val medias: List<CitizenMediaItem> = emptyList(),
    val gateways: List<PaymentGatewayItem> = emptyList(),
    val currencyUnit: CurrencyUnit = CurrencyUnit.TOMAN,
    val txFilter: TxFilter = TxFilter.ALL,
    val isAllTransactionsOpen: Boolean = false,
    val txPage: Int = 1,
    val activeTab: DashboardTab = DashboardTab.STATIONS,

    // Full-screen scannable QR pass modal state
    val isQrModalOpen: Boolean = false,
    val qrPayload: String? = null,
    val qrTotalDurationMs: Long = 20_000L,
    val qrSecondsRemaining: Int = 20,
    val qrCycleToken: Int = 0,
    val isQrExpired: Boolean = false,
    val isQrLoading: Boolean = false,
    val qrError: String? = null,

    // OTP account login modal sheet state
    val isOtpSheetOpen: Boolean = false,
    val otpChallenge: OtpChallenge? = null,
    val isOtpBusy: Boolean = false,
    val otpError: String? = null,

    // In-app wallet top-up & internal payment browser state
    val isChargeSheetOpen: Boolean = false,
    val isCreatingPayment: Boolean = false,
    val chargeError: String? = null,
    val paymentWebUrl: String? = null,
    val paymentResultMessage: String? = null,

    // Citizen profile, verification & official municipal transit notifications
    val profile: CitizenProfileData? = null,
    val authorities: CitizenAuthorityInfo? = null,
    val municipalNotifications: List<MunicipalNotificationItem> = emptyList(),
    val isStartupReady: Boolean = false
) {
    val isSignedIn: Boolean get() = session?.isSignedIn == true
    val latestTrip: WalletTransactionItem?
        get() = transactions.firstOrNull {
            it.transactionType == "DEDUCT" || it.transactionType == "QR_CITIZEN_WALLET"
        } ?: transactions.firstOrNull()
}

private const val WALLET_PREFS = "app_settings"

class WalletViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = WalletRepository(application)
    private val networkMonitor = NetworkMonitor(application)

    private val _uiState = MutableStateFlow(
        WalletUiState(
            session = repository.loadSavedSession(),
            currencyUnit = CurrencyUnit.TOMAN,
            isNetworkOffline = !networkMonitor.checkInitialConnectivity(),
            isStartupReady = !networkMonitor.checkInitialConnectivity()
        )
    )
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

    private var qrLoopJob: Job? = null

    init {
        if (!_uiState.value.isNetworkOffline) {
            val walletJob = if (_uiState.value.isSignedIn) startRefreshWalletData() else null
            val notifJob = startLoadMunicipalNotifications()
            viewModelScope.launch {
                try {
                    withTimeoutOrNull(4_000L) {
                        notifJob?.join()
                        walletJob?.join()
                    }
                } finally {
                    _uiState.value = _uiState.value.copy(isStartupReady = true)
                }
            }
        } else {
            if (_uiState.value.isSignedIn) {
                _uiState.value = _uiState.value.copy(
                    walletError = NetworkErrorMapper.offlineError().message,
                    isStartupReady = true
                )
            } else {
                _uiState.value = _uiState.value.copy(isStartupReady = true)
            }
        }

        viewModelScope.launch {
            networkMonitor.isOnline.collect { isOnline ->
                val wasOffline = _uiState.value.isNetworkOffline
                _uiState.value = _uiState.value.copy(isNetworkOffline = !isOnline)
                if (!isOnline) {
                    _uiState.value = _uiState.value.copy(isRefreshingWallet = false)
                } else if (wasOffline) {
                    loadMunicipalNotifications()
                    if (_uiState.value.isSignedIn &&
                        (_uiState.value.balanceRial == null ||
                            _uiState.value.walletError != null ||
                            _uiState.value.transactionsError != null)
                    ) {
                        refreshWalletData()
                    }
                }
            }
        }
    }

    fun selectTab(tab: DashboardTab) {
        _uiState.value = _uiState.value.copy(activeTab = tab)
        if (tab == DashboardTab.WALLET && _uiState.value.isSignedIn && _uiState.value.balanceRial == null) {
            refreshWalletData()
        }
    }

    fun setTxFilter(filter: TxFilter) {
        _uiState.value = _uiState.value.copy(txFilter = filter, txPage = 1)
    }

    fun openAllTransactions() {
        _uiState.value = _uiState.value.copy(isAllTransactionsOpen = true, txPage = 1)
    }

    fun closeAllTransactions() {
        _uiState.value = _uiState.value.copy(isAllTransactionsOpen = false)
    }

    fun setTxPage(page: Int) {
        _uiState.value = _uiState.value.copy(txPage = page.coerceAtLeast(1))
    }

    fun refreshWalletData() {
        startRefreshWalletData()
    }

    private fun startRefreshWalletData(): Job? {
        if (!_uiState.value.isSignedIn) return null
        if (!networkMonitor.checkInitialConnectivity()) {
            _uiState.value = _uiState.value.copy(
                isRefreshingWallet = false,
                isNetworkOffline = true,
                walletError = NetworkErrorMapper.offlineError().message
            )
            return null
        }
        return viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isRefreshingWallet = true,
                walletError = null,
                transactionsError = null
            )
            repository.fetchWalletSnapshot()
                .onSuccess { snap ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshingWallet = false,
                        session = repository.loadSavedSession() ?: _uiState.value.session,
                        balanceRial = snap.balanceRial,
                        transactions = snap.transactions,
                        chartPoints = snap.chartPoints,
                        medias = snap.medias,
                        gateways = snap.gateways,
                        profile = snap.profile ?: _uiState.value.profile,
                        authorities = snap.authorities ?: _uiState.value.authorities,
                        walletError = null,
                        transactionsError = snap.transactionsError,
                        isSessionExpired = false
                    )
                }
                .onFailure { err ->
                    val mapped = NetworkErrorMapper.map(err, isOnline = networkMonitor.checkInitialConnectivity())
                    _uiState.value = _uiState.value.copy(
                        isRefreshingWallet = false,
                        walletError = mapped.message,
                        isSessionExpired = mapped.isAuthError,
                        isNetworkOffline = mapped.isOffline
                    )
                }
        }
    }

    // ------------------------------------------------------------- OTP Login

    fun openOtpSheet() {
        _uiState.value = _uiState.value.copy(
            isOtpSheetOpen = true,
            otpError = null
        )
    }

    fun closeOtpSheet() {
        _uiState.value = _uiState.value.copy(
            isOtpSheetOpen = false,
            otpError = null,
            isOtpBusy = false
        )
    }

    fun resetOtpStep() {
        _uiState.value = _uiState.value.copy(otpChallenge = null, otpError = null)
    }

    fun requestOtp(mobile: String) {
        if (!networkMonitor.checkInitialConnectivity()) {
            _uiState.value = _uiState.value.copy(
                isOtpBusy = false,
                isNetworkOffline = true,
                otpError = NetworkErrorMapper.offlineError().message
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isOtpBusy = true, otpError = null)
            repository.requestOtp(mobile)
                .onSuccess { challenge ->
                    _uiState.value = _uiState.value.copy(
                        isOtpBusy = false,
                        otpChallenge = challenge,
                        otpError = null
                    )
                }
                .onFailure { err ->
                    val mapped = NetworkErrorMapper.map(err, isOnline = networkMonitor.checkInitialConnectivity())
                    _uiState.value = _uiState.value.copy(
                        isOtpBusy = false,
                        otpError = mapped.message
                    )
                }
        }
    }

    fun verifyOtp(smsCode: String) {
        val challenge = _uiState.value.otpChallenge ?: return
        if (!networkMonitor.checkInitialConnectivity()) {
            _uiState.value = _uiState.value.copy(
                isOtpBusy = false,
                isNetworkOffline = true,
                otpError = NetworkErrorMapper.offlineError().message
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isOtpBusy = true, otpError = null)
            repository.verifyOtpAndEstablishSession(
                mobile = challenge.mobile,
                otpToken = challenge.token,
                smsCode = smsCode
            )
                .onSuccess { session ->
                    _uiState.value = _uiState.value.copy(
                        isOtpBusy = false,
                        isOtpSheetOpen = false,
                        otpChallenge = null,
                        otpError = null,
                        isSessionExpired = false,
                        walletError = null,
                        qrError = null,
                        session = session
                    )
                    refreshWalletData()
                    loadMunicipalNotifications()
                }
                .onFailure { err ->
                    val mapped = NetworkErrorMapper.map(err, isOnline = networkMonitor.checkInitialConnectivity())
                    _uiState.value = _uiState.value.copy(
                        isOtpBusy = false,
                        otpError = mapped.message
                    )
                }
        }
    }

    fun signOut() {
        closeQrModal()
        repository.clearSession()
        _uiState.value = WalletUiState(
            currencyUnit = _uiState.value.currencyUnit,
            municipalNotifications = _uiState.value.municipalNotifications,
            isStartupReady = true
        )
        loadMunicipalNotifications()
    }

    fun loadMunicipalNotifications() {
        startLoadMunicipalNotifications()
    }

    private fun startLoadMunicipalNotifications(): Job? {
        if (!networkMonitor.checkInitialConnectivity()) return null
        return viewModelScope.launch {
            val notifications = repository.fetchMunicipalNotifications()
            _uiState.value = _uiState.value.copy(municipalNotifications = notifications)
        }
    }

    // ------------------------------------------------------------- In-app Charge & Browser

    fun openChargeSheet() {
        if (!_uiState.value.isSignedIn) {
            openOtpSheet()
            return
        }
        _uiState.value = _uiState.value.copy(
            isChargeSheetOpen = true,
            chargeError = null,
            paymentResultMessage = null
        )
    }

    fun closeChargeSheet() {
        _uiState.value = _uiState.value.copy(
            isChargeSheetOpen = false,
            isCreatingPayment = false,
            chargeError = null
        )
    }

    fun reLoginAfterExpiry() {
        closeQrModal()
        closeChargeSheet()
        openOtpSheet()
    }

    fun startTopUp(amountToman: Long, gatewayType: String) {
        if (amountToman < 1_000L) {
            _uiState.value = _uiState.value.copy(chargeError = "حداقل مبلغ شارژ ۱,۰۰۰ تومان است")
            return
        }
        if (!networkMonitor.checkInitialConnectivity()) {
            _uiState.value = _uiState.value.copy(
                isCreatingPayment = false,
                isNetworkOffline = true,
                chargeError = NetworkErrorMapper.offlineError().message
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isCreatingPayment = true, chargeError = null)
            repository.createPaymentUrl(amountRial = amountToman * 10L, gatewayType = gatewayType)
                .onSuccess { url ->
                    _uiState.value = _uiState.value.copy(
                        isCreatingPayment = false,
                        isChargeSheetOpen = false,
                        chargeError = null,
                        isSessionExpired = false,
                        paymentWebUrl = url
                    )
                }
                .onFailure { err ->
                    val mapped = NetworkErrorMapper.map(err, isOnline = networkMonitor.checkInitialConnectivity())
                    _uiState.value = _uiState.value.copy(
                        isCreatingPayment = false,
                        chargeError = mapped.message,
                        isSessionExpired = mapped.isAuthError || _uiState.value.isSessionExpired
                    )
                }
        }
    }

    fun onPaymentFinished(success: Boolean?) {
        val statusText = when (success) {
            true -> "شارژ کیف پول با موفقیت انجام شد"
            false -> "پرداخت ناموفق بود یا لغو شد"
            null -> null
        }
        _uiState.value = _uiState.value.copy(
            paymentWebUrl = null,
            paymentResultMessage = statusText
        )
        refreshWalletData()
    }

    fun dismissPaymentResult() {
        _uiState.value = _uiState.value.copy(paymentResultMessage = null)
    }

    // ------------------------------------------------------------- QR Pass Loop

    fun openQrPassOrLogin() {
        if (!_uiState.value.isSignedIn) {
            openOtpSheet()
            return
        }
        _uiState.value = _uiState.value.copy(
            isQrModalOpen = true,
            isQrExpired = false,
            qrError = null
        )
        fetchSingleQrPass()
    }

    fun closeQrModal() {
        qrLoopJob?.cancel()
        qrLoopJob = null
        _uiState.value = _uiState.value.copy(
            isQrModalOpen = false,
            isQrExpired = false,
            isQrLoading = false,
            qrError = null
        )
    }

    fun refreshQrNow() {
        if (!_uiState.value.isSignedIn) return
        fetchSingleQrPass()
    }

    /**
     * Fetches a single QR ticket and counts down its 20-second validity window.
     * After expiry it intentionally stops and marks the code blurred/expired instead of
     * auto-polling, waiting for an explicit tap on the Refresh button.
     */
    private fun fetchSingleQrPass() {
        if (!networkMonitor.checkInitialConnectivity()) {
            qrLoopJob?.cancel()
            _uiState.value = _uiState.value.copy(
                isQrLoading = false,
                isQrExpired = false,
                isNetworkOffline = true,
                qrError = NetworkErrorMapper.offlineError().message
            )
            return
        }
        qrLoopJob?.cancel()
        qrLoopJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isQrLoading = true,
                isQrExpired = false,
                qrError = null
            )
            val result = repository.generateQr()
            if (!isActive || !_uiState.value.isQrModalOpen) return@launch

            val data = result.getOrNull()
            val qrText = data?.qr?.takeIf { it.isNotBlank() }
            if (qrText == null) {
                val err = result.exceptionOrNull()
                val mapped = err?.let {
                    NetworkErrorMapper.map(it, isOnline = networkMonitor.checkInitialConnectivity())
                }
                _uiState.value = _uiState.value.copy(
                    isQrLoading = false,
                    isQrExpired = false,
                    qrError = mapped?.message ?: "خطا در دریافت بلیت QR",
                    isSessionExpired = (mapped?.isAuthError == true) || _uiState.value.isSessionExpired
                )
                return@launch
            }

            val durationMs = (data.expiration ?: 20_000L).coerceIn(5_000L, 60_000L)
            val totalSecs = (durationMs / 1000L).toInt().coerceAtLeast(1)

            _uiState.value = _uiState.value.copy(
                isQrLoading = false,
                isQrExpired = false,
                qrPayload = qrText,
                qrTotalDurationMs = durationMs,
                qrSecondsRemaining = totalSecs,
                qrCycleToken = _uiState.value.qrCycleToken + 1,
                qrError = null,
                isSessionExpired = false
            )

            for (sec in totalSecs downTo 1) {
                if (!isActive || !_uiState.value.isQrModalOpen) return@launch
                _uiState.value = _uiState.value.copy(qrSecondsRemaining = sec)
                delay(1000L)
            }

            if (isActive && _uiState.value.isQrModalOpen) {
                _uiState.value = _uiState.value.copy(
                    qrSecondsRemaining = 0,
                    isQrExpired = true
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        qrLoopJob?.cancel()
    }
}
