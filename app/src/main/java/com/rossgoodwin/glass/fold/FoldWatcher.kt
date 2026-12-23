package com.rossgoodwin.glass.fold

import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import androidx.window.layout.WindowMetricsCalculator
import com.rossgoodwin.glass.core.fold.Clear
import com.rossgoodwin.glass.core.fold.CreaseEase
import com.rossgoodwin.glass.core.fold.CreaseSide
import com.rossgoodwin.glass.core.fold.FoldLayout
import com.rossgoodwin.glass.core.fold.FoldRead
import com.rossgoodwin.glass.core.fold.FoldShape
import com.rossgoodwin.glass.core.fold.GlassStage
import com.rossgoodwin.glass.core.fold.Posture
import com.rossgoodwin.glass.core.fold.Region
import com.rossgoodwin.glass.core.fold.Tent
import com.rossgoodwin.glass.core.fold.Unfold
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * The phone's hinge, for the app: what Jetpack WindowManager reports of the window (the folding feature's state, where
 * it lies, whether it hides anything), turned into core's FoldShape, and the three rules fed from it.
 *
 *   the crease   part open, nothing a user reads or taps sits over it: avoid(rect) says where a card stands instead,
 *                moving there calmly as the crease comes and goes; side() is the half a whole screen keeps to. Fully
 *                open, both leave everything where it is
 *   the unfold   stage(now) is where the glass stands this frame: widening from the cover's size as the phone opens
 *   the tent     half open, the screen facing down, still, for three seconds: onTent is called, once a standing.
 *                Gravity is read only while the hinge is half open, ten times a second, and nothing of it is kept;
 *                with no gravity sensor the hinge alone decides
 *
 * Make one in the activity's onCreate; it follows the activity's own start and stop. Everything is in window pixels.
 * A phone with no hinge reports no feature, and every answer here is "the whole screen, nothing to avoid".
 */
class FoldWatcher(private val activity: ComponentActivity, private val clock: () -> Long = SystemClock::uptimeMillis) : SensorEventListener, DefaultLifecycleObserver {
    /** posture: the hinge. hinge: where it lies on the window (found fully open too), or null. creased: it is a crease
     *  now, so nothing sits over it. across: it runs across the screen rather than down it. */
    data class State(val posture: Posture = Posture.FLAT, val hinge: Rect? = null, val creased: Boolean = false, val across: Boolean = false)

    /** The hinge as it stands. Compose reads it as state, so a card that calls avoid() is laid out again when it turns. */
    var state: State by mutableStateOf(State()); private set
    /** Called on the main thread when the state turns, and on each frame's worth of the crease's easing or the
     *  unfold's widening (so the glass draws and cards move). */
    var onChange: (() -> Unit)? = null
    /** Called once each time the phone has stood as a tent long enough: turn the mode (Look.turn). */
    var onTent: (() -> Unit)? = null
    /** Animations are removed on this phone: nothing eases. */
    var calm = false

