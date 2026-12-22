package io.github.imalpacat.sesame.ui.room

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30.*
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What the room should look like. The renderer moves there on its own; nobody animates these values. */
data class Aim(
    val open: Float = 0f,
    /** Stiffness of the hinge. Low values swing slowly. */
    val pace: Float = 30f,
    /** The gap widens and narrows a little while waiting for something outside the app's control. */
    val breathing: Boolean = false,
    /** How bright it is behind the door. */
    val glow: Float = 1f,
    val warning: Boolean = false,
    val floorY: Float = -0.274f,
    val zoom: Float = 1f,
    val pan: Float = 0f,
    val light: Map<String, FloatArray> = emptyMap(),
    /** Jump instead of moving: for people who switched animations off. */
    val still: Boolean = false
)

/**
 * Draws assets/doorway.frag on its own thread. While something moves it draws quick, coarse frames and blends
 * them; once still it refines one picture for about a second and then stops completely, so a resting screen costs nothing.
 */
class DoorwayRenderer(private val fragment: String, private val onReady: () -> Unit, private val onFailure: () -> Unit) {
    private val thread = HandlerThread("doorway").apply { start() }
    private val handler = Handler(thread.looper)
    private var egl: Egl? = null
    private var programs: Programs? = null
    private var quick: Target? = null
    private var clean: Target? = null
    private var width = 0
    private var height = 0

    private var aim = Aim()
    private val motion = Motion()
    private var scheduled = false
    private var lastFrame = 0L
    private var pass = 0
    private var strip = 0
    private var tick = 0
    private var ready = false
    private var fence = 0L

    /** Linear size of moving frames relative to the view, lowered when the GPU cannot keep up. */
    private var coarse = 0f
    private var lateFrames = 0

    /** Milliseconds for a million pixels, or 0 until measured; decides how far the still picture is refined. */
    private var cost = 0f

    init {
        progress = Progress.Working
    }

    fun attach(texture: SurfaceTexture, w: Int, h: Int) = post {
        width = w
        height = h
        egl = Egl(texture)
        programs = Programs(fragment)
        coarse = min(1f, sqrt(MOVING_PIXELS / (w.toFloat() * h)))
        wake()
    }

    fun resize(w: Int, h: Int) = post {
        width = w
        height = h
        wake()
    }

    /** Returns only once nothing touches the surface any more. */
    fun detach() {
        val done = CountDownLatch(1)
        handler.post {
            release()
            done.countDown()
        }
        done.await(2, TimeUnit.SECONDS)
    }

    fun quit() {
        handler.post { release() }
        thread.quitSafely()
    }

    fun aim(next: Aim) = post {
        if (next == aim) return@post
        val first = aim.light.isEmpty()
        aim = next
        if (first || next.still) motion.jumpTo(next)
        wake()
    }

    private fun post(block: () -> Unit) {
        handler.post {
            // A driver that cannot do this must cost the picture, never the app.
            runCatching(block).onFailure(::fail)
        }
    }

    private fun fail(error: Throwable) {
        Log.w("Sesame", "doorway: ${error.message}")
        release()
        progress = Progress.Finished
        onFailure()
    }

