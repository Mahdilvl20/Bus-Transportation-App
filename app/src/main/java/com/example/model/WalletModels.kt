package com.example.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class SsoGetTokenResponse(
    @Json(name = "token") val token: String? = null,
    @Json(name = "smsExpireTime") val smsExpireTime: String? = null,
    @Json(name = "message") val message: String? = null
)

@JsonClass(generateAdapter = true)
data class SsoVerifySmsRequest(
    @Json(name = "identificationCode") val identificationCode: String = "",
    @Json(name = "smsCode") val smsCode: String,
    @Json(name = "token") val token: String
)

@JsonClass(generateAdapter = true)
data class SsoCitizenInfo(
    @Json(name = "citizenId") val citizenId: Long? = null,
    @Json(name = "citizenFirstName") val citizenFirstName: String? = null,
    @Json(name = "citizenLastName") val citizenLastName: String? = null,
    @Json(name = "citizenNationalCode") val citizenNationalCode: String? = null,
    @Json(name = "citizenMobile") val citizenMobile: String? = null,
    @Json(name = "citizenFullName") val citizenFullName: String? = null,
    @Json(name = "citizenUniqueCode") val citizenUniqueCode: String? = null
)

@JsonClass(generateAdapter = true)
data class SsoVerifySmsResponse(
    @Json(name = "statusCode") val statusCode: Int? = null,
    @Json(name = "message") val message: String? = null,
    @Json(name = "citizenInfo") val citizenInfo: SsoCitizenInfo? = null,
    @Json(name = "refreshToken") val refreshToken: String? = null,
    @Json(name = "expireTokenTime") val expireTokenTime: String? = null,
    @Json(name = "token") val token: String? = null
)

@JsonClass(generateAdapter = true)
data class VerifySessionRequest(
    @Json(name = "code") val code: String
)

@JsonClass(generateAdapter = true)
data class IcaEnvelope<T>(
    @Json(name = "data") val data: T? = null,
    @Json(name = "message") val message: String? = null,
    @Json(name = "messageCode") val messageCode: String? = null
)

@JsonClass(generateAdapter = true)
data class VerifySessionData(
    @Json(name = "jwt") val jwt: String? = null
)

@JsonClass(generateAdapter = true)
data class WalletBalanceData(
    @Json(name = "balance") val balance: Long? = null
)

@JsonClass(generateAdapter = true)
data class WalletQrData(
    @Json(name = "qr") val qr: String? = null,
    @Json(name = "expiration") val expiration: Long? = null
)

@JsonClass(generateAdapter = true)
data class WalletTransactionItem(
    @Json(name = "transactionAmount") val transactionAmount: Long? = 0L,
    @Json(name = "transactionType") val transactionType: String? = "",
    @Json(name = "transactionStatus") val transactionStatus: String? = null,
    @Json(name = "remainingBalance") val remainingBalance: Long? = null,
    @Json(name = "transactionDate") val transactionDate: Long? = 0L,
    @Json(name = "discountAmount") val discountAmount: Long? = 0L,
    @Json(name = "deviceCode") val deviceCode: String? = null,
    @Json(name = "mediaUid") val mediaUid: String? = null
)

@JsonClass(generateAdapter = true)
data class WalletTransactionsData(
    @Json(name = "transactionList") val transactionList: List<WalletTransactionItem>? = emptyList()
)

@JsonClass(generateAdapter = true)
data class WalletChartPoint(
    @Json(name = "transactionCount") val transactionCount: Int? = 0,
    @Json(name = "transactionDate") val transactionDate: Long? = 0L
)

@JsonClass(generateAdapter = true)
data class WalletChartData(
    @Json(name = "transactionList") val transactionList: List<WalletChartPoint>? = emptyList()
)

@JsonClass(generateAdapter = true)
data class CitizenMediaItem(
    @Json(name = "uId") val uId: String? = "",
    @Json(name = "mediaType") val mediaType: String? = "",
    @Json(name = "expirationDate") val expirationDate: Long? = null,
    @Json(name = "mediaState") val mediaState: String? = null,
    @Json(name = "mediaOwnershipState") val mediaOwnershipState: String? = null
)

@JsonClass(generateAdapter = true)
data class CitizenMediasData(
    @Json(name = "mediaList") val mediaList: List<CitizenMediaItem>? = emptyList()
)

@JsonClass(generateAdapter = true)
data class CitizenProfileData(
    @Json(name = "username") val username: String? = null,
    @Json(name = "firstName") val firstName: String? = null,
    @Json(name = "lastName") val lastName: String? = null,
    @Json(name = "nationalCode") val nationalCode: String? = null,
    @Json(name = "gender") val gender: String? = null,
    @Json(name = "iban") val iban: String? = null,
    @Json(name = "birthdayDate") val birthdayDate: Long? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "nationalityType") val nationalityType: String? = null
)

@JsonClass(generateAdapter = true)
data class CitizenAuthorityInfo(
    @Json(name = "authorityState") val authorityState: String? = null,
    @Json(name = "userType") val userType: String? = null,
    @Json(name = "mediaCount") val mediaCount: Int? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "nationalCardImageApproved") val nationalCardImageApproved: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class CitizenAuthoritiesData(
    @Json(name = "authorities") val authorities: CitizenAuthorityInfo? = null
)

@JsonClass(generateAdapter = true)
data class SsoRefreshTokenResponse(
    @Json(name = "statusCode") val statusCode: Int? = null,
    @Json(name = "message") val message: String? = null,
    @Json(name = "citizenInfo") val citizenInfo: SsoCitizenInfo? = null,
    @Json(name = "refreshToken") val refreshToken: String? = null
)

@JsonClass(generateAdapter = true)
data class MunicipalNotificationItem(
    @Json(name = "AppNotificationId") val id: Int = 0,
    @Json(name = "AppNotificationGroupId") val groupId: Int? = null,
    @Json(name = "NotificationName") val title: String? = null,
    @Json(name = "AppNotificationText") val text: String? = null,
    @Json(name = "AppNotificationDisplayStatus") val displayStatus: Boolean? = null,
    @Json(name = "CreDate") val createdAt: String? = null,
    @Json(name = "AppNotificationNote") val note: String? = null
)

@JsonClass(generateAdapter = true)
data class PaymentGatewayItem(
    @Json(name = "gatewayType") val gatewayType: String = "",
    @Json(name = "label") val label: String = ""
)

@JsonClass(generateAdapter = true)
data class PaymentGatewaysData(
    @Json(name = "allowedList") val allowedList: List<PaymentGatewayItem> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PaymentUrlRequest(
    @Json(name = "amount") val amount: String,
    @Json(name = "gatewayType") val gatewayType: String,
    @Json(name = "transactionDate") val transactionDate: String
)

@JsonClass(generateAdapter = true)
data class PaymentUrlData(
    @Json(name = "url") val url: String? = null
)
