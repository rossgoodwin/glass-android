package com.rossgoodwin.glass.core.instruments

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/*
 * The plain holder of readings the instruments read, as Glass for iOS keeps it. Nothing here fetches anything: whatever
 * fills this holder lives in the app. It keeps nothing on the phone: every figure lives here and goes when the glass
 * does. A source that stops answering keeps its last figures here and ages on the glass.
 */
class Readings {
    /** The weather. Any of it may be missing. */
    data class Wx(
        val baro: Double? = null,        // whole hectopascals, at sea level
        val trend: String? = null,       // rising, falling or steady
        val windDir: Double? = null,     // degrees from true north, where the wind blows from
        val windKt: Double? = null,      // whole knots
        val tempC: Double? = null,
        val cloud: Double? = null,       // whole percent
    )
    /** The sea's level by the hour (gaps as null), the hour that is now, and whether it is rising or falling. `from`
     *  is where it comes from: NOAA's forecast (tide and surge together), or the tide alone worked out on the phone
     *  from a gauge's constants or the open coast's model (Tide.kt), with no surge and no weather in it. */
    data class Sea(val sl: List<Double?>, val i: Int, val state: String, val from: SeaTier = SeaTier.NOAA) {
        val tide: Boolean get() = from != SeaTier.NOAA
    }

    var wx: Wx? = null
    var kp: Double? = null
    var tone: Double? = null
    var hush: Double? = null
    var sea: Sea? = null
    /** When each source last answered, in milliseconds: by instrument (baro, wind, temp, cloud) or by source (gnd, spc,
     *  tone, hush). A source with no time counts as fresh. */
    val got = HashMap<String, Long>()
    /** When this phone last had a reading handed to it, by the same names, on the phone's own clock. Only the news
     *  tone sets it (Board.apply): its dots go by this, not by the reading's age, so the feed's own lag draws whole. */
    val heard = HashMap<String, Long>()

    companion object {
        /** The eight, in the ring's order. */
        val GAUGES = listOf("baro", "wind", "temp", "tide", "kp", "tone", "hush", "cloud")
        /** Each instrument's source, by the name its time is kept under when it has none of its own. */
        val GAUGE_SRC = mapOf("baro" to "wx", "wind" to "wx", "temp" to "wx", "cloud" to "wx", "tide" to "gnd", "kp" to "spc", "tone" to "tone", "hush" to "hush")
        /** From half an hour without a fresh reading the drawing breaks into dots; past two hours it leaves the glass. */
        const val AGE_DOT = 30 * 60000L
        const val AGE_GONE = 120 * 60000L

        /** A figure to one decimal, a tie rounding away from zero, as the ring draws it. */
        fun fixed1(x: Double): String {
            val s = BigDecimal(x).setScale(1, RoundingMode.HALF_UP).toPlainString()
            return if (x < 0 && !s.startsWith("-")) "-$s" else s
        }
        /** Rounding as the ring's whole figures do: a tie goes up. */
        fun jsRound(x: Double) = floor(x + 0.5)
        /** Rounding to the nearest whole, a tie going away from zero. */
        fun away(x: Double) = if (x < 0) -floor(-x + 0.5) else floor(x + 0.5)
    }

    /** How old an instrument's reading is: by its own time, or its source's; none counts as fresh. */
    fun age(id: String, now: Long): Long { val t = got[id] ?: got[GAUGE_SRC[id]] ?: return 0L; return now - t }

    /** How far into dots an instrument's drawing has gone: 0 whole, 1 all dots. An instrument whose holder says when
     *  the phone last heard it (`heard`, the news tone alone) goes by that, so a reading the board is still handing
     *  over draws whole however far its feed runs behind, and the dots mean the board has stopped answering this
     *  phone. It still leaves by its reading's age (have). */
    fun old(id: String, now: Long): Double {
        val a = heard[id]?.let { now - it } ?: age(id, now)
        return max(0.0, min(1.0, (a - AGE_DOT).toDouble() / (AGE_GONE - AGE_DOT)))
    }

    /** Whether the ring draws the instrument: it has a figure, and the figure is no older than AGE_GONE. */
    fun have(id: String, now: Long): Boolean {
        if (age(id, now) > AGE_GONE) return false
        return when (id) {
            "tide" -> sea != null
            "kp" -> kp != null
            "tone" -> tone != null
            "hush" -> hush != null
            "baro" -> wx?.baro != null
            "wind" -> wx?.windDir != null && wx?.windKt != null
            "temp" -> wx?.tempC != null
            "cloud" -> wx?.cloud != null
            else -> false
        }
    }
}

/** The Sea's tiers, named apart from the holder's own Sea. */
typealias SeaTier = Sea.Tier