    private fun wake() {
        pass = 0
        strip = 0
        progress = Progress.Working
        if (!scheduled && egl != null && aim.light.isNotEmpty()) {
            scheduled = true
            lastFrame = 0
            Choreographer.getInstance().postFrameCallback(frame)
        }
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            scheduled = false
            if (egl == null) return
            // Never queue work behind work: the screen in front waits for the same GPU.
            if (nanos - lastFrame < SHORTEST_FRAME || !finished()) {
                scheduled = true
                Choreographer.getInstance().postFrameCallback(this)
                return
            }
            val again = runCatching { drawFrame(nanos) }.onFailure(::fail).getOrDefault(false)
            if (egl != null) fence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
            if (again) {
                scheduled = true
                // Breathing is so slow that every other frame, or fewer, is enough.
                Choreographer.getInstance().postFrameCallbackDelayed(this, if (motion.onlyBreathing) BREATH_FRAME else 0)
            } else {
                progress = Progress.Finished
            }
        }
    }

    /** Whether the GPU is done with everything asked of it so far. */
    private fun finished(): Boolean {
        val state = if (fence == 0L) GL_ALREADY_SIGNALED else glClientWaitSync(fence, GL_SYNC_FLUSH_COMMANDS_BIT, 0)
        if (state == GL_TIMEOUT_EXPIRED) return false
        glDeleteSync(fence)
        fence = 0
        return true
    }

    private fun drawFrame(nanos: Long): Boolean {
        val gap = if (lastFrame == 0L) 16f else (nanos - lastFrame) / 1e6f
        lastFrame = nanos
        val moving = motion.step(aim, min(0.04f, gap / 1000f), nanos)
        if (cost == 0f) measure()
        if (!moving) return refine()
        pass = 0
        strip = 0
        adapt(gap)
        quick = quick.sized(coarse)
        render(quick!!, if (motion.fast) 0.5f else 0.16f, tick++, fine = false)
        present(quick!!)
        return true
    }

    /**
     * Averages passes into one clean picture. A pass is cut into strips of a few milliseconds, so that scrolling
     * stays smooth meanwhile, and the quick picture stays up until the clean one is better.
     */
    private fun refine(): Boolean {
        val affordable = cost < SLOW_COST
        clean = clean.sized(if (affordable) min(1f, sqrt(STILL_PIXELS / (width.toFloat() * height))) else coarse)
        val picture = clean!!
        val passCost = cost * (if (affordable) FINE_FACTOR else 1f) * picture.width * picture.height / 1e6f
        val passes = if (affordable) (REFINE_BUDGET / passCost).toInt().coerceIn(MIN_PASSES, MAX_PASSES) else MIN_PASSES
        val strips = ceil(passCost / STRIP_BUDGET).toInt().coerceIn(1, MAX_STRIPS)
        glEnable(GL_SCISSOR_TEST)
        val from = picture.height * strip / strips
        glScissor(0, from, picture.width, picture.height * (strip + 1) / strips - from)
        render(picture, 1f / (pass + 1), pass, fine = affordable)
        glDisable(GL_SCISSOR_TEST)
        if (++strip < strips) return true
        strip = 0
        pass++
        // Each further pass changes less, and every present makes the whole window draw again.
        if (pass in PRESENTED || pass == passes) present(picture)
        return pass < passes
    }

    /** One quick frame against the clock, after one that lets the driver finish compiling. */
    private fun measure() {
        quick = quick.sized(coarse)
        render(quick!!, 1f, tick++, fine = false)
        finish()
        val start = System.nanoTime()
        render(quick!!, 1f, tick++, fine = false)
        finish()
        cost = (System.nanoTime() - start) / 1e6f / (width * coarse * height * coarse / 1e6f)
        coarse = min(coarse, sqrt(FRAME_BUDGET / cost * 1e6f / (width.toFloat() * height))).coerceAtLeast(MIN_SCALE)
        Log.i("Sesame", "doorway: ${width}x$height, ${(cost * 10).roundToInt() / 10f} ms per megapixel, moving at ${(coarse * 100).roundToInt()}%")
    }

    /** Waits for the GPU. Reading a pixel back is the only way every driver takes seriously. */
    private fun finish() = glReadPixels(0, 0, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, ByteBuffer.allocateDirect(4))

    private fun adapt(gap: Float) {
        lateFrames = if (gap in 24f..400f && !motion.onlyBreathing) lateFrames + 1 else 0
        if (lateFrames > 5 && coarse > MIN_SCALE) {
            coarse = (coarse * 0.82f).coerceAtLeast(MIN_SCALE)
            lateFrames = 0
        }
    }

    /** Keeps the target if it already has the right size. A new one starts out empty and is filled at full weight. */
    private fun Target?.sized(scale: Float): Target {
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (height * scale).roundToInt().coerceAtLeast(1)
        if (this != null && this.width == w && this.height == h) return this
        this?.release()
        pass = 0
        strip = 0
        return Target(w, h)
    }

    private fun render(target: Target, weight: Float, sample: Int, fine: Boolean) {
        val scene = programs!!.scene
        glBindFramebuffer(GL_FRAMEBUFFER, target.buffer)
        glViewport(0, 0, target.width, target.height)
        glUseProgram(scene.id)
        motion.upload(scene)
        scene.set("uRes", target.width.toFloat(), target.height.toFloat())
        scene.set("uJ", sample * GOLDEN % 1f)
        scene.set("uQ", if (fine) 1f else 0f)
        glEnable(GL_BLEND)
        glBlendFunc(GL_CONSTANT_ALPHA, GL_ONE_MINUS_CONSTANT_ALPHA)
        glBlendColor(0f, 0f, 0f, if (target.empty) 1f else weight)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        glDisable(GL_BLEND)
        target.empty = false
    }

    private fun present(target: Target) {
        val copy = programs!!.copy
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glViewport(0, 0, width, height)
        glUseProgram(copy.id)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, target.texture)
        copy.set("uSize", width.toFloat(), height.toFloat())
        glDrawArrays(GL_TRIANGLES, 0, 3)
        egl!!.swap()
        progress = Progress.Visible
        if (!ready) {
            ready = true
            onReady()
        }
    }

    private fun release() {
        Choreographer.getInstance().removeFrameCallback(frame)
        scheduled = false
        quick?.release()
        clean?.release()
        quick = null
        clean = null
        programs = null
        fence = 0
        egl?.release()
        egl = null
    }

    companion object {
        /** Lets tests wait for the picture they need. */
        @Volatile var progress = Progress.Finished
            private set

        private const val GOLDEN = 0.618034f
        private const val MOVING_PIXELS = 900_000f
        private const val STILL_PIXELS = 2_600_000f
        private const val SLOW_COST = 60f

        /** What the finer sampling costs compared with a moving frame, as measured on a phone. */
        private const val FINE_FACTOR = 5f

        /** Milliseconds of drawing: per moving frame, per strip, and for the whole clean picture. */
        private const val FRAME_BUDGET = 8f
        private const val STRIP_BUDGET = 7f
        private const val REFINE_BUDGET = 1_500f
        private const val MIN_PASSES = 6
        private const val MAX_PASSES = 40
        private const val MAX_STRIPS = 24
        private val PRESENTED = setOf(3, 6, 12, 24)

        /** Nanoseconds. Sixty frames a second are plenty for a door, also on a faster display. */
        private const val SHORTEST_FRAME = 13_000_000L

        /** Milliseconds to wait before asking for the next frame. */
        private const val BREATH_FRAME = 24L
        private const val MIN_SCALE = 0.22f
    }
}

