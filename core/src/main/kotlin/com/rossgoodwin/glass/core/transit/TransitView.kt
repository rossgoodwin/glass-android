package com.rossgoodwin.glass.core.transit

import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * The camera of the view ahead: where a direction or a place lands on the screen, seen from the craft. Two true
 * things bend the view, and both are applied to everything seen: light from a body left it a while ago, so the body
 * is drawn where it was then (Transit.seen); and the craft's speed crowds every direction toward the nose
 * (aberration), which also shrinks what lies ahead and tints it (the Doppler factor). From TransitView.swift.
 *
 * The screen is a flat window: a direction `off` radians from the nose lands tan(off) focal lengths from the middle,
 * so great circles are straight lines at rest. Points, y down, as every Pict.
 */

/** Where a direction lands on the screen. */
data class Spot(
    /** Points, y down. Meaningless when `front` is false. */
    val x: Double, val y: Double,
    /** Ahead of the window's plane, so it can be drawn. */
    val front: Boolean,
    /** Radians off the nose, as seen (after aberration). */
    val off: Double,
    /** Frequency received over frequency sent for light arriving from there. */
    val doppler: Double,
)

/** One body as the craft sees it. */
data class Sight(
    val body: Body,
    /** Its middle on the screen, points. */
    val x: Double, val y: Double,
    /** Its true apparent radius, points: its angular size through this window, shrunk ahead by the craft's speed. */
    val radius: Double,
    /** In front of the window's plane. */
    val front: Boolean,
    /** How far its middle is, km, and how old its light is, seconds. */
    val km: Double, val age: Double,
    /** Where it was when that light left it, km, in the flight's frame. */
    val place: V,
    /** The direction from the body to the Sun as the light left, one long: its lit side faces this. */
    val sunward: V,
    /** The same on the screen, degrees clockwise from three o'clock. */
    val sunAngle: Double,
    /** The share of the disc seen lit, 0 to 1. */
    val lit: Double,
    /** Radians off the nose as seen, and the Doppler factor there. */
    val off: Double, val doppler: Double,
) {
    /** The radius it is drawn at: never smaller than the least dot, brightness standing in for size below that. */
    val drawn: Double get() = max(radius, View.minDot)
}

/** A direction as seen from the moving craft, and the Doppler factor there. */
data class Aberrated(val dir: V, val doppler: Double)

/** A direction as the window has it: right, up and ahead, one long together. */
data class Win(val x: Double, val y: Double, val z: Double)

/** What lies dead ahead, and how many seconds until the craft is in it. */
data class Ahead(val body: Body, val seconds: Double)

class View(craft: Craft, val w: Double, val h: Double, fov: Double = 60.0) {
    val at: V = craft.at
    val nose: V = craft.nose
    val up: V = craft.up
    val right: V = craft.right
    val speed: Double = craft.speed
    val t: Double = craft.t
    /** The field of view across the screen's shorter side, degrees, and the focal length that gives it, points. */
    val fov: Double = max(1.0, min(170.0, fov))
    val focal: Double = min(w, h) / 2 / tan(this.fov * Math.PI / 360)
    internal val beta: Double = max(0.0, min(0.999, craft.speed / Transit.c))
    internal val gamma: Double = 1 / sqrt(1 - beta * beta)

    val cx: Double get() = w / 2
    val cy: Double get() = h / 2

    /**
     * Where a true direction (one long, as it would be seen at rest) is seen from the moving craft, and the Doppler
     * factor there. The same turn as Transit.aberrated about the nose, without the trigonometry.
     */
    fun seen(d: V): Aberrated {
        if (beta == 0.0) return Aberrated(d, 1.0)
        val mu = d.dot(nose); val k = 1 + beta * mu; val s = 1 / (gamma * k)
        return Aberrated(nose * ((mu + beta) / k) + (d - nose * mu) * s, gamma * k)
    }

    /** A direction, any length, as the window has it after aberration. */
    internal fun window(v: V): Win {
        val l = v.length
        if (!(l > 0)) return Win(0.0, 0.0, 1.0)
        val ux = v.dot(right) / l; val uy = v.dot(up) / l; val mu = v.dot(nose) / l
        if (beta == 0.0) return Win(ux, uy, mu)
        val k = 1 + beta * mu; val s = 1 / (gamma * k)
        return Win(ux * s, uy * s, (mu + beta) / k)
    }

    /** Where a true direction (any length) lands. */
    fun spot(toward: V): Spot {
        val u = toward.unit(nose); val q = window(u)
        val dop = gamma * (1 + beta * u.dot(nose))
        val off = acos(max(-1.0, min(1.0, q.z)))
        if (!(q.z > near)) return Spot(0.0, 0.0, false, off, dop)
        return Spot(cx + focal * q.x / q.z, cy - focal * q.y / q.z, true, off, dop)
    }

    /** Where a place lands (as it is now: no light's delay). */
    fun spotOf(place: V): Spot = spot(place - at)

    /** Whether a screen point, with `margin` points of room, is on the screen. */
    fun shows(x: Double, y: Double, margin: Double = 0.0): Boolean =
        x >= -margin && x <= w + margin && y >= -margin && y <= h + margin

