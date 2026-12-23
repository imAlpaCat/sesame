package io.github.imalpacat.sesame.background

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import io.github.imalpacat.sesame.SesameApp
import io.github.imalpacat.sesame.notify.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Exists while a run is in progress and ends with it. Does nothing itself. */
class SignInService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as SesameApp).container
        ServiceCompat.startForeground(
            this,
            Notifier.PROGRESS_ID,
            container.notifier.progress(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0
        )
        scope.launch {
            container.engine.joinCurrent()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /** Three minutes are over. The run goes on without us. */
    override fun onTimeout(startId: Int) = stopSelf()

    override fun onDestroy() = scope.cancel()

    override fun onBind(intent: Intent?): IBinder? = null
}
