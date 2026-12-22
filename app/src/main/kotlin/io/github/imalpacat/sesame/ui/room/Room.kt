package io.github.imalpacat.sesame.ui.room

import android.content.Context
import android.graphics.SurfaceTexture
import android.provider.Settings
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.imalpacat.sesame.ui.archPath
import io.github.imalpacat.sesame.ui.daylight
import io.github.imalpacat.sesame.ui.room
import kotlinx.serialization.json.Json

/** Where the person in the room is looking. Settings are on the wall above the door, records on the floor in front of it. */
enum class Gaze { Door, Wall, Floor }

/** How the door stands. 0 is shut, 1 wide open. */
data class Doorway(val open: Float = 0f, val pace: Float = 30f, val breathing: Boolean = false, val glow: Float = 1f, val warning: Boolean = false)

/** The free space a screen leaves for the door, as fractions of the height. */
data class Slot(val top: Float, val bottom: Float, val wide: Boolean = false)

/** Lets the screen in front say how the door stands and where there is room for it. */
@Stable
class RoomState {
    var door by mutableStateOf(Doorway())
    var slot by mutableStateOf<Slot?>(null)
}

val LocalRoom = staticCompositionLocalOf<RoomState> { error("Room missing") }

/** The one picture behind every screen. Decorative: whatever it shows, the screen also says in words. */
@Composable
fun Room(gaze: Gaze, modifier: Modifier = Modifier, still: Boolean = animationsOff(), content: @Composable BoxScope.() -> Unit) {
    val room = remember { RoomState() }
    val context = LocalContext.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    var visible by remember { mutableStateOf(true) }
    var drawable by remember { mutableStateOf(true) }
    LifecycleStartEffect(Unit) {
        visible = true
        onStopOrDispose { visible = false }
    }
    val view = place(gaze, room.slot, size)
    val aim = Aim(
        open = room.door.open, pace = room.door.pace, breathing = room.door.breathing && visible, glow = room.door.glow,
        warning = room.door.warning, floorY = view.floorY, zoom = view.zoom, pan = view.pan,
        light = Light.of(context, MaterialTheme.daylight.key), still = still
    )
    Box(modifier.fillMaxSize().background(MaterialTheme.daylight.wall).onSizeChanged { size = it }) {
        if (drawable) Picture(aim.takeIf { size != IntSize.Zero }) { drawable = false } else FlatPicture(aim)
        CompositionLocalProvider(LocalRoom provides room, LocalContentColor provides MaterialTheme.colorScheme.onSurface) { content() }
    }
}

@Composable
private fun animationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

@Composable
private fun Picture(aim: Aim?, onFailure: () -> Unit) {
    val context = LocalContext.current
    val view = remember { TextureView(context).apply { alpha = 0f } }
    val renderer = remember {
        DoorwayRenderer(
            context.assets.open("doorway.frag").bufferedReader().use { it.readText() },
            onReady = { view.post { view.animate().alpha(1f).setDuration(200) } },
            onFailure = { view.post(onFailure) }
        )
    }
    DisposableEffect(renderer) {
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = renderer.attach(surface, width, height)
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = renderer.resize(width, height)
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                renderer.detach()
                return true
            }
        }
        onDispose {
            // First stop drawing, then let go of the surface: the view releases it without asking once nobody listens.
            renderer.detach()
            view.surfaceTextureListener = null
            renderer.quit()
        }
    }
    SideEffect { aim?.let(renderer::aim) }
    AndroidView({ view }, Modifier.fillMaxSize())
}

/** For the rare device whose graphics driver cannot draw the real thing. */
@Composable
fun FlatPicture(aim: Aim) {
    val colors = MaterialTheme.room
    Canvas(Modifier.fillMaxSize()) {
        val floor = size.height * (1 - aim.floorY) / 2
        val door = Size(DOOR_WIDTH * aim.zoom * size.height, DOOR_HEIGHT * aim.zoom * size.height)
        val centre = size.width / 2 + aim.pan * size.height / 2
        drawLine(colors.unlit, Offset(0f, floor), Offset(size.width, floor), 1.dp.toPx())
        translate(centre - door.width / 2, floor - door.height) {
            val arch = archPath(door)
            drawPath(arch, colors.lit, alpha = aim.open.coerceIn(0f, 1f))
            drawPath(arch, colors.unlit, style = Stroke(1.5.dp.toPx()))
        }
    }
}

private data class View(val floorY: Float, val zoom: Float, val pan: Float)

/** Sizes of the door as fractions of the screen height; they follow from the camera in doorway.frag. */
private const val DOOR_WIDTH = 0.2414f
private const val DOOR_HEIGHT = 0.3923f
private const val FLOOR = 0.637f
private const val GAP = 0.02f

/** Moves the picture, never the words: the door goes where the text leaves space, and leaves when there is none. */
private fun place(gaze: Gaze, slot: Slot?, size: IntSize): View {
    fun at(floor: Float, zoom: Float = 1f, pan: Float = 0f) = View(1 - 2 * floor, zoom, pan)
    val wall = at(FLOOR + 0.875f)
    return when {
        gaze == Gaze.Wall -> wall

        gaze == Gaze.Floor -> at(FLOOR - 0.73f)

        slot == null -> at(FLOOR)

        slot.wide -> at(0.84f, 1.8f, pan = 0.5f * size.width / size.height.coerceAtLeast(1))

        else -> {
            val floor = (slot.top + GAP + DOOR_HEIGHT).coerceAtLeast(FLOOR).coerceAtMost(slot.bottom - 0.03f)
            val zoom = ((floor - slot.top - GAP) / DOOR_HEIGHT).coerceAtMost(1f)
            if (zoom < 0.4f) wall else at(floor, zoom)
        }
    }
}

/** Light for each time of day, shared with the design prototype. */
private object Light {
    private var all: Map<String, Map<String, FloatArray>>? = null

    fun of(context: Context, key: String): Map<String, FloatArray> {
        val loaded = all ?: context.assets.open("daylight.json").bufferedReader().use {
            Json.decodeFromString<Map<String, Map<String, FloatArray>>>(it.readText())
        }.also { all = it }
        return loaded.getValue(key)
    }
}
