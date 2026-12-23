package com.rossgoodwin.glass.core.transit

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The moons, all of them real: Jupiter's and Saturn's big moons and the other significant moons of the Solar System.
 * The Earth's Moon is an Orb already and is not here. From TransitMoons.swift; TransitMoonTable.kt holds one orbit
 * a moon.
 *
 * The model is a precessing ellipse. Each moon has a plane it keeps to on average, given by that plane's pole. In it
 * the orbit is tilted by a fixed inclination, and three longitudes run on at steady rates: the node's, the
 * periapsis's and the moon's own mean longitude. Two moons held in resonances, Mimas and Hyperion, also swing slowly
 * about their steady motion, and carry one sine for it. Kepler's equation gives the place on the ellipse.
 *
 * A moon's place is its planet's place (from the sky the flight uses) plus the offset worked out here.
 */

data class OrbitShape(val a: Double, val e: Double, val i: Double)

/** One of the table's moons: a place with a size. A small value that only names a row. */
data class Moon internal constructor(
    /** Where it stands in the table: by planet outward from the Sun, then by distance from the planet. */
    val index: Int,
) {
    /** Its NAIF code, the number JPL knows it by: 606 for Titan. This is what is kept when a moon is saved. */
    val code: Int get() = Moons.orbits[index].code
    /** Its name. Data, not a word of the app's. */
    val name: String get() = MoonTable.names[index]
    /** The planet it circles. */
    val parent: Orb get() = MoonTable.parents[index]
    /** Mean radius, km. A craft nearer its middle than this has hit it. */
    val radius: Double get() = Moons.orbits[index].radius
    /** The orbit it is on: semi-major axis (km), eccentricity, and inclination to its own plane (degrees; over 90 for a moon that goes round backward). */
    val orbit: OrbitShape get() { val o = Moons.orbits[index]; return OrbitShape(o.a, o.e, o.inc * 180 / Math.PI) }

    companion object {
        /** The moon with this NAIF code, if the table holds it. */
        fun ofCode(code: Int): Moon? = Moons.byCode[code]?.let { Moon(it) }
        /** The moon with this name, as the table spells it. */
        fun named(name: String): Moon? = MoonTable.names.indexOf(name).takeIf { it >= 0 }?.let { Moon(it) }
    }
}

object Moons {
    /** The epoch of every element, a Julian day (TDB): 2030-01-01, the middle of the fit. */
    const val epoch = MoonTable.epoch
    /** The day the sources were fetched. */
    const val fetched = MoonTable.fetched
    /** TDB less UTC, seconds: 32.184 and the 37 leap seconds in force since 2017. */
    internal const val tdb = 69.184
    /** The epoch as seconds since 1970 on the flight's clock. */
    const val epochTime = (epoch - 2_440_587.5) * 86_400 - tdb

    /**
     * One row made ready: angles in radians, rates in radians a second, and the plane's own axes in the flight's
     * frame (`x` along the plane's ascending node on the ecliptic, `y` a quarter turn on, `pole` its north).
     */
    internal class Orbit(
        val code: Int, val radius: Double,
        val a: Double, val e: Double, val b: Double, val inc: Double,
        val node: Double, val peri: Double, val lon: Double,
        val lonRate: Double, val periRate: Double, val nodeRate: Double,
        val swing: Double, val swingRate: Double, val swingPhase: Double,
        val x: V, val y: V, val pole: V,
        val ci: Double, val si: Double,
    ) {
        fun offset(t: Double): V {
            val dt = t - epochTime
            var l = lon + lonRate * dt
            if (swing != 0.0) l += swing * sin(swingPhase + swingRate * dt)
            val w = peri + periRate * dt; val n = node + nodeRate * dt
            val E = Belt.kepler(l - w, e)
            // on the ellipse, from its periapsis; then from the node; then tilted and turned into the plane
            val px = a * (cos(E) - e); val py = b * sin(E)
            val cw = cos(w - n); val sw = sin(w - n)
            val xr = px * cw - py * sw; val yr = px * sw + py * cw
            val cn = cos(n); val sn = sin(n)
            val u = xr * cn - yr * ci * sn; val v = xr * sn + yr * ci * cn; val k = yr * si
            return V(u * x.x + v * y.x + k * pole.x, u * x.y + v * y.y + k * pole.y, u * x.z + v * y.z + k * pole.z)
        }
    }