    /** One body as seen: where its old light puts it, how big, how lit. */
    fun sight(o: Body, sky: TransitSky): Sight {
        val s = Transit.seen(o, at, t, sky)
        val rel = s.place - at; val km = rel.length
        val sp = spot(rel)
        // the Sun as it was when the light left the body
        val sun = sky.place(Orb.SUN, t - s.age)
        val line = rel.unit(nose)
        val isSun = o == Body.sun
        val sunward = if (isSun) -line else (sun - s.place).unit(-line)
        // its true angular radius, shrunk by the factor aberration shrinks every small angle there, and stretched
        // as the flat window stretches things off its middle
        val alpha = asin(min(1.0, o.radius / max(km, o.radius)))
        val z = max(cos(sp.off), 0.05)
        val radius = min(1e6, focal * tan(min(alpha / sp.doppler, 1.55)) / z)
        // toward the Sun on the screen: a short step from the body's middle across the line of sight
        val across = sunward - line * sunward.dot(line)
        var angle = 0.0
        if (across.length > 1e-9 && sp.front) {
            val q = spot(rel + across.unit() * (km * 0.01))
            if (q.front) angle = atan2(q.y - sp.y, q.x - sp.x) * 180 / Math.PI
        }
        val lit = if (isSun) 1.0 else (1 - line.dot(sunward)) / 2
        return Sight(o, sp.x, sp.y, radius, sp.front, km, s.age, s.place, sunward, angle, lit, sp.off, sp.doppler)
    }

    /**
     * Every body in the picture, as seen: the eleven Orbs in their order, then each moon and each asteroid near
     * enough to show (`leastSeen`), nearest first, then any of `also` not yet among them (the leg's body and the
     * body held, which are in the picture however far).
     */
    fun sights(sky: TransitSky, also: List<Body> = emptyList()): List<Sight> {
        val out = ArrayList<Sight>(16)
        for (b in orbs) out.add(sight(b, sky))
        val k = focal / leastSeen
        for (near in sky.moons(at, t, k * Moons.largest)) {
            if (near.far <= k * near.moon.radius) out.add(sight(Body.OfMoon(near.moon), sky))
        }
        for (near in sky.minors(at, t, k * Belt.largest)) {
            if (near.far <= k * near.minor.radius) out.add(sight(Body.OfMinor(near.minor), sky))
        }
        for (b in also) { if (out.none { it.body == b }) out.add(sight(b, sky)) }
        return out
    }

    companion object {
        /** The smallest a body is ever drawn, points across its radius. */
        const val minDot = 1.2
        /**
         * A moon or an asteroid is in the picture once it would be this many points across its radius, at rest. Far
         * smaller than a point: it shows as a dot long before it shows as a disc.
         */
        const val leastSeen = 0.02
        /** A direction this near the window's plane, or behind it, is not in front (the cosine of 88.85 degrees). */
        internal const val near = 0.02

        private val orbs: List<Body> = Orb.entries.map { Body.OfOrb(it) }

        /**
         * Whether a sight's middle is behind the disc of a nearer one: nothing is to be written or ringed there,
         * since the body itself is not to be seen.
         */
        fun hidden(s: Sight, among: List<Sight>): Boolean = among.any { n ->
            n.body != s.body && n.front && n.km < s.km && n.radius >= minDot &&
                (n.x - s.x) * (n.x - s.x) + (n.y - s.y) * (n.y - s.y) < n.radius * n.radius
        }
    }
}

/**
 * What lies dead ahead: the first body a point leaving `a` at `velocity` (km/s) would enter within `seconds`, and how
 * many seconds until it does. A straight line for the point and for each body across the whole look ahead, the same
 * test a flight's step makes of itself (Transit.struck), so the warning and the crash agree to within how far a
 * body's path bends in that time.
 */
fun Transit.ahead(a: V, velocity: V, t: Double, seconds: Double, except: Body? = null, sky: TransitSky): Ahead? {
    if (!(seconds > 0)) return null
    return struck(a, a + velocity * seconds, t, seconds, except, sky)?.let { Ahead(it.body, it.f * seconds) }
}

/** The same for a craft as it flies now: along its nose at its speed. */
fun Transit.ahead(craft: Craft, seconds: Double, except: Body? = null, sky: TransitSky): Ahead? =
    ahead(craft.at, craft.nose * craft.speed, craft.t, seconds, except, sky)

/**
 * The same for a flight: a crashed one is in its body already (0 seconds, the moment to cut the picture), and one
 * the rings wore away is at their planet; a held one rides with its body, which cannot hit it; a flying one goes
 * along its nose.
 */
fun Transit.ahead(flight: Flight, seconds: Double, sky: TransitSky): Ahead? = when (val st = flight.status) {
    is Status.Crashed -> Ahead(st.body, 0.0)
    is Status.Spent -> Ahead(Body.OfOrb(st.rings), 0.0)
    is Status.Held -> {
        val c = flight.craft
        val v = (place(st.body, c.t + seconds, sky) - place(st.body, c.t, sky)) * (1 / max(seconds, 1e-9))
        ahead(c.at, v, c.t, seconds, st.body, sky)
    }
    is Status.Flying -> ahead(flight.craft, seconds, null, sky)
}
