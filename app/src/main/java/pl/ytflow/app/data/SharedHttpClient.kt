package pl.ytflow.app.data

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Single shared OkHttpClient instance so all network callers (NewPipe extractor,
 * search suggestions, and InnerTube fallback resolver) reuse one connection pool
 * and dispatcher thread pool while keeping per-caller timeout configurations.
 */
internal object SharedHttpClient {
    val base: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * Dedicated OkHttp client for Media3 playback sharing the same connection pool
     * and dispatcher as [base], with callTimeout disabled so long streams are never
     * aborted mid-download while still enforcing connect/read timeouts.
     */
    val mediaClient: OkHttpClient = base.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun withTimeouts(
        connectSeconds: Long,
        readSeconds: Long,
        callSeconds: Long
    ): OkHttpClient = base.newBuilder()
        .connectTimeout(connectSeconds, TimeUnit.SECONDS)
        .readTimeout(readSeconds, TimeUnit.SECONDS)
        .callTimeout(callSeconds, TimeUnit.SECONDS)
        .build()
}