enum class Progress { Working, Visible, Finished }

/** Current values of everything that can move, each easing toward the aim. */
private class Motion {
    private var open = 0f
    private var speed = 0f
    private var glow = 1f
    private var warning = 0f
    private var floorY = 0f
    private var zoom = 1f
    private var pan = 0f
    private var light = emptyMap<String, FloatArray>()
    var fast = false
        private set

    /** Everything has arrived, and the gap in the door merely widens and narrows. */
    var onlyBreathing = false
        private set

    fun jumpTo(aim: Aim) {
        open = aim.open
        speed = 0f
        glow = aim.glow
        warning = if (aim.warning) 1f else 0f
        floorY = aim.floorY
        zoom = aim.zoom
        pan = aim.pan
        light = aim.light.mapValues { it.value.copyOf() }
    }

    /** Returns whether anything is still on its way. */
    fun step(aim: Aim, dt: Float, nanos: Long): Boolean {
        val breathing = aim.breathing && !aim.still
        val phase = (nanos / 1_000_000 % BREATH_PERIOD) * 2 * Math.PI / BREATH_PERIOD
        val breath = if (breathing) BREATH * sin(phase).toFloat() else 0f
        val goal = aim.open + breath
        speed += ((goal - open) * aim.pace - speed * 2 * sqrt(aim.pace)) * dt
        open += speed * dt
        var moving = breathing
        if (abs(goal - open) > 4e-4f || abs(speed) > 8e-4f) {
            moving = true
        } else {
            open = goal
            speed = 0f
        }
        val before = floorY + zoom + pan
        var easing = false
        fun ease(from: Float, to: Float, rate: Float): Float {
            if (abs(to - from) < 8e-4f) return to
            moving = true
            easing = true
            return from + (to - from) * (1 - exp(-rate * dt))
        }
        floorY = ease(floorY, aim.floorY, 7.5f)
        zoom = ease(zoom, aim.zoom, 7.5f)
        pan = ease(pan, aim.pan, 7.5f)
        glow = ease(glow, aim.glow, 4f)
        warning = ease(warning, if (aim.warning) 1f else 0f, 4f)
        for ((name, goals) in aim.light) {
            val values = light.getValue(name)
            for (i in goals.indices) values[i] = ease(values[i], goals[i], 3.4f)
        }
        onlyBreathing = breathing && !easing && abs(goal - open) < BREATH / 2
        fast = abs(speed) > 0.12f || abs(floorY + zoom + pan - before) > 1e-4f
        return moving
    }

    fun upload(program: Program) {
        for ((name, value) in light) {
            when (name) {
                "uSun" -> program.set(name, behindDoor(value, AMBER_SUN))

                "uSky" -> program.set(name, behindDoor(value, AMBER_SKY))

                // Eyes take a moment to get used to the light.
                "uExpo" -> program.set(name, value[0] * (1 + (speed * 0.3f).coerceIn(0f, 0.22f)))

                else -> if (value.size == 3) program.set(name, value) else program.set(name, value[0])
            }
        }
        program.set("uOpen", open.coerceAtLeast(0f))
        program.set("uPar", 0f)
        program.set("uFloorY", floorY)
        program.set("uZoom", zoom)
        program.set("uPan", pan)
    }

