package io.github.imalpacat.tidepass.ui

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * The session as a tide: high water right after signing in, ebbing over 24 hours. It moves only while the
 * app is actually doing something, so motion always means work in progress.
 */
@Composable
fun TideGauge(level: Float, moving: Boolean, description: String?, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(level.coerceIn(0.04f, 1f), spring(dampingRatio = 0.8f, stiffness = 60f), label = "level")
    val reducedMotion = Settings.Global.getFloat(LocalContext.current.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    val phase = if (moving && !reducedMotion) drift() else remember { mutableFloatStateOf(0.15f) }
    val water = MaterialTheme.tide.water
    val deep = MaterialTheme.tide.waterDeep
    Canvas(modifier.semantics { description?.let { contentDescription = it } }) {
        // Squeezed to a sliver, waves would only look like a glitch.
        if (size.height < 32.dp.toPx()) return@Canvas
        val calm = 5.dp.toPx()
        drawPath(wave(shown, phase.value, calm * 1.6f, 0.8f, 0.35f), water)
        drawPath(wave(shown - 0.07f, phase.value, calm, 1.1f, 0f), deep)
    }
}

@Composable
private fun drift(): State<Float> = rememberInfiniteTransition(label = "tide")
    .animateFloat(0f, 1f, infiniteRepeatable(tween(3_200, easing = LinearEasing)), label = "drift")

private fun DrawScope.wave(level: Float, phase: Float, height: Float, cycles: Float, offset: Float): Path {
    val surface = size.height * (1f - level.coerceAtLeast(0.02f)) + height
    return Path().apply {
        moveTo(0f, size.height)
        var x = 0f
        while (x <= size.width) {
            val angle = 2 * PI * (cycles * x / size.width + phase + offset)
            lineTo(x, surface + height * sin(angle).toFloat())
            x += 6f
        }
        lineTo(size.width, size.height)
        close()
    }
}
