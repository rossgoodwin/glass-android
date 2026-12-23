package com.rossgoodwin.glass.core.transit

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
 * The asteroid belt, all of it real. From TransitBelt.swift.
 *
 * Two tables from NASA/JPL's Small-Body Database. TransitBeltTable.kt holds the largest main-belt asteroids, each
 * with its measured size: these are places, with a radius a craft can fly to, pass or hit. The resource
 * transit/belt_dust.txt holds the next few thousand, packed small: these are the belt as it is drawn, points with
 * no size.
 *
 * Where a body is comes from its osculating elements by two-body arithmetic: the mean anomaly runs on at the mean
 * motion, Kepler's equation gives the eccentric anomaly, and the orbit's own plane is turned into the ecliptic's.
 * The elements are exact at their epoch and drift from the truth after it: true to the eye for a year or two around
 * the epoch and a likeness beyond that. The flight's hit test and the picture read the same places, so the craft
 * always meets a body where it is drawn.
 */

/** One of the table's asteroids: a place with a size. A small value that only names a row. */
data class Minor internal constructor(
    /** Where it stands in the table, largest first. */
    val index: Int,
) {
    /** Its number, as the Minor Planet Center gave it: 1 for Ceres. This is what is kept when one is saved. */
    val number: Int get() = Belt.orbits.number[index]
    /** Its name. Data, not a word of the app's. */
    val name: String get() = BeltTable.names[index]
    /** Mean radius, km: half the diameter on record. A craft nearer its middle than this has hit it. */
    val radius: Double get() = Belt.orbits.radius[index]
    /** The orbit it is on at the epoch: semi-major axis (au), eccentricity, inclination (degrees). */
    val orbit: OrbitShape get() = OrbitShape(Belt.orbits.a[index] / Transit.au, Belt.orbits.e[index], Belt.orbits.i[index])

    companion object {
        /** The body with this number, if the table holds it. */
        fun ofNumber(number: Int): Minor? = Belt.byNumber[number]?.let { Minor(it) }
    }
}

data class Reach(val low: Double, val high: Double, val up: Double)
data class BeltCount(val minors: Int, val dust: Int)

object Belt {
    /** The epoch of every element in both tables, a Julian day (TDB). */
    const val epoch = BeltTable.epoch
    /** The day the tables were fetched. */
    const val fetched = BeltTable.fetched
    /** The Sun's GM, km^3/s^2 (the figure JPL's ephemerides use). */
    const val sunGM = 1.32712440018e11
    /** The main zone's inner and outer edges, km from the Sun: the 4:1 and 2:1 resonances with Jupiter. */
    const val inner = 2.06 * Transit.au
    const val outer = 3.28 * Transit.au
    /** How far from the ecliptic the main zone reaches, km. Two bodies in three stay inside it. */
    const val half = 0.4 * Transit.au
    /** TDB less UTC, seconds: 32.184 and the 37 leap seconds in force since 2017. */
    internal const val tdb = 69.184
    /** The epoch as seconds since 1970 on the flight's clock. */
    const val epochTime = (epoch - 2_440_587.5) * 86_400 - tdb

    /**
     * The eccentric anomaly E with E - e sin E = M, radians, for an ellipse (e under 1). Newton's steps to 1e-12;
     * the answer is within pi of M, so it runs on with M past a whole turn.
     */
    fun kepler(M: Double, e: Double): Double {
        val turns = roundAway(M / (2 * Math.PI))
        val m = M - turns * 2 * Math.PI                       // -pi...pi
        var E = if (e < 0.8) m + e * sin(m) else (if (m < 0) -Math.PI else Math.PI)
        for (n in 0 until 50) {
            val d = (E - e * sin(E) - m) / (1 - e * cos(E))
            E -= d
            if (abs(d) < 1e-12) break
        }
        return E + turns * 2 * Math.PI
    }

    /**
     * Orbits ready to be asked: each body's figures side by side, so a loop over many reads plain numbers.
     * `px`...`qz` are the orbit's own axes in the flight's frame: P toward perihelion, Q a quarter turn on.
     */
    internal class Orbits(capacity: Int) {
        var count = 0; private set
        val number = IntArray(capacity); val radius = DoubleArray(capacity); val h = DoubleArray(capacity)
        /** Semi-major axis (km), eccentricity, inclination (degrees), mean motion (radians a second), mean anomaly at the epoch (radians), and the semi-minor axis (km). */
        val a = DoubleArray(capacity); val e = DoubleArray(capacity); val i = DoubleArray(capacity)
        val n = DoubleArray(capacity); val m0 = DoubleArray(capacity); val b = DoubleArray(capacity)
        val px = DoubleArray(capacity); val py = DoubleArray(capacity); val pz = DoubleArray(capacity)
        val qx = DoubleArray(capacity); val qy = DoubleArray(capacity); val qz = DoubleArray(capacity)

