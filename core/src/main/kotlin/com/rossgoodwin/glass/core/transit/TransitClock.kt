package com.rossgoodwin.glass.core.transit

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * What a fifth of the speed of light does, for the instruments: the craft's clock runs slow, the stars crowd toward
 * the nose and change color, and everything seen is old by the time its light takes. Special relativity only.
 * From TransitClock.swift.
 */

/** How fast the craft's own clock runs against the Solar System's at a speed (km/s): 1 at rest, 0.9798 at the limit. */
fun Transit.ownRate(speed: Double): Double {
    val b = min(abs(speed) / c, 0.999_999)
    return sqrt(1 - b * b)
}

/** Seconds light takes to cross a distance, km. */
fun Transit.lightTime(km: Double): Double = km / c

/** Seconds the craft takes over a distance at its limit, by the Solar System's clock. */
fun Transit.crossing(km: Double): Double = km / topSpeed

/**
 * Where a direction appears from the moving craft: light from `angle` (radians off the nose, at rest) arrives from
 * nearer the nose. At the limit, a star abeam shows 11.5 degrees ahead of abeam.
 */
fun Transit.aberrated(angle: Double, speed: Double): Double {
    val b = speed / c; val ct = cos(angle)
    return acos(max(-1.0, min(1.0, (ct + b) / (1 + b * ct))))
}

/**
 * How much bluer (above 1) or redder (below 1) light arrives, by where it appears (radians off the nose, as seen from
 * the craft): frequency received over frequency sent. At the limit, 1.2247 dead ahead, 0.8165 dead astern.
 */
fun Transit.doppler(seenAt: Double, speed: Double): Double {
    val b = speed / c
    return sqrt(1 - b * b) / (1 - b * cos(seenAt))
}
