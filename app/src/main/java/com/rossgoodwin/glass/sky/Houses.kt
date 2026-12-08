package com.rossgoodwin.glass.sky

import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.siderealTime
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/*
 * The houses, ported from the page's ui.js (ascendant, placidus, eclHor, houseOf; the note above placidus there has
 * the author's go of 2026-11-26 and the check against Swiss Ephemeris). The glass draws the houses of the sky over the
 * place under Setup, as they stand at that moment, never the chart of birth's.
 *
 * Placidus cuts each half of a point's daily arc into three equal stretches of time; a house begins where the zodiac
 * crosses one of those cuts. A cusp is a tropical longitude of date, like everything else here. Past about 66.5 degrees
 * of latitude some of the zodiac never rises or never sets, and placidus gives null: the glass draws no houses.
 */
object Houses {
    private fun T(ms: Long) = (ms / 864e5 + 2440587.5 - 2451545) / 36525
    private fun w(x: Double): Double { val r = x % 360; return if (r < 0) r + 360 else r }
    private fun st(ms: Long) = siderealTime(Time.fromMillisecondsSince1970(ms))

    /** The ascendant: the point of the zodiac rising in the east at ms, over lat, lon. */
    fun ascendant(ms: Long, lat: Double, lon: Double): Double {
        val eps = (23.4392911 - 0.0130042 * T(ms)) * RAD; val th = w(st(ms) * 15 + lon) * RAD
        return w(atan2(cos(th), -(sin(th) * cos(eps) + tan(lat * RAD) * sin(eps))) / RAD)
    }

    /** The twelve cusps, 1st to 12th, or null where Placidus has no answer. */
    fun placidus(ms: Long, lat: Double, lon: Double): DoubleArray? {
        val e = 23.4392911 - 0.0130042 * T(ms); val eps = e * RAD
        if (!lat.isFinite() || !lon.isFinite() || abs(lat) >= 90 - e) return null
        val ramc = w(st(ms) * 15 + lon); val tf = tan(lat * RAD)
        fun onEcl(ra: Double) = w(atan2(sin(ra * RAD), cos(ra * RAD) * cos(eps)) / RAD)   // the point of the zodiac at that right ascension
        fun cusp(F: Double, up: Boolean): Double {   // F: the share of the semi-arc; up: above the horizon (11th, 12th) or below (2nd, 3rd)
            var L = onEcl(ramc + if (up) 90 * F else 180 - 90 * F)
            for (k in 0 until 60) {
                val x = tf * tan(asin(sin(eps) * sin(L * RAD))); if (abs(x) > 1) return Double.NaN
                val ad = asin(x) / RAD; val n = onEcl(if (up) ramc + F * (90 + ad) else ramc + 180 - F * (90 - ad))
                if (abs(((n - L + 540) % 360) - 180) < 1e-7) return n
                L = n
            }
            return L
        }
        val asc = ascendant(ms, lat, lon); val mc = onEcl(ramc)
        val c = doubleArrayOf(asc, cusp(2.0 / 3, false), cusp(1.0 / 3, false), w(mc + 180), 0.0, 0.0, w(asc + 180), 0.0, 0.0, mc, cusp(1.0 / 3, true), cusp(2.0 / 3, true))
        if (c.any { !it.isFinite() }) return null
        c[4] = w(c[10] + 180); c[5] = w(c[11] + 180); c[7] = w(c[1] + 180); c[8] = w(c[2] + 180)
        return c
    }

    /** houseOf: the house (1 to 12) a longitude falls in. */
    fun houseOf(lon: Double, c: DoubleArray): Int {
        for (i in 0 until 12) { val a = w(lon - c[i]); val s = w(c[(i + 1) % 12] - c[i]); if (a < s) return i + 1 }
        return 1
    }

    /**
     * eclHor: where a point of the zodiac stands in the sky, from its longitude along the zodiac and its latitude off it:
     * [compass bearing (true, clockwise from north), height above the horizon, negative below it].
     */
    fun eclHor(L: Double, B: Double, ms: Long, lat: Double, lon: Double): DoubleArray {
        val eps = (23.4392911 - 0.0130042 * T(ms)) * RAD; val th = (st(ms) * 15 + lon) * RAD; val l = L * RAD; val b = B * RAD; val f = lat * RAD
        val x = cos(b) * cos(l); val y = cos(b) * sin(l) * cos(eps) - sin(b) * sin(eps); val z = cos(b) * sin(l) * sin(eps) + sin(b) * cos(eps)
        val ra = atan2(y, x); val dec = asin(max(-1.0, min(1.0, z))); val H = th - ra
        return doubleArrayOf(w(atan2(-cos(dec) * sin(H), sin(dec) * cos(f) - cos(dec) * cos(H) * sin(f)) / RAD),
            asin(max(-1.0, min(1.0, sin(dec) * sin(f) + cos(dec) * cos(f) * cos(H)))) / RAD)
    }
}