    private fun behindDoor(value: FloatArray, amber: FloatArray) = FloatArray(3) { (value[it] + (amber[it] - value[it]) * warning) * glow }

    private companion object {
        const val BREATH = 0.014f
        const val BREATH_PERIOD = 3_900L
        val AMBER_SUN = floatArrayOf(7.2f, 1.25f, 0.14f)
        val AMBER_SKY = floatArrayOf(1.15f, 0.27f, 0.07f)
    }
}

private class Program(vertex: String, fragment: String) {
    val id = glCreateProgram()
    private val places = HashMap<String, Int>()

    init {
        val shaders = listOf(GL_VERTEX_SHADER to vertex, GL_FRAGMENT_SHADER to fragment).map { (type, source) ->
            glCreateShader(type).also {
                glShaderSource(it, source)
                glCompileShader(it)
                val ok = IntArray(1)
                glGetShaderiv(it, GL_COMPILE_STATUS, ok, 0)
                check(ok[0] != 0) { glGetShaderInfoLog(it) }
                glAttachShader(id, it)
            }
        }
        glLinkProgram(id)
        shaders.forEach(::glDeleteShader)
        val ok = IntArray(1)
        glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { glGetProgramInfoLog(id) }
    }

    private fun place(name: String) = places.getOrPut(name) { glGetUniformLocation(id, name) }
    fun set(name: String, x: Float) = glUniform1f(place(name), x)
    fun set(name: String, x: Float, y: Float) = glUniform2f(place(name), x, y)
    fun set(name: String, xyz: FloatArray) = glUniform3fv(place(name), 1, xyz, 0)
}

private class Programs(fragment: String) {
    val scene = Program(FULL_SCREEN, fragment)

    /** Scales up to the view and adds a trace of grain, which hides both the scaling and 8-bit banding. */
    val copy = Program(FULL_SCREEN, COPY)

    private companion object {
        const val FULL_SCREEN = """#version 300 es
void main() { vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2); gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0); }"""
        const val COPY = """#version 300 es
precision highp float;
uniform sampler2D uImage; uniform vec2 uSize; out vec4 o;
void main() {
  vec3 q = fract(vec3(gl_FragCoord.xyx) * 0.1031); q += dot(q, q.yzx + 33.33);
  o = vec4(texture(uImage, gl_FragCoord.xy / uSize).rgb + (fract((q.x + q.y) * q.z) - 0.5) * 0.014, 1.0);
}"""
    }
}

/** Ten bits per channel, so that averaging dozens of passes does not leave steps in the soft light. */
private class Target(val width: Int, val height: Int) {
    private val names = IntArray(2)
    val texture get() = names[0]
    val buffer get() = names[1]

    /** Nothing to blend with yet. The clean picture starts over with every first pass and does not need this. */
    var empty = true

    init {
        glGenTextures(1, names, 0)
        glBindTexture(GL_TEXTURE_2D, texture)
        glTexStorage2D(GL_TEXTURE_2D, 1, GL_RGB10_A2, width, height)
        for (side in intArrayOf(GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T)) glTexParameteri(GL_TEXTURE_2D, side, GL_CLAMP_TO_EDGE)
        for (filter in intArrayOf(GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER)) glTexParameteri(GL_TEXTURE_2D, filter, GL_LINEAR)
        glGenFramebuffers(1, names, 1)
        glBindFramebuffer(GL_FRAMEBUFFER, buffer)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0)
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "framebuffer" }
    }

    fun release() {
        glDeleteFramebuffers(1, names, 1)
        glDeleteTextures(1, names, 0)
    }
}

private class Egl(texture: SurfaceTexture) {
    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val context: EGLContext
    private val surface: EGLSurface

    init {
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val wanted = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, ES3, EGL14.EGL_NONE
        )
        check(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, version, 0) && version[0] > 0) { "eglChooseConfig" }
        // Where the driver can, the words and buttons go first.
        val polite = "EGL_IMG_context_priority" in EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS).orEmpty()
        val priority = if (polite) intArrayOf(PRIORITY_LEVEL, PRIORITY_LOW) else intArrayOf()
        val attributes = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3) + priority + EGL14.EGL_NONE
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, attributes, 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
        surface = EGL14.eglCreateWindowSurface(display, configs[0], texture, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent" }
    }

    fun swap() = check(EGL14.eglSwapBuffers(display, surface)) { "eglSwapBuffers" }

    /** The display is shared with the rest of the process and stays initialised. */
    fun release() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
    }

    private companion object {
        const val ES3 = 0x40
        const val PRIORITY_LEVEL = 0x3100
        const val PRIORITY_LOW = 0x3103
    }
}
