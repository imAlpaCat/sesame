package io.github.imalpacat.tidepass.background

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.imalpacat.tidepass.TidepassApp
import io.github.imalpacat.tidepass.core.flow.NextCheck
import io.github.imalpacat.tidepass.core.flow.Trigger
import java.util.concurrent.TimeUnit

/**
 * Wakes the app when it is needed and at no other time.
 *
 * 1. The system tells us when a captive Wi-Fi appears, even if our process is gone ([armNetworkWatch]).
 * 2. One check is planned for the moment the session should end ([apply]).
 * 3. A sparse periodic check covers whatever the first two missed.
 */
class BackgroundScheduler(private val context: Context) {
    private val work get() = WorkManager.getInstance(context)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    /** Safe to repeat: whatever is already planned, or running right now, stays as it is. */
    fun enable(sessionRemainingMillis: Long?) {
        armNetworkWatch()
        // Switching automatic sign-in off dropped this check, so switching it on has to bring it back.
        NextCheck.whenSessionEnds(sessionRemainingMillis)?.let { check(it, ExistingWorkPolicy.KEEP) }
        work.enqueueUniquePeriodicWork(
            PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SignInWorker>(2, TimeUnit.HOURS)
                .setInitialDelay(2, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
        )
    }

    fun disable() {
        disarmNetworkWatch()
        work.cancelUniqueWork(PERIODIC)
        work.cancelUniqueWork(NEXT)
    }

    /** An expedited job that lasts as long as the run in progress, so the process stays awake and unfrozen. */
    fun holdAwake() {
        work.enqueueUniqueWork(
            HOLD,
            // An older one may be on its way out; it only waits, so replacing it costs nothing.
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<HoldAwakeWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
        )
    }

    fun apply(next: NextCheck) {
        if (next.watch) armNetworkWatch()
        val delay = next.delayMillis
        if (delay == null) work.cancelUniqueWork(NEXT) else check(delay, ExistingWorkPolicy.REPLACE)
    }

    private fun check(delayMillis: Long, policy: ExistingWorkPolicy) {
        work.enqueueUniqueWork(
            NEXT,
            policy,
            OneTimeWorkRequestBuilder<SignInWorker>().setInitialDelay(delayMillis, TimeUnit.MILLISECONDS).build()
        )
    }

    /**
     * One-shot by design of the platform: the request is dropped once it has been delivered. The drop happens
     * five seconds *after* delivery and goes by PendingIntent, so a watch set again in between would be taken
     * down with it. Every watch therefore uses another slot than the ones before it.
     */
    @Synchronized
    fun armNetworkWatch() {
        disarmNetworkWatch()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
            .build()
        connectivity.registerNetworkCallback(request, watchIntent(nextSlot))
        nextSlot = (nextSlot + 1) % SLOTS
    }

    /** Starts from the clock, because a restarted process does not know which slot was used last. */
    private var nextSlot = (SystemClock.elapsedRealtime() / 1_000 % SLOTS).toInt()

    private fun disarmNetworkWatch() = repeat(SLOTS) { slot ->
        try {
            connectivity.unregisterNetworkCallback(watchIntent(slot))
        } catch (_: IllegalArgumentException) {
            // Was not registered.
        }
    }

    private fun watchIntent(slot: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        slot,
        Intent(context, NetworkReceiver::class.java),
        // The system fills in which network it is about.
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
    )

    companion object {
        internal const val NEXT = "next-check"
        private const val PERIODIC = "periodic-check"
        private const val HOLD = "sign-in"
        private const val SLOTS = 16
    }
}

/** A planned check. */
class SignInWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as TidepassApp).container
        if (container.store.current().onboarded) container.engine.start(Trigger.Automatic).join()
        return Result.success()
    }
}

class HoldAwakeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as TidepassApp).container.engine.joinOrRecover()
        return Result.success()
    }
}

/** A captive Wi-Fi has appeared while the app may not have been running. */
class NetworkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as TidepassApp).container.engine.start(Trigger.Automatic)
    }
}

/** Network watches do not survive a reboot or an update. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        (context.applicationContext as TidepassApp).container.restoreBackgroundWork()
    }
}
