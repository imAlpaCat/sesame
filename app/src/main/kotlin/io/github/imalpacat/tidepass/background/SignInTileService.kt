package io.github.imalpacat.tidepass.background

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import io.github.imalpacat.tidepass.R
import io.github.imalpacat.tidepass.TidepassApp
import io.github.imalpacat.tidepass.core.flow.Trigger
import io.github.imalpacat.tidepass.core.state.AuthPhase
import io.github.imalpacat.tidepass.ui.StatusText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class SignInTileService : TileService() {
    private val scope = CoroutineScope(Dispatchers.Main)
    private var updates: Job? = null
    private val container get() = (application as TidepassApp).container

    override fun onStartListening() {
        updates = scope.launch {
            container.engine.state.collect { state ->
                val tile = qsTile ?: return@collect
                val strings = ContextCompat.getContextForLanguage(this@SignInTileService)
                tile.label = strings.getString(R.string.tile_label)
                tile.subtitle = strings.getString(StatusText.short(state.phase))
                tile.state = when {
                    state.phase == AuthPhase.NotConfigured || state.phase == AuthPhase.WifiOff -> Tile.STATE_UNAVAILABLE
                    state.phase.isOnline || state.phase.isWorking -> Tile.STATE_ACTIVE
                    else -> Tile.STATE_INACTIVE
                }
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        updates?.cancel()
    }

    override fun onClick() {
        container.engine.start(Trigger.User)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
