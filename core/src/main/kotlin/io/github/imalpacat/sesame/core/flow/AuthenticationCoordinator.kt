package io.github.imalpacat.sesame.core.flow

import io.github.imalpacat.sesame.core.net.BoundNetwork
import io.github.imalpacat.sesame.core.net.ConnectivityProbe
import io.github.imalpacat.sesame.core.net.PortalEntry
import io.github.imalpacat.sesame.core.net.ProbeResult
import io.github.imalpacat.sesame.core.portal.PortalAdapter
import io.github.imalpacat.sesame.core.portal.PortalException
import io.github.imalpacat.sesame.core.portal.PortalIdentity
import io.github.imalpacat.sesame.core.portal.PortalSession
import io.github.imalpacat.sesame.core.portal.PortalTls
import io.github.imalpacat.sesame.core.portal.PortalTrust
import io.github.imalpacat.sesame.core.portal.SubmitResult
import io.github.imalpacat.sesame.core.session.Clock
import io.github.imalpacat.sesame.core.session.SessionRecord
import io.github.imalpacat.sesame.core.sms.GuestCode
import io.github.imalpacat.sesame.core.sms.GuestCodeParser
import io.github.imalpacat.sesame.core.state.AuthPhase
import io.github.imalpacat.sesame.core.state.AuthState
import io.github.imalpacat.sesame.core.state.AuthStateMachine
import io.github.imalpacat.sesame.core.state.Problem
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex

/** Everything the user has configured that a run needs. */
public data class GuestProfile(
    val phone: String?,
    /** Null until the user has confirmed the sign-in page once. */
    val trust: PortalTrust?,
    val automatic: Boolean,
    /**
     * Whether this connection is known to be the guest network. When it is online but unknown, it is simply
     * some other Wi-Fi, and calling it "signed in" would be a lie.
     */
    val knownGuestNetwork: Boolean
)

public enum class Trigger { User, Automatic }

public sealed interface Outcome {
    public data object AlreadyOnline : Outcome
    public data object SignedIn : Outcome

    /** Online, and not known to be the guest network. Nothing to do. */
    public data object OtherNetwork : Outcome
    public data class NeedsApproval(val identity: PortalIdentity, val trust: PortalTrust) : Outcome
    public data class Stopped(val problem: Problem) : Outcome
    public data object NetworkLost : Outcome

    /** Another run holds the lock. */
    public data object Busy : Outcome
}

public fun interface FlowLog {
    /** [detail] must already be free of user data. */
    public fun note(step: String, detail: String)
}

/**
 * Runs one sign-in from "is this network already open?" to "yes, now it is".
 *
 * Single flight: a second caller gets [Outcome.Busy] at once. The whole run is tied to one connection and is
 * cancelled the moment that connection goes away.
 */
