package com.rossgoodwin.glass.wallpaper

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import com.rossgoodwin.glass.core.wallpaper.Pace

/*
 * The phone's sensors for the wallpaper, read by its battery rules (core's Pace):
 *   awake   the rotation vector (the game rotation vector on a phone without one), linear acceleration and the
 *           gyroscope, twenty readings a second. A reading goes to the glass only if it is a real turn or a jolt.
 *   asleep  the orientation sensor alone, five times a second, batched on its own chip for up to a second so the main
 *           processor sleeps between batches. A turn past Pace.WAKE_DEG tells the wallpaper to wake.
 *   off     nothing registered (out of view, or frozen).
 * Angles go out as [alpha, beta, gamma] in degrees, as the app's own Motion gives them. Nothing is kept.
 */
internal class Senses(c: Context, private val sink: Sink) : SensorEventListener {
    interface Sink {
        fun sensed(screen: Int, abs: DoubleArray?, rel: DoubleArray?, lin: FloatArray?, gyro: DoubleArray?)
        /** Asleep, the phone turned. */
        fun stirred()
    }

    private val sm = c.getSystemService(SensorManager::class.java)
    private val display: Display? = c.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    private var mode = Pace.Mode.OFF
    private var abs: FloatArray? = null; private var rel: FloatArray? = null
    private var lin: FloatArray? = null; private var gyro: FloatArray? = null
    private var sent: FloatArray? = null; private var ref: FloatArray? = null
    private var dirty = false
    private val R = FloatArray(9)

    val tilts: Boolean get() = orient() != null
    val compass: Boolean get() = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null && sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null

    private fun orient(): Sensor? = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

    fun awake() {
        off(); val m = sm ?: return; mode = Pace.Mode.AWAKE
        orient()?.let { m.registerListener(this, it, Pace.RATE_US) }
        for (t in intArrayOf(Sensor.TYPE_LINEAR_ACCELERATION, Sensor.TYPE_GYROSCOPE)) m.getDefaultSensor(t)?.let { m.registerListener(this, it, Pace.RATE_US) }
    }
    fun asleep() {
        off(); val m = sm ?: return; mode = Pace.Mode.ASLEEP
        orient()?.let { m.registerListener(this, it, Pace.SLEEP_US, Pace.BATCH_US) }
    }
    fun off() {
        sm?.unregisterListener(this); mode = Pace.Mode.OFF
        abs = null; rel = null; lin = null; gyro = null; sent = null; ref = null; dirty = false
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    override fun onSensorChanged(e: SensorEvent) {
        val v = e.values.clone(); val type = e.sensor.type
        if (mode == Pace.Mode.ASLEEP) {
            if (type != Sensor.TYPE_ROTATION_VECTOR && type != Sensor.TYPE_GAME_ROTATION_VECTOR) return
            val r = ref
            if (r == null) ref = v else if (Pace.wakes(v, r)) sink.stirred()
            return
        }
        when (type) {
            Sensor.TYPE_ROTATION_VECTOR -> abs = v
            Sensor.TYPE_GAME_ROTATION_VECTOR -> rel = v
            Sensor.TYPE_LINEAR_ACCELERATION -> lin = v
            Sensor.TYPE_GYROSCOPE -> gyro = v
        }
        dirty = true
    }

    /** Awake, every Pace.FRAME_MS: hand the glass the latest reading if it is worth a frame. True if one went. */
    fun flush(): Boolean {
        if (mode != Pace.Mode.AWAKE || !dirty) return false
        val q = abs ?: rel
        if (!Pace.sends(q, sent, lin)) return false
        dirty = false; if (q != null) sent = q.clone()
        val g = gyro
        sink.sensed((display?.rotation ?: 0) * 90, euler(abs), euler(rel), lin,
            if (g == null) null else doubleArrayOf(Math.toDegrees(g[2].toDouble()), Math.toDegrees(g[0].toDouble()), Math.toDegrees(g[1].toDouble())))
        return true
    }

    private fun euler(rv: FloatArray?): DoubleArray? {
        if (rv == null) return null
        SensorManager.getRotationMatrixFromVector(R, rv)
        var a: Double; var b: Double; val g: Double; val PI = Math.PI
        if (R[8] > 0) { a = Math.atan2(-R[1].toDouble(), R[4].toDouble()); b = Math.asin(R[7].toDouble()); g = Math.atan2(-R[6].toDouble(), R[8].toDouble()) }
        else if (R[8] < 0) { a = Math.atan2(R[1].toDouble(), -R[4].toDouble()); b = -Math.asin(R[7].toDouble()); b += if (b >= 0) -PI else PI; g = Math.atan2(R[6].toDouble(), -R[8].toDouble()) }
        else if (R[6] > 0) { a = Math.atan2(-R[1].toDouble(), R[4].toDouble()); b = Math.asin(R[7].toDouble()); g = -PI / 2 }
        else if (R[6] < 0) { a = Math.atan2(R[1].toDouble(), -R[4].toDouble()); b = -Math.asin(R[7].toDouble()); b += if (b >= 0) -PI else PI; g = -PI / 2 }
        else { a = Math.atan2(R[3].toDouble(), R[0].toDouble()); b = if (R[7] > 0) PI / 2 else -PI / 2; g = 0.0 }
        if (a < 0) a += 2 * PI
        return doubleArrayOf(Math.toDegrees(a), Math.toDegrees(b), Math.toDegrees(g))
    }
}
