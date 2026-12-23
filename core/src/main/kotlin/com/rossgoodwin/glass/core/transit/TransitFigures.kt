package com.rossgoodwin.glass.core.transit

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/*
 * The flight's figures as words for the display, and the words they need from the caller. core holds no word a user
 * reads: the app fills Legends from its strings. From TransitFigures.swift.
 */
data class Legends(
    /** Each body's name. */
    val names: Map<Orb, String>,
    /** Units: the speed of light, km a second, km, thousands and millions of km, astronomical units. */
    val c: String, val kmPerSecond: String, val km: String, val thousandKm: String, val millionKm: String, val au: String,
    /** Units of time. */
    val seconds: String, val minutes: String, val hours: String, val days: String,
    /** After a span of time: how old a body's light is, and how long the leg has left. */
    val ago: String, val toGo: String,
    /** After a body's name, in the warning. */
    val ahead: String,
    /** Before the two clocks, and after the lag between them. */
    val system: String, val own: String, val behind: String,
) {
    /** A body's name: an Orb's from `names`; a moon's or an asteroid's its own proper name, which is data. */
    fun name(b: Body): String = b.orb?.let { names[it] } ?: b.name ?: ""

    companion object {
        /** Placeholder English for tests and for looking at frames. None of it ships. */
        val draft = Legends(
            names = mapOf(Orb.SUN to "Sun", Orb.MERCURY to "Mercury", Orb.VENUS to "Venus", Orb.EARTH to "Earth", Orb.MOON to "Moon",
                Orb.MARS to "Mars", Orb.JUPITER to "Jupiter", Orb.SATURN to "Saturn", Orb.URANUS to "Uranus", Orb.NEPTUNE to "Neptune",
                Orb.PLUTO to "Pluto"),
            c = "c", kmPerSecond = "km/s", km = "km", thousandKm = "thousand km", millionKm = "million km", au = "AU",
            seconds = "s", minutes = "min", hours = "h", days = "d", ago = "ago", toGo = "to go", ahead = "ahead",
            system = "UTC", own = "ship", behind = "behind")
    }
}

data class Range(val figure: String, val unit: String)

/** A number to so many places, rounded as C's printf rounds it (the exact value, a tie to the even figure). */
internal fun fixed(x: Double, places: Int): String {
    if (!x.isFinite()) return if (x.isNaN()) "nan" else if (x > 0) "inf" else "-inf"
    val s = BigDecimal(x).setScale(places, RoundingMode.HALF_EVEN).toPlainString()
    return if (x < 0 || (x == 0.0 && 1 / x < 0)) (if (s.startsWith("-")) s else "-$s") else s
}

internal fun two(n: Int): String = if (n in 0..9) "0$n" else n.toString()

object Figures {
    /** A whole number with its thousands apart: 59,958. */
    fun grouped(n: Int): String {
        val digits = abs(n.toLong()).toString()
        val out = StringBuilder()
        for ((i, ch) in digits.withIndex()) {
            if (i > 0 && (digits.length - i) % 3 == 0) out.append(",")
            out.append(ch)
        }
        return if (n < 0) "-$out" else out.toString()
    }

    /** A speed (km/s) as a part of the speed of light, three places: 0.200. */
    fun partOfLight(speed: Double): String = fixed(abs(speed) / Transit.c, 3)

    /**
     * A distance in the unit that suits it: whole km under ten thousand, thousands of km under a million, millions
     * of km under a tenth of an astronomical unit, astronomical units beyond.
     */
    fun range(km: Double, l: Legends): Range {
        val k = if (km.isFinite()) max(0.0, km) else 0.0
        if (k < 9_999.5) return Range(grouped(roundAway(k).toInt()), l.km)
        if (k < 999_500) { val v = k / 1000; return Range(fixed(v, if (v < 99.95) 1 else 0), l.thousandKm) }
        if (k < Transit.au / 10) { val v = k / 1e6; return Range(fixed(v, if (v < 9.995) 2 else 1), l.millionKm) }
        val v = k / Transit.au
        return Range(fixed(v, if (v < 9.9995) 3 else 2), l.au)
    }

    /** The same as one string: "35.8 thousand km". */
    fun rangeLine(km: Double, l: Legends): String { val r = range(km, l); return r.figure + " " + r.unit }

    /** A span of time in its two largest units: "0.4 s", "42 s", "8 min 19 s", "4 h 09 min", "2 d 03 h". */
    fun span(seconds: Double, l: Legends): String {
        val s = if (seconds.isFinite()) max(0.0, seconds) else 0.0
        if (s < 9.95) return fixed(s, 1) + " " + l.seconds
        val n = roundAway(s).toLong()
        if (n < 60) return "$n ${l.seconds}"
        if (n < 3600) return "${n / 60} ${l.minutes} " + two((n % 60).toInt()) + " ${l.seconds}"
        val m = roundAway(s / 60).toLong()
        if (m < 1440) return "${m / 60} ${l.hours} " + two((m % 60).toInt()) + " ${l.minutes}"
        val h = roundAway(s / 3600).toLong()
        return "${h / 24} ${l.days} " + two((h % 24).toInt()) + " ${l.hours}"
    }

    /** The time of day of a moment (seconds since 1970) as the Solar System's clock shows it: UTC, HH:MM:SS. */
    fun clock(t: Double): String {
        val day = floor(if (t.isFinite()) t else 0.0).toLong(); val s = (((day % 86_400) + 86_400) % 86_400).toInt()
        return two(s / 3600) + ":" + two(s / 60 % 60) + ":" + two(s % 60)
    }

    /** Time elapsed, as a clock that keeps counting: HH:MM:SS, with whole days before it once there are any. */
    fun elapsed(seconds: Double, l: Legends): String {
        val s = floor(if (seconds.isFinite()) max(0.0, seconds) else 0.0).toLong()
        val hms = two((s / 3600 % 24).toInt()) + ":" + two((s / 60 % 60).toInt()) + ":" + two((s % 60).toInt())
        return if (s >= 86_400) "${s / 86_400} ${l.days} $hms" else hms
    }

    /** A heading as three figures, 000 to 359. */
    fun heading(degrees: Double): String {
        val d = roundAway(if (degrees.isFinite()) degrees else 0.0).toLong()
        val n = (((d % 360) + 360) % 360).toInt()
        return (if (n < 10) "00" else if (n < 100) "0" else "") + n
    }

    /**
     * Seconds a leg has left over `km` at a cruising speed (km/s). A leg that stops spends its last stretch braking
     * at four fifths of the drive (as the autopilot does), which takes twice as long as cruising it.
     */
    fun toGo(km: Double, cruise: Double, stops: Boolean): Double {
        val v = max(cruise, 1.0); val d = max(0.0, km)
        if (!stops) return d / v
        val a = 0.8 * Envelope.thrust; val brake = v * v / (2 * a)
        return if (d < brake) sqrt(2 * d / a) else d / v + v / (2 * a)
    }
}
