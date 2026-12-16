package com.example.data.repository

import android.content.Context
import com.example.data.api.WalletApiClient
import com.example.data.auth.StoredWalletSession
import com.example.data.auth.TokenVault
import com.example.model.CitizenMediaItem
import com.example.model.IcaEnvelope
import com.example.model.PaymentGatewayItem
import com.example.model.PaymentUrlRequest
import com.example.model.SsoVerifySmsRequest
import com.example.model.VerifySessionRequest
import com.example.model.WalletChartPoint
import com.example.model.WalletQrData
import com.example.model.WalletTransactionItem
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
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
    val gateways: List<PaymentGatewayItem>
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

    suspend fun refreshIcaJwt(session: StoredWalletSession): Result<StoredWalletSession> = runCatching {
        val jwt = walletApi.verifySession(VerifySessionRequest(code = session.refreshToken))
            .data?.jwt?.takeIf { it.isNotBlank() }
            ?: error("نشست منقضی شده است؛ لطفاً دوباره وارد شوید")
        val updated = session.copy(icaJwt = jwt)
        vault.saveSession(updated)
        updated
    }

    suspend fun fetchWalletSnapshot(): Result<WalletSnapshot> = withValidJwt { bearer ->
        coroutineScope {
            val balanceDeferred = async { walletApi.getBalance(bearer) }
            val txDeferred = async { runCatching { walletApi.getTransactions(bearer) }.getOrNull() }
            val chartDeferred = async { runCatching { walletApi.getTransactionsChart(bearer) }.getOrNull() }
            val mediasDeferred = async { runCatching { walletApi.getMedias(bearer) }.getOrNull() }
            val gatewaysDeferred = async { runCatching { walletApi.getAllowedGateways(bearer) }.getOrNull() }

            val balanceRes = balanceDeferred.await()
            if (balanceRes.code() == 401 || balanceRes.code() == 403) return@coroutineScope null

            val txRes = txDeferred.await()
            val chartRes = chartDeferred.await()
            val mediasRes = mediasDeferred.await()
            val gatewaysRes = gatewaysDeferred.await()

            WalletSnapshot(
                balanceRial = balanceRes.body()?.data?.balance,
                transactions = txRes?.body()?.data?.transactionList.orEmpty(),
                chartPoints = chartRes?.body()?.data?.transactionList.orEmpty(),
                medias = mediasRes?.body()?.data?.mediaList.orEmpty(),
                gateways = gatewaysRes?.body()?.data?.allowedList.orEmpty()
            )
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
        data.url?.takeIf { it.isNotBlank() } ?: error("لینک درگاه پرداخت دریافت نشد")
    }

    private suspend fun <T> withValidJwt(
        block: suspend (bearer: String) -> T?
    ): Result<T> = runFriendly {
        var session = vault.loadSession() ?: error("لطفاً ابتدا وارد حساب کاربری خود شوید")
        val firstTry = if (session.icaJwt.isNotBlank()) block("Bearer ${session.icaJwt}") else null
        if (firstTry != null) return@runFriendly firstTry

        session = refreshIcaJwt(session).getOrThrow()
        block("Bearer ${session.icaJwt}") ?: error("خطا در دریافت اطلاعات کیف پول")
    }

    private inline fun <T> runFriendly(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: HttpException) {
        val msg = when (e.code()) {
            400 -> "اطلاعات واردشده معتبر نیست"
            401, 403 -> "نشست شما منقضی شده است؛ لطفاً دوباره وارد شوید"
            429 -> "تعداد درخواست‌ها زیاد است؛ کمی بعد دوباره تلاش کنید"
            else -> "سرور پاسخگو نیست؛ کمی بعد تلاش کنید"
        }
        Result.failure(IllegalStateException(msg, e))
    } catch (e: IOException) {
        Result.failure(IllegalStateException("اتصال اینترنت برقرار نیست", e))
    } catch (e: Throwable) {
        Result.failure(e)
    }

    private fun <T> extractSuccess(response: Response<IcaEnvelope<T>>, fallbackError: String): T {
        val body = response.body()
        if (!response.isSuccessful || body?.data == null) {
            error(body?.message ?: fallbackError)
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
