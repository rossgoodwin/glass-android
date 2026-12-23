package com.rossgoodwin.glass

import com.rossgoodwin.glass.core.senses.Senses
import com.rossgoodwin.glass.core.tuning.Tuning
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Display

/*
 * How the phone is held, for the glass: the rotation vector (the compass, fused with the gyroscope and accelerometer),
 * the game rotation vector where there is no compass, linear acceleration for a jolt, and the gyroscope's rates for
 * the calibration check. Read only while the glass is on screen; nothing is kept.
 *
 * Angles go out as [alpha, beta, gamma] in degrees, worked out from the rotation matrix the way a browser does, since
 * the glass's own arithmetic was written against those.
 */
class Motion(c: Context, private val display: () -> Display?) : SensorEventListener {
    interface Sink { fun sensed(screen: Int, abs: DoubleArray?, rel: DoubleArray?, lin: FloatArray?, gyro: DoubleArray?) }

    private val sm = c.getSystemService(SensorManager::class.java)
    private var sink: Sink? = null
    private var abs: FloatArray? = null; private var rel: FloatArray? = null
    private var lin: FloatArray? = null; private var gyro: FloatArray? = null
    private val R = FloatArray(9)
    private var last = 0L

    /** The reference the attitude is asked against (core's Senses.frame): with no compass, the rotation vector that
     *  turns with one is never handed on, so nothing turns the card. */
    var frame = Senses.Frame.magneticNorth
    /** Whether the glass leans with the device (core's Senses.leans): where nothing reports, no attitude is handed on. */
    var leans = true

    /** Whether the phone lists a sensor that can lean the glass. */
    val tilts: Boolean get() = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null || sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null
    val compass: Boolean get() = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null && sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null

    fun start(s: Sink) {
        sink = s; val m = sm ?: return
        for (t in intArrayOf(Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_LINEAR_ACCELERATION, Sensor.TYPE_GYROSCOPE))
            m.getDefaultSensor(t)?.let { m.registerListener(this, it, RATE_US) }
    }
    fun stop() { sm?.unregisterListener(this); sink = null; abs = null; rel = null; lin = null; gyro = null }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    override fun onSensorChanged(e: SensorEvent) {
        val v = e.values.clone()
        when (e.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> abs = v
            Sensor.TYPE_GAME_ROTATION_VECTOR -> rel = v
            Sensor.TYPE_LINEAR_ACCELERATION -> lin = v
            Sensor.TYPE_GYROSCOPE -> gyro = v
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (now - last < FRAME_MS) return
        last = now
        var angle = (display()?.rotation ?: 0) * 90
        // the tuning panel's doubt: the horizon off by 180 degrees in one landscape only
        if (Tuning.now.landscapeSwap && (angle == 90 || angle == 270)) angle = 360 - angle
        val g = gyro
        sink?.sensed(angle, if (leans && frame == Senses.Frame.magneticNorth) euler(abs) else null, if (leans) euler(rel) else null, lin, if (g == null) null else doubleArrayOf(Math.toDegrees(g[2].toDouble()), Math.toDegrees(g[0].toDouble()), Math.toDegrees(g[1].toDouble())))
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

    companion object { const val RATE_US = 20000; const val FRAME_MS = 16L }
}
