package com.rossgoodwin.glass.core.place

import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * "Where is Mars", answered on the phone. Nothing here reaches the network.
 *
 * The order: the risk screen comes before any reading, so an answer waits for "I understand"; the sky the user chose
 * sizes the answer, so a body past it isn't named, and with no sky chosen yet nothing is; then a place, without which
 * no body can be placed. Only once all three pass does the app read the place, so a refused answer reads nothing of
 * the phone's.
 *
 * Directions are true bearings (the compass rules the glass): azimuth from true north, eight points, and the height
 * above or below the horizon, from the same arithmetic as the glass. The sky's arithmetic lives with the glass, so it
 * comes in as a function: a body's azimuth and height in degrees for a moment and a place, or null.
 */
object Where {
    sealed class Answer {
        /** The risk screen hasn't been accepted yet: open Glass first. */
        object Risk : Answer()
        /** No sky has been chosen yet. */
        object NoSky : Answer()
        /** The body lies past the sky chosen, or is no body at all. */
        object Past : Answer()
        /** No place yet (no location allowed, or no fix). */
        object NoPlace : Answer()
        /** Above the horizon (or on it): the point it stands toward (0 north, clockwise in eighths), its azimuth and
         *  its height, whole degrees. */
        data class Up(val point: Int, val azimuth: Int, val height: Int) : Answer()
        /** Below the horizon: the point it lies toward and how far down, whole degrees (positive). */
        data class Down(val point: Int, val azimuth: Int, val depth: Int) : Answer()
    }

    /** The gates, before anything of the phone's is read: null when the answer may go on to the place. `inSky` says
     *  whether the sky chosen holds the body; null when no sky has been chosen. */
    fun gate(body: String, risked: Boolean, inSky: ((String) -> Boolean)?): Answer? {
        if (!risked) return Answer.Risk
        if (inSky == null) return Answer.NoSky
        if (!inSky(body)) return Answer.Past
        return null
    }

    /** Where the body stands, from its azimuth and height (degrees): `altAz` is the sky's own arithmetic. */
    fun locate(altAz: DoubleArray?): Answer {
        if (altAz == null || altAz.size < 2 || !altAz[0].isFinite() || !altAz[1].isFinite()) return Answer.NoPlace
        val az = (altAz[0] % 360 + 360) % 360
        val p = point(az); val a = az.roundToInt() % 360
        return if (altAz[1] >= 0) Answer.Up(p, a, altAz[1].roundToInt()) else Answer.Down(p, a, (-altAz[1]).roundToInt())
    }

    /** The whole answer: the gates, then the place (null: none), then the sky. */
    fun answer(body: String, risked: Boolean, inSky: ((String) -> Boolean)?, place: Pair<Double, Double>?,
               altAz: (body: String, lat: Double, lon: Double) -> DoubleArray?): Answer {
        gate(body, risked, inSky)?.let { return it }
        if (place == null) return Answer.NoPlace
        return locate(altAz(body, place.first, place.second))
    }

    /** Eight points of the compass, each 45 degrees wide and centered on its bearing: 0 north, 1 northeast, to 7
     *  northwest. */
    fun point(azimuth: Double): Int = floor((azimuth + 22.5) / 45).toInt() % 8
    val pointNames = listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")
    /** The key for a point's word, worded by the app. */
    fun pointKey(p: Int) = "where.point." + pointNames[((p % 8) + 8) % 8]
}
