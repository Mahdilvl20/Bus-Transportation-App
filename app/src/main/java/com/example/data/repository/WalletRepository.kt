package com.example.data.repository

import android.content.Context
import com.example.data.api.WalletApiClient
import com.example.data.auth.StoredWalletSession
import com.example.data.auth.TokenVault
import com.example.model.CitizenAuthorityInfo
import com.example.model.CitizenMediaItem
import com.example.model.CitizenProfileData
import com.example.model.IcaEnvelope
import com.example.model.MunicipalNotificationItem
import com.example.model.PaymentGatewayItem
import com.example.model.PaymentUrlRequest
import com.example.model.SsoVerifySmsRequest
import com.example.model.VerifySessionRequest
import com.example.model.WalletChartPoint
import com.example.model.WalletQrData
import com.example.model.WalletTransactionItem
import com.example.util.FriendlyApiException
import com.example.util.FriendlyError
import com.example.util.MunicipalContentFilter
import com.example.util.NetworkErrorMapper
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import retrofit2.Response
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class OtpChallenge(
    val mobile: String,
    val token: String,
    val expireHint: String?
)

data class WalletSnapshot(
    val balanceRial: Long?,
    val transactions: List<WalletTransactionItem>,
    val chartPoints: List<WalletChartPoint>,
    val medias: List<CitizenMediaItem>,
    val gateways: List<PaymentGatewayItem>,
    val transactionsError: String? = null,
    val profile: CitizenProfileData? = null,
    val authorities: CitizenAuthorityInfo? = null
)

class WalletRepository(context: Context) {

    private val vault = TokenVault(context.applicationContext)
    private val ssoApi = WalletApiClient.ssoApi
    private val walletApi = WalletApiClient.walletApi

    fun loadSavedSession(): StoredWalletSession? = vault.loadSession()

    fun clearSession() = vault.clearSession()

    suspend fun requestOtp(mobile: String): Result<OtpChallenge> = runFriendly {
        val clean = normalizeMobile(mobile)
        require(clean.matches(Regex("^09\\d{9}$"))) { "شماره موبایل معتبر وارد کنید" }
        val res = ssoApi.requestOtp(mobileNumber = clean)
        val token = res.token?.takeIf { it.isNotBlank() }
            ?: error(res.message ?: "خطا در ارسال کد پیامکی")
        OtpChallenge(mobile = clean, token = token, expireHint = res.smsExpireTime)
    }

    suspend fun verifyOtpAndEstablishSession(
        mobile: String,
        otpToken: String,
        smsCode: String
    ): Result<StoredWalletSession> = runFriendly {
        val cleanCode = toLatinDigits(smsCode.trim())
        require(cleanCode.isNotEmpty()) { "کد تأیید پیامکی را وارد کنید" }
        val verifyRes = ssoApi.verifyOtp(
            SsoVerifySmsRequest(
                identificationCode = "",
                smsCode = cleanCode,
                token = otpToken
            )
        )
        val refreshToken = verifyRes.refreshToken?.takeIf { it.isNotBlank() }
            ?: error(verifyRes.message ?: "کد تأیید نامعتبر است")

        val info = verifyRes.citizenInfo
        val fullName = info?.citizenFullName
            ?: listOfNotNull(info?.citizenFirstName, info?.citizenLastName).joinToString(" ").trim()
        val firstName = info?.citizenFirstName?.takeIf { it.isNotBlank() }
            ?: fullName.substringBefore(' ').ifBlank { "شهروند" }

        val icaJwt = walletApi.verifySession(VerifySessionRequest(code = refreshToken))
            .data?.jwt?.takeIf { it.isNotBlank() }
            ?: error("برقراری ارتباط با کیف پول ناموفق بود")

        val session = StoredWalletSession(
            mobile = info?.citizenMobile ?: normalizeMobile(mobile),
            fullName = fullName.ifBlank { "شهروند اصفهان" },
            firstName = firstName,
            nationalCode = info?.citizenNationalCode.orEmpty(),
            uniqueCode = info?.citizenUniqueCode.orEmpty(),
            appToken = verifyRes.token.orEmpty(),
            refreshToken = refreshToken,
            icaJwt = icaJwt
        )
        vault.saveSession(session)
        session
    }

