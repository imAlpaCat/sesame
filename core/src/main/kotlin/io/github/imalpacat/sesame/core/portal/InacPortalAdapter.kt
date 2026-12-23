package io.github.imalpacat.sesame.core.portal

import io.github.imalpacat.sesame.core.net.BoundNetwork
import io.github.imalpacat.sesame.core.net.PortalEntry
import io.github.imalpacat.sesame.core.privacy.Redactor
import io.github.imalpacat.sesame.core.sms.GuestCode
import io.github.imalpacat.sesame.core.state.Problem
import java.io.IOException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The "iNAC" guest portal: a page that reads its form from `portal_url`, asks `sms_code` for a text message
 * and finally posts a plain form to the wireless gateway. We make the same requests in the same order.
 */
public class InacPortalAdapter(private val tls: PortalTls) : PortalAdapter {
    override fun recognises(entry: PortalEntry): Boolean {
        val path = entry.url.encodedPath
        return entry.url.isHttps && (path.startsWith("$API/guest/redirect") || path == LOGIN_PAGE)
    }

    override suspend fun open(network: BoundNetwork, entry: PortalEntry, trust: PortalTrust): PortalSession {
        val site = Site(network, entry, trust)
        val query = site.loginQuery(entry)
        val tenant = query.queryParameter(TENANT)
        val reply = site.get<ConfigReply>("$API/guest/portal_url") {
            listOf("ac_id", "mac", TENANT).forEach { key -> query.queryParameter(key)?.let { addQueryParameter(key, it) } }
        }
        val config = reply.data ?: throw PortalException(Problem.PortalUnreachable, reply.message.forDisplay())
        if (SMS !in config.type) throw PortalException(Problem.SmsNotOffered)
        if (config.checkInviter) throw PortalException(Problem.InviterRequired)

        val gateway = config.setting.domain.toHttpUrlOrNull()
            ?.takeIf { it.isHttps && (it.host == entry.url.host || trust.covers(it.host)) }
            ?: throw PortalException(Problem.PortalUnsupported)
        return Session(site, config.setting, gateway, query, tenant)
    }

    private inner class Session(
        private val site: Site,
        private val setting: Setting,
        private val gateway: HttpUrl,
        private val query: HttpUrl,
        private val tenant: String?
    ) : PortalSession {
        override suspend fun requestCode(phone: String) {
            val body = json.encodeToString(CodeRequestBody(phone, REASON_OTHER)).toRequestBody(JSON_TYPE)
            val reply = site.post<CodeReply>("$API/guest/sms_code", body) {
                tenant?.let { addQueryParameter(TENANT, it) }
            }
            if (reply.code != 0 || reply.data?.result != "success") {
                throw PortalException(Problem.PortalRejectedPhone, reply.message.forDisplay())
            }
        }

        override suspend fun submit(phone: String, code: GuestCode): SubmitResult {
            val action = gateway.newBuilder().apply {
                for (i in 0 until query.querySize) {
                    if (query.queryParameterName(i) != ERROR_PARAM) {
                        addQueryParameter(query.queryParameterName(i), query.queryParameterValue(i))
                    }
                }
                setQueryParameter("default_auth_type", "sms")
            }.build()
            val form = FormBody.Builder().apply {
                setting.requestParams.forEach { field ->
                    when (field.source) {
                        SOURCE_PHONE -> add(field.name, phone)
                        SOURCE_CODE -> add(field.name, code.value)
                    }
                }
            }.build()
            return site.submitForm(action, form)
        }
    }

