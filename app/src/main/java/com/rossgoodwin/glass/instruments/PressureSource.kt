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
import com.rossgoodwin.glass.core.instruments.TypedAltitude

/*
 * Pressure on the instrument ring from the phone itself (core's Barometer holds the rules): the barometer's pressure
 * where the phone is, reduced to sea level, and the three-hour trend from the app's own record. Android asks no
 * permission for the barometer. Nothing here reaches the network.
 *
 * What it reads, and what it keeps:
 * - the barometer, while the glass shows; taken about once a second; kept nowhere itself;
 * - an altitude for the reduction. Android gives an approximate fix no altitude, so it comes from the first of:
 *   the one the user typed in (AltitudeBook, the declaration's `altitude` row); the ground's height at the rounded
 *   place, which comes with the weather's answer, handed in by the hub and held in memory only; or one worked out
 *   once from the weather service's sea-level pressure for the place and the barometer's own reading
 *   (Barometer.altitude), in memory only, gone when the glass goes or the place moves. Until one has come there is no
 *   sea-level figure, and Pressure stands empty; after a while of that, `state` says an altitude is wanted;
 * - kept (Book's `pressure`): sea-level pressure in tenths of a hectopascal with the minute it was read, one every five
 *   minutes at most, nothing older than three hours and a quarter. Never the pressure where the phone was, never the
 *   altitude, never a place.
 *
 * A phone with no barometer takes the weather service's sea-level pressure instead (`fallback`), through the same
 * record, so its arrow follows the same rule. The figure comes with the answer already asked for Wind, Air and Cloud:
 * no call is made for it.
 *
 * Not safe to call from two threads at once: the hub reads it on its one worker thread, where the sensor reports too.
 */
class PressureSource(private val book: Book, private val sensors: SensorManager?) : SensorEventListener {
    private val sensor: Sensor? = sensors?.getDefaultSensor(Sensor.TYPE_PRESSURE)
    /** Whether this phone has a barometer the app can read. */
    val available: Boolean get() = sensor != null

    private var record = PressureRecord.from(book.prefs.getString(Book.PRESSURE, null))
    private var altitude: Double? = null                           // the ground's height at the place: memory only
    private var fromWeather: Double? = null                        // worked out from the weather's pressure: memory only
    private var from: TypedAltitude.From? = null                   // where the altitude in use came from
    private var unplacedSince: Long? = null                        // the barometer reads, with no altitude, since
    private var wants = false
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
        fromWeather = null; unplacedSince = null
    }

    /** What the app's words about Pressure need: whether the phone has a barometer, where the altitude in use came
     *  from (null: none yet, or no barometer to need one), and whether the barometer has read for a while with none. */
    data class State(val barometer: Boolean, val from: TypedAltitude.From?, val wantsAltitude: Boolean)
    @Synchronized fun state() = State(available, from, wants)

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
        return again(now)
    }

    /** The typed altitude changed or went (Settings, the declaration): what stands is used at once. */
    @Synchronized fun typedChanged(now: Long): Boolean = again(now)

    /** The sky's place moved: the altitude worked out for the old one goes, and the weather's next answer gives a new one. */
    @Synchronized fun placeMoved() { fromWeather = null }

    /** The last reading of the phone's own pressure reduced again, if it is recent enough. */
    private fun again(now: Long): Boolean {
        val p = raw ?: return false
        return if (now - rawAt <= STALE) reduce(p, now) else false
    }

    /** A reading of the pressure where the phone is, hPa: reduced, kept every five minutes, its trend worked out. True
     *  when the ring's figure or trend changed, or the minute did. */
    @Synchronized fun station(hPa: Double, now: Long): Boolean {
        if (!hPa.isFinite() || hPa < 300 || hPa > 1100) return false
        raw = hPa; rawAt = now
        return reduce(hPa, now)
    }

    private fun reduce(hPa: Double, now: Long): Boolean {
        val pick = TypedAltitude.pick(AltitudeBook.typed(book.prefs), altitude, fromWeather)
        from = pick?.first
        if (pick == null) {
            // no altitude yet: no sea-level figure, and the instrument stands empty; after a while the app offers the
            // typed one
            val since = unplacedSince ?: now.also { unplacedSince = it }
            if (now - since >= TypedAltitude.WAIT) wants = true
            return false
        }
        unplacedSince = null; wants = false
        return seaLevel(Barometer.seaLevel(hPa, pick.second), now, now)
    }

    /** The weather service's sea-level pressure, hPa, and when the service last stood by it. For a phone with no
     *  barometer it is Pressure's figure. On a phone with one it is never drawn: it only gives an altitude, once,
     *  where no other is known (none typed, no ground's height), and the barometer moves the needle from there. */
    @Synchronized fun fallback(hPa: Double?, answered: Long, now: Long): Boolean {
        if (hPa == null) return false
        if (!available) return seaLevel(hPa, answered, now)
        if (fromWeather != null || altitude != null || AltitudeBook.typed(book.prefs) != null) return false
        val p = raw?.takeIf { now - rawAt <= STALE } ?: return false
        fromWeather = Barometer.altitude(p, hPa) ?: return false
        return reduce(p, now)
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
