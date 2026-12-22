package io.github.imalpacat.tidepass.core

import io.github.imalpacat.tidepass.core.net.BoundNetwork
import io.github.imalpacat.tidepass.core.net.PortalEntry
import io.github.imalpacat.tidepass.core.portal.PortalTls
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger
import javax.net.SocketFactory
import kotlinx.coroutines.CompletableDeferred
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate

/**
 * A complete captive network on localhost, shaped like the real thing: the gateway redirects to an *IP
 * address*, while the certificate names `*.guest.example`. All identities here are invented.
 */
class MockPortal(certificateNames: List<String> = listOf("*.guest.example"), trustedByPlatform: Boolean = true) : AutoCloseable {
    private val authority = HeldCertificate.Builder().commonName("Test CA").organizationalUnit("test").certificateAuthority(1).build()
    private val certificate = HeldCertificate.Builder().signedBy(authority).commonName("guest").apply {
        certificateNames.forEach(::addSubjectAlternativeName)
    }.build()
    private val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate, authority.certificate).build()
    private val clientTls = HandshakeCertificates.Builder().apply {
        if (trustedByPlatform) addTrustedCertificate(authority.certificate) else addPlatformTrustedCertificates()
    }.build()

    val portal = MockWebServer()
    val internet = MockWebServer()
    val trustManager = clientTls.trustManager
    val tls = PortalTls(trustManager)

    @Volatile var online = false

    @Volatile var validCode = "000123"

    @Volatile var gatewayHost = "login.guest.example"

    @Volatile var checkInviter = false

    @Volatile var types = "[4]"

    @Volatile var smsReply = """{"code":0,"message":"","data":{"result":"success"}}"""

    @Volatile var opensAfterProbes = 0

    /** Some gateways cut the connection the moment they let the phone through. */
    @Volatile var dropsAfterLogin = false

    /** The host the portal uses when it redirects to its own login page. */
    @Volatile var ownName = "127.0.0.1"

    @Volatile var onSms: () -> Unit = {}
    val smsRequests = AtomicInteger()
    val submissions = AtomicInteger()
    val smsBodies = mutableListOf<String>()
    val forms = mutableListOf<Pair<HttpUrl, String>>()

    init {
        portal.useHttps(serverTls.sslSocketFactory())
        portal.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = servePortal(request)
        }
        portal.start(LOOPBACK, 0)
        internet.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (online && opensAfterProbes-- <= 0) return MockResponse(code = 204)
                return redirect(
                    "https://127.0.0.1:${portal.port}/api/v1/inac/portal/guest/redirect/1?wlanuserip=192.0.2.7&mac=02005e000001&nasip=192.0.2.1"
                )
            }
        }
        internet.start(LOOPBACK, 0)
    }

    val probeEndpoints: List<HttpUrl> get() = listOf(internetUrl("/a"), internetUrl("/b"))
    fun internetUrl(path: String): HttpUrl = "http://127.0.0.1:${internet.port}$path".toHttpUrl()
    val entry: PortalEntry
        get() = PortalEntry.parse(
            "https://127.0.0.1:${portal.port}/api/v1/inac/portal/guest/redirect/1?wlanuserip=192.0.2.7&mac=02005e000001&nasip=192.0.2.1"
        )!!

    private fun servePortal(request: RecordedRequest): MockResponse {
        val url = request.url
        return when (url.encodedPath) {
            "/api/v1/inac/portal/guest/redirect/1" -> redirect(
                "https://$ownName:${portal.port}/inac/guest-wifi-login.html?Tenant-Id=on-premise&ac_id=1&${url.encodedQuery}"
            )

            "/api/v1/inac/portal/guest/portal_url" ->
                if (url.queryParameter("ac_id") == null || url.queryParameter("mac") == null) {
                    json("""{"code":1,"message":"ac_id or mac is required","data":null}""")
                } else {
                    json(
                        """{"code":0,"message":"","data":{"type":$types,"check_inviter":$checkInviter,"setting":{
                        "domain":"https://$gatewayHost:${portal.port}/login","request_params":[
                        {"source":1,"name":"username","type":2},{"source":2,"name":"password","type":2}]}}}"""
                    )
                }

            "/api/v1/inac/portal/guest/sms_code" -> {
                smsRequests.incrementAndGet()
                synchronized(smsBodies) { smsBodies += request.body?.utf8().orEmpty() }
                onSms()
                json(smsReply)
            }

            "/login" -> {
                submissions.incrementAndGet()
                val body = request.body?.utf8().orEmpty()
                synchronized(forms) { forms += url to body }
                if ("password=$validCode" in body) {
                    online = true
                    if (dropsAfterLogin) {
                        MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
                    } else {
                        MockResponse(code = 200, body = "ok")
                    }
                } else {
                    redirect("https://127.0.0.1:${portal.port}/inac/guest-wifi-login.html?ErrCode=10001&ac_id=1")
                }
            }

            else -> MockResponse(code = 404)
        }
    }

    fun network() = FakeNetwork()

    override fun close() {
        portal.close()
        internet.close()
    }

    private fun redirect(to: String) = MockResponse.Builder().code(302).addHeader("Location", to).build()
    private fun json(body: String) = MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build()

    class FakeNetwork : BoundNetwork {
        var vpn = false
        override fun isBlockedByVpn() = vpn
        val lost = CompletableDeferred<Unit>()
        val reports = mutableListOf<Boolean>()
        override val socketFactory: SocketFactory = SocketFactory.getDefault()
        override fun resolve(host: String): List<InetAddress> = when {
            // The certificate's name need not exist in DNS; the app has to point it at the gateway itself.
            host == "portal.guest.example" -> throw UnknownHostException(host)

            host == "127.0.0.1" || host.endsWith(".guest.example") -> listOf(LOOPBACK)
            else -> throw UnknownHostException(host)
        }
        override suspend fun awaitLost() = lost.await()
        override fun reportConnectivity(hasInternet: Boolean) {
            reports += hasInternet
        }
    }

    companion object {
        val LOOPBACK: InetAddress = InetAddress.getByName("127.0.0.1")
    }
}
