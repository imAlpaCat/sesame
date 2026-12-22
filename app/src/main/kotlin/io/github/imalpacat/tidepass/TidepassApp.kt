package io.github.imalpacat.tidepass

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import io.github.imalpacat.tidepass.background.BackgroundScheduler
import io.github.imalpacat.tidepass.core.flow.AuthenticationCoordinator
import io.github.imalpacat.tidepass.core.flow.NextCheck
import io.github.imalpacat.tidepass.core.flow.Outcome
import io.github.imalpacat.tidepass.core.flow.Trigger
import io.github.imalpacat.tidepass.core.net.HttpConnectivityProbe
import io.github.imalpacat.tidepass.core.portal.InacPortalAdapter
import io.github.imalpacat.tidepass.core.portal.PortalTls
import io.github.imalpacat.tidepass.core.session.Clock
import io.github.imalpacat.tidepass.core.session.SessionEstimator
import io.github.imalpacat.tidepass.core.session.Stamp
import io.github.imalpacat.tidepass.core.state.AuthStateMachine
import io.github.imalpacat.tidepass.data.AppStore
import io.github.imalpacat.tidepass.data.PhoneVault
import io.github.imalpacat.tidepass.diagnostics.Diagnostics
import io.github.imalpacat.tidepass.engine.SignInEngine
import io.github.imalpacat.tidepass.net.WifiMonitor
import io.github.imalpacat.tidepass.net.WifiStatus
import io.github.imalpacat.tidepass.notify.Notifier
import io.github.imalpacat.tidepass.sms.VerificationCodes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class TidepassApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.begin()
    }
}

/** Wires the app together by hand; the graph is small enough to read in one screen. */
class AppContainer(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val clock = Clock {
        Stamp(
            wallMillis = System.currentTimeMillis(),
            elapsedMillis = SystemClock.elapsedRealtime(),
            bootCount = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        )
    }
    val store = AppStore(context)
    val vault = PhoneVault()
    val diagnostics = Diagnostics()
    val codes = VerificationCodes(context, diagnostics) { store.current().codeAccess }
    val scheduler = BackgroundScheduler(context)
    val notifier = Notifier(context)
    private val tls = PortalTls()
    private val machine = AuthStateMachine()
    val engine = SignInEngine(
        scope,
        store,
        vault,
        WifiMonitor(context),
        machine,
        AuthenticationCoordinator(
            machine,
            HttpConnectivityProbe(),
            tls,
            listOf(InacPortalAdapter(tls)),
            store,
            clock,
            codes,
            diagnostics
        ),
        holdAwake = scheduler::holdAwake,
        onFinished = ::afterRun
    )

    /** False while no screen is visible; decides between showing a sheet and posting a notification. */
    @Volatile var inForeground = false

    fun begin() {
        notifier.createChannels()
        restoreBackgroundWork()
        scope.launch {
            // Signed in or gone: from here on a fresh watch cannot fire at once.
            engine.wifi.map(::flaggedCaptive).distinctUntilChanged().drop(1).filter { !it }.collect {
                val data = store.current()
                if (data.onboarded && data.automatic) scheduler.armNetworkWatch()
            }
        }
        scope.launch {
            codes.pendingConsent.filterNotNull().collect { if (!inForeground) notifier.codeArrived() }
        }
    }

    private suspend fun afterRun(trigger: Trigger, outcome: Outcome) {
        diagnostics.note("run", "$trigger, ${outcome.javaClass.simpleName}")
        val data = store.current()
        if (!data.onboarded) return
        notifier.onOutcome(outcome, data.notifySuccess, inForeground)
        if (!data.automatic) return
        val remaining = SessionEstimator.remainingMillis(data.ledger.session, clock.now())
        scheduler.apply(NextCheck.after(outcome, remaining, flaggedCaptive(engine.wifi.value)))
    }

    private fun flaggedCaptive(status: WifiStatus?) = (status as? WifiStatus.Connected)?.captive == true

    fun restoreBackgroundWork() {
        scope.launch {
            val data = store.current()
            if (data.onboarded && data.automatic) {
                scheduler.enable(SessionEstimator.remainingMillis(data.ledger.session, clock.now()))
            } else {
                scheduler.disable()
            }
        }
    }
}