        /** Adds an orbit: a in au, the four angles in degrees. */
        fun add(au: Double, ecc: Double, inc: Double, node: Double, peri: Double, m: Double) {
            val d = Math.PI / 180; val ak = au * Transit.au; val k = count
            val cn = cos(node * d); val sn = sin(node * d); val cw = cos(peri * d); val sw = sin(peri * d)
            val ci = cos(inc * d); val si = sin(inc * d)
            a[k] = ak; e[k] = ecc; i[k] = inc; m0[k] = m * d
            n[k] = sqrt(sunGM / (ak * ak * ak))
            b[k] = ak * sqrt(1 - ecc * ecc)
            px[k] = cn * cw - sn * sw * ci; py[k] = sn * cw + cn * sw * ci; pz[k] = sw * si
            qx[k] = -cn * sw - sn * cw * ci; qy[k] = -sn * sw + cn * cw * ci; qz[k] = cw * si
            count = k + 1
        }

        fun place(k: Int, t: Double): V {
            val E = kepler(m0[k] + n[k] * (t - epochTime), e[k])
            val x = a[k] * (cos(E) - e[k]); val y = b[k] * sin(E)
            return V(px[k] * x + qx[k] * y, py[k] * x + qy[k] * y, pz[k] * x + qz[k] * y)
        }

        fun drift(k: Int, t: Double): V {
            val E = kepler(m0[k] + n[k] * (t - epochTime), e[k])
            val rate = n[k] / (1 - e[k] * cos(E))
            val x = -a[k] * sin(E) * rate; val y = b[k] * cos(E) * rate
            return V(px[k] * x + qx[k] * y, py[k] * x + qy[k] * y, pz[k] * x + qz[k] * y)
        }

        /** The fastest any of them ever moves, km/s: the quickest perihelion. */
        val fastest: Double get() = (0 until count).maxOfOrNull { k -> sqrt(sunGM / a[k] * (1 + e[k]) / (1 - e[k])) } ?: 0.0

        fun reach(): Reach {
            var low = Double.POSITIVE_INFINITY; var high = 0.0; var up = 0.0
            for (k in 0 until count) {
                low = min(low, a[k] * (1 - e[k])); high = max(high, a[k] * (1 + e[k]))
                up = max(up, a[k] * (1 + e[k]) * sin(i[k] * Math.PI / 180))
            }
            return Reach(low, high, up)
        }
    }

    internal val orbits: Orbits = run {
        val t = BeltTable.table
        val o = Orbits(t.size / 8)
        for (k in 0 until t.size / 8) {
            val r = 8 * k
            o.number[k] = t[r].toInt(); o.radius[k] = t[r + 7]
            o.add(t[r + 1], t[r + 2], t[r + 3], t[r + 4], t[r + 5], t[r + 6])
        }
        o
    }

    internal val byNumber: Map<Int, Int> = (0 until orbits.count).associate { orbits.number[it] to it }

    /** Every body of the table, largest first: Ceres, Vesta, Pallas, Hygiea and on down. */
    val minors: List<Minor> = (0 until orbits.count).map { Minor(it) }

    /** Where a body's middle is, km, at a moment (seconds since 1970): worked out afresh, with no memory. */
    fun place(minor: Minor, t: Double): V = orbits.place(minor.index, t)

    /** How fast it is moving, km/s. */
    fun drift(minor: Minor, t: Double): V = orbits.drift(minor.index, t)

    /** How long it takes to go round once, seconds. */
    fun period(minor: Minor): Double = 2 * Math.PI / orbits.n[minor.index]

    /**
     * The same places kept: every body's place is worked out once every `knot` seconds and read between by a straight
     * line, as the Ephemeris does. Beside the places it keeps, a day at a time, which bodies stand in which slice of
     * longitude, so `near` tests a handful of them and not the table.
     */
    internal object Keeper {
        const val knot = 300.0
        const val day = 86_400.0
        /** Slices of ecliptic longitude, 3 degrees each. */
        const val slices = 120
        private val lock = Any()
        private val kept = HashMap<Long, Array<V>>()
        private val sliced = HashMap<Long, Array<IntArray>>()
        /** How far a body can be from its place at a day's middle, any time that day, km. */
        val slack: Double = orbits.fastest * day / 2

