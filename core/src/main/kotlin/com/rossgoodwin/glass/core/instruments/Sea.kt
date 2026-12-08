package com.rossgoodwin.glass.core.instruments

import java.nio.ByteBuffer
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The Sea: NOAA's sea-level forecast, tide and surge together, read on the phone from the board's one copy, so the
 * place never leaves the phone. This file is the pure half: reading the copy, picking the forecast place nearest the
 * phone's, and the level at any moment between the copy's hours. The asking is the app's.
 *
 * The copy: STOFS-2D-Global's forecast places (about 1,700), each with a level every hour in whole centimeters, from
 * 12 hours before NOAA's run to 48 after. Big-endian: "SEA1", t0 (float64, seconds since 1970: the first hour), fetched
 * (float64, seconds), hours (uint16), places (uint16), then each place's latitude and longitude (float32 each), then
 * each place's levels (int16 each, place by place).
 *
 * In time: a Catmull-Rom curve through the four hours around the moment (straight between the two at either end of
 * the copy). In space: the nearest place alone, within LIMIT; with none that near, the Sea stands empty (inland, and
 * much of the world's coast).
 *
 * The ring draws 25 hours with a dot for now: the levels at now - 12 h to now + 12 h, so the dot sits on the level
 * now, at the middle, and the line moves with the clock.
 */
object Sea {
    /** The board's address for the copy. */
    const val URL = "https://board.rossgoodwin.com/sea"
    /** The farthest a forecast place may be from the phone and still stand for its sea (km). */
    const val LIMIT = 25.0
    /** An hour the copy has no level for. */
    const val NONE: Short = -32768
    /** NOAA runs the forecast every six hours; the board's copy changes no more often. */
    const val RUN = 6 * 3600 * 1000L
    /** The ring's span either side of now, in hours. */
    const val SPAN = 12
    /** The board looks for a new run once an hour. */
    const val LOOK = 3600 * 1000L
    const val RETRY = 30 * 60 * 1000L
    /** The ring's instrument and its source's name. */
    const val GAUGE = "tide"
    const val SOURCE = "gnd"

    class Bad(what: String) : Exception(what)

    /** t0: the first hour; fetched: when the board made the copy (ms since 1970). cm is place-major: place j's hour k
     *  at j * hours + k. */
    class Copy(val t0: Long, val fetched: Long, val hours: Int, val lat: FloatArray, val lon: FloatArray, val cm: ShortArray) {
        val places: Int get() = lat.size
        fun series(j: Int): ShortArray = cm.copyOfRange(j * hours, (j + 1) * hours)
    }

    /** The board's bytes. */
    fun decode(b: ByteArray): Copy {
        if (b.size < 24) throw Bad("short")
        if (b[0].toInt() != 83 || b[1].toInt() != 69 || b[2].toInt() != 65 || b[3].toInt() != 49) throw Bad("not the sea's copy")
        val v = ByteBuffer.wrap(b)   // big-endian by default
        val t0 = v.getDouble(4); val fetched = v.getDouble(12)
        val h = v.getShort(20).toInt() and 0xffff; val n = v.getShort(22).toInt() and 0xffff; val l = 24 + n * 8
        if (b.size != l + n * h * 2) throw Bad("the wrong size")
        if (!t0.isFinite() || !fetched.isFinite()) throw Bad("no time")
        val lat = FloatArray(n) { v.getFloat(24 + it * 8) }; val lon = FloatArray(n) { v.getFloat(28 + it * 8) }
        val cm = ShortArray(n * h) { v.getShort(l + it * 2) }
        return Copy((t0 * 1000).roundToLong(), (fetched * 1000).roundToLong(), h, lat, lon, cm)
    }

    /** Great-circle distance, km. */
    fun km(a1: Double, o1: Double, a2: Double, o2: Double): Double {
        val r = Math.PI / 180; val dA = (a2 - a1) * r; val dO = (o2 - o1) * r
        val h = sin(dA / 2) * sin(dA / 2) + cos(a1 * r) * cos(a2 * r) * sin(dO / 2) * sin(dO / 2)
        return 6371 * 2 * asin(min(1.0, sqrt(h)))
    }

    class Near(val place: Int, val km: Double)

    /** The forecast place nearest the phone, if one lies within LIMIT. */
    fun nearest(c: Copy, lat: Double, lon: Double): Near? {
        var best: Near? = null
        for (j in 0 until c.places) {
            val d = km(lat, lon, c.lat[j].toDouble(), c.lon[j].toDouble())
            if (d <= LIMIT && d < (best?.km ?: Double.POSITIVE_INFINITY)) best = Near(j, d)
        }
        return best
    }

    /** The level (cm) at hour `x` counted from the copy's first hour (fractions between), or null outside the copy or
     *  where an hour it needs is missing. */
    fun level(v: ShortArray, x: Double): Double? {
        val n = v.size
        if (n < 2 || !(x >= 0) || x > (n - 1).toDouble()) return null
        val i = min(floor(x).toInt(), n - 2); val u = x - i
        fun at(k: Int): Double? = if (v[k] == NONE) null else v[k].toDouble()
        val p1 = at(i) ?: return null; val p2 = at(i + 1) ?: return null
        val p0 = if (i >= 1) at(i - 1) else null; val p3 = if (i + 2 < n) at(i + 2) else null
        if (p0 == null || p3 == null) return p1 + u * (p2 - p1)
        val a = 2 * p1; val b = -p0 + p2; val c = 2 * p0 - 5 * p1 + 4 * p2 - p3; val d = -p0 + 3 * p1 - 3 * p2 + p3
        return 0.5 * (a + b * u + c * u * u + d * u * u * u)
    }

    /** The ring's sea for the place at `now` (ms): 25 levels in meters from 12 hours back to 12 ahead, the dot on now,
     *  rising or falling by the next six minutes. Null when the copy doesn't reach far enough either way. */
    fun reading(c: Copy, place: Int, now: Long): Readings.Sea? {
        val s = c.series(place); val h = (now - c.t0) / 3_600_000.0
        val sl = (-SPAN..SPAN).map { k -> (level(s, h + k) ?: return null) / 100 }
        val a = level(s, h) ?: return null; val b = level(s, h + 0.1) ?: return null
        return Readings.Sea(sl, SPAN, if (b >= a) "rising" else "falling")
    }

    /** Into the ring's holder: the sea for the place now; null (the Sea empty) with no place near enough, or once the
     *  copy no longer reaches 12 hours either side of now. A forecast is as good at its 40th hour as its 4th for the
     *  ring's purpose, so the Sea counts as fresh while the copy covers now (its source's time is now). */
    fun apply(c: Copy?, place: Int?, r: Readings, now: Long) {
        val s = if (c != null && place != null) reading(c, place, now) else null
        if (s == null) { r.sea = null; r.got.remove(SOURCE); return }
        r.sea = s; r.got[SOURCE] = now
    }

    /** When to ask the board for the copy, from what the app knows in memory (ms). */
    class Asking {
        var fetched: Long? = null; private set
        var answered: Long? = null; private set
        var failed: Long? = null; private set
        var out = false; private set

        /** Only while the glass shows, with a place known; on showing with no copy; then once NOAA's next run can have
         *  reached the board (the copy's own time and RUN), and no sooner than an hour after the last answer, which is
         *  how often the board looks; half an hour after a failure. */
        fun due(showing: Boolean, placed: Boolean, now: Long): Long? {
            if (!showing || !placed || out) return null
            failed?.let { return it + RETRY }
            val a = answered ?: return now
            return maxOf((fetched ?: a) + RUN, a + LOOK)
        }
        fun asked() { out = true }
        fun answered(c: Copy?, now: Long) { out = false; failed = null; answered = now; fetched = c?.fetched }
        fun failed(now: Long) { out = false; failed = now }
    }
}
