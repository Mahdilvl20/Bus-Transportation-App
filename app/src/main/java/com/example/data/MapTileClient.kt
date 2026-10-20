package com.example.data

import okhttp3.Call
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.maplibre.android.module.http.HttpRequestUtil
import java.util.concurrent.TimeUnit

/**
 * Gives MapLibre the same headers the API client uses, and keeps the city's tile
 * requests one at a time.
 *
 * Two things the tile server insists on:
 *  - It answers 403 to a request without a Referer, and MapLibre sends no headers
 *    of its own, so the bus-line tiles could not be fetched at all.
 *  - It resets connections it has open at the same time. MapLibre asks for a whole
 *    screen of tiles in parallel, and the ones that overlapped were dropped. The
 *    bus-line tiles therefore go through a dispatcher that keeps a single request
 *    in flight, which is also what the app's own "one request at a time" rule asks.
 *
 * Only the city's host is queued. The base map style comes from elsewhere and keeps
 * its own parallelism — a serialised base map would crawl.
 */
object MapTileClient {

    private const val TILE_HOST = "tourismapp.isfahan.ir"
    private const val APP_ORIGIN = "https://tourismapp.isfahan.ir"

    private val headerInterceptor = okhttp3.Interceptor { chain ->
        val original = chain.request()
        val request = if (original.url.host == TILE_HOST) {
            original.newBuilder()
                .header("Referer", "$APP_ORIGIN/")
                .header("Origin", APP_ORIGIN)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) IsfahanBus/1.0")
                .method(original.method, original.body)
                .build()
        } else {
            original
        }
        chain.proceed(request)
    }

    /** One request at a time for the tile host; everything else runs in parallel. */
    private val serialClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(headerInterceptor)
        .dispatcher(Dispatcher().apply {
            maxRequests = 1
            maxRequestsPerHost = 1
        })
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val parallelClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply {
            maxRequests = 8
            maxRequestsPerHost = 4
        })
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val factory = Call.Factory { request: Request ->
        if (request.url.host == TILE_HOST) serialClient.newCall(request)
        else parallelClient.newCall(request)
    }

    /** Safe to call more than once: the client is a process-wide singleton. */
    fun install() {
        HttpRequestUtil.setOkHttpClient(factory)
    }
}
