package com.example.util

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class IpCheckStatus {
    UNKNOWN,
    IRAN,
    NON_IRAN
}

data class IpCheckResult(
    val status: IpCheckStatus,
    val countryCode: String? = null,
    val ipAddress: String? = null
)

/**
 * Checks whether the device's current public egress IP belongs to Iran ("IR").
 * Uses lightweight, keyless HTTPS endpoints with tight timeouts so offline users are never blocked
 * when network checks simply cannot reach the internet.
 */
object IpCountryChecker {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private val mapAdapter by lazy {
        Moshi.Builder().build().adapter<Map<String, Any?>>(
            Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        )
    }

    suspend fun checkCurrentIpCountry(): IpCheckResult = withContext(Dispatchers.IO) {
        coroutineScope {
            val cloudflare = async {
                fetchText("https://1.1.1.1/cdn-cgi/trace")?.let(::parseCloudflareTrace)
            }
            val countryIs = async {
                fetchText("https://api.country.is/")?.let(::parseCountryIsJson)
            }

            // Wait for primary geo checks; return immediately if one succeeded with a definitive answer.
            val primary = countryIs.await()?.takeIf { it.status != IpCheckStatus.UNKNOWN }
                ?: cloudflare.await()?.takeIf { it.status != IpCheckStatus.UNKNOWN }
            if (primary != null) return@coroutineScope primary

            val fallback = fetchText("https://ipwho.is/")?.let(::parseIpWhoIsJson)
            fallback ?: IpCheckResult(IpCheckStatus.UNKNOWN)
        }
    }

    private fun fetchText(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "IsfahanBusApp/1.1")
            .get()
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            res.body?.string()
        }
    }.getOrNull()

    fun parseCloudflareTrace(body: String): IpCheckResult? {
        var loc: String? = null
        var ip: String? = null
        for (rawLine in body.lineSequence()) {
            val idx = rawLine.indexOf('=')
            if (idx <= 0) continue
            val key = rawLine.substring(0, idx).trim()
            val value = rawLine.substring(idx + 1).trim()
            when (key) {
                "loc" -> loc = value
                "ip" -> ip = value
            }
        }
        return fromCountryCode(loc, ip)
    }

    fun parseCountryIsJson(body: String): IpCheckResult? = runCatching {
        val map = mapAdapter.fromJson(body.trim()) ?: return null
        val code = map["country"] as? String
        val ip = map["ip"] as? String
        fromCountryCode(code, ip)
    }.getOrNull()

    fun parseIpWhoIsJson(body: String): IpCheckResult? = runCatching {
        val map = mapAdapter.fromJson(body.trim()) ?: return null
        val success = map["success"] as? Boolean ?: true
        if (!success) return null
        val code = map["country_code"] as? String
        val ip = map["ip"] as? String
        fromCountryCode(code, ip)
    }.getOrNull()

    fun fromCountryCode(rawCode: String?, ipAddress: String? = null): IpCheckResult? {
        val code = rawCode?.trim()?.uppercase(Locale.US)?.takeIf {
            it.length == 2 && it.all { ch -> ch in 'A'..'Z' || ch in '0'..'9' }
        } ?: return null
        if (code == "XX") return null

        val status = if (code == "IR") IpCheckStatus.IRAN else IpCheckStatus.NON_IRAN
        return IpCheckResult(
            status = status,
            countryCode = code,
            ipAddress = ipAddress?.takeIf { it.isNotBlank() }
        )
    }

    fun countryDisplayNameFa(code: String?): String? {
        val normalized = code?.trim()?.uppercase(Locale.US) ?: return null
        return when (normalized) {
            "IR" -> "ایران"
            "DE" -> "آلمان"
            "NL" -> "هلند"
            "US" -> "آمریکا"
            "GB" -> "انگلیس"
            "FR" -> "فرانسه"
            "TR" -> "ترکیه"
            "AE" -> "امارات"
            "CA" -> "کانادا"
            "FI" -> "فنلاند"
            "SE" -> "سوئد"
            "CH" -> "سوئیس"
            "AT" -> "اتریش"
            "IT" -> "ایتالیا"
            "ES" -> "اسپانیا"
            "PL" -> "لهستان"
            "RU" -> "روسیه"
            "SG" -> "سنگاپور"
            "JP" -> "ژاپن"
            "AU" -> "استرالیا"
            "IQ" -> "عراق"
            "AM" -> "ارمنستان"
            "T1" -> "شبکه ناشناس (Tor)"
            else -> normalized
        }
    }
}