    /** Requests to the portal, with addresses rewritten so the certificate is checked as [trust] demands. */
    private inner class Site(network: BoundNetwork, entry: PortalEntry, private val trust: PortalTrust) {
        private val entryHost = entry.url.host
        private val origin = entry.url.newBuilder().encodedPath("/").query(null).fragment(null).build()
        private val portal: OkHttpClient = tls.client(network, entryHost, trust)
        private val standard: OkHttpClient by lazy { tls.standardClient(network) }

        /** Follows the entry's own redirect to learn the parameters the login page is opened with. */
        suspend fun loginQuery(entry: PortalEntry): HttpUrl {
            var url = entry.url
            repeat(MAX_REDIRECTS) {
                if (url.encodedPath == LOGIN_PAGE) return url
                val next = execute(Request.Builder().url(url).build()) { it.redirectFrom(url) }
                    ?: throw PortalException(Problem.PortalUnsupported)
                if (!isKnown(next.host)) throw PortalException(Problem.PortalUnsupported)
                url = next
            }
            throw PortalException(Problem.PortalUnsupported)
        }

        suspend inline fun <reified T> get(path: String, params: HttpUrl.Builder.() -> Unit): T =
            decode(execute(Request.Builder().url(url(path, params)).build()) { it.requireBody() })

        suspend inline fun <reified T> post(path: String, body: okhttp3.RequestBody, params: HttpUrl.Builder.() -> Unit): T =
            decode(execute(Request.Builder().url(url(path, params)).post(body).build()) { it.requireBody() })

        suspend fun submitForm(action: HttpUrl, form: FormBody): SubmitResult {
            val trace = StringBuilder()
            var url = action
            var next = afterSending(trace) {
                execute(Request.Builder().url(action).post(form).build()) { response ->
                    trace.append("POST ").append(response.code)
                    response.redirectFrom(url)
                }
            }
            // A browser would follow; some gateways only finish the job once it does.
            var hops = 0
            while (next != null && hops++ < MAX_REDIRECTS) {
                if (next.queryParameter(ERROR_PARAM) == ERROR_BAD_CODE) return SubmitResult.CodeRejected
                trace.append(" -> ").append(PortalEntry(next).shape)
                if (!next.isHttps || !isKnown(next.host)) break
                url = next
                next = afterSending(trace) {
                    execute(Request.Builder().url(url).build()) { response ->
                        trace.append(' ').append(response.code)
                        response.redirectFrom(url)
                    }
                }
            }
            return SubmitResult.Accepted(trace.toString())
        }

        /**
         * Gateways often drop the connection at the very moment they let us through. Once the form is out, a
         * broken connection is therefore not a failure; the connectivity check that follows decides.
         */
        private suspend fun afterSending(trace: StringBuilder, request: suspend () -> HttpUrl?): HttpUrl? = try {
            request()
        } catch (e: PortalException) {
            if (e.problem != Problem.PortalUnreachable || e.neverSent) throw e
            trace.append(" dropped: ").append(e.cause?.javaClass?.simpleName)
            null
        }

        private fun isEntry(host: String) =
            host == entryHost || (trust is PortalTrust.OperatorDomain && host.equals(trust.verificationHost, ignoreCase = true))

        private fun isKnown(host: String) = isEntry(host) || trust.covers(host)

        private inline fun url(path: String, params: HttpUrl.Builder.() -> Unit): HttpUrl =
            origin.newBuilder().encodedPath(path).apply(params).build()

        private suspend fun <T> execute(request: Request, read: (okhttp3.Response) -> T): T {
            val toEntry = isEntry(request.url.host)
            val client = if (toEntry) portal else standard
            val target = if (toEntry && trust is PortalTrust.OperatorDomain) {
                request.newBuilder().url(request.url.newBuilder().host(trust.verificationHost).build()).build()
            } else {
                request
            }
            return try {
                runInterruptible(Dispatchers.IO) { client.newCall(target).execute().use(read) }
            } catch (e: SSLException) {
                currentCoroutineContext().ensureActive()
                // Confirming again only helps when the page itself shows another certificate. A handshake that was
                // merely cut off must not claim that, or the user confirms the same page forever.
                throw PortalException(if (toEntry && e.isAboutCertificate()) Problem.CertificateMismatch else Problem.PortalUnreachable, cause = e)
            } catch (e: IOException) {
                // An interrupted call also surfaces as an IOException; cancellation must stay cancellation.
                currentCoroutineContext().ensureActive()
                throw PortalException(Problem.PortalUnreachable, cause = e)
            }
        }
    }

    private fun SSLException.isAboutCertificate() =
        this is SSLPeerUnverifiedException || generateSequence<Throwable>(this) { it.cause }.any { it is CertificateException }

    private fun okhttp3.Response.redirectFrom(base: HttpUrl): HttpUrl? = if (isRedirect) header("Location")?.let(base::resolve) else null

    private fun okhttp3.Response.requireBody(): String {
        if (!isSuccessful) throw PortalException(Problem.PortalUnreachable)
        return body.string()
    }

    private inline fun <reified T> decode(text: String): T = try {
        json.decodeFromString<T>(text)
    } catch (e: SerializationException) {
        throw PortalException(Problem.PortalUnsupported, cause = e)
    }

    private fun String.forDisplay(): String? = Redactor.redact(this).trim().take(80).ifEmpty { null }

    @Serializable
    private data class ConfigReply(val code: Int, val message: String = "", val data: Config? = null)

    @Serializable
    private data class Config(val type: List<Int> = emptyList(), @SerialName("check_inviter") val checkInviter: Boolean = false, val setting: Setting)

    @Serializable
    private data class Setting(val domain: String, @SerialName("request_params") val requestParams: List<FormField>)

    @Serializable
    private data class FormField(val source: Int, val name: String)

    @Serializable
    private data class CodeRequestBody(val mobile: String, val reason: Int)

    @Serializable
    private data class CodeReply(val code: Int, val message: String = "", val data: CodeResult? = null)

    @Serializable
    private data class CodeResult(val result: String = "")

    private companion object {
        const val API = "/api/v1/inac/portal"
        const val LOGIN_PAGE = "/inac/guest-wifi-login.html"
        const val TENANT = "Tenant-Id"
        const val ERROR_PARAM = "ErrCode"
        const val ERROR_BAD_CODE = "10001"
        const val SMS = 4
        const val SOURCE_PHONE = 1
        const val SOURCE_CODE = 2

        /** What the page sends when it does not ask for a visit reason. */
        const val REASON_OTHER = 6
        const val MAX_REDIRECTS = 5
        val JSON_TYPE = "application/json".toMediaType()
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}