    private val sm = activity.getSystemService(SensorManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val dens: Double get() = activity.resources.displayMetrics.density.toDouble()
    private var shape = FoldShape(0.0, 0.0)
    private val ease = CreaseEase()
    private val unfold = Unfold()
    private val hinge = com.rossgoodwin.glass.feel.HingePlayer(activity)
    private val tent = Tent()
    private var grav: DoubleArray? = null
    private var moving: Double? = null
    private var sensing = false
    private var hingeDeg: Double? = null
    private var last: WindowLayoutInfo? = null

    init {
        activity.lifecycle.addObserver(this)
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { last = it; read(it) }
            }
        }
    }

    // ---------------------------------------------------------------- reading the phone
    /** Whether the phone has a hinge at all: it lists a hinge-angle sensor. */
    private val folds: Boolean get() = hingeSensor() != null
    private fun hingeSensor(): Sensor? = if (Build.VERSION.SDK_INT >= 30) sm?.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) else null
    private fun gravitySensor(): Sensor? = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)

    private fun read(info: WindowLayoutInfo) {
        val b = WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(activity).bounds
        val f = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
        val hinge = when (f?.state) { FoldingFeature.State.HALF_OPENED -> FoldRead.Hinge.HALF_OPENED; FoldingFeature.State.FLAT -> FoldRead.Hinge.FLAT; else -> null }
        val at = f?.bounds?.let { Region(it.left.toDouble(), it.top.toDouble(), it.width().toDouble(), it.height().toDouble()) }
        take(FoldRead.shape(b.width().toDouble(), b.height().toDouble(), hinge, at, f?.occlusionType == FoldingFeature.OcclusionType.FULL, folds, hingeDeg, BAND_DP * dens))
    }

    /** A shape from the phone (or a made-up one, in a test). */
    internal fun take(f: FoldShape) {
        val now = clock()
        shape = f
        val c = FoldLayout.crease(f)
        ease.update(c, f.w, f.h, now)
        unfold.shape(f, now)
        hinge.posture(f.posture)
        val d = f.division
        val s = State(f.posture, d?.let { rect(it.box) }, c != null, d?.across == true)
        val turned = s != state
        state = s
        sense(f.posture == Posture.PARTLY_OPEN)
        tentCheck()
        if (turned || busy()) { onChange?.invoke(); frames() }
    }

    override fun onStart(owner: LifecycleOwner) { hingeSensor()?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) } }
    override fun onStop(owner: LifecycleOwner) {
        sm?.unregisterListener(this); sensing = false; grav = null; moving = null
        main.removeCallbacksAndMessages(null); framing = false
        tent.update(false, clock())
    }

    /** Gravity and the phone's own movement, only while the hinge is half open. */
    private fun sense(on: Boolean) {
        if (on == sensing) return
        sensing = on
        val m = sm ?: return
        if (on) {
            if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) { sensing = false; return }
            gravitySensor()?.let { m.registerListener(this, it, TENT_US) }
            m.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let { m.registerListener(this, it, TENT_US) }
        } else {
            gravitySensor()?.let { m.unregisterListener(this, it) }
            m.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let { m.unregisterListener(this, it) }
            grav = null; moving = null
        }
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    override fun onSensorChanged(e: SensorEvent) {
        val v = e.values
        when (e.sensor.type) {
            Sensor.TYPE_GRAVITY -> if (v.size >= 3) gravity(v[0], v[1], v[2])
            Sensor.TYPE_LINEAR_ACCELERATION -> if (v.size >= 3) { moving = sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble()); tentCheck() }
            else -> if (Build.VERSION.SDK_INT >= 30 && e.sensor.type == Sensor.TYPE_HINGE_ANGLE && v.isNotEmpty()) {
                hingeDeg = v[0].toDouble(); unfold.reading(v[0].toDouble(), clock())
                if (unfold.widening) frames()
            }
        }
    }

    /**
     * Android's gravity sensor, m/s² along the phone's x, y, z: +9.81 on z with the screen facing up. The tent's rule
     * counts in g with z positive facing down, so the sign turns here.
     */
    internal fun gravity(x: Float, y: Float, z: Float) {
        grav = doubleArrayOf((-x / G).toDouble(), (-y / G).toDouble(), (-z / G).toDouble())
        if (moving == null && sm?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) == null) moving = 0.0
        tentCheck()
    }
    internal fun moved(ms2: Double) { moving = ms2; tentCheck() }

    // ---------------------------------------------------------------- the tent
    private val tentDue = Runnable { tentCheck() }

    /** Whether the phone stands as a tent now; when it has stood long enough, the mode turns. A gravity sensor that
     *  reports decides with the hinge (and until its first reading, nothing stands); with none, the hinge alone. */
    private fun tentCheck() {
        val sensor = gravitySensor() != null || grav != null
        val stands = if (sensor && grav == null) false else Tent.stands(shape.posture, if (sensor) grav else null, if (sensor) moving else null)
        val now = clock()
        if (tent.update(stands, now)) onTent?.invoke()
        main.removeCallbacks(tentDue)
        tent.left(now)?.let { main.postDelayed(tentDue, it + 1) }
    }

    // ---------------------------------------------------------------- the crease
    /** The crease while it is one (part open), in window pixels; null fully open, folded, or with no hinge. */
    val crease: Rect? get() = if (state.creased) state.hinge else null

    /**
     * Where a card (or anything a user reads or taps) stands so it isn't over the crease: the same size, moved to the
     * side its middle is on, with a little room. While the crease comes or goes it moves there calmly, a share each
     * frame (onChange says when to ask again); `settled` gives where it ends up at once, for a caller that animates
     * the move itself (over CreaseEase.MS). Fully open, folded, or with no hinge: the rect as given.
     */
    fun avoid(rect: Rect, settled: Boolean = false): Rect {
        val f = shape; val b = doubleArrayOf(rect.left.toDouble(), rect.top.toDouble(), rect.right.toDouble(), rect.bottom.toDouble())
        val c = FoldLayout.crease(f)
        if (settled || calm) return rect(Clear.off(b, c, if (c != null) 1.0 else 0.0, f.w, f.h, Clear.PAD * dens))
        val st = ease.apply(FoldLayout.stage(f), clock())
        return rect(Clear.off(b, st.crease, st.creaseK, f.w, f.h, Clear.PAD * dens))
    }

    /** The part of the window a whole screen keeps to while the crease is one: the roomier side (the left on a tie),
     *  or the half above a crease across the screen. The whole window otherwise. */
    fun side(): Rect {
        val f = shape
        if (f.w <= 0 || f.h <= 0) return WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(activity).bounds.let { Rect(0, 0, it.width(), it.height()) }
        return rect(CreaseSide.place(f.w, f.h, FoldLayout.crease(f)).box)
    }

    // ---------------------------------------------------------------- the glass's stage
    /**
     * Where the glass stands this frame: its scale against filling the window (`scale`, under 1 while the sky widens),
     * its middle (on the crease when there is one), the window the sky shows through while it widens, and the crease
     * with its share. `now` is this watcher's clock (uptime).
     */
    fun stage(now: Long = clock()): GlassStage {
        val f = shape
        val st = unfold.stage(now, calm)?.takeIf { it.w == f.w && it.h == f.h } ?: FoldLayout.stage(f)
        return ease.apply(st, now, calm)
    }

    /** Whether the crease is still easing or the sky still widening: keep drawing. */
    fun busy(now: Long = clock()): Boolean = !calm && (ease.moving(now) || unfold.widening)

    private var framing = false
    private val tick = Runnable { framing = false; if (unfold.widening) unfold.progress(clock(), calm); hinge.frame(unfold.widening, unfold.drawn); onChange?.invoke(); frames() }
    private fun frames() { if (!framing && busy()) { framing = true; main.postDelayed(tick, FRAME_MS) } }

    private fun rect(b: DoubleArray) = Rect(b[0].roundToInt(), b[1].roundToInt(), b[2].roundToInt(), b[3].roundToInt())

    companion object {
        /** The room a crease is given where the phone reports the fold with no thickness (dp). */
        const val BAND_DP = 40.0
        /** Gravity for the tent: ten readings a second. */
        const val TENT_US = 100_000
        const val FRAME_MS = 16L
        private const val G = 9.80665f
    }
}
