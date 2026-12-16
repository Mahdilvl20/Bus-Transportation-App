package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.auth.StoredWalletSession
import com.example.data.repository.OtpChallenge
import com.example.data.repository.WalletRepository
import com.example.model.CitizenMediaItem
import com.example.model.PaymentGatewayItem
import com.example.model.WalletChartPoint
import com.example.model.WalletTransactionItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class DashboardTab { STATIONS, WALLET }

enum class CurrencyUnit { TOMAN, RIAL }

enum class TxFilter { ALL, DEDUCT, CHARGE }

data class WalletUiState(
    val session: StoredWalletSession? = null,
    val isRefreshingWallet: Boolean = false,
    val walletError: String? = null,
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
    val paymentResultMessage: String? = null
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

    private val _uiState = MutableStateFlow(
        WalletUiState(
            session = repository.loadSavedSession(),
            currencyUnit = CurrencyUnit.TOMAN
        )
    )
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

    private var qrLoopJob: Job? = null

    init {
        if (_uiState.value.isSignedIn) {
            refreshWalletData()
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
        if (!_uiState.value.isSignedIn) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshingWallet = true, walletError = null)
            repository.fetchWalletSnapshot()
                .onSuccess { snap ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshingWallet = false,
                        balanceRial = snap.balanceRial,
                        transactions = snap.transactions,
                        chartPoints = snap.chartPoints,
                        medias = snap.medias,
                        gateways = snap.gateways,
                        walletError = null
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshingWallet = false,
                        walletError = err.message ?: "خطا در دریافت اطلاعات کیف پول"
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
                    _uiState.value = _uiState.value.copy(
                        isOtpBusy = false,
                        otpError = err.message ?: "ارسال پیامک با خطا مواجه شد"
                    )
                }
        }
    }

    fun verifyOtp(smsCode: String) {
        val challenge = _uiState.value.otpChallenge ?: return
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
                        session = session
                    )
                    refreshWalletData()
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isOtpBusy = false,
                        otpError = err.message ?: "کد تأیید نادرست است"
                    )
                }
        }
    }

    fun signOut() {
        closeQrModal()
        repository.clearSession()
        _uiState.value = WalletUiState(currencyUnit = _uiState.value.currencyUnit)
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

    fun startTopUp(amountToman: Long, gatewayType: String) {
        if (amountToman < 1_000L) {
            _uiState.value = _uiState.value.copy(chargeError = "حداقل مبلغ شارژ ۱,۰۰۰ تومان است")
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
                        paymentWebUrl = url
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isCreatingPayment = false,
                        chargeError = err.message ?: "خطا در دریافت لینک درگاه بانکی"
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
                _uiState.value = _uiState.value.copy(
                    isQrLoading = false,
                    isQrExpired = false,
                    qrError = result.exceptionOrNull()?.message ?: "خطا در دریافت بلیت QR"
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
                qrError = null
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
