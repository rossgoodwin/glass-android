package com.rossgoodwin.glass.core.transit

import io.github.cosinekitty.astronomy.Body as AstroBody
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.helioVector
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The flight ("Trip" in the app's words): a spacecraft flown around the real Solar System, each body where it is
 * today, at no more than a fifth of the speed of light. Ported from Glass for iOS (GlassCore's Transit folder), file
 * for file; docs/port/transit.md has the map.
 *
 * This file is the space it flies in: the figures, a vector, the bodies' sizes, and where each body is.
 *
 * The frame is the J2000 ecliptic with the Sun at the origin, in kilometers: x to the March equinox, z to the
 * ecliptic's north. The ecliptic is the craft's horizon, so "level" means in the planets' plane. Time is seconds since
 * 1970, the Solar System's own clock (the craft's runs slow: TransitClock.kt).
 *
 * In the Swift everything hangs off one name, Transit. Here the types stand on their own in this package, and the
 * loose figures and functions are on the object Transit, some written in other files as extensions of it.
 */
object Transit {
    /** The speed of light, km/s. */
    const val c = 299_792.458
    /** One astronomical unit, km. */
    const val au = 149_597_870.7
    /** The craft's limit as a part of the speed of light. */
    const val top = 0.2
    /** The same in km/s: 59,958.4916. */
    const val topSpeed = top * c
    /** J2000's mean obliquity, radians: the tilt between the equator's frame and the ecliptic's. */
    internal const val tilt = 23.4392911 * Math.PI / 180
    /** The ecliptic's north: the craft's "up" when nothing else says. */
    val north = V(0.0, 0.0, 1.0)
}

data class V(val x: Double, val y: Double, val z: Double) {
    operator fun plus(b: V) = V(x + b.x, y + b.y, z + b.z)
    operator fun minus(b: V) = V(x - b.x, y - b.y, z - b.z)
    operator fun times(k: Double) = V(x * k, y * k, z * k)
    operator fun unaryMinus() = V(-x, -y, -z)
    /** Equal figure for figure, as numbers compare: 0.0 and -0.0 are the same. */
    override fun equals(other: Any?): Boolean = other is V && x == other.x && y == other.y && z == other.z
    override fun hashCode(): Int = (x + 0.0).hashCode() * 31 * 31 + (y + 0.0).hashCode() * 31 + (z + 0.0).hashCode()
    fun dot(b: V): Double = x * b.x + y * b.y + z * b.z
    fun cross(b: V) = V(y * b.z - z * b.y, z * b.x - x * b.z, x * b.y - y * b.x)
    val length: Double get() = sqrt(dot(this))
    /** The same direction, one long; `or` when there is no direction to keep. */
    fun unit(or: V = V(1.0, 0.0, 0.0)): V { val l = length; return if (l > 1e-12) this * (1 / l) else or }
    /** Turned by `angle` radians about `axis` (one long), right-handed. */
    fun turned(about: V, by: Double): V {
        val c = cos(by); val s = sin(by)
        return this * c + about.cross(this) * s + about * (about.dot(this) * (1 - c))
    }
    /** The angle to another direction, radians. */
    fun angle(to: V): Double = atan2(cross(to).length, dot(to))
    /** Turned toward `b` by no more than `most` radians (both one long). */
    fun turnedToward(b: V, most: Double): V {
        val a = angle(b)
        if (a <= most || a < 1e-12) return b
        var axis = cross(b)
        if (axis.length < 1e-9) axis = cross(if (abs(x) < 0.9) V(1.0, 0.0, 0.0) else V(0.0, 1.0, 0.0))   // dead astern: any way round
        return turned(axis.unit(), most).unit()
    }
    /** Ecliptic longitude (0 to 360) and latitude of a direction, degrees. */
    val lonLat: LonLat
        get() {
            val u = unit()
            var l = atan2(u.y, u.x) * 180 / Math.PI; if (l < 0) l += 360
            return LonLat(l, asin(max(-1.0, min(1.0, u.z))) * 180 / Math.PI)
        }

    companion object {
        val zero = V(0.0, 0.0, 0.0)
        /** A direction from its ecliptic longitude and latitude, degrees. */
        fun heading(lon: Double, lat: Double): V {
            val l = lon * Math.PI / 180; val b = lat * Math.PI / 180
            return V(cos(b) * cos(l), cos(b) * sin(l), sin(b))
        }
    }
}

data class LonLat(val lon: Double, val lat: Double)

/** The eleven bodies the sky places by its own arithmetic. The order is kept on the phone (a body is saved by its place here). */
enum class Orb(
    /** Mean radius, km. A craft nearer a body's middle than this has hit it. A sphere: no air, no rings, no flattening. */
    val radius: Double,
) {
    SUN(695_700.0), MERCURY(2_439.7), VENUS(6_051.8), EARTH(6_371.0), MOON(1_737.4), MARS(3_389.5),
    JUPITER(69_911.0), SATURN(58_232.0), URANUS(25_362.0), NEPTUNE(24_622.0), PLUTO(1_188.3);

    /** The name in small letters, as the Swift prints a case: "jupiter". */
    val key: String = name.lowercase()

    companion object {
        fun of(raw: Int): Orb? = entries.getOrNull(raw)
    }
}

data class MoonFar(val moon: Moon, val far: Double)
data class MinorFar(val minor: Minor, val far: Double)

/**
 * Where the bodies are: the middle of each, km, in the flight's frame, at a moment (seconds since 1970).
 *
 * The moons and the asteroids have answers already from the tables, so a sky need only place the Orbs. A sky that
 * moves a moon or an asteroid answers for it here, and then answers `moons` or `minors` too, since the defaults look
 * only where the tables say.
 */
interface TransitSky {
    fun place(o: Orb, t: Double): V
    /** A moon's middle from its planet's middle, km. */
    fun offset(m: Moon, t: Double): V = Moons.offset(m, t)
    /** An asteroid's middle, km: the belt's kept place. */
    fun place(m: Minor, t: Double): V = Belt.quick(m, t)
    /** The moons, and the asteroids, whose middles are within `range` km of a point, nearest first. */
    fun moons(near: V, t: Double, range: Double): List<MoonFar> = Moons.near(near, t, range, this)
    fun minors(near: V, t: Double, range: Double): List<MinorFar> = Belt.near(near, t, range)
    /** How fast a body is moving, km/s, measured across a minute. */
    fun drift(o: Orb, t: Double): V = (place(o, t + 30) - place(o, t - 30)) * (1.0 / 60)

    /**
     * The same two answers by asking every moon and every asteroid of this sky where it is: for a sky that has moved
     * some, whose `moons` and `minors` can hand on to these.
     */
    fun everyMoon(near: V, t: Double, range: Double): List<MoonFar> {
        val out = ArrayList<MoonFar>()
        for (m in Moons.all) {
            val far = (place(m.parent, t) + offset(m, t) - near).length
            if (far <= range) out.add(MoonFar(m, far))
        }
        return out.sortedWith(compareBy({ it.far }, { it.moon.index }))
    }
    fun everyMinor(near: V, t: Double, range: Double): List<MinorFar> {
        val out = ArrayList<MinorFar>()
        for (m in Belt.minors) {
            val far = (place(m, t) - near).length
            if (far <= range) out.add(MinorFar(m, far))
        }
        return out.sortedWith(compareBy({ it.far }, { it.minor.index }))
    }
}

/**
 * The real sky. A flight asks eleven bodies' places many times a second of flight, so each body's place is worked out
 * once every `knot` seconds and read between by a straight line: across five minutes Mercury, the fastest, bends
 * 0.5 km from one, and the Moon 0.03 km.
 *
 * `helio` answers where a body is around the Sun at a moment (milliseconds since 1970), as it is (no light time, no
 * aberration), J2000 equatorial, in au, or null when it can't say. Left alone it is Astronomy Engine's helioVector.
 */
class Ephemeris(private val helio: (Orb, Long) -> DoubleArray? = Companion::engine) : TransitSky {
    private val kept = HashMap<Long, V>()

    private fun at(o: Orb, k: Long): V {
        if (o == Orb.SUN) return V.zero
        val key = k * 16 + o.ordinal
        synchronized(kept) {
            kept[key]?.let { return it }
            if (kept.size > 60_000) kept.clear()
            val e = (try { helio(o, (k.toDouble() * knot * 1000).toLong()) } catch (_: Exception) { null }) ?: doubleArrayOf(0.0, 0.0, 0.0)
            val ct = cos(Transit.tilt); val st = sin(Transit.tilt)
            val v = V(e[0], e[1] * ct + e[2] * st, -e[1] * st + e[2] * ct) * Transit.au
            kept[key] = v
            return v
        }
    }

    override fun place(o: Orb, t: Double): V {
        if (o == Orb.SUN) return V.zero
        val k = floor(t / knot); val f = t / knot - k
        val a = at(o, k.toLong()); val b = at(o, k.toLong() + 1)
        return a + (b - a) * f
    }

    companion object {
        const val knot = 300.0
        /** One sky for the whole app, so its kept places are shared. */
        val shared: Ephemeris by lazy { Ephemeris() }

        private val bodies = mapOf(
            Orb.MERCURY to AstroBody.Mercury, Orb.VENUS to AstroBody.Venus, Orb.EARTH to AstroBody.Earth, Orb.MOON to AstroBody.Moon,
            Orb.MARS to AstroBody.Mars, Orb.JUPITER to AstroBody.Jupiter, Orb.SATURN to AstroBody.Saturn, Orb.URANUS to AstroBody.Uranus,
            Orb.NEPTUNE to AstroBody.Neptune, Orb.PLUTO to AstroBody.Pluto)

        /** Astronomy Engine's answer, the same library the glass's sky uses. */
        fun engine(o: Orb, ms: Long): DoubleArray? {
            val b = bodies[o] ?: return doubleArrayOf(0.0, 0.0, 0.0)
            val v = helioVector(b, Time.fromMillisecondsSince1970(ms))
            return doubleArrayOf(v.x, v.y, v.z)
        }
    }
}