        private fun knot(k: Long): Array<V> {
            synchronized(lock) { kept[k]?.let { return it } }
            val o = orbits; val t = k.toDouble() * knot
            val v = Array(o.count) { o.place(it, t) }
            synchronized(lock) {
                if (kept.size > 256) kept.clear()
                kept[k] = v
            }
            return v
        }

        /** Every body's place at a moment, in the table's order. */
        fun places(t: Double): List<V> {
            val k = floor(t / knot); val f = t / knot - k
            val a = knot(k.toLong()); val b = knot(k.toLong() + 1)
            return a.indices.map { a[it] + (b[it] - a[it]) * f }
        }

        fun place(i: Int, t: Double): V {
            val k = floor(t / knot); val f = t / knot - k
            val a = knot(k.toLong())[i]; val b = knot(k.toLong() + 1)[i]
            return a + (b - a) * f
        }

        /** The table's rows by slice of longitude, for the day `d` (whole days since 1970), from each body's place at that day's middle. */
        private fun slices(d: Long): Array<IntArray> {
            synchronized(lock) { sliced[d]?.let { return it } }
            val o = orbits; val t = (d.toDouble() + 0.5) * day
            val s = Array(slices) { ArrayList<Int>() }
            for (i in 0 until o.count) s[slice(o.place(i, t))].add(i)
            val out = Array(slices) { s[it].toIntArray() }
            synchronized(lock) {
                if (sliced.size > 64) sliced.clear()
                sliced[d] = out
            }
            return out
        }

        fun slice(p: V): Int {
            var l = atan2(p.y, p.x) / (2 * Math.PI); if (l < 0) l += 1
            return min(slices - 1, (l * slices.toDouble()).toInt())
        }

        /** The rows that could be within `range` of `p` at `t`; never misses one, may hold a few too many. Null: ask them all. */
        fun rows(p: V, t: Double, range: Double): IntArray? {
            val reach = range + slack; val rho = sqrt(p.x * p.x + p.y * p.y)
            if (!(reach < rho * 0.5)) return null
            val width = asin(reach / rho) / (2 * Math.PI) * slices.toDouble()
            var l = atan2(p.y, p.x) / (2 * Math.PI) * slices.toDouble(); if (l < 0) l += slices.toDouble()
            val lo = floor(l - width).toInt(); val hi = floor(l + width).toInt()
            val s = slices(floor(t / day).toLong())
            val out = ArrayList<Int>()
            for (j in lo..hi) for (i in s[((j % slices) + slices) % slices]) out.add(i)
            return out.toIntArray()
        }
    }

    /** The kept place of one body: the same as `place` to a fiftieth of a kilometer, and quick to ask again. Safe from any thread. */
    fun quick(minor: Minor, t: Double): V = Keeper.place(minor.index, t)

    /** The kept place of every body at a moment, in `minors`' order. Safe from any thread. */
    fun places(t: Double): List<V> = Keeper.places(t)

    /** The kept drift of one body, km/s, measured across its knot. */
    fun quickDrift(minor: Minor, t: Double): V {
        val k = floor(t / Keeper.knot) * Keeper.knot
        return (Keeper.place(minor.index, k + Keeper.knot) - Keeper.place(minor.index, k)) * (1 / Keeper.knot)
    }

    /** The reach of the whole table: no body's middle is ever nearer the Sun than `low`, farther than `high`, or more than `up` off the ecliptic, km. */
    internal val reach: Reach = orbits.reach()

    /** Whether any body of the table could be within `range` km of a point, whatever the time. */
    fun mayHold(p: V, range: Double): Boolean {
        val r = p.length
        return r >= reach.low - range && r <= reach.high + range && abs(p.z) <= reach.up + range
    }

    private val nearOrder = compareBy<MinorFar>({ it.far }, { it.minor.index })

    /**
     * The table's bodies whose middles are within `range` km of a point at a moment, nearest first, each with how
     * far its middle is.
     */
    fun near(p: V, t: Double, range: Double): List<MinorFar> {
        if (!(range >= 0) || !mayHold(p, range)) return emptyList()
        val out = ArrayList<MinorFar>()
        val rows = Keeper.rows(p, t, range)
        if (rows != null) {
            for (i in rows) {
                val far = (Keeper.place(i, t) - p).length
                if (far <= range) out.add(MinorFar(Minor(i), far))
            }
        } else {
            for ((i, q) in Keeper.places(t).withIndex()) {
                val far = (q - p).length
                if (far <= range) out.add(MinorFar(Minor(i), far))
            }
        }
        out.sortWith(nearOrder)
        return out
    }

