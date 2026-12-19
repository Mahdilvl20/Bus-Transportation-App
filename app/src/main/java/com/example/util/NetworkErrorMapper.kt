package com.example.util

import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import retrofit2.HttpException
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CancellationException
import javax.net.ssl.SSLException

/**
 * Structured representation of an API or network failure with plain Persian copy.
 */
data class FriendlyError(
    val message: String,
    val isAuthError: Boolean = false,
    val isRetryable: Boolean = true,
    val isOffline: Boolean = false
)

/**
 * Exception carrying [FriendlyError] so `Result<T>` preserves auth/retry metadata while
 * keeping `Throwable.message` directly suitable for end-user display.
 */
class FriendlyApiException(
    val friendly: FriendlyError,
    cause: Throwable? = null
) : IllegalStateException(friendly.message, cause)

/**
 * Centralizes exception and HTTP response mapping into understandable Persian messages.
 */
object NetworkErrorMapper {

    fun offlineError(): FriendlyError = FriendlyError(
        message = "اتصال اینترنت برقرار نیست؛ لطفاً شبکه را بررسی کنید.",
        isAuthError = false,
        isRetryable = true,
        isOffline = true
    )

    fun map(error: Throwable, isOnline: Boolean? = null): FriendlyError {
        if (error is CancellationException) throw error
        if (error is FriendlyApiException) return error.friendly

        if (isOnline == false) {
            return offlineError()
        }

        return when (error) {
            is HttpException -> {
                val rawBody = runCatching { error.response()?.errorBody()?.string() }.getOrNull()
                fromHttpStatus(
                    code = error.code(),
                    rawErrorBody = rawBody,
                    serverMessage = null,
                    fallback = "خطا در ارتباط با سرور"
                )
            }
            is SocketTimeoutException -> FriendlyError(
                message = "پاسخ سرور بیش از حد طول کشید؛ لطفاً دوباره تلاش کنید.",
                isRetryable = true
            )
            is UnknownHostException, is ConnectException -> FriendlyError(
                message = "اتصال به سرور برقرار نشد؛ اینترنت یا فیلترشکن را بررسی کنید.",
                isRetryable = true
            )
            is SSLException -> FriendlyError(
                message = "خطای امنیت ارتباط با سرور؛ در صورت فعال بودن فیلترشکن آن را خاموش کنید.",
                isRetryable = true
            )
            is JsonDataException, is JsonEncodingException, is EOFException -> FriendlyError(
                message = "پاسخ دریافتی از سرور ناقص یا نامعتبر بود؛ دوباره تلاش کنید.",
                isRetryable = true
            )
            is IOException -> FriendlyError(
                message = "خطا در انتقال اطلاعات؛ وضعیت اینترنت را بررسی کنید.",
                isRetryable = true
            )
            is IllegalArgumentException, is IllegalStateException -> FriendlyError(
                message = sanitizeMessage(error.message) ?: "درخواست نامعتبر بود؛ دوباره تلاش کنید.",
                isRetryable = true
            )
            else -> FriendlyError(
                message = sanitizeMessage(error.message) ?: "خطای غیرمنتظره در ارتباط با سرور رخ داد.",
                isRetryable = true
            )
        }
    }

    fun fromHttpStatus(
        code: Int,
        rawErrorBody: String?,
        serverMessage: String? = null,
        fallback: String = "خطا در دریافت اطلاعات از سرور"
    ): FriendlyError {
        val extracted = sanitizeMessage(serverMessage)
            ?: extractJsonMessage(rawErrorBody)

        return when (code) {
            401, 403 -> FriendlyError(
                message = extracted ?: "نشست شما منقضی شده است؛ لطفاً دوباره وارد حساب شوید.",
                isAuthError = true,
                isRetryable = false
            )
            400, 415, 422 -> FriendlyError(
                message = extracted ?: "اطلاعات ارسال‌شده معتبر نیست؛ مقادیر را بررسی کنید.",
                isRetryable = false
            )
            404 -> FriendlyError(
                message = extracted ?: "سرویس مورد نظر در سرور یافت نشد.",
                isRetryable = true
            )
            408, 504 -> FriendlyError(
                message = "زمان انتظار پاسخ سرور تمام شد؛ کمی بعد دوباره تلاش کنید.",
                isRetryable = true
            )
            429 -> FriendlyError(
                message = "تعداد درخواست‌ها زیاد است؛ چند لحظه صبر کرده و دوباره تلاش کنید.",
                isRetryable = true
            )
            in 500..599 -> FriendlyError(
                message = extracted ?: "سرور موقتاً با اختلال مواجه است؛ کمی بعد دوباره تلاش کنید.",
                isRetryable = true
            )
            else -> FriendlyError(
                message = extracted ?: fallback,
                isRetryable = true
            )
        }
    }

    private val jsonMapAdapter by lazy {
        Moshi.Builder().build().adapter<Map<String, Any?>>(
            Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        )
    }

    fun extractJsonMessage(rawBody: String?): String? {
        val trimmed = rawBody?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val map = jsonMapAdapter.fromJson(trimmed) ?: return null
            val candidate = listOf("message", "Message", "error_description", "detail", "title", "error")
                .firstNotNullOfOrNull { key ->
                    (map[key] as? String)?.takeIf { it.isNotBlank() && it != "null" }
                }
            sanitizeMessage(candidate)
        }.getOrNull()
    }

    /**
     * Avoids leaking raw English stack/HTTP internals directly to end users while preserving
     * readable Persian messages returned by the backend or validation guards.
     */
    private fun sanitizeMessage(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val containsPersian = trimmed.any { it in '\u0600'..'\u06FF' }
        return if (containsPersian) trimmed else null
    }
}
