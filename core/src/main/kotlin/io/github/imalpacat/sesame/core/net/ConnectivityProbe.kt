package io.github.imalpacat.sesame.core.net

import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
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

    override suspend fun probe(network: BoundNetwork): ProbeResult {
        val client = network.httpClient().callTimeout(timeoutMillis, TimeUnit.MILLISECONDS).build()
        // Not children of ours: a name lookup cannot be interrupted, and we would have to sit it out.
        val asking = CoroutineScope(Dispatchers.IO)
        val answers = Channel<Answer>(Channel.UNLIMITED)
        endpoints.forEach { asking.launch { answers.send(ask(client, it)) } }
        try {
            val seen = mutableListOf<Answer>()
            while (seen.size < endpoints.size && !settled(seen)) seen += answers.receive()
            // A gateway answers from next door, so an objection would arrive about as fast as the others did.
            withTimeoutOrNull(OBJECTION_MILLIS) { while (seen.size < endpoints.size && !redirected(seen)) seen += answers.receive() }
            return judge(seen)
        } finally {
            asking.cancel()
            client.dispatcher.cancelAll()
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }

    /** Whether the answers still missing can be done without. One blocked endpoint must not cost its whole timeout. */
    private fun settled(answers: List<Answer>) = redirected(answers) || online(answers)

    private fun redirected(answers: List<Answer>) = answers.any { it is Answer.Intercepted && it.entry != null }

    private fun online(answers: List<Answer>) = answers.count { it == Answer.NoContent } >= minOf(2, endpoints.size)

    private fun judge(answers: List<Answer>): ProbeResult {
        val intercepted = answers.filterIsInstance<Answer.Intercepted>()
        return when {
            intercepted.isNotEmpty() -> ProbeResult.Captive(intercepted.firstNotNullOfOrNull { it.entry })
            online(answers) -> ProbeResult.Online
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
        private const val OBJECTION_MILLIS = 300L

        /** Reachable from mainland China. HTTP on purpose: a gateway can only redirect what it can read. */
        public val DEFAULT_ENDPOINTS: List<HttpUrl> = listOf(
            "http://connect.rom.miui.com/generate_204".toHttpUrl(),
            "http://connectivitycheck.gstatic.com/generate_204".toHttpUrl(),
            "http://connectivitycheck.platform.hicloud.com/generate_204".toHttpUrl()
        )
    }
}
