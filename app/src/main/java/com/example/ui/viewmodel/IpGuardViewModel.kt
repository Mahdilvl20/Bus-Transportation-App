package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.util.IpCheckStatus
import com.example.util.IpCountryChecker
import com.example.util.NetworkMonitor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class IpGuardUiState(
    val isChecking: Boolean = false,
    val isBlockedNonIran: Boolean = false,
    val hasCompletedInitialCheck: Boolean = false,
    val countryCode: String? = null,
    val countryNameFa: String? = null,
    val ipAddress: String? = null
)

/**
 * Monitors egress public IP country and raises a full-screen block whenever the user is
 * routed outside Iran (e.g. active VPN or foreign proxy), automatically re-checking on
 * resume and network transport changes.
 */
class IpGuardViewModel(application: Application) : AndroidViewModel(application) {

    private val networkMonitor = NetworkMonitor(application)

    private val _uiState = MutableStateFlow(IpGuardUiState())
    val uiState: StateFlow<IpGuardUiState> = _uiState.asStateFlow()

    private var checkJob: Job? = null
    private var lastCheckedAtMs: Long = 0L

    init {
        recheckNow(force = true)

        viewModelScope.launch {
            var isFirstEmission = true
            combine(
                networkMonitor.isOnline,
                networkMonitor.networkEpoch
            ) { isOnline, epoch -> isOnline to epoch }
                .collect { (isOnline, _) ->
                    if (isFirstEmission) {
                        isFirstEmission = false
                        return@collect
                    }
                    if (!isOnline) {
                        checkJob?.cancel()
                        _uiState.value = IpGuardUiState(
                            isChecking = false,
                            isBlockedNonIran = false,
                            hasCompletedInitialCheck = true
                        )
                    } else {
                        recheckNow(force = true, settleDelayMs = 450L)
                    }
                }
        }
    }

    fun onAppResumed() {
        val elapsed = System.currentTimeMillis() - lastCheckedAtMs
        if (_uiState.value.isBlockedNonIran || elapsed > 5_000L) {
            recheckNow(force = true)
        }
    }

    fun recheckNow(force: Boolean = false, settleDelayMs: Long = 0L) {
        if (!force && checkJob?.isActive == true) return
        if (!networkMonitor.checkInitialConnectivity()) {
            _uiState.value = _uiState.value.copy(
                isChecking = false,
                isBlockedNonIran = false,
                hasCompletedInitialCheck = true
            )
            return
        }

        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            if (settleDelayMs > 0L) {
                delay(settleDelayMs)
            }
            _uiState.value = _uiState.value.copy(isChecking = true)
            val result = IpCountryChecker.checkCurrentIpCountry()
            lastCheckedAtMs = System.currentTimeMillis()

            when (result.status) {
                IpCheckStatus.NON_IRAN -> {
                    _uiState.value = IpGuardUiState(
                        isChecking = false,
                        isBlockedNonIran = true,
                        hasCompletedInitialCheck = true,
                        countryCode = result.countryCode,
                        countryNameFa = IpCountryChecker.countryDisplayNameFa(result.countryCode),
                        ipAddress = result.ipAddress
                    )
                }
                IpCheckStatus.IRAN -> {
                    _uiState.value = IpGuardUiState(
                        isChecking = false,
                        isBlockedNonIran = false,
                        hasCompletedInitialCheck = true,
                        countryCode = result.countryCode,
                        countryNameFa = "ایران",
                        ipAddress = result.ipAddress
                    )
                }
                IpCheckStatus.UNKNOWN -> {
                    _uiState.value = _uiState.value.copy(
                        isChecking = false,
                        hasCompletedInitialCheck = true,
                        isBlockedNonIran = _uiState.value.isBlockedNonIran &&
                            networkMonitor.checkInitialConnectivity()
                    )
                }
            }
        }
    }
}