public class AuthenticationCoordinator(
    private val machine: AuthStateMachine,
    private val probe: ConnectivityProbe,
    private val tls: PortalTls,
    private val adapters: List<PortalAdapter>,
    private val ledger: LedgerStore,
    private val clock: Clock,
    private val codeSource: CodeSource,
    private val log: FlowLog = FlowLog { _, _ -> },
    private val timing: Timing = Timing()
) {
    public data class Timing(
        val codeWaitAutomatic: Long = 3 * 60_000L,
        val codeWaitUser: Long = 6 * 60_000L,
        val onlineChecks: List<Long> = listOf(400, 1_000, 2_000, 3_000, 4_000, 5_000, 5_000, 5_000)
    )

    private class NetworkLost : CancellationException("Network lost")

    private val lock = Mutex()

    public suspend fun run(network: BoundNetwork, profile: GuestProfile, trigger: Trigger): Outcome {
        if (!lock.tryLock()) return Outcome.Busy
        return try {
            whileConnected(network) { execute(network, profile, trigger) }
        } catch (_: NetworkLost) {
            log.note("network", "lost during run")
            machine.moveTo(AuthState(AuthPhase.NetworkChanged))
            Outcome.NetworkLost
        } catch (e: CancellationException) {
            machine.moveTo(AuthState(AuthPhase.Connected))
            throw e
        } catch (e: PortalException) {
            log.note("stopped", listOfNotNull(e.problem.name, e.cause?.javaClass?.simpleName).joinToString(" / "))
            stop(e.problem, e.portalMessage)
        } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
            log.note("defect", "${e.javaClass.simpleName} at ${e.stackTrace.firstOrNull()?.let { "${it.fileName}:${it.lineNumber}" }}")
            stop(Problem.Unexpected)
        } finally {
            lock.unlock()
        }
    }

    private suspend fun <T> whileConnected(network: BoundNetwork, block: suspend () -> T): T = coroutineScope {
        val work = async { block() }
        val watch = launch {
            network.awaitLost()
            work.cancel(NetworkLost())
        }
        try {
            work.await()
        } finally {
            watch.cancel()
        }
    }

    private suspend fun execute(network: BoundNetwork, profile: GuestProfile, trigger: Trigger): Outcome {
        enter(AuthPhase.CheckingNetwork)
        return when (val result = probe.probe(network)) {
            ProbeResult.Online -> if (profile.knownGuestNetwork) alreadyOnline(network) else otherNetwork()
            is ProbeResult.Captive -> onCaptive(network, result.entry, profile, trigger)
            ProbeResult.DnsFailure -> stop(if (network.isBlockedByVpn()) Problem.BlockedByVpn else Problem.DnsFailure)
            ProbeResult.NoInternet -> stop(if (network.isBlockedByVpn()) Problem.BlockedByVpn else Problem.NoInternet)
        }
    }

    private suspend fun onCaptive(network: BoundNetwork, entry: PortalEntry?, profile: GuestProfile, trigger: Trigger): Outcome {
        log.note("captive", entry?.shape ?: "no redirect")
        // The system only re-validates when prompted, so an expired session would otherwise go unnoticed.
        network.reportConnectivity(false)
        val adapter = adapters.firstOrNull { entry != null && it.recognises(entry) }
        // Some café asking for a sign-in says nothing about the guest session.
        if (profile.knownGuestNetwork || adapter != null) {
            if (ledger.read().session != null) enter(AuthPhase.Expired)
            ledger.update { it.copy(session = null) }
        }
        enter(AuthPhase.SignInRequired)

        val phone = profile.phone ?: return stop(Problem.PhoneMissing)
        if (trigger == Trigger.Automatic && !profile.automatic) {
            return Outcome.Stopped(Problem.AutomationOff)
        }

        enter(AuthPhase.DiscoveringPortal)
        if (entry == null || adapter == null) return stop(Problem.PortalUnsupported)
        val trust = profile.trust ?: return askForApproval(network, entry)

        enter(AuthPhase.PreparingForm)
        val portal = adapter.open(network, entry, trust)
        return signIn(network, portal, phone, trigger)
    }

    private fun otherNetwork(): Outcome {
        enter(AuthPhase.OpenNetwork)
        return Outcome.OtherNetwork
    }

    private suspend fun alreadyOnline(network: BoundNetwork): Outcome {
        network.reportConnectivity(true)
        val now = clock.now()
        ledger.update { current ->
            current.copy(session = current.session ?: SessionRecord(now, exactStart = false), pendingRequest = null, unresolved = false)
        }
        enter(AuthPhase.SessionValid)
        return Outcome.AlreadyOnline
    }

    /** Shows the user who is behind the portal. Nothing personal has been sent at this point. */
    private suspend fun askForApproval(network: BoundNetwork, entry: PortalEntry): Outcome {
        val identity = try {
            tls.inspect(network, entry.url.host, entry.url.port)
        } catch (e: IOException) {
            throw PortalException(Problem.PortalUnreachable, cause = e)
        }
        enter(AuthPhase.AwaitingPortalApproval)
        return Outcome.NeedsApproval(identity, identity.toTrust(entry.url.host))
    }

    private suspend fun signIn(network: BoundNetwork, portal: PortalSession, phone: String, trigger: Trigger): Outcome {
        val automatic = trigger == Trigger.Automatic
        val decision = RequestPolicy.decide(ledger.read(), clock.now(), automatic)
        if (decision is RequestPolicy.Decision.Wait) {
            machine.moveTo(AuthState(AuthPhase.CoolingDown, Problem.RateLimited, retryAfterMillis = decision.millis))
            return Outcome.Stopped(Problem.RateLimited)
        }
        // Armed before the request goes out: a text can arrive within a second.
        codeSource.open(GuestCodeParser(phone.takeLast(4))).use { listener ->
            val patience = if (automatic) timing.codeWaitAutomatic else timing.codeWaitUser
            var early: GuestCode? = null
            if (decision is RequestPolicy.Decision.UsePending) {
                log.note("code", "waiting for the message already requested")
                enter(AuthPhase.AwaitingCode)
                early = nextCode(listener, minOf(patience, decision.millis))
                if (early == null && !decision.thenAsk) throw heardNothing()
            }
            if (early == null) requestCode(portal, phone, automatic)
            submitUntilAccepted(portal, phone, listener, patience, early)
        }
        return confirmOnline(network)
    }

    private suspend fun requestCode(portal: PortalSession, phone: String, automatic: Boolean) {
        enter(AuthPhase.RequestingCode)
        // Recorded first. If we die mid-request we must assume the message was sent.
        val before = ledger.read()
        ledger.update { RequestPolicy.recordRequest(it, clock.now(), automatic) }
        try {
            portal.requestCode(phone)
        } catch (e: PortalException) {
            when {
                e.neverSent -> ledger.update {
                    it.copy(
                        codeRequests = before.codeRequests,
                        pendingRequest = before.pendingRequest,
                        unresolved = before.unresolved,
                        heardOut = before.heardOut
                    )
                }

                e.problem == Problem.PortalRejectedPhone -> ledger.update { it.copy(pendingRequest = null) }
            }
            throw e
        }
        log.note("code", "requested")
    }

    private suspend fun heardNothing(): PortalException {
        ledger.update { it.copy(heardOut = true) }
        return PortalException(Problem.CodeTimeout)
    }

    /** [early] is a code that came in before we got here. */
    private suspend fun submitUntilAccepted(portal: PortalSession, phone: String, listener: CodeListener, wait: Long, early: GuestCode?) {
        var problem: Problem? = null
        var ready = early
        val tried = mutableSetOf<String>()
        while (tried.size < MAX_CODES) {
            machine.moveTo(AuthState(AuthPhase.AwaitingCode, problem))
            val code = ready ?: nextCode(listener, wait) ?: throw heardNothing()
            ready = null
            // The same message can arrive through two channels; never submit one code twice.
            if (!tried.add(code.value)) continue
            enter(AuthPhase.VerifyingCode)
            enter(AuthPhase.Submitting)
            when (val result = portal.submit(phone, code)) {
                is SubmitResult.Accepted -> {
                    // Used up, whatever the network says next.
                    ledger.update { it.copy(pendingRequest = null) }
                    log.note("submit", result.trace)
                    return
                }

                SubmitResult.CodeRejected -> {
                    log.note("submit", "code rejected")
                    problem = Problem.CodeRejected
                }
            }
        }
        throw PortalException(Problem.CodeRejected)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun nextCode(listener: CodeListener, wait: Long): GuestCode? = select {
        listener.codes.onReceiveCatching { it.getOrNull() }
        onTimeout(wait) { null }
    }

    /** The only place that may declare success, and only on evidence from the guest network itself. */
    private suspend fun confirmOnline(network: BoundNetwork): Outcome {
        enter(AuthPhase.VerifyingInternet)
        for (pause in timing.onlineChecks) {
            delay(pause)
            if (probe.probe(network) == ProbeResult.Online) {
                network.reportConnectivity(true)
                ledger.update {
                    it.copy(session = SessionRecord(clock.now(), exactStart = true), pendingRequest = null, unresolved = false)
                }
                log.note("online", "confirmed on the guest network")
                enter(AuthPhase.Authenticated)
                return Outcome.SignedIn
            }
        }
        return stop(Problem.StillOffline)
    }

    private fun enter(phase: AuthPhase) = machine.moveTo(AuthState(phase))

    private fun stop(problem: Problem, message: String? = null): Outcome {
        val phase = when (problem) {
            Problem.CertificateMismatch -> AuthPhase.CertificateMismatch
            Problem.PortalUnreachable, Problem.NoInternet, Problem.DnsFailure, Problem.BlockedByVpn -> AuthPhase.PortalUnavailable
            Problem.RateLimited -> AuthPhase.CoolingDown
            Problem.NoTargetNetwork -> AuthPhase.WaitingForNetwork
            else -> AuthPhase.ActionRequired
        }
        machine.moveTo(AuthState(phase, problem, message))
        return Outcome.Stopped(problem)
    }

    private companion object {
        const val MAX_CODES = 3
    }
}
