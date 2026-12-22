package io.github.imalpacat.tidepass.core.portal

import io.github.imalpacat.tidepass.core.net.BoundNetwork
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.Dns
import okhttp3.OkHttpClient

/** Builds the TLS side of portal connections. [platformTrust] is replaceable so tests can bring their own CA. */
public class PortalTls(private val platformTrust: X509TrustManager = platformTrustManager()) {

    /** Completes (or fails) a handshake to read the certificate. Sends no application data. */
    public suspend fun inspect(network: BoundNetwork, host: String, port: Int): PortalIdentity = runInterruptible(Dispatchers.IO) {
        val recorder = RecordingTrustManager(platformTrust)
        val context = contextFor(recorder)
        network.socketFactory.createSocket().use { plain ->
            plain.connect(InetSocketAddress(network.resolve(host).first(), port), CONNECT_TIMEOUT_MILLIS)
            plain.soTimeout = CONNECT_TIMEOUT_MILLIS
            (context.socketFactory.createSocket(plain, host, port, true) as SSLSocket).use { tls ->
                try {
                    tls.startHandshake()
                } catch (e: SSLException) {
                    if (recorder.leaf == null) throw e
                }
            }
        }
        val leaf = recorder.leaf ?: throw SSLException("Portal presented no certificate")
        PortalIdentity(
            names = dnsNames(leaf),
            issuer = organisation(leaf.issuerX500Principal.name),
            sha256 = sha256(leaf),
            publiclyTrusted = recorder.trusted
        )
    }

    /** A client for the portal at [entryHost], held to [trust]. */
    internal fun client(network: BoundNetwork, entryHost: String, trust: PortalTrust): OkHttpClient {
        val builder = baseClient(network)
        when (trust) {
            is PortalTrust.OperatorDomain -> {
                // Standard verification, unmodified: we only point the operator's name at the address the
                // gateway gave us, which is what its DNS record would do.
                builder.sslSocketFactory(contextFor(platformTrust).socketFactory, platformTrust)
                builder.dns(
                    Dns { name ->
                        if (name == trust.verificationHost) network.resolve(entryHost) else network.resolve(name)
                    }
                )
            }

            is PortalTrust.AcceptedCertificate -> {
                val only = SingleCertificateTrustManager(trust.sha256)
                builder.sslSocketFactory(contextFor(only).socketFactory, only)
                // The certificate itself was accepted for this host; no other host can use this client.
                builder.hostnameVerifier { name, _ -> name == entryHost }
            }
        }
        return builder.build()
    }

    /** A client for a properly named HTTPS host, with nothing special about it. */
    internal fun standardClient(network: BoundNetwork): OkHttpClient =
        baseClient(network).sslSocketFactory(contextFor(platformTrust).socketFactory, platformTrust).build()

    private fun baseClient(network: BoundNetwork) = OkHttpClient.Builder()
        .socketFactory(network.socketFactory)
        .dns(Dns { network.resolve(it) })
        .followRedirects(false)
        .followSslRedirects(false)
        // A silently retried POST could send a second SMS.
        .retryOnConnectionFailure(false)
        .connectTimeout(CONNECT_TIMEOUT_MILLIS.toLong(), TimeUnit.MILLISECONDS)
        .callTimeout(20, TimeUnit.SECONDS)

    private fun contextFor(trust: X509TrustManager): SSLContext =
        SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(trust), null) }

    /**
     * Delegates every decision to the platform and remembers what it saw. It has to pass the connection on:
     * with a per-domain network security config, Android refuses to judge a chain without knowing the host.
     */
    private class RecordingTrustManager(private val delegate: X509TrustManager) : X509ExtendedTrustManager() {
        @Volatile var leaf: X509Certificate? = null

        @Volatile var trusted = false

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket) = record(chain) {
            if (delegate is X509ExtendedTrustManager) {
                delegate.checkServerTrusted(chain, authType, socket)
            } else {
                delegate.checkServerTrusted(chain, authType)
            }
        }

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine) = record(chain) {
            if (delegate is X509ExtendedTrustManager) {
                delegate.checkServerTrusted(chain, authType, engine)
            } else {
                delegate.checkServerTrusted(chain, authType)
            }
        }

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) =
            record(chain) { delegate.checkServerTrusted(chain, authType) }

        private inline fun record(chain: Array<X509Certificate>, check: () -> Unit) {
            leaf = chain.firstOrNull()
            check()
            trusted = true
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = refuseClient()
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket) = refuseClient()
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine) = refuseClient()
        private fun refuseClient(): Nothing = throw CertificateException("Client certificates are not used")

        override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.acceptedIssuers
    }

    private class SingleCertificateTrustManager(private val expected: String) : X509TrustManager {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            if (chain.isEmpty() || sha256(chain[0]) != expected) {
                throw CertificateException("Not the certificate the user accepted")
            }
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
            throw CertificateException("Client certificates are not used")

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    public companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 10_000
        private const val SAN_DNS = 2

        public fun platformTrustManager(): X509TrustManager {
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as KeyStore?)
            return factory.trustManagers.filterIsInstance<X509TrustManager>().single()
        }

        internal fun sha256(certificate: X509Certificate): String =
            MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) }

        private fun dnsNames(certificate: X509Certificate): List<String> =
            certificate.subjectAlternativeNames.orEmpty().filter { it[0] == SAN_DNS }.map { it[1] as String }

        private fun organisation(principal: String): String =
            Regex("""(?:^|,)\s*O=("[^"]*"|[^,]*)""").find(principal)?.groupValues?.get(1)?.trim('"') ?: principal
    }
}
