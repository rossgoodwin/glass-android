package com.rossgoodwin.glass.instruments

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.instruments.Barometer
import com.rossgoodwin.glass.core.instruments.PressureRecord
import com.rossgoodwin.glass.core.instruments.Readings

/*
 * Pressure on the instrument ring from the phone itself (core's Barometer holds the rules): the barometer's pressure
 * where the phone is, reduced to sea level, and the three-hour trend from the app's own record. Android asks no
 * permission for the barometer. Nothing here reaches the network.
 *
 * What it reads, and what it keeps:
 * - the barometer, while the glass shows; taken about once a second; kept nowhere itself;
 * - an altitude for the reduction, handed in by the hub and held in memory only. Android gives an approximate fix no
 *   altitude, so the altitude is the ground's height at the rounded place, which comes with the weather's answer. Until
 *   one has come there is no sea-level figure, and Pressure stands empty;
 * - kept (Book's `pressure`): sea-level pressure in tenths of a hectopascal with the minute it was read, one every five
 *   minutes at most, nothing older than three hours and a quarter. Never the pressure where the phone was, never the
 *   altitude, never a place.
 *
 * A phone with no barometer takes the weather service's sea-level pressure instead (`fallback`), through the same
 * record, so its arrow follows the same rule.
 *
 * Not safe to call from two threads at once: the hub reads it on its one worker thread, where the sensor reports too.
 */
class PressureSource(private val book: Book, private val sensors: SensorManager?) : SensorEventListener {
    private val sensor: Sensor? = sensors?.getDefaultSensor(Sensor.TYPE_PRESSURE)
    /** Whether this phone has a barometer the app can read. */
    val available: Boolean get() = sensor != null

    private var record = PressureRecord.from(book.prefs.getString(Book.PRESSURE, null))
    private var altitude: Double? = null
    private var raw: Double? = null; private var rawAt = 0L        // the last pressure where the phone is: memory only
    private var wx: Readings.Wx? = null; private var at = 0L       // the ring's figure and when it was read
    private var took = 0L
    private var running = false
    private var onChange: (() -> Unit)? = null

    /** The barometer runs only between start and stop, reporting on `handler`'s thread; `onChange` is called there
     *  when the ring's figure or arrow changes, or a minute has passed, so the reading doesn't age. */
    @Synchronized fun start(handler: Handler, onChange: () -> Unit) {
        this.onChange = onChange
        if (running || sensor == null) return
        running = sensors?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL, handler) == true
    }

    @Synchronized fun stop() {
        if (running) sensors?.unregisterListener(this)
        running = false; onChange = null
        raw = null; altitude = null   // the altitude and the phone's own pressure go when the glass does
    }

    override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
    override fun onSensorChanged(e: SensorEvent) {
        val now = System.currentTimeMillis()
        if (now - took in 0 until SECOND) return
        took = now
        if (station(e.values[0].toDouble(), now)) onChange?.invoke()
    }

    /** The altitude for the reduction, meters above mean sea level, or null: none known. True when the figure changed. */
    @Synchronized fun altitude(h: Double?, now: Long): Boolean {
        if (h == altitude) return false
        altitude = h
        val p = raw ?: return false
        return if (now - rawAt <= STALE) station(p, now) else false
    }

    /** A reading of the pressure where the phone is, hPa: reduced, kept every five minutes, its trend worked out. True
     *  when the ring's figure or trend changed, or the minute did. */
    @Synchronized fun station(hPa: Double, now: Long): Boolean {
        if (!hPa.isFinite() || hPa < 300 || hPa > 1100) return false
        raw = hPa; rawAt = now
        val h = altitude ?: return false   // no altitude yet: no sea-level figure, and the instrument stands empty
        return seaLevel(Barometer.seaLevel(hPa, h), now, now)
    }

    /** For a phone with no barometer: the weather service's sea-level pressure, hPa, and when the service last stood
     *  by it. Ignored on a phone that has one. */
    @Synchronized fun fallback(hPa: Double?, answered: Long, now: Long): Boolean {
        if (available || hPa == null) return false
        return seaLevel(hPa, answered, now)
    }

    private fun seaLevel(sl: Double, read: Long, now: Long): Boolean {
        val minute = now / 60000
        val kept = Barometer.keep(record, sl, minute)
        if (kept != record) { record = kept; book.prefs.edit().putString(Book.PRESSURE, kept.json()).apply() }
        val next = Barometer.wx(sl, Barometer.change(record, sl, minute))
        val same = next == wx && at / 60000 == read / 60000
        wx = next; at = read
        return !same
    }

    /** Pressure and its arrow into the holder, leaving Wind, Air and Cloud as they are. */
    @Synchronized fun into(r: Readings) {
        val w = wx ?: return
        r.wx = (r.wx ?: Readings.Wx()).copy(baro = w.baro, trend = w.trend)
        r.got["baro"] = at
    }

    /** The declaration deleted the record: nothing in memory writes it back, and the arrow goes until three hours have
     *  been read again. */
    @Synchronized fun forgot() { record = PressureRecord(); wx = wx?.copy(trend = null) }

    companion object {
        const val SECOND = 1000L
        /** A reading of the phone's own pressure older than this is not reduced again when an altitude arrives. */
        const val STALE = 2 * 60000L
    }
}
