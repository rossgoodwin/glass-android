package com.rossgoodwin.glass.core.instruments

import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * What a screen reader says for the instruments. The glass's drawing is hidden from it, so each instrument gets an
 * element of its own where it stands. Its label is the name the ring draws; its value is the figure the ring draws, in
 * words where a sign or a unit would be read as a symbol, or "No reading" whenever the ring draws nothing there: no
 * reading yet, or one gone past AGE_GONE, so the screen reader never speaks a figure the glass has let go.
 *
 * BoardVoice is the board's three, Kp, the news tone and the chatter. The figures are the ring's own: Kp to a tenth,
 * the tone to a tenth with its sign, the chatter whole. The tone's sign is said as a word, and a tone that rounds to
 * 0.0 has none, where the ring draws "+0.0" or "-0.0". InstrumentVoice is all eight, the board's three among them.
 *
 * The words are the app's (its strings, by these keys with dots turned to underscores); this only picks which and with
 * what figure.
 */
object BoardVoice {
    /** The three, in the ring's order. */
    val GAUGES = listOf("kp", "tone", "hush")

    /** What one says: which of the app's words, with which figure. */
    sealed class Said {
        data class Kp(val figure: String) : Said()            // "1.7"
        data class ToneUp(val figure: String) : Said()        // "0.4": the tone above zero
        data class ToneDown(val figure: String) : Said()      // "1.2": the tone below zero
        object ToneEven : Said()                              // the tone rounds to 0.0
        data class Chatter(val perSecond: Int) : Said()       // posts a second, whole
        object Empty : Said()                                 // "No reading"
    }

    /** The key for an instrument's name (its label), looked up whole. */
    fun labelKey(id: String) = when (id) { "kp" -> "board.kp"; "tone" -> "board.tone"; else -> "board.hush" }

    /** What `id` says now, from the ring's holder; `have` is whether the ring draws it. */
    fun said(id: String, r: Readings?, have: Boolean): Said {
        if (!have || r == null) return Said.Empty
        return when (id) {
            "kp" -> r.kp?.let { Said.Kp(Readings.fixed1(it)) } ?: Said.Empty
            "tone" -> {
                val z = r.tone ?: return Said.Empty
                val f = Readings.fixed1(abs(z))
                if (f == "0.0") Said.ToneEven else if (z > 0) Said.ToneUp(f) else Said.ToneDown(f)
            }
            "hush" -> r.hush?.let { Said.Chatter(Readings.jsRound(it).toInt()) } ?: Said.Empty
            else -> Said.Empty
        }
    }

    /** All three at once, as the app publishes them. */
    fun all(r: Readings?, have: (String) -> Boolean): Map<String, Said> = GAUGES.associateWith { said(it, r, have(it)) }
}

/** All eight for a screen reader: each instrument's name key, and what it says now. */
object InstrumentVoice {
    sealed class Said {
        /** Whole hectopascals, and the trend (rising, falling, steady) once three hours have been read. */
        data class Pressure(val hPa: Int, val trend: String?) : Said()
        /** Where the wind blows from, whole degrees, and whole knots. */
        data class Wind(val from: Int, val knots: Int) : Said()
        /** Whole degrees Celsius, and the figure unrounded, for a phone that reads in Fahrenheit (rounded there, after the change). */
        data class Air(val celsius: Int, val tempC: Double = celsius.toDouble()) : Said()
        /** Whole percent. */
        data class Cloud(val percent: Int) : Said()
        /** Rising or falling; `tide` when it is the tide alone, worked out on the phone. */
        data class Sea(val rising: Boolean, val tide: Boolean = false) : Said()
        /** One of the board's three. */
        data class Board(val said: BoardVoice.Said) : Said()
        object Empty : Said()
    }

    /** The key for an instrument's name. */
    fun labelKey(id: String) = when (id) {
        "baro" -> "pressure.card.title"
        "wind" -> "weather.wind"
        "temp" -> "weather.temp"
        "cloud" -> "weather.cloud"
        "tide" -> "sea.card.title"
        else -> BoardVoice.labelKey(id)
    }

    /** What `id` says now; `have` is whether the ring draws it. */
    fun said(id: String, r: Readings?, have: Boolean): Said {
        if (!have || r == null) return Said.Empty
        val w = r.wx
        return when (id) {
            "baro" -> w?.baro?.let { Said.Pressure(it.toInt(), w.trend?.takeIf { t -> t in Barometer.trends }) } ?: Said.Empty
            "wind" -> { val d = w?.windDir; val k = w?.windKt; if (d == null || k == null) Said.Empty else Said.Wind(d.toInt(), k.toInt()) }
            "temp" -> w?.tempC?.let { Said.Air(it.roundToInt(), it) } ?: Said.Empty
            "cloud" -> w?.cloud?.let { Said.Cloud(it.toInt()) } ?: Said.Empty
            "tide" -> r.sea?.let { Said.Sea(it.state == "rising", it.tide) } ?: Said.Empty
            "kp", "tone", "hush" -> when (val s = BoardVoice.said(id, r, true)) { BoardVoice.Said.Empty -> Said.Empty; else -> Said.Board(s) }
            else -> Said.Empty
        }
    }

    /** All eight, in the ring's order. */
    fun all(r: Readings?, have: (String) -> Boolean): List<Pair<String, Said>> = Readings.GAUGES.map { it to said(it, r, have(it)) }
}
