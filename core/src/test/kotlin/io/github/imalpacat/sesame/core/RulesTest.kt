package io.github.imalpacat.sesame.core

import io.github.imalpacat.sesame.core.flow.*
import io.github.imalpacat.sesame.core.flow.NextCheck
import io.github.imalpacat.sesame.core.flow.Outcome
import io.github.imalpacat.sesame.core.net.*
import io.github.imalpacat.sesame.core.portal.PortalException
import io.github.imalpacat.sesame.core.portal.PortalIdentity
import io.github.imalpacat.sesame.core.portal.PortalTrust
import io.github.imalpacat.sesame.core.privacy.*
import io.github.imalpacat.sesame.core.session.*
import io.github.imalpacat.sesame.core.sms.GuestCodeParser
import io.github.imalpacat.sesame.core.state.*
import io.github.imalpacat.sesame.core.state.Problem
import java.net.ConnectException
import java.net.SocketTimeoutException
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private val sample = "【示例机构】访客码:000123, 访客 Wi-Fi 名称:Demo-Guest, 用户名:用户尾号0000的手机号, " +
        "本访客码 10 分钟内有效。温馨提示:通过短信认证访客 Wi-Fi 账号有效期为 24 小时, 到期请重新申请, 请勿泄露给他人。"

    @Test fun `parser reads the documented message`() {
        assertEquals("000123", GuestCodeParser("0000").parse(sample)?.value)
        assertEquals("000123", GuestCodeParser(null).parse(sample.replace(":", "："))?.value)
        assertEquals("482913", GuestCodeParser(null).parse("Your guest code is 482913")?.value)
    }

    @Test fun `parser rejects messages meant for someone or something else`() {
        assertNull(GuestCodeParser("1234").parse(sample))
        assertNull(GuestCodeParser(null).parse("【示例银行】验证码:123456, 用于转账"))
        assertNull(GuestCodeParser(null).parse("访客 Wi-Fi 维护通知, 联系电话 4000000000"))
        assertNull(GuestCodeParser(null).parse("访客码:123456789012"))
    }

    @Test fun `a code never prints itself`() = assertFalse("000123" in GuestCodeParser(null).parse(sample).toString())

    @Test fun `phone numbers normalise`() {
        for (input in listOf("13800000000", "+86 138 0000 0000", "8613800000000", "0086-138-0000-0000")) {
            assertEquals(input, "+8613800000000", PhoneNumbers.normalize(input))
        }
        for (input in listOf("", "1380000000", "12800000000", "138000000001", "abc")) assertNull(input, PhoneNumbers.normalize(input))
        assertEquals("138 •••• 0000", Redactor.maskPhone("+8613800000000"))
    }

    @Test fun `redactor removes identifiers`() {
        val dirty = "at https://192.0.2.1:1/x?mac=02005e000001 from 192.0.2.7 " +
            "02:00:5e:00:00:01 2001:db8:1:2::7 mac 02005e00000a call 13800000000 code 000123"
        val clean = Redactor.redact(dirty)
        for (secret in listOf("192.0", "5e", "2001", "db8", "138", "0123")) assertFalse("$secret in $clean", secret in clean)
        assertEquals("验证码发送失败", Redactor.redact("验证码发送失败"))
        assertEquals("at 14:31:05 done", Redactor.redact("at 14:31:05 done"))
    }

    @Test fun `portal entry hides its values`() {
        val text = PortalEntry.parse("https://192.0.2.1:8443/a?mac=02005e000001&ip=192.0.2.7").toString()
        assertEquals("https://<host>:8443/a [ip,mac]", text)
        assertNull(PortalEntry.parse("javascript:alert(1)"))
        assertNull(PortalEntry.parse(null))
    }

    @Test fun `operator domain covers only its own hosts`() {
        val wildcard = PortalTrust.OperatorDomain("*.guest.example")
        assertTrue(wildcard.covers("login.guest.example"))
        for (host in listOf("guest.example.evil.test", "evilguest.example", "192.0.2.1")) assertFalse(host, wildcard.covers(host))
        val exact = PortalTrust.OperatorDomain("wifi.example.com")
        assertTrue(exact.covers("login.example.com"))
        assertFalse(exact.covers("login.example.org"))
        assertFalse(exact.covers("192.0.2.1"))
    }

    @Test fun `age follows elapsed time and falls back to the wall clock after a reboot`() {
        val start = Stamp(1_000_000, 500, 3)
        assertEquals("date changed by hand", 700L, start.ageAt(Stamp(9_000_000, 1_200, 3)))
        assertEquals("after reboot", 5_000L, start.ageAt(Stamp(1_005_000, 10, 4)))
        assertEquals("after reboot with clock set back", null, start.ageAt(Stamp(5, 10, 4)))
    }

    @Test fun `a run that was cut short may ask once more, not forever`() {
        fun t(minutes: Long) = Stamp(1_000_000_000 + minutes * 60_000, 1_000_000 + minutes * 60_000, 1)
        val cut = RequestPolicy.recordRequest(Ledger(), t(0), true)
        assertEquals(RequestPolicy.Decision.UsePending(60_000, thenAsk = true), RequestPolicy.decide(cut, t(0), true))
        assertEquals(RequestPolicy.Decision.Allowed, RequestPolicy.decide(cut, t(1), true))
        assertEquals("the usual interval, not six hours", RequestPolicy.Decision.Wait(4 * 60_000), RequestPolicy.decide(cut, t(11), true))
        assertEquals(RequestPolicy.Decision.Allowed, RequestPolicy.decide(cut, t(16), true))
        val again = RequestPolicy.recordRequest(cut, t(1), true)
        assertEquals(RequestPolicy.Decision.UsePending(8 * 60_000, thenAsk = false), RequestPolicy.decide(again, t(3), true))
    }

    @Test fun `request policy`() {
        fun t(minutes: Long) = Stamp(minutes * 60_000, minutes * 60_000, 1)
        val once = RequestPolicy.recordRequest(Ledger(), t(0), true).copy(heardOut = true)
        assertEquals(RequestPolicy.Decision.Allowed, RequestPolicy.decide(Ledger(), t(0), true))
        assertEquals(RequestPolicy.Decision.UsePending(60_000, thenAsk = false), RequestPolicy.decide(once, t(9), true))
        assertEquals(RequestPolicy.Decision.Wait((6 * 60 - 11) * 60_000L), RequestPolicy.decide(once, t(11), true))
        val worked = once.copy(pendingRequest = null, unresolved = false)
        assertEquals(RequestPolicy.Decision.Wait(4 * 60_000), RequestPolicy.decide(worked, t(11), true))
        assertEquals(RequestPolicy.Decision.Allowed, RequestPolicy.decide(worked, t(16), true))
        assertEquals("a person may ask again after a minute", RequestPolicy.Decision.Allowed, RequestPolicy.decide(once, t(1), false))
        var busy = Ledger()
        repeat(RequestPolicy.AUTOMATIC_PER_DAY) { busy = RequestPolicy.recordRequest(busy, t(it * 30L), true) }
        assertTrue(RequestPolicy.decide(busy, t(600), true) is RequestPolicy.Decision.Wait)
        assertEquals(RequestPolicy.Decision.Allowed, RequestPolicy.decide(busy, t(600), false))
        assertEquals(RequestPolicy.Decision.Allowed, RequestPolicy.decide(busy, t(24 * 60 + 1), true))
    }

    @Test fun `a clock set back before a reboot stops automatic requests but not the user`() {
        val future = RequestPolicy.recordRequest(Ledger(), Stamp(1_000_000_000, 5, 1), true)
        val now = Stamp(1_000, 1, 2)
        assertTrue(RequestPolicy.decide(future, now, true) is RequestPolicy.Decision.Wait)
        assertEquals(RequestPolicy.Decision.Allowed, RequestPolicy.decide(future, now, false))
        assertEquals("the bad stamp is gone", 1, RequestPolicy.recordRequest(future, now, false).codeRequests.size)
    }

    @Test fun `every outcome leaves a way to notice the next sign-in`() {
        val stopped = Problem.entries.map { Outcome.Stopped(it) }
        val approval = Outcome.NeedsApproval(PortalIdentity(listOf("a.example"), "CA", "00", true), PortalTrust.OperatorDomain("a.example"))
        val all = stopped + approval + listOf(Outcome.SignedIn, Outcome.AlreadyOnline, Outcome.OtherNetwork, Outcome.NetworkLost, Outcome.Busy)
        for (outcome in all) {
            val next = NextCheck.after(outcome, flaggedCaptive = false)
            assertTrue("$outcome", next.watch || next.delayMillis != null)
            assertEquals(
                "$outcome would fire again at once",
                NextCheck(false, NextCheck.RETRY_MILLIS),
                NextCheck.after(outcome, flaggedCaptive = true)
            )
        }
        assertEquals("nothing is timed by the session", NextCheck(true, null), NextCheck.after(Outcome.SignedIn, false))
        assertFalse(
            "would fire at once on a network that still wants a sign-in",
            NextCheck.after(Outcome.Stopped(Problem.CodeTimeout), false).watch
        )
    }

    @Test fun `only failures before sending may be forgotten`() {
        assertTrue(PortalException(Problem.PortalUnreachable, cause = ConnectException()).neverSent)
        assertFalse(PortalException(Problem.PortalUnreachable, cause = SocketTimeoutException()).neverSent)
    }

    @Test fun `state machine rejects impossible jumps`() {
        for (from in AuthPhase.entries) {
            assertEquals(from == AuthPhase.VerifyingCode || from == AuthPhase.Submitting, AuthStateMachine.canMove(from, AuthPhase.Submitting))
            assertEquals(
                from == AuthPhase.VerifyingInternet || from == AuthPhase.Authenticated,
                AuthStateMachine.canMove(from, AuthPhase.Authenticated)
            )
            assertTrue(AuthStateMachine.canMove(from, AuthPhase.WifiOff))
        }
        val machine = AuthStateMachine()
        assertThrows(IllegalStateException::class.java) { machine.moveTo(AuthState(AuthPhase.Submitting)) }
        assertEquals(AuthPhase.NotConfigured, machine.state.value.phase)
    }

    @Test fun `probe tells dns failure, silence and interception apart`() = runBlocking {
        MockPortal().use { portal ->
            val dns = HttpConnectivityProbe(listOf("http://a.invalid/".toHttpUrl(), "http://b.invalid/".toHttpUrl()))
            assertEquals(ProbeResult.DnsFailure, dns.probe(portal.network()))
            val refused = HttpConnectivityProbe(listOf("http://127.0.0.1:1/".toHttpUrl(), "http://127.0.0.1:1/x".toHttpUrl()), 2_000)
            assertEquals(ProbeResult.NoInternet, refused.probe(portal.network()))
            val probe = HttpConnectivityProbe(portal.probeEndpoints)
            assertTrue((probe.probe(portal.network()) as ProbeResult.Captive).entry != null)
            portal.online = true
            assertEquals(ProbeResult.Online, probe.probe(portal.network()))
            val oneSided = HttpConnectivityProbe(listOf(portal.internetUrl("/a"), "http://127.0.0.1:1/".toHttpUrl()))
            assertEquals("one 204 alone is not proof", ProbeResult.NoInternet, oneSided.probe(portal.network()))
        }
    }
}