    internal const val width = 16
    internal val orbits: List<Orbit> = run {
        val t = MoonTable.table; val d = Math.PI / 180; val day = 86_400.0
        (0 until t.size / width).map { k ->
            val r = width * k
            val pole = V.heading(t[r + 11], t[r + 12])
            // The plane's ascending node on the ecliptic; any axis will do for a plane that is the ecliptic.
            val x = if (Transit.north.cross(pole).length > 1e-9) Transit.north.cross(pole).unit() else V(1.0, 0.0, 0.0)
            val e = t[r + 3]; val inc = t[r + 4] * d
            Orbit(t[r].toInt(), t[r + 1], t[r + 2], e, t[r + 2] * sqrt(1 - e * e),
                inc, t[r + 5] * d, t[r + 6] * d, t[r + 7] * d,
                t[r + 8] * d / day, t[r + 9] * d / day, t[r + 10] * d / day,
                t[r + 13] * d, t[r + 14] * d / day, t[r + 15] * d,
                x, pole.cross(x), pole, cos(inc), sin(inc))
        }
    }
    internal val byCode: Map<Int, Int> = orbits.withIndex().associate { it.value.code to it.index }

    /** Every moon of the table: Mars's two, Jupiter's four, Saturn's nine, Uranus's five, Neptune's three and Charon, each planet's from the nearest out. */
    val all: List<Moon> = orbits.indices.map { Moon(it) }

    private val byParent: List<List<Moon>> = Orb.entries.map { o -> all.filter { it.parent == o } }
    /** The moons of one planet, nearest first; none for a body the table gives no moons. */
    fun of(parent: Orb): List<Moon> = byParent[parent.ordinal]

    /** Where a moon's middle is from its planet's middle, km, in the flight's frame, at a moment (seconds since 1970). */
    fun offset(m: Moon, t: Double): V = orbits[m.index].offset(t)

    /** Where a moon's middle is, km, in the flight's frame: its planet's place in this sky and its offset. */
    fun place(m: Moon, t: Double, sky: TransitSky): V = sky.place(m.parent, t) + orbits[m.index].offset(t)

    /** How fast a moon is moving around its planet, km/s, measured across a minute as the sky's drift is. */
    fun drift(m: Moon, t: Double): V { val o = orbits[m.index]; return (o.offset(t + 30) - o.offset(t - 30)) * (1.0 / 60) }

    /** How fast a moon is moving around the Sun, km/s: its planet's drift and its own. */
    fun drift(m: Moon, t: Double, sky: TransitSky): V = sky.drift(m.parent, t) + drift(m, t)

    /** How long a moon takes to go round once against the stars, seconds. */
    fun period(m: Moon): Double = 2 * Math.PI / abs(orbits[m.index].lonRate)

    /** The farthest a moon's middle ever is from its planet's, km: a(1 + e). */
    fun reach(m: Moon): Double { val o = orbits[m.index]; return o.a * (1 + o.e) }

    private val reaches: List<Double> = Orb.entries.map { o -> of(o).maxOfOrNull { reach(it) } ?: 0.0 }
    /** The farthest any moon of a planet ever is from it, km, and nothing for a body with none. */
    fun reach(parent: Orb): Double = reaches[parent.ordinal]

    /** The largest radius in the table, km: Ganymede's. */
    val largest: Double = orbits.maxOfOrNull { it.radius } ?: 0.0

    /**
     * The moons whose middles are within `range` km of a point at a moment, nearest first, each with how far its
     * middle is. Planets too far for any of their moons to be in range are passed over without a solve.
     */
    fun near(p: V, t: Double, range: Double, sky: TransitSky): List<MoonFar> {
        val out = ArrayList<MoonFar>()
        for (o in Orb.entries) {
            if (byParent[o.ordinal].isEmpty()) continue
            val from = p - sky.place(o, t)
            if (from.length > reaches[o.ordinal] + range) continue
            for (m in byParent[o.ordinal]) {
                val far = (from - orbits[m.index].offset(t)).length
                if (far <= range) out.add(MoonFar(m, far))
            }
        }
        return out.sortedBy { it.far }
    }

    /** The `count` moons nearest a point at a moment, nearest first, however far: for the display. */
    fun nearest(p: V, t: Double, count: Int = 1, sky: TransitSky): List<MoonFar> {
        val out = ArrayList<MoonFar>()
        for (o in Orb.entries) {
            if (byParent[o.ordinal].isEmpty()) continue
            val from = p - sky.place(o, t)
            for (m in byParent[o.ordinal]) out.add(MoonFar(m, (from - orbits[m.index].offset(t)).length))
        }
        return out.sortedBy { it.far }.take(max(0, count))
    }
}
