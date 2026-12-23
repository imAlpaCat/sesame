package io.github.imalpacat.sesame.core

import io.github.imalpacat.sesame.core.flow.*
import io.github.imalpacat.sesame.core.net.HttpConnectivityProbe
import io.github.imalpacat.sesame.core.net.PortalEntry
import io.github.imalpacat.sesame.core.net.ProbeResult
import io.github.imalpacat.sesame.core.portal.InacPortalAdapter
import io.github.imalpacat.sesame.core.portal.PortalException
import io.github.imalpacat.sesame.core.portal.PortalTls
import io.github.imalpacat.sesame.core.portal.PortalTrust
import io.github.imalpacat.sesame.core.session.Clock
import io.github.imalpacat.sesame.core.session.SessionRecord
import io.github.imalpacat.sesame.core.session.Stamp
import io.github.imalpacat.sesame.core.sms.GuestCode
import io.github.imalpacat.sesame.core.sms.GuestCodeParser
import io.github.imalpacat.sesame.core.state.*
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.URI
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.X509ExtendedTrustManager
import kotlin.concurrent.thread
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.toList
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class CoordinatorTest {
    private var portal = MockPortal()
    private var now = Stamp(1_000_000_000, 1_000_000, 1)
    private val store = MemoryLedger()
    private val inbox = TestInbox()
    private val machine = AuthStateMachine()
    private val notes = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val trust = PortalTrust.OperatorDomain("*.guest.example")
    private val profile = GuestProfile("+8613800000000", trust, automatic = true, knownGuestNetwork = true)

    @After fun tearDown() = portal.close()

    private fun coordinator(codeWait: Long = 5_000) = AuthenticationCoordinator(
        machine, HttpConnectivityProbe(portal.probeEndpoints), portal.tls, listOf(InacPortalAdapter(portal.tls)),
        store, Clock { now }, inbox, { step, detail -> notes += "$step: $detail" },
        AuthenticationCoordinator.Timing(codeWait, codeWait, listOf(10, 20, 50, 50))
    )

    private fun textMessage(code: String = "000123") = "【示例机构】访客码:$code, 访客 Wi-Fi 名称:Demo-Guest, 用户名:用户尾号0000的手机号, 本访客码 10 分钟内有效。"

    private fun run(profile: GuestProfile = this.profile, trigger: Trigger = Trigger.Automatic, network: MockPortal.FakeNetwork = portal.network()) =
        runBlocking { withTimeout(20_000) { coordinator().run(network, profile, trigger) } }

    @Test fun `signs in without any interaction and only then reports success`() {
        portal.onSms = { inbox.deliver(textMessage()) }
        val network = portal.network()
        assertEquals(Outcome.SignedIn, run(network = network))
        assertEquals(AuthPhase.Authenticated, machine.state.value.phase)
        assertEquals(1, portal.smsRequests.get())
        assertEquals("""{"mobile":"+8613800000000","reason":6}""", portal.smsBodies.single())
        val (url, form) = portal.forms.single()
        assertEquals("username=%2B8613800000000&password=000123", form)
        assertEquals("sms", url.queryParameter("default_auth_type"))
        assertEquals("1", url.queryParameter("ac_id"))
        assertTrue(store.ledger.session!!.exactStart)
        assertNull(store.ledger.pendingRequest)
        assertEquals(listOf(false, true), network.reports)
    }

    @Test fun `stays quiet when already online`() {
        portal.online = true
        assertEquals(Outcome.AlreadyOnline, run())
        assertEquals(AuthPhase.SessionValid, machine.state.value.phase)
        assertEquals(0, portal.smsRequests.get())
        assertFalse(store.ledger.session!!.exactStart)
    }

    @Test fun `another wifi that is online is not called signed in`() {
        portal.online = true
        assertEquals(Outcome.OtherNetwork, run(profile.copy(knownGuestNetwork = false)))
        assertEquals(AuthPhase.OpenNetwork, machine.state.value.phase)
        assertNull(store.ledger.session)
    }

    @Test fun `session past 24 hours is kept while the network still works`() {
        portal.online = true
        store.ledger = Ledger(session = SessionRecord(now, true))
        now = now.copy(elapsedMillis = now.elapsedMillis + 30 * HOUR)
        assertEquals(Outcome.AlreadyOnline, run())
        assertEquals(0, portal.smsRequests.get())
    }

    @Test fun `session that ended early is noticed and renewed`() {
        store.ledger = Ledger(session = SessionRecord(now, true))
        now = now.copy(elapsedMillis = now.elapsedMillis + 2 * HOUR)
        portal.onSms = { inbox.deliver(textMessage()) }
        assertEquals(Outcome.SignedIn, run())
    }

    @Test fun `asks the user before trusting a new portal and sends nothing personal`() {
        val outcome = run(profile.copy(trust = null)) as Outcome.NeedsApproval
        assertEquals(trust, outcome.trust)
        assertTrue(outcome.identity.publiclyTrusted)
        assertEquals(0, portal.smsRequests.get())
        assertEquals(AuthPhase.AwaitingPortalApproval, machine.state.value.phase)
    }

    @Test fun `refuses a portal that cannot prove it is the approved operator`() {
        portal.close()
        portal = MockPortal(listOf("*.impostor.example"))
        assertEquals(Outcome.Stopped(Problem.CertificateMismatch), run())
        assertEquals(AuthPhase.CertificateMismatch, machine.state.value.phase)
        assertEquals(0, portal.smsRequests.get())
    }

    @Test fun `continues past an untrusted certificate once the user accepted that exact one`() {
        portal.close()
        portal = MockPortal(trustedByPlatform = false)
        portal.gatewayHost = "127.0.0.1"
        val asked = run(profile.copy(trust = null)) as Outcome.NeedsApproval
        assertFalse(asked.identity.publiclyTrusted)
        assertTrue(asked.trust is PortalTrust.AcceptedCertificate)
        portal.onSms = { inbox.deliver(textMessage()) }
        assertEquals(Outcome.SignedIn, run(profile.copy(trust = asked.trust)))
        portal.online = false
        val other = profile.copy(trust = PortalTrust.AcceptedCertificate("00".repeat(32)))
        assertEquals(Outcome.Stopped(Problem.CertificateMismatch), run(other))
    }

    /** What a VPN app does when it sets a proxy for the whole phone: its answers come from some other network. */
    private fun <T> behindVpnProxy(scheme: String, block: (hits: AtomicInteger) -> T): T {
        val hits = AtomicInteger()
        val before = ProxySelector.getDefault()
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                while (true) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    hits.incrementAndGet()
                    client.use {
                        val asked = it.getInputStream().bufferedReader().readLine().orEmpty()
                        val answer = if (asked.startsWith("CONNECT")) "200 OK" else "204 No Content"
                        it.getOutputStream().write("HTTP/1.1 $answer\r\n\r\n".toByteArray())
                    }
                }
            }
            val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress(InetAddress.getLoopbackAddress(), server.localPort))
            ProxySelector.setDefault(object : ProxySelector() {
                override fun select(uri: URI) = listOf(if (uri.scheme == scheme) proxy else Proxy.NO_PROXY)
                override fun connectFailed(uri: URI, address: SocketAddress, e: IOException) = Unit
            })
            try {
                return block(hits)
            } finally {
                ProxySelector.setDefault(before)
            }
        }
    }

    /** An endpoint that takes the connection and then says nothing, like a blocked one. */
    private fun <T> withSilentEndpoint(block: (HttpUrl) -> T): T =
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { block("http://127.0.0.1:${it.localPort}/".toHttpUrl()) }

    @Test fun `one blocked endpoint does not hold up the answer`() = withSilentEndpoint { silent ->
        fun timed(expected: (ProbeResult) -> Boolean) {
            val began = System.nanoTime()
            val seen = runBlocking { HttpConnectivityProbe(portal.probeEndpoints + silent).probe(portal.network()) }
            assertTrue("$seen", expected(seen))
            assertTrue("took ${(System.nanoTime() - began) / 1_000_000} ms", System.nanoTime() - began < 2_000_000_000)
        }
        timed { it is ProbeResult.Captive && it.entry != null }
        portal.online = true
        timed { it == ProbeResult.Online }
    }

    @Test fun `one interception outweighs two endpoints that are let through`() {
        MockPortal().use { open ->
            open.online = true
            val mixed = open.probeEndpoints + portal.probeEndpoints.first()
            assertTrue(runBlocking { HttpConnectivityProbe(mixed).probe(portal.network()) } is ProbeResult.Captive)
        }
    }

    @Test fun `a proxy set by a VPN does not make a captive wifi look online`() = behindVpnProxy("http") { hits ->
        val seen = runBlocking { HttpConnectivityProbe(portal.probeEndpoints).probe(portal.network()) }
        assertTrue("$seen", seen is ProbeResult.Captive)
        assertEquals(0, hits.get())
    }

    @Test fun `a proxy set by a VPN does not get between us and the portal`() = behindVpnProxy("https") { hits ->
        portal.onSms = { inbox.deliver(textMessage()) }
        assertEquals(Outcome.SignedIn, run())
        assertEquals(0, hits.get())
    }

    @Test fun `a handshake that is cut off is not a changed page`() {
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                while (true) {
                    // Hears the greeting out, then hangs up: a clean end, which TLS reports as a failed handshake.
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    client.use { it.getInputStream().read(ByteArray(8192)) }
                }
            }
            val entry = PortalEntry(portal.entry.url.newBuilder().port(server.localPort).build())
            val failure = assertThrows(PortalException::class.java) {
                runBlocking { InacPortalAdapter(portal.tls).open(portal.network(), entry, trust) }
            }
            assertTrue("${failure.cause}", failure.cause is SSLHandshakeException)
            assertEquals(Problem.PortalUnreachable, failure.problem)
            assertTrue(failure.neverSent)
        }
    }

    @Test fun `does not hand credentials to a gateway outside the operator domain`() {
        portal.gatewayHost = "login.elsewhere.example"
        assertEquals(Outcome.Stopped(Problem.PortalUnsupported), run())
        assertEquals(0, portal.smsRequests.get())
    }

    @Test fun `wrong code asks again without another message`() = runBlocking {
        portal.onSms = { inbox.deliver(textMessage("999999")) }
        val job = async { coordinator().run(portal.network(), profile, Trigger.User) }
        withTimeout(10_000) { while (machine.state.value != AuthState(AuthPhase.AwaitingCode, Problem.CodeRejected)) delay(10) }
        inbox.type("000123")
        assertEquals(Outcome.SignedIn, job.await())
        assertEquals(1, portal.smsRequests.get())
        assertEquals(2, portal.submissions.get())
    }

    @Test fun `ignores duplicates and unrelated messages`() {
        portal.onSms = {
            inbox.deliver("【银行】您的验证码:111111,请勿泄露")
            inbox.deliver(textMessage())
            inbox.deliver(textMessage())
        }
        assertEquals(Outcome.SignedIn, run())
        assertEquals(1, portal.submissions.get())
    }

    @Test fun `a restart waits for the pending message instead of requesting another`() {
        val first = runBlocking { coordinator(codeWait = 50).run(portal.network(), profile, Trigger.Automatic) }
        assertEquals(Outcome.Stopped(Problem.CodeTimeout), first)
        inbox.queued += textMessage()
        assertEquals(Outcome.SignedIn, run())
        assertEquals(1, portal.smsRequests.get())
    }

    @Test fun `a message that came while the process was dead is not waited for`() {
        store.ledger = RequestPolicy.recordRequest(Ledger(), now, automatic = true)
        now = now.copy(elapsedMillis = now.elapsedMillis + 59_800)
        portal.onSms = { inbox.deliver(textMessage()) }
        assertEquals(Outcome.SignedIn, run())
        assertEquals(1, portal.smsRequests.get())
    }

    @Test fun `a run that listened to the end says so`() {
        runBlocking { coordinator(codeWait = 20).run(portal.network(), profile, Trigger.Automatic) }
        assertTrue(store.ledger.heardOut)
    }

    @Test fun `automatic runs are rate limited`() {
        runBlocking { coordinator(codeWait = 20).run(portal.network(), profile, Trigger.Automatic) }
        now = now.copy(elapsedMillis = now.elapsedMillis + 11 * 60_000)
        assertEquals(Outcome.Stopped(Problem.RateLimited), run())
        assertEquals(AuthPhase.CoolingDown, machine.state.value.phase)
        assertEquals(1, portal.smsRequests.get())
    }

    @Test fun `only one run at a time`() = runBlocking {
        val shared = coordinator()
        val first = async(Dispatchers.Default) { shared.run(portal.network(), profile, Trigger.User) }
        withTimeout(10_000) { while (machine.state.value.phase != AuthPhase.AwaitingCode) delay(10) }
        assertEquals(Outcome.Busy, shared.run(portal.network(), profile, Trigger.Automatic))
        inbox.type("000123")
        assertEquals(Outcome.SignedIn, first.await())
        assertEquals(1, portal.smsRequests.get())
    }

    @Test fun `losing the network cancels the run and releases everything`() = runBlocking {
        val network = portal.network()
        val job = async(Dispatchers.Default) { coordinator().run(network, profile, Trigger.User) }
        withTimeout(10_000) { while (machine.state.value.phase != AuthPhase.AwaitingCode) delay(10) }
        network.lost.complete(Unit)
        assertEquals(Outcome.NetworkLost, withTimeout(5_000) { job.await() })
        assertEquals(AuthPhase.NetworkChanged, machine.state.value.phase)
        assertEquals(0, inbox.openCount)
    }

    @Test fun `stopping mid-run releases the lock`() = runBlocking {
        val shared = coordinator()
        val job = launch(Dispatchers.Default) { shared.run(portal.network(), profile, Trigger.User) }
        withTimeout(10_000) { while (machine.state.value.phase != AuthPhase.AwaitingCode) delay(10) }
        job.cancelAndJoin()
        assertEquals(0, inbox.openCount)
        portal.online = true
        assertEquals(Outcome.AlreadyOnline, shared.run(portal.network(), profile, Trigger.User))
    }

    @Test fun `submitting is not success until the network opens`() {
        portal.onSms = { inbox.deliver(textMessage()) }
        portal.opensAfterProbes = 3
        assertEquals(Outcome.SignedIn, run())
        portal.online = false
        portal.opensAfterProbes = 1000
        now = now.copy(elapsedMillis = now.elapsedMillis + HOUR)
        assertEquals(Outcome.Stopped(Problem.StillOffline), run())
        assertNull(store.ledger.session)
    }

    @Test fun `a connection cut right after submitting is judged by the network, not by the error`() {
        portal.onSms = { inbox.deliver(textMessage()) }
        portal.dropsAfterLogin = true
        assertEquals(Outcome.SignedIn, run())
    }

    @Test fun `a used code is not waited for again and automatic runs stop texting after a failure`() {
        portal.onSms = { inbox.deliver(textMessage()) }
        portal.opensAfterProbes = 1000
        assertEquals(Outcome.Stopped(Problem.StillOffline), run())
        assertNull(store.ledger.pendingRequest)
        now = now.copy(elapsedMillis = now.elapsedMillis + HOUR)
        assertEquals(Outcome.Stopped(Problem.RateLimited), run())
        assertEquals(1, portal.smsRequests.get())
        portal.opensAfterProbes = 0
        portal.online = false
        assertEquals("a person may always try again", Outcome.SignedIn, run(trigger = Trigger.User))
        assertEquals(2, portal.smsRequests.get())
        assertFalse(store.ledger.unresolved)
    }

    @Test fun `follows the portal when it calls itself by its certificate name`() {
        portal.ownName = "portal.guest.example"
        portal.onSms = { inbox.deliver(textMessage()) }
        assertEquals(Outcome.SignedIn, run())
    }

    @Test fun `a vpn in the way is named as the reason`() {
        val network = portal.network().apply { vpn = true }
        portal.internet.close()
        assertEquals(Outcome.Stopped(Problem.BlockedByVpn), run(network = network))
    }

    @Test fun `a defect stops the run visibly and releases the lock`() {
        val broken = AuthenticationCoordinator(
            machine,
            { error("boom") },
            portal.tls,
            emptyList(),
            store,
            Clock { now },
            inbox,
            { step, detail -> notes += "$step: $detail" }
        )
        repeat(2) {
            assertEquals(Outcome.Stopped(Problem.Unexpected), runBlocking { broken.run(portal.network(), profile, Trigger.Automatic) })
        }
        assertEquals(AuthPhase.ActionRequired, machine.state.value.phase)
    }

    /** Android's own trust manager insists on this once an app has per-domain network settings. */
    @Test fun `asks the platform about a certificate together with its connection`() = runBlocking {
        val android = object : X509ExtendedTrustManager() {
            override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) = throw CertificateException("host required")
            override fun checkServerTrusted(
                chain: Array<X509Certificate>,
                type: String,
                socket: Socket
            ) = portal.trustManager.checkServerTrusted(chain, type)
            override fun checkServerTrusted(
                chain: Array<X509Certificate>,
                type: String,
                engine: SSLEngine
            ) = portal.trustManager.checkServerTrusted(chain, type)
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = error("unused")
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String, socket: Socket) = error("unused")
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String, engine: SSLEngine) = error("unused")
            override fun getAcceptedIssuers(): Array<X509Certificate> = portal.trustManager.acceptedIssuers
        }
        val identity = PortalTls(android).inspect(portal.network(), "127.0.0.1", portal.portal.port)
        assertTrue(identity.publiclyTrusted)
        assertEquals(trust, identity.toTrust("127.0.0.1"))
    }

    @Test fun `reports what the portal said when it refuses the number`() {
        portal.smsReply = """{"code":7,"message":"手机号 13800000000 请求过于频繁","data":null}"""
        assertEquals(Outcome.Stopped(Problem.PortalRejectedPhone), run())
        assertEquals("手机号 <number> 请求过于频繁", machine.state.value.portalMessage)
    }

    @Test fun `portals that need more than a phone number are left to the user`() {
        portal.checkInviter = true
        assertEquals(Outcome.Stopped(Problem.InviterRequired), run())
        portal.checkInviter = false
        portal.types = "[1,2]"
        assertEquals(Outcome.Stopped(Problem.SmsNotOffered), run())
        assertEquals(0, portal.smsRequests.get())
    }

    @Test fun `automation off means no message is sent on its own`() {
        assertEquals(Outcome.Stopped(Problem.AutomationOff), run(profile.copy(automatic = false)))
        assertEquals(AuthPhase.SignInRequired, machine.state.value.phase)
        assertEquals(0, portal.smsRequests.get())
    }

    @Test fun `log never contains personal or session data`() {
        portal.onSms = { inbox.deliver(textMessage()) }
        run()
        val all = notes.joinToString("\n")
        assertTrue(all.isNotEmpty())
        for (secret in listOf("13800000000", "000123", "127.0.0.1", "02005e000001", "192.0.2")) {
            assertFalse("leaked $secret in\n$all", secret in all)
        }
    }

    class MemoryLedger : LedgerStore {
        @Volatile var ledger = Ledger()
        override suspend fun read() = ledger
        override suspend fun update(transform: (Ledger) -> Ledger) {
            ledger = transform(ledger)
        }
    }

    class TestInbox : CodeSource {
        val queued = mutableListOf<String>()

        @Volatile var openCount = 0

        @Volatile private var channel: Channel<GuestCode>? = null

        @Volatile private var parser: GuestCodeParser? = null

        override suspend fun open(parser: GuestCodeParser): CodeListener {
            val opened = Channel<GuestCode>(Channel.UNLIMITED)
            this.parser = parser
            channel = opened
            openCount++
            queued.forEach(::deliver)
            return object : CodeListener {
                override val codes = opened
                override fun close() {
                    opened.close()
                    openCount--
                }
            }
        }

        fun deliver(text: String) {
            parser?.parse(text)?.let { channel?.trySend(it) }
        }
        fun type(code: String) {
            channel!!.trySend(GuestCode(code))
        }
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
