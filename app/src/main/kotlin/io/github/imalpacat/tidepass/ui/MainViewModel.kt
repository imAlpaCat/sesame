package io.github.imalpacat.tidepass.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.imalpacat.tidepass.AppContainer
import io.github.imalpacat.tidepass.core.flow.Outcome
import io.github.imalpacat.tidepass.core.flow.Trigger
import io.github.imalpacat.tidepass.core.portal.PortalTrust
import io.github.imalpacat.tidepass.core.privacy.PhoneNumbers
import io.github.imalpacat.tidepass.core.privacy.Redactor
import io.github.imalpacat.tidepass.core.session.SessionEstimator
import io.github.imalpacat.tidepass.core.session.SessionRecord
import io.github.imalpacat.tidepass.core.state.AuthState
import io.github.imalpacat.tidepass.data.AppData
import io.github.imalpacat.tidepass.data.CodeAccess
import io.github.imalpacat.tidepass.data.HistoryEntry
import io.github.imalpacat.tidepass.data.ThemeChoice
import io.github.imalpacat.tidepass.diagnostics.DiagnosticLine
import io.github.imalpacat.tidepass.engine.SignInEngine
import io.github.imalpacat.tidepass.net.WifiStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Everything any screen shows. Immutable; replaced as a whole. */
data class UiState(
    val auth: AuthState,
    val onboarded: Boolean,
    val networkName: String?,
    val session: SessionRecord?,
    val sessionRemainingMillis: Long?,
    val automatic: Boolean,
    val approval: Approval?,
    val maskedPhone: String?,
    val codeAccess: CodeAccess,
    val theme: ThemeChoice,
    val notifySuccess: Boolean,
    val trust: PortalTrust?,
    val history: List<HistoryEntry>,
    val wifi: WifiSummary,
    val knownGuestNetwork: Boolean?
)

enum class WifiSummary { Off, Disconnected, Captive, Validated, Pending }

data class Approval(val domain: String?, val issuer: String, val fingerprint: String, val trust: PortalTrust)

class MainViewModel(private val container: AppContainer) : ViewModel() {
    private val engine = container.engine
    private val store = container.store

    /** Null until settings have been read, while the splash screen is still up. */
    val state: StateFlow<UiState?> =
        combine(engine.state, store.data, engine.pendingApproval, engine.wifi, minuteTicks()) { auth, data, approval, wifi, _ ->
            present(auth, data, approval, wifi)
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val diagnostics: StateFlow<List<DiagnosticLine>> = container.diagnostics.lines
    val consentSheet: StateFlow<Intent?> = container.codes.pendingConsent

    private fun present(auth: AuthState, data: AppData, approval: Outcome.NeedsApproval?, wifi: WifiStatus?): UiState {
        val connected = wifi as? WifiStatus.Connected
        return UiState(
            auth = auth,
            onboarded = data.onboarded,
            networkName = data.networkName,
            session = data.ledger.session,
            sessionRemainingMillis = SessionEstimator.remainingMillis(data.ledger.session, container.clock.now()),
            automatic = data.automatic,
            approval = approval?.let {
                Approval((it.trust as? PortalTrust.OperatorDomain)?.name, it.identity.issuer, it.identity.sha256, it.trust)
            },
            maskedPhone = data.sealedPhone?.let(container.vault::open)?.let(Redactor::maskPhone),
            codeAccess = data.codeAccess,
            theme = data.theme,
            notifySuccess = data.notifySuccess,
            trust = data.trust,
            history = data.history,
            wifi = when {
                wifi is WifiStatus.Off -> WifiSummary.Off
                connected == null -> WifiSummary.Disconnected
                connected.captive -> WifiSummary.Captive
                connected.validated -> WifiSummary.Validated
                else -> WifiSummary.Pending
            },
            knownGuestNetwork = connected?.let { SignInEngine.isGuestNetwork(it, data) }
        )
    }

    fun signIn() {
        engine.start(Trigger.User)
    }

    fun stop() = engine.stop()
    fun approve(trust: PortalTrust) = engine.approve(trust)
    fun decline() = engine.declineApproval()
    fun enterCode(text: String): Boolean = container.codes.enterManually(text)
    fun consentShown() = container.codes.onConsentShown()
    fun consentGranted(message: String) = container.codes.onConsentGranted(message)

    /** Coming back to the app is a good moment to look again, unless something is already happening. */
    fun onVisible() {
        container.notifier.clear()
        viewModelScope.launch {
            if (store.current().onboarded && !engine.state.value.phase.isWorking && engine.pendingApproval.value == null) {
                engine.start(Trigger.Automatic)
            }
        }
    }

    /** Returns false when the number is not usable. */
    fun savePhone(input: String): Boolean {
        val phone = PhoneNumbers.normalize(input) ?: return false
        viewModelScope.launch { store.edit { it.copy(sealedPhone = container.vault.seal(phone)) } }
        return true
    }

    fun finishOnboarding() {
        viewModelScope.launch {
            store.edit { it.copy(onboarded = true) }
            container.restoreBackgroundWork()
            signIn()
        }
    }

    fun setAutomatic(on: Boolean) = edit(refreshBackground = true) { it.copy(automatic = on) }
    fun setCodeAccess(access: CodeAccess) = edit { it.copy(codeAccess = access) }
    fun setTheme(theme: ThemeChoice) = edit { it.copy(theme = theme) }
    fun setNotifySuccess(on: Boolean) = edit { it.copy(notifySuccess = on) }
    fun setNetworkName(name: String) = edit { it.copy(networkName = name.trim().ifEmpty { null }) }
    fun forgetPortal() = edit { it.copy(trust = null) }
    fun reconfirmPortal() {
        viewModelScope.launch {
            store.edit { it.copy(trust = null) }
            signIn()
        }
    }

    fun erase() {
        viewModelScope.launch {
            engine.reset()
            container.diagnostics.clear()
            container.restoreBackgroundWork()
        }
    }

    private fun edit(refreshBackground: Boolean = false, change: (AppData) -> AppData) {
        viewModelScope.launch {
            store.edit(change)
            if (refreshBackground) container.restoreBackgroundWork()
        }
    }

    private fun minuteTicks(): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(60_000)
        }
    }
}
