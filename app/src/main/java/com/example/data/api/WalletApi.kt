package com.example.data.api

import com.example.BuildConfig
import com.example.model.CitizenAuthoritiesData
import com.example.model.CitizenMediasData
import com.example.model.CitizenProfileData
import com.example.model.IcaEnvelope
import com.example.model.MunicipalNotificationItem
import com.example.model.PaymentGatewaysData
import com.example.model.PaymentUrlData
import com.example.model.PaymentUrlRequest
import com.example.model.SsoGetTokenResponse
import com.example.model.SsoRefreshTokenResponse
import com.example.model.SsoVerifySmsRequest
import com.example.model.SsoVerifySmsResponse
import com.example.model.VerifySessionData
import com.example.model.VerifySessionRequest
import com.example.model.WalletBalanceData
import com.example.model.WalletChartData
import com.example.model.WalletQrData
import com.example.model.WalletTransactionsData
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface IsfahanSsoApi {

    @POST("SSOWebService/SSOGetToken")
    suspend fun requestOtp(
        @Query("mobileNumber") mobileNumber: String,
        @Query("voicecall") voiceCall: Boolean = false,
        @Query("androidApp") androidApp: Boolean = false,
        @Body emptyJsonBody: RequestBody = "".toRequestBody("application/json".toMediaType())
    ): SsoGetTokenResponse

    @POST("SSOWebService/SSOVerifySMSCode")
    suspend fun verifyOtp(
        @Body request: SsoVerifySmsRequest
    ): SsoVerifySmsResponse

    @POST("SSOWebService/SSOCheckedRefreshToken")
    suspend fun refreshSsoToken(
        @Header("Authorization") bearer: String,
        @Body emptyObjectBody: RequestBody = "{}".toRequestBody("application/json".toMediaType())
    ): Response<SsoRefreshTokenResponse>

    @GET("ESD/AppNotification")
    suspend fun getAppNotifications(
        @Query("type") type: String = "new",
        @Header("Authorization") bearer: String? = null
    ): Response<List<MunicipalNotificationItem>>
}

interface CitizenWalletApi {

    @POST("isf-sso/verify-session")
    suspend fun verifySession(
        @Body request: VerifySessionRequest
    ): IcaEnvelope<VerifySessionData>

    @GET("portal/citizen-account/get-balance-v2")
    suspend fun getBalance(
        @Header("Authorization") bearer: String
    ): Response<IcaEnvelope<WalletBalanceData>>

    @GET("mobile/wallet-qr/v1/generate")
    suspend fun generateQr(
        @Header("Authorization") bearer: String
    ): Response<IcaEnvelope<WalletQrData>>

    @GET("portal/citizen-account/get-transactions-v5")
    suspend fun getTransactions(
        @Header("Authorization") bearer: String
    ): Response<IcaEnvelope<WalletTransactionsData>>

    @GET("portal/citizen-account/get-transactions-chart-v2")
    suspend fun getTransactionsChart(
        @Header("Authorization") bearer: String
    ): Response<IcaEnvelope<WalletChartData>>

    @GET("portal/citizen-account/get-medias-v2")
    suspend fun getMedias(
        @Header("Authorization") bearer: String
    ): Response<IcaEnvelope<CitizenMediasData>>

    @GET("portal/user/get-profile-v2")
    suspend fun getProfile(
        @Header("Authorization") bearer: String
    ): Response<IcaEnvelope<CitizenProfileData>>

    @GET("portal/user/get-authorities-v2")
    suspend fun getAuthorities(
        @Header("Authorization") bearer: String
    ): Response<IcaEnvelope<CitizenAuthoritiesData>>

    @GET("portal/payment/get-gateway-allowed")
    suspend fun getAllowedGateways(
        @Header("Authorization") bearer: String
    ): Response<IcaEnvelope<PaymentGatewaysData>>

    @POST("portal/payment/get-url")
    suspend fun getPaymentUrl(
        @Header("Authorization") bearer: String,
        @Body request: PaymentUrlRequest
    ): Response<IcaEnvelope<PaymentUrlData>>
}

object WalletApiClient {
    private const val SSO_BASE_URL = "https://appapi.isfahan.ir/api/"
    private const val ICA_BASE_URL = "https://ica.isfahan.ir/public-service/services/"

    private fun buildClient(referer: String): OkHttpClient {
        val logger = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC
            else HttpLoggingInterceptor.Level.NONE
        }
        val headers = Interceptor { chain ->
            val req = chain.request().newBuilder()
                .header("Accept", "application/json, text/plain, */*")
                .header("Referer", referer)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) IsfahanBus/1.0")
                .build()
            chain.proceed(req)
        }
        return OkHttpClient.Builder()
            .addInterceptor(headers)
            .addInterceptor(logger)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    val ssoApi: IsfahanSsoApi by lazy {
        Retrofit.Builder()
            .baseUrl(SSO_BASE_URL)
            .client(buildClient("https://app.isfahan.ir/"))
            .addConverterFactory(MoshiConverterFactory.create(ApiClient.moshi))
            .build()
            .create(IsfahanSsoApi::class.java)
    }

    val walletApi: CitizenWalletApi by lazy {
        Retrofit.Builder()
            .baseUrl(ICA_BASE_URL)
            .client(buildClient("https://ica.isfahan.ir/ui/"))
            .addConverterFactory(MoshiConverterFactory.create(ApiClient.moshi))
            .build()
            .create(CitizenWalletApi::class.java)
    }
}