    suspend fun refreshIcaJwt(session: StoredWalletSession): Result<StoredWalletSession> = runFriendly {
        var workingSession = session
        if (workingSession.refreshToken.isBlank() && workingSession.appToken.isBlank()) {
            throw FriendlyApiException(
                FriendlyError(
                    message = "نشست شما منقضی شده است؛ لطفاً دوباره وارد حساب شوید.",
                    isAuthError = true,
                    isRetryable = false
                )
            )
        }

        suspend fun requestIcaVerify(refreshTok: String): IcaEnvelope<com.example.model.VerifySessionData> = try {
            walletApi.verifySession(VerifySessionRequest(code = refreshTok))
        } catch (e: Throwable) {
            val mapped = NetworkErrorMapper.map(e)
            if (mapped.isAuthError) {
                throw FriendlyApiException(mapped, e)
            }
            throw e
        }

        var envelope = if (workingSession.refreshToken.isNotBlank()) {
            runCatching { requestIcaVerify(workingSession.refreshToken) }.getOrNull()
        } else {
            null
        }
        var jwt = envelope?.data?.jwt?.takeIf { it.isNotBlank() && isSuccessMessageCode(envelope?.messageCode) }

        if (jwt == null && workingSession.appToken.isNotBlank()) {
            val refreshed = runCatching {
                ssoApi.refreshSsoToken("Bearer ${workingSession.appToken}")
            }.getOrNull()
            val refreshedBody = refreshed?.body()
            val nextRefreshToken = refreshedBody?.refreshToken?.takeIf { it.isNotBlank() }
            if (refreshed?.isSuccessful == true && refreshedBody?.statusCode == 200 && nextRefreshToken != null) {
                val info = refreshedBody.citizenInfo
                workingSession = workingSession.copy(
                    refreshToken = nextRefreshToken,
                    fullName = info?.citizenFullName?.takeIf { it.isNotBlank() } ?: workingSession.fullName,
                    firstName = info?.citizenFirstName?.takeIf { it.isNotBlank() } ?: workingSession.firstName,
                    nationalCode = info?.citizenNationalCode?.takeIf { it.isNotBlank() } ?: workingSession.nationalCode,
                    uniqueCode = info?.citizenUniqueCode?.takeIf { it.isNotBlank() } ?: workingSession.uniqueCode
                )
                envelope = requestIcaVerify(nextRefreshToken)
                jwt = envelope.data?.jwt?.takeIf { it.isNotBlank() && isSuccessMessageCode(envelope.messageCode) }
            }
        }

        if (jwt == null) {
            val msg = envelope?.message?.takeIf { it.any { ch -> ch in '\u0600'..'\u06FF' } }
                ?: "نشست شما منقضی شده است؛ لطفاً دوباره وارد حساب شوید."
            throw FriendlyApiException(
                FriendlyError(
                    message = msg,
                    isAuthError = true,
                    isRetryable = false
                )
            )
        }
        val updated = workingSession.copy(icaJwt = jwt)
        vault.saveSession(updated)
        updated
    }

    suspend fun fetchWalletSnapshot(): Result<WalletSnapshot> = withValidJwt { bearer ->
        coroutineScope {
            val balanceDeferred = async { walletApi.getBalance(bearer) }
            val txDeferred = async { runCatching { walletApi.getTransactions(bearer) } }
            val chartDeferred = async { runCatching { walletApi.getTransactionsChart(bearer) } }
            val mediasDeferred = async { runCatching { walletApi.getMedias(bearer) } }
            val gatewaysDeferred = async { runCatching { walletApi.getAllowedGateways(bearer) } }
            val profileDeferred = async { runCatching { walletApi.getProfile(bearer) } }
            val authoritiesDeferred = async { runCatching { walletApi.getAuthorities(bearer) } }

            val balanceRes = balanceDeferred.await()
            if (balanceRes.code() == 401 || balanceRes.code() == 403) return@coroutineScope null
            val balanceData = extractSuccess(balanceRes, "خطا در دریافت موجودی کیف پول")

            val txResult = txDeferred.await()
            val txRes = txResult.getOrNull()
            if (txRes?.code() == 401 || txRes?.code() == 403) return@coroutineScope null

            val chartRes = chartDeferred.await().getOrNull()
            if (chartRes?.code() == 401 || chartRes?.code() == 403) return@coroutineScope null

            val mediasRes = mediasDeferred.await().getOrNull()
            if (mediasRes?.code() == 401 || mediasRes?.code() == 403) return@coroutineScope null

            val gatewaysRes = gatewaysDeferred.await().getOrNull()
            if (gatewaysRes?.code() == 401 || gatewaysRes?.code() == 403) return@coroutineScope null

            val profileRes = profileDeferred.await().getOrNull()
            val authoritiesRes = authoritiesDeferred.await().getOrNull()

            val transactionsError = when {
                txResult.isFailure -> NetworkErrorMapper.map(txResult.exceptionOrNull()!!).message
                txRes == null -> "خطا در دریافت فهرست تراکنش‌ها"
                !txRes.isSuccessful || txRes.body()?.data == null ||
                    !isSuccessMessageCode(txRes.body()?.messageCode) -> {
                    val rawErr = runCatching { txRes.errorBody()?.string() }.getOrNull()
                    NetworkErrorMapper.fromHttpStatus(
                        code = txRes.code(),
                        rawErrorBody = rawErr,
                        serverMessage = txRes.body()?.message,
                        fallback = "خطا در دریافت فهرست تراکنش‌ها"
                    ).message
                }
                else -> null
            }

            WalletSnapshot(
                balanceRial = balanceData.balance,
                transactions = txRes?.body()?.data?.transactionList.orEmpty(),
                chartPoints = chartRes?.body()?.data?.transactionList.orEmpty(),
                medias = mediasRes?.body()?.data?.mediaList.orEmpty(),
                gateways = gatewaysRes?.body()?.data?.allowedList.orEmpty(),
                transactionsError = transactionsError,
                profile = profileRes?.takeIf { it.isSuccessful && isSuccessMessageCode(it.body()?.messageCode) }
                    ?.body()?.data,
                authorities = authoritiesRes?.takeIf { it.isSuccessful && isSuccessMessageCode(it.body()?.messageCode) }
                    ?.body()?.data?.authorities
            )
        }
    }

