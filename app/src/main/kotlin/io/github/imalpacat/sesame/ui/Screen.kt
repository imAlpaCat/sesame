package io.github.imalpacat.sesame.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import io.github.imalpacat.sesame.ui.room.Gaze

enum class Screen(val gaze: Gaze) {
    Home(Gaze.Door),
    Settings(Gaze.Wall),
    Background(Gaze.Wall),
    History(Gaze.Floor),
    Diagnostics(Gaze.Wall),
    Privacy(Gaze.Wall)
}

/** Looking up or down moves everything the other way, words and door alike. Same direction: a plain cross-fade. */
fun turn(from: Screen, to: Screen): ContentTransform {
    val up = height(from) - height(to)
    val easing = CubicBezierEasing(0.3f, 0.05f, 0.1f, 1f)
    return (fadeIn(tween(380, 140)) + slideInVertically(tween(560, easing = easing)) { it * up / 5 }) togetherWith
        (fadeOut(tween(220)) + slideOutVertically(tween(560, easing = easing)) { -it * up / 3 })
}

private fun height(screen: Screen) = when (screen.gaze) {
    Gaze.Wall -> 1
    Gaze.Door -> 0
    Gaze.Floor -> -1
}