    /** The same answer by asking every body: what `near` is tested against. */
    internal fun nearPlain(p: V, t: Double, range: Double): List<MinorFar> {
        val out = ArrayList<MinorFar>()
        for ((i, q) in Keeper.places(t).withIndex()) {
            val far = (q - p).length
            if (far <= range) out.add(MinorFar(Minor(i), far))
        }
        out.sortWith(nearOrder)
        return out
    }

    /** The `count` bodies nearest a point at a moment, nearest first, however far: for the display. */
    fun nearest(p: V, t: Double, count: Int = 1): List<MinorFar> =
        Keeper.places(t).mapIndexed { i, q -> MinorFar(Minor(i), (q - p).length) }.sortedWith(nearOrder).take(max(0, count))

    /** The largest radius in the table, km: Ceres's. */
    val largest: Double = (0 until orbits.count).maxOfOrNull { orbits.radius[it] } ?: 0.0

    /** Whether a point is inside the belt's main zone: 2.06 to 3.28 au from the Sun and within 0.4 au of the ecliptic. */
    fun inZone(p: V): Boolean {
        val r = p.length
        return r >= inner && r <= outer && abs(p.z) <= half
    }

    /**
     * How many of the table's bodies, and how many of the dust's points, are within `range` km of a point at a
     * moment. The dust's part works out every point's place, so ask it rarely, or hand `count(range, p, places)`
     * the places the picture already holds.
     */
    fun count(range: Double, p: V, t: Double): BeltCount =
        BeltCount(near(p, t, range).size, if (mayHoldDust(p, range)) count(range, p, dustPlaces(t)) else 0)

    /** How many of these places are within `range` km of a point. */
    fun count(range: Double, p: V, places: List<V>): Int {
        val r2 = range * range
        var n = 0
        for (q in places) {
            val dx = q.x - p.x; val dy = q.y - p.y; val dz = q.z - p.z
            if (dx * dx + dy * dy + dz * dz <= r2) n += 1
        }
        return n
    }

    /** The rest of the belt: real asteroids too small to be places here, brightest first. Points with no size. */
    class Dust internal constructor(internal val orbits: Orbits) {
        val count: Int get() = orbits.count
        /** Absolute magnitude H of a point: 13 is about 10 km across, each 5 fewer ten times wider. */
        fun h(index: Int): Double = orbits.h[index]
        /** The orbit a point is on at the epoch: semi-major axis (au), eccentricity, inclination (degrees). */
        fun orbit(index: Int): OrbitShape = OrbitShape(orbits.a[index] / Transit.au, orbits.e[index], orbits.i[index])
    }

    internal const val dustCount = 5686
    /** How the dust's packed numbers spread: a from a0 to a1 au, e up to `e`, inclination up to `i` degrees. */
    private const val dustA0 = 2.0
    private const val dustA1 = 3.6
    private const val dustE = 0.75
    private const val dustI = 90.0
    internal val dustTable: ShortArray by lazy { shortTable("belt_dust.txt") }

    /** Unpacked once, the first time it is asked. */
    val dust: Dust by lazy {
        val t = dustTable
        val o = Orbits(t.size / 7)
        fun turn(x: Short) = (x.toDouble() + 32768) / 65536 * 360
        for (k in 0 until t.size / 7) {
            val r = 7 * k
            o.add(dustA0 + (t[r].toDouble() + 32768) / 65535 * (dustA1 - dustA0), t[r + 1].toDouble() / 32767 * dustE,
                t[r + 2].toDouble() / 32767 * dustI, turn(t[r + 3]), turn(t[r + 4]), turn(t[r + 5]))
            o.h[k] = t[r + 6].toDouble() / 100
        }
        Dust(o)
    }

    /** Where one point of the dust is, km, at a moment. */
    fun dustPlace(index: Int, t: Double): V = dust.orbits.place(index, t)

    /**
     * Where the first `count` points of the dust are at a moment (all of them when null). Nothing is kept.
     *
     * The belt moves slowly: a point covers about 18 km a second. Refresh off the main thread when the flight's
     * clock has moved 600 seconds since the last refresh, and sooner (60 seconds) while the craft is inside the
     * zone (`inZone`); between refreshes the picture moves nothing.
     */
    fun dustPlaces(t: Double, count: Int? = null): List<V> {
        val o = dust.orbits; val n = max(0, min(count ?: o.count, o.count))
        return List(n) { o.place(it, t) }
    }

    internal val dustReach: Reach by lazy { dust.orbits.reach() }

    /** Whether any point of the dust could be within `range` km of a point, whatever the time. */
    fun mayHoldDust(p: V, range: Double): Boolean {
        val r = p.length
        return r >= dustReach.low - range && r <= dustReach.high + range && abs(p.z) <= dustReach.up + range
    }
}