    suspend fun fetchMunicipalNotifications(): List<MunicipalNotificationItem> {
        val appBearer = vault.loadSession()?.appToken
            ?.takeIf { it.isNotBlank() }
            ?.let { "Bearer $it" }

        val notifRes = runCatching { ssoApi.getAppNotifications(bearer = appBearer) }.getOrNull()
        return if (notifRes?.isSuccessful == true) {
            MunicipalContentFilter.filterActiveNotifications(notifRes.body().orEmpty())
        } else {
            emptyList()
        }
    }

    suspend fun generateQr(): Result<WalletQrData> = withValidJwt { bearer ->
        val response = walletApi.generateQr(bearer)
        if (response.code() == 401 || response.code() == 403) return@withValidJwt null
        extractSuccess(response, "خطا در دریافت بلیت الکترونیکی")
    }

    suspend fun createPaymentUrl(amountRial: Long, gatewayType: String): Result<String> = withValidJwt { bearer ->
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val response = walletApi.getPaymentUrl(
            bearer = bearer,
            request = PaymentUrlRequest(
                amount = amountRial.toString(),
                gatewayType = gatewayType,
                transactionDate = isoFormat.format(Date())
            )
        )
        if (response.code() == 401 || response.code() == 403) return@withValidJwt null
        val data = extractSuccess(response, "اتصال به درگاه پرداخت ناموفق بود")
        data.url?.takeIf { it.isNotBlank() } ?: throw FriendlyApiException(
            FriendlyError("لینک درگاه پرداخت از سرور دریافت نشد؛ لطفاً دوباره تلاش کنید.")
        )
    }

    private suspend fun <T> withValidJwt(
        block: suspend (bearer: String) -> T?
    ): Result<T> = runFriendly {
        var session = vault.loadSession() ?: throw FriendlyApiException(
            FriendlyError(
                message = "لطفاً ابتدا وارد حساب کاربری خود شوید.",
                isAuthError = true,
                isRetryable = false
            )
        )
        val firstTry = if (session.icaJwt.isNotBlank()) block("Bearer ${session.icaJwt}") else null
        if (firstTry != null) return@runFriendly firstTry

        session = refreshIcaJwt(session).getOrThrow()
        block("Bearer ${session.icaJwt}") ?: throw FriendlyApiException(
            FriendlyError(
                message = "نشست شما منقضی شده است؛ لطفاً دوباره وارد حساب شوید.",
                isAuthError = true,
                isRetryable = false
            )
        )
    }

    private inline fun <T> runFriendly(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: Throwable) {
        val mapped = NetworkErrorMapper.map(e)
        Result.failure(FriendlyApiException(mapped, e))
    }

    private fun isSuccessMessageCode(code: String?): Boolean =
        code == null || code == "0" || code == "00"

    private fun <T> extractSuccess(response: Response<IcaEnvelope<T>>, fallbackError: String): T {
        val body = response.body()
        val envelopeFailed = !isSuccessMessageCode(body?.messageCode)
        if (!response.isSuccessful || body?.data == null || envelopeFailed) {
            val rawErr = runCatching { response.errorBody()?.string() }.getOrNull()
            val mapped = NetworkErrorMapper.fromHttpStatus(
                code = response.code(),
                rawErrorBody = rawErr,
                serverMessage = body?.message,
                fallback = fallbackError
            )
            throw FriendlyApiException(mapped)
        }
        return body.data
    }

    private fun toLatinDigits(raw: String): String = raw.map { ch ->
        when (ch) {
            in '۰'..'۹' -> ('0' + (ch - '۰'))
            in '٠'..'٩' -> ('0' + (ch - '٠'))
            else -> ch
        }
    }.joinToString("")

    private fun normalizeMobile(raw: String): String {
        val latin = toLatinDigits(raw.trim())
        return when {
            latin.startsWith("+98") && latin.length == 13 -> "0" + latin.substring(3)
            latin.startsWith("98") && latin.length == 12 -> "0" + latin.substring(2)
            else -> latin
        }
    }
}
