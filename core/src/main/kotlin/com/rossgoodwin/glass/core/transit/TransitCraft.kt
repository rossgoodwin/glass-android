package com.rossgoodwin.glass.core.transit

import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/*
 * The craft and how it handles, by hand. It goes where its nose points, banks and pulls to turn, and has a throttle.
 * What the arithmetic holds is the envelope: a top speed, how fast the drive spools, and how hard it can turn at
 * speed. From TransitCraft.swift.
 */

data class Attitude(val heading: Double, val pitch: Double, val bank: Double)

/** The craft at one moment. Its fields change as it flies; `copy()` takes it as it stands. */
class Craft(
    /** The Solar System's time, seconds since 1970. */
    var t: Double,
    /** Where it is, km. */
    var at: V,
    nose: V = V(1.0, 0.0, 0.0),
    /** Where its roof points, one long, at right angles to the nose. */
    var up: V = Transit.north,
    /** km/s along the nose, 0 to `Transit.topSpeed`. */
    var speed: Double = 0.0,
    /** The craft's own seconds since it was commissioned: slower than `t` by its speed. */
    var own: Double = 0.0,
    /** km flown, ever. */
    var flown: Double = 0.0,
) {
    /** Where its nose points, one long. */
    var nose: V = nose.unit()

    init { square() }

    /** The same craft, figure for figure: the nose and the roof are taken as they stand, not squared again. */
    fun copy(): Craft = exactly(t, own, at, nose, up, speed, flown)
    override fun equals(other: Any?): Boolean =
        other is Craft && t == other.t && own == other.own && at == other.at && nose == other.nose && up == other.up && speed == other.speed && flown == other.flown
    override fun hashCode(): Int = arrayOf<Any>(t, own, at, nose, up, speed, flown).contentHashCode()
    override fun toString(): String = "Craft(t=$t, own=$own, at=$at, nose=$nose, up=$up, speed=$speed, flown=$flown)"

    /** The right wing's direction. */
    val right: V get() = nose.cross(up).unit(V(0.0, -1.0, 0.0))

    /** Keeps the roof at right angles to the nose, both one long, after any turn. */
    internal fun square() {
        nose = nose.unit()
        var u = up - nose * up.dot(nose)
        if (u.length < 1e-9) u = Transit.north - nose * Transit.north.dot(nose)
        if (u.length < 1e-9) u = V(1.0, 0.0, 0.0) - nose * nose.x
        up = u.unit()
    }

    /** Pitch above the ecliptic and bank, degrees, and the heading as ecliptic longitude: what the instruments show. */
    val attitude: Attitude
        get() {
            val h = nose.lonLat
            // the level right wing: at right angles to the nose, in the ecliptic
            val level = nose.cross(Transit.north)
            if (level.length < 1e-9) return Attitude(h.lon, h.lat, 0.0)
            val l = level.unit(); val r = right
            // right wing down is a bank to the right, positive
            return Attitude(h.lon, h.lat, atan2(-r.dot(l.cross(nose)), r.dot(l)) * 180 / Math.PI)
        }

    /**
     * Moves the speed toward `wanted` by no more than the drive gives in `dt`, then moves the craft along its nose,
     * and runs both clocks.
     */
    internal fun run(wanted: Double, dt: Double) {
        val w = max(0.0, min(Transit.topSpeed, wanted))
        val before = speed
        speed += max(-Envelope.thrust * dt, min(Envelope.thrust * dt, w - speed))
        val mean = (before + speed) / 2
        at = at + nose * (mean * dt)
        flown += mean * dt
        t += dt
        own += dt * Transit.ownRate(mean)
    }

    /**
     * One step by hand: pull turns the nose toward the roof, roll turns the craft about its nose, yaw (a third as
     * strong) slides the nose sideways. `dt` in seconds, small (a frame).
     */
    fun fly(c: Controls, dt: Double) {
        fun k(x: Double) = max(-1.0, min(1.0, x))
        val rate = Envelope.rate(speed)
        val r = right
        if (c.pitch != 0.0) { val a = k(c.pitch) * rate * dt; nose = nose.turned(r, a); up = up.turned(r, a) }
        if (c.yaw != 0.0) nose = nose.turned(up, -k(c.yaw) * rate / 3 * dt)
        if (c.roll != 0.0) up = up.turned(nose, k(c.roll) * Envelope.roll * dt)
        square()
        run(max(0.0, min(1.0, c.throttle)) * Transit.topSpeed, dt)
    }
}

/** A craft with exactly these figures, as one read back from where it was kept: nothing is made one long or squared. */
internal fun exactly(t: Double, own: Double, at: V, nose: V, up: V, speed: Double, flown: Double): Craft {
    val c = Craft(t, at, speed = speed, own = own, flown = flown)
    c.nose = nose; c.up = up
    return c
}

/** What the craft can do. */
object Envelope {
    /** Seconds for the drive to go from rest to the limit, or back. */
    const val spool = 30.0
    /** km/s²: the limit over the spool. */
    const val thrust = Transit.topSpeed / spool
    /** The turn it can hold at the limit: three degrees a second. */
    const val rateAtTop = 3.0 * Math.PI / 180
    /** km/s² sideways: what that turn takes at the limit. Slower, the same pull turns it tighter. */
    const val pull = Transit.topSpeed * rateAtTop
    /** The fastest it turns however slow, radians a second. */
    const val rateMost = 30.0 * Math.PI / 180
    /** The fastest it rolls, radians a second. */
    const val roll = 60.0 * Math.PI / 180

    /** The turn it can hold at a speed, radians a second. */
    fun rate(speed: Double): Double = min(rateMost, pull / max(speed, 1e-6))
    /** The distance it needs to stop from a speed, km. */
    fun stop(speed: Double): Double = speed * speed / (2 * thrust)
}

/** A hand on the controls: each of the first three from -1 to 1, the throttle from 0 to 1 of the limit. */
data class Controls(val pitch: Double = 0.0, val roll: Double = 0.0, val yaw: Double = 0.0, val throttle: Double = 0.0)
