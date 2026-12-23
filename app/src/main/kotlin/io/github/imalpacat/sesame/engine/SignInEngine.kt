package io.github.imalpacat.sesame.engine

import android.os.SystemClock
import io.github.imalpacat.sesame.core.flow.AuthenticationCoordinator
import io.github.imalpacat.sesame.core.flow.GuestProfile
import io.github.imalpacat.sesame.core.flow.Outcome
import io.github.imalpacat.sesame.core.flow.Trigger
import io.github.imalpacat.sesame.core.portal.PortalTrust
import io.github.imalpacat.sesame.core.state.AuthPhase
import io.github.imalpacat.sesame.core.state.AuthState
import io.github.imalpacat.sesame.core.state.AuthStateMachine
import io.github.imalpacat.sesame.core.state.Problem
import io.github.imalpacat.sesame.data.AppData
import io.github.imalpacat.sesame.data.AppStore
import io.github.imalpacat.sesame.data.HistoryEntry
import io.github.imalpacat.sesame.data.HistoryKind
import io.github.imalpacat.sesame.data.PhoneVault
import io.github.imalpacat.sesame.net.NetworkFingerprint
import io.github.imalpacat.sesame.net.WifiMonitor
import io.github.imalpacat.sesame.net.WifiStatus
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The one place that starts and stops sign-in runs, whoever asks: the home screen, the tile, a network
 * callback or a scheduled check. Lives as long as the process.
 */
