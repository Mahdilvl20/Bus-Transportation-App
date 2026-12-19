package com.example.util

import com.squareup.moshi.JsonDataException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class NetworkErrorMapperTest {

    @Test
    fun offlineModeReturnsOfflineError() {
        val err = NetworkErrorMapper.map(UnknownHostException("host"), isOnline = false)
        assertTrue(err.isOffline)
        assertTrue(err.isRetryable)
        assertFalse(err.isAuthError)
        assertTrue(err.message.contains("اینترنت"))
    }

    @Test
    fun timeoutMapsToRetryablePersianMessage() {
        val err = NetworkErrorMapper.map(SocketTimeoutException("timeout"), isOnline = true)
        assertTrue(err.isRetryable)
        assertFalse(err.isAuthError)
        assertTrue(err.message.contains("طول کشید"))
    }

    @Test
    fun sslMapsToVpnHintInPersian() {
        val err = NetworkErrorMapper.map(SSLException("handshake"), isOnline = true)
        assertTrue(err.isRetryable)
        assertTrue(err.message.contains("فیلترشکن"))
    }

    @Test
    fun jsonErrorMapsToMalformedResponseMessage() {
        val err = NetworkErrorMapper.map(JsonDataException("bad"), isOnline = true)
        assertTrue(err.isRetryable)
        assertTrue(err.message.contains("نامعتبر"))
    }

    @Test
    fun http401MarksSessionExpired() {
        val body = """{"message":"نشست کاربری منقضی شده"}""".toResponseBody("application/json".toMediaType())
        val ex = HttpException(Response.error<String>(401, body))
        val err = NetworkErrorMapper.map(ex, isOnline = true)
        assertTrue(err.isAuthError)
        assertFalse(err.isRetryable)
        assertEquals("نشست کاربری منقضی شده", err.message)
    }

    @Test
    fun http500FallsBackWhenBodyIsEnglish() {
        val body = """{"message":"Internal Server Error"}""".toResponseBody("application/json".toMediaType())
        val ex = HttpException(Response.error<String>(500, body))
        val err = NetworkErrorMapper.map(ex, isOnline = true)
        assertFalse(err.isAuthError)
        assertTrue(err.isRetryable)
        assertTrue(err.message.contains("اختلال"))
    }
}
