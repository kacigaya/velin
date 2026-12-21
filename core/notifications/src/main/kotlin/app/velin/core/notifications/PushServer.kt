package app.velin.core.notifications

import app.velin.core.network.ANDROID_MAIL_PLATFORM
import app.velin.core.network.SDK_CLIENT_VERSION
import app.velin.core.sdk.TutaRelease
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** One open event stream. [readLine] blocks; [close] may come from another thread and ends the read. */
internal interface SseStream : AutoCloseable {
    fun readLine(): String?
}
internal sealed interface SseOpen {
    class Stream(val stream: SseStream) : SseOpen
    data object Unauthorized : SseOpen
    data object Failed : SseOpen
}
internal sealed interface MissedResult {
    class Found(val json: String) : MissedResult
    data object None : MissedResult
    data object Unauthorized : MissedResult
    data class Suspended(val seconds: Long) : MissedResult
    data object Failed : MissedResult
    data object Rejected : MissedResult
}

internal interface PushServer {
    /** Blocking. */
    fun open(url: String, timeoutSeconds: Long): SseOpen
    /** Blocking. TutaRelease.SYS_MODEL_VERSION selects the response format. */
    fun missed(url: String, user: String, lastProcessed: String?): MissedResult
}

/**
 * Upstream SseClient.kt:208-228 and TutanotaNotificationsHandler.kt:164-238. The identifier in the URL is a secret,
 * so redirects are refused and no URL or response is logged.
 */
internal class OkHttpPushServer(client: OkHttpClient = OkHttpClient()) : PushServer {
    private val client = client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    override fun open(url: String, timeoutSeconds: Long): SseOpen {
        val response = client.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .readTimeout((timeoutSeconds * 1.2).toLong(), TimeUnit.SECONDS)
            .build()
            .newCall(request(url).header("Connection", "Keep-Alive").header("Accept", "text/event-stream").build())
            .execute()
        return when {
            response.code == 401 -> SseOpen.Unauthorized.also { response.close() }
            !response.isSuccessful -> SseOpen.Failed.also { response.close() }
            else -> SseOpen.Stream(object : SseStream {
                private val source = response.body.source()
                override fun readLine(): String? = if (source.exhausted()) null else source.readUtf8LineStrict(MAX_LINE)
                override fun close() = response.close()
            })
        }
    }

    override fun missed(url: String, user: String, lastProcessed: String?): MissedResult = try {
        val request = request(url).header("userIds", user)
        lastProcessed?.let { request.header("lastProcessedNotificationId", it) }
        client.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
            .newCall(request.build()).execute().use { response ->
                when (response.code) {
                    in 200..299 -> {
                        val source = response.body.source()
                        source.request(MAX_BODY + 1)
                        if (source.buffer.size > MAX_BODY) MissedResult.Failed else MissedResult.Found(source.buffer.readUtf8())
                    }
                    404 -> MissedResult.None
                    401, 403 -> MissedResult.Unauthorized
                    429, 503 -> MissedResult.Suspended(suspension(response))
                    in 400..499 -> MissedResult.Rejected
                    else -> MissedResult.Failed
                }
            }
    } catch (_: IOException) { MissedResult.Failed }

    private fun request(url: String) = Request.Builder().url(url).get()
        .header("v", TutaRelease.SYS_MODEL_VERSION.toString())
        .header("cv", SDK_CLIENT_VERSION)
        .header("cp", ANDROID_MAIL_PLATFORM)

    /** TutanotaNotificationsHandler.kt:233-237. */
    private fun suspension(response: Response): Long =
        (response.header("Retry-After") ?: response.header("Suspension-Time"))?.toLongOrNull()?.coerceIn(0, 3600) ?: 0

    private companion object {
        const val MAX_LINE = 8192L
        const val MAX_BODY = 1024L * 1024
    }
}
