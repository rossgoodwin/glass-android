package com.rossgoodwin.glass.core.place

import com.rossgoodwin.glass.core.instruments.Json
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/*
 * The place a user types in: an address or a latitude and longitude, kept on the phone (the declaration's
 * `typedPlace` row) until cleared. While one stands it places the sky, the weather and the Sea in place of the
 * phone's own fixes; cleared, the phone's location takes over again.
 *
 * The rule behind it: nothing the app retrieves by itself is the only way in. Where Glass works something out
 * automatically (a place, an altitude), the user can type it instead, and can ask for the automatic one again.
 *
 * Kept rounded to STEP (a hundredth of a degree, about a kilometer, as the weather's spot is): enough for the sky,
 * the weather and the Sea, and no closer to a doorstep than that. An address is never kept: the app keeps the
 * coordinates the address service's answer gave, rounded the same way.
 */
object TypedPlace {
    /** Degrees a kept place is rounded to. */
    const val STEP = 0.01

    data class Point(val lat: Double, val lon: Double)

    private fun away(x: Double) = if (x < 0) -floor(-x + 0.5) else floor(x + 0.5)

    /** A latitude and longitude rounded to STEP, or null if either is out of range or not finite. */
    fun rounded(lat: Double, lon: Double): Point? {
        if (!lat.isFinite() || !lon.isFinite() || abs(lat) > 90 || abs(lon) > 180) return null
        fun r(v: Double) = away(v / STEP) / away(1 / STEP)
        // -0.00 kept as 0
        return Point(r(lat) + 0.0, r(lon) + 0.0)
    }

    private val token = Regex("""[+-]?\d+(?:\.\d+)?|[NSEW]|\S+""")
    private val figure = Regex("""[+-]?\d+(?:\.\d+)?""")
    private val letters = setOf("N", "S", "E", "W")

    /** Coordinates as a person types them: "40.7128, -74.006", "40.7128 -74.006", "40.7128° N, 74.006° W",
     *  "N 40.7128 W 74.006". Latitude first; a hemisphere letter on either side of a figure sets its sign. Anything
     *  else (an address, one figure, three) is null, so the caller can have it found as an address. */
    fun coordinates(typed: String): Point? {
        var s = typed.uppercase(Locale.ROOT)
        for (c in listOf("°", "º", "′", "'", "″", "\"", ",", ";", "/")) s = s.replace(c, " ")
        // the figures and the hemisphere letters, in order; anything else and it's an address
        val tokens = token.findAll(s).map { it.value }.toList()
        fun num(t: String): Double? = if (figure.matches(t)) t.toDoubleOrNull() else null
        val figures: List<Double>; val marks: List<String?>
        when {
            tokens.size == 2 -> { figures = tokens.mapNotNull(::num); marks = listOf(null, null) }                        // 40.71 -74.01
            tokens.size == 4 && tokens[0] in letters && tokens[2] in letters -> {                                           // N 40.71 W 74.01
                figures = listOf(tokens[1], tokens[3]).mapNotNull(::num); marks = listOf(tokens[0], tokens[2])
            }
            tokens.size == 4 && tokens[1] in letters && tokens[3] in letters -> {                                           // 40.71 N 74.01 W
                figures = listOf(tokens[0], tokens[2]).mapNotNull(::num); marks = listOf(tokens[1], tokens[3])
            }
            else -> return null
        }
        if (figures.size != 2) return null
        var lat = figures[0]; var lon = figures[1]
        when (marks[0]) {
            "S" -> lat = -abs(lat)
            "N" -> lat = abs(lat)
            null -> {}
            else -> return null   // E or W first: not latitude first
        }
        when (marks[1]) {
            "W" -> lon = -abs(lon)
            "E" -> lon = abs(lon)
            null -> {}
            else -> return null
        }
        return rounded(lat, lon)
    }

    /** A place as it is kept: {"lat":42.36,"lon":-71.06}. */
    fun json(p: Point): String = String.format(Locale.ROOT, "{\"lat\":%.2f,\"lon\":%.2f}", p.lat, p.lon)

    /** A kept place read back: null for anything missing, malformed or out of range (never trusted blindly). */
    fun read(json: String?): Point? {
        if (json == null) return null
        return try {
            val o = Json.obj(Json.parse(json)) ?: return null
            val lat = Json.num(o["lat"]) ?: return null; val lon = Json.num(o["lon"]) ?: return null
            rounded(lat, lon)
        } catch (e: Json.Bad) { null }
    }

    /** The place as Settings shows it: "40.71, -74.01". */
    fun shown(p: Point): String = String.format(Locale.ROOT, "%.2f, %.2f", p.lat, p.lon)
}