class SignInEngine(
    private val scope: CoroutineScope,
    private val store: AppStore,
    private val vault: PhoneVault,
    private val monitor: WifiMonitor,
    private val machine: AuthStateMachine,
    private val coordinator: AuthenticationCoordinator,
    /** Called when a run begins. Holds the process awake, whoever started it and wherever the user goes next. */
    private val holdAwake: () -> Unit,
    /** Awaited as the last step of every run, so follow-ups are planned before the process may be frozen again. */
    private val onFinished: suspend (Trigger, Outcome) -> Unit
) {
    val state: StateFlow<AuthState> = machine.state
    val wifi: StateFlow<WifiStatus?> = monitor.status.stateIn(scope, SharingStarted.Eagerly, null)

    private val approval = MutableStateFlow<Outcome.NeedsApproval?>(null)
    val pendingApproval: StateFlow<Outcome.NeedsApproval?> = approval.asStateFlow()

    /** The connection [approval] is about. */
    private var approvalNetwork: Long? = null

    private val runLock = Any()
    private var current: Deferred<Outcome>? = null

    init {
        scope.launch { followWifi() }
    }

    /** Joins the run in progress, or starts one. */
    fun start(trigger: Trigger): Deferred<Outcome> = synchronized(runLock) {
        current?.takeIf { it.isActive } ?: scope.async { runOnce(trigger) }.also {
            current = it
            holdAwake()
        }
    }

    /** For the job that keeps us awake: waits for this process's run, or redoes one that died with its process. */
    suspend fun joinOrRecover() {
        val run = synchronized(runLock) { current } ?: start(Trigger.Automatic)
        run.join()
    }

    /** Returns when no run is in progress. */
    suspend fun joinCurrent() {
        synchronized(runLock) { current }?.join()
    }

    fun stop() {
        synchronized(runLock) { current }?.cancel()
    }

    fun approve(trust: PortalTrust) {
        scope.launch {
            // A run that began before the answer would only ask again.
            synchronized(runLock) { current }?.cancelAndJoin()
            approval.value = null
            store.edit { it.copy(trust = trust) }
            start(Trigger.User)
        }
    }

    fun declineApproval() {
        approval.value = null
        machine.moveTo(AuthState(AuthPhase.ActionRequired, Problem.PortalDeclined))
    }

    suspend fun reset() {
        synchronized(runLock) { current }?.cancelAndJoin()
        approval.value = null
        store.erasePersonalData()
        vault.destroyKey()
        machine.moveTo(AuthState(AuthPhase.NotConfigured))
    }

    private suspend fun runOnce(trigger: Trigger): Outcome {
        val began = SystemClock.elapsedRealtime()
        val status = withTimeoutOrNull(SETTLE_MILLIS) { wifi.first { it is WifiStatus.Connected } } as? WifiStatus.Connected
        val data = store.current()
        if (status == null || data.sealedPhone == null) {
            machine.moveTo(AuthState(restingPhase(wifi.value, data)))
            return Outcome.Stopped(if (data.sealedPhone == null) Problem.PhoneMissing else Problem.NoTargetNetwork).also { onFinished(trigger, it) }
        }
        val before = data.ledger.session
        val lastRequestBefore = data.ledger.codeRequests.lastOrNull()
        val outcome = coordinator.run(monitor.bind(status), profileFor(status, data), trigger)
        if (outcome is Outcome.NeedsApproval) {
            approvalNetwork = status.id
            approval.value = outcome
        }
        if (provesGuestNetwork(outcome)) rememberNetwork(status)
        val automatic = trigger == Trigger.Automatic
        val after = store.current().ledger
        if (before != null && after.session != before && outcome != Outcome.AlreadyOnline) record(HistoryKind.Expired, automatic)
        if (after.codeRequests.lastOrNull() != lastRequestBefore) record(HistoryKind.CodeRequested, automatic)
        when (outcome) {
            Outcome.SignedIn -> record(HistoryKind.SignedIn, automatic, seconds = ((SystemClock.elapsedRealtime() - began + 500) / 1000).toInt())
            Outcome.AlreadyOnline -> if (before == null) record(HistoryKind.FoundOnline, automatic)
            is Outcome.Stopped -> if (outcome.problem != Problem.AutomationOff) record(HistoryKind.Failed, automatic, outcome.problem)
            else -> Unit
        }
        onFinished(trigger, outcome)
        return outcome
    }

    private suspend fun record(kind: HistoryKind, automatic: Boolean, problem: Problem? = null, seconds: Int? = null) =
        store.addHistory(HistoryEntry(System.currentTimeMillis(), kind, automatic, problem, seconds))

    /** These can only happen after the approved portal has answered on this very connection. */
    private fun provesGuestNetwork(outcome: Outcome) =
        outcome == Outcome.SignedIn || (outcome is Outcome.Stopped && outcome.problem in afterPortalAnswered)

    private fun profileFor(status: WifiStatus.Connected, data: AppData) = GuestProfile(
        phone = data.sealedPhone?.let(vault::open),
        trust = data.trust,
        automatic = data.automatic,
        knownGuestNetwork = isGuestNetwork(status, data)
    )

    private suspend fun rememberNetwork(status: WifiStatus.Connected) = store.edit { data ->
        val salt = data.fingerprintSalt ?: UUID.randomUUID().toString()
        val print = NetworkFingerprint.of(status.attributes, salt)
        data.copy(
            fingerprintSalt = salt,
            knownNetworks = (listOfNotNull(print) + data.knownNetworks).distinct().take(MAX_NETWORKS)
        )
    }

    /** React to connections while the process is alive. When it is not, NetworkReceiver does this job. */
    private suspend fun followWifi() {
        var seen: Pair<Long, Boolean>? = null
        wifi.collect { status ->
            if (status == null) return@collect
            val connected = status as? WifiStatus.Connected
            val key = connected?.let { it.id to it.captive }
            if (key == seen && connected != null) return@collect
            seen = key
            // The question on screen is still about this very connection.
            if (approval.value != null && connected?.id == approvalNetwork) return@collect
            val data = store.current()
            if (!restUnlessRunning(status, data)) return@collect
            approval.value = null
            if (connected != null && data.onboarded) start(Trigger.Automatic)
        }
    }

    private fun restUnlessRunning(status: WifiStatus?, data: AppData): Boolean = synchronized(runLock) {
        if (current?.isActive == true) return false
        machine.moveTo(AuthState(restingPhase(status, data)))
        true
    }

    private fun restingPhase(status: WifiStatus?, data: AppData): AuthPhase = when {
        data.sealedPhone == null -> AuthPhase.NotConfigured
        status is WifiStatus.Off -> AuthPhase.WifiOff
        status is WifiStatus.Connected -> AuthPhase.Connected
        else -> AuthPhase.WaitingForNetwork
    }

    companion object {
        private const val SETTLE_MILLIS = 3_000L
        private const val MAX_NETWORKS = 8
        private val afterPortalAnswered = setOf(
            Problem.CodeTimeout,
            Problem.CodeRejected,
            Problem.StillOffline,
            Problem.RateLimited,
            Problem.PortalRejectedPhone
        )

        fun isGuestNetwork(status: WifiStatus.Connected, data: AppData): Boolean {
            val print = data.fingerprintSalt?.let { NetworkFingerprint.of(status.attributes, it) }
            return print != null && print in data.knownNetworks
        }
    }
}
