package com.rossgoodwin.glass.core.place

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The place the sky is drawn for, from the phone's location. A new place starts the sky over, so the glass takes a fix
 * only when it's good enough and the phone has really moved: the sky barely shifts within a few kilometers (a degree
 * of latitude is 111 km), and a fix's wander must not restart it.
 *
 * On Android the app asks for the approximate location only, and Android itself blurs such a fix to a couple of
 * kilometers and says so in its accuracy. So HORIZONTAL is wider here than on iOS, where a fix good to a kilometer is
 * asked for. The place is rounded to two decimals (about a kilometer) before it is kept.
 */
object Place {
    /** A fix no worse than this, meters, places the sky. Android reports an approximate fix as about 2,000 m. */
    const val HORIZONTAL = 2500.0
    /** The sky moves to a new fix only this far, kilometers, from the place it's drawn for. */
    const val MOVE_KM = 5.0
    /** A fix older than this, seconds, is the phone's memory of where it was, not where it is: the system hands
     *  back the last fix it had, which can be hours old and kilometers off. Never taken. */
    const val AGE = 120.0

    /** Whether a fix is recent enough to place anything. */
    fun fresh(ageSeconds: Double): Boolean = ageSeconds.isFinite() && ageSeconds <= AGE

    /** Whether a fix is good enough to place the sky when the user asks the phone to look again, however near the
     *  place held (the sky's own moves wait for MOVE_KM). */
    fun good(accuracy: Double): Boolean = accuracy > 0 && accuracy <= HORIZONTAL

    /** Great-circle distance, kilometers (the mean Earth radius). */
    fun km(lat0: Double, lon0: Double, lat1: Double, lon1: Double): Double {
        val r = Math.PI / 180; val dla = (lat1 - lat0) * r; val dlo = (lon1 - lon0) * r
        val a = sin(dla / 2) * sin(dla / 2) + cos(lat0 * r) * cos(lat1 * r) * sin(dlo / 2) * sin(dlo / 2)
        return 2 * 6371.0088 * asin(min(1.0, sqrt(a)))
    }

    /** Whether a fix should place the sky: good enough, and the first or far enough from the place it's drawn for. */
    fun takes(lat: Double, lon: Double, accuracy: Double, from: Pair<Double, Double>?): Boolean {
        if (!(accuracy > 0) || accuracy > HORIZONTAL || !lat.isFinite() || !lon.isFinite() || abs(lat) > 90 || abs(lon) > 180) return false
        if (from == null) return true
        return km(from.first, from.second, lat, lon) >= MOVE_KM
    }

    /** A coordinate as it is kept: two decimals, about a kilometer. */
    fun round(d: Double): Double = floor(d * 100 + 0.5) / 100.0
}
