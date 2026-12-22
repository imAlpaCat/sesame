package io.github.imalpacat.tidepass.core.net

import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

public sealed interface ProbeResult {
    public data object Online : ProbeResult

    /** [entry] is null when something intercepted us without saying where to sign in. */
    public data class Captive(val entry: PortalEntry?) : ProbeResult
    public data object DnsFailure : ProbeResult
    public data object NoInternet : ProbeResult
}

public fun interface ConnectivityProbe {
    public suspend fun probe(network: BoundNetwork): ProbeResult
}

/**
 * Asks well-known "204 No Content" endpoints through one specific network.
 *
 * A single 204 is not proof: gateways sometimes let the operating system's own check through. Online needs
 * endpoints of two different operators to agree, and any redirect or unexpected body means captive.
 */
public class HttpConnectivityProbe(private val endpoints: List<HttpUrl> = DEFAULT_ENDPOINTS, private val timeoutMillis: Long = 6_000) :
    ConnectivityProbe {
    private sealed interface Answer {
        data object NoContent : Answer
        data class Intercepted(val entry: PortalEntry?) : Answer
        data object Dns : Answer
        data object Failed : Answer
    }

    override suspend fun probe(network: BoundNetwork): ProbeResult = coroutineScope {
        val client = OkHttpClient.Builder()
            .socketFactory(network.socketFactory)
            .dns(Dns { network.resolve(it) })
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
            .build()
        try {
            judge(endpoints.map { async(Dispatchers.IO) { ask(client, it) } }.awaitAll())
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }

    private fun judge(answers: List<Answer>): ProbeResult {
        val intercepted = answers.filterIsInstance<Answer.Intercepted>()
        return when {
            intercepted.isNotEmpty() -> ProbeResult.Captive(intercepted.firstNotNullOfOrNull { it.entry })
            answers.count { it == Answer.NoContent } >= minOf(2, endpoints.size) -> ProbeResult.Online
            answers.all { it == Answer.Dns } -> ProbeResult.DnsFailure
            else -> ProbeResult.NoInternet
        }
    }

    private suspend fun ask(client: OkHttpClient, url: HttpUrl): Answer = try {
        val request = Request.Builder().url(url).header("Cache-Control", "no-cache").header("Connection", "close").build()
        runInterruptible {
            client.newCall(request).execute().use { response ->
                when {
                    response.code == 204 -> Answer.NoContent
                    response.isRedirect -> Answer.Intercepted(PortalEntry.parse(response.header("Location")))
                    response.code in 200..299 || response.code == 511 -> Answer.Intercepted(null)
                    else -> Answer.Failed
                }
            }
        }
    } catch (_: UnknownHostException) {
        Answer.Dns
    } catch (_: IOException) {
        Answer.Failed
    }

    public companion object {
        /** Reachable from mainland China. HTTP on purpose: a gateway can only redirect what it can read. */
        public val DEFAULT_ENDPOINTS: List<HttpUrl> = listOf(
            "http://connect.rom.miui.com/generate_204".toHttpUrl(),
            "http://connectivitycheck.gstatic.com/generate_204".toHttpUrl(),
            "http://connectivitycheck.platform.hicloud.com/generate_204".toHttpUrl()
        )
    }
}
