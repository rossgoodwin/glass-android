package com.rossgoodwin.glass.core.transit

import java.lang.management.ManagementFactory
import java.util.Collections
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The asteroid belt: Kepler's equation, the table's bodies on their orbits (Ceres against JPL Horizons), the dust's
 * real spread and its gaps, what is near a point, and what asking costs. From TransitBeltTests.swift.
 */
class TransitBeltTest {
    private val au = Transit.au
    /** 2026-12-14 00:00 UTC, the day the tables were fetched and the Horizons fixture's moment. */
    private val day = 1_797_206_400.0
    private val year = 365.25 * 86_400

    private val ceres: Minor get() = Minor.ofNumber(1)!!

    /** Every value from `from` through `through`, `by` apart, each worked out from the start (as Swift's stride does). */
    private fun stride(from: Double, through: Double, by: Double): List<Double> {
        val out = ArrayList<Double>()
        var i = 0
        while (true) { val x = from + i * by; if (x > through) break; out.add(x); i += 1 }
        return out
    }

    // Kepler

    @Test fun keplerOnClosedCases() {
        // A circle: the eccentric anomaly is the mean anomaly.
        for (m in stride(-7.0, 7.0, 0.37)) assertEquals(m, Belt.kepler(m, 0.0), 1e-12)
        // At perihelion and aphelion the two are equal whatever the eccentricity.
        assertEquals(0.0, Belt.kepler(0.0, 0.5), 1e-12)
        assertEquals(Math.PI, Belt.kepler(Math.PI, 0.5), 1e-12)
        assertEquals(-Math.PI, Belt.kepler(-Math.PI, 0.5), 1e-12)
        // E = pi / 2 at e = 0.5 is M = pi / 2 - 0.5, in closed form.
        assertEquals(Math.PI / 2, Belt.kepler(Math.PI / 2 - 0.5, 0.5), 1e-12)
        // The equation holds everywhere, on every turn, up to an eccentricity no belt body has.
        for (e in listOf(0.0, 0.08, 0.23, 0.5, 0.75, 0.95)) {
            for (m in stride(-20.0, 20.0, 0.173)) {
                val E = Belt.kepler(m, e)
                assertEquals(m, E - e * sin(E), 1e-11, "e $e M $m")
                assertTrue(abs(E - m) <= e + 1e-12)
            }
        }
    }

    // The table

    @Test fun theTableIsWhatItsHeaderSays() {
        assertEquals(8 * BeltTable.tableCount, BeltTable.table.size)
        assertEquals(BeltTable.tableCount, BeltTable.names.size)
        assertEquals(BeltTable.tableCount, Belt.minors.size)
        assertEquals(BeltTable.tableCount, Belt.minors.map { it.number }.toSet().size)
        assertEquals(listOf("Ceres", "Vesta", "Pallas", "Hygiea"), Belt.minors.take(4).map { it.name })
        assertEquals(listOf(1, 4, 2, 10), Belt.minors.take(4).map { it.number })
        for ((a, b) in Belt.minors.zip(Belt.minors.drop(1))) assertTrue(a.radius >= b.radius)
        for (m in Belt.minors) {
            assertTrue(m.radius >= 50); assertTrue(m.radius < 500)
            assertTrue(m.orbit.a >= 2.0); assertTrue(m.orbit.a <= 3.6)
            assertFalse(m.name.isEmpty())
        }
        // Figures any reference gives.
        assertEquals(2.77, ceres.orbit.a, 0.01)
        assertEquals(0.079, ceres.orbit.e, 0.003)
        assertEquals(10.6, ceres.orbit.i, 0.05)
        assertEquals(939.0, ceres.radius * 2, 8.0)
        assertEquals(2.36, Minor.ofNumber(4)!!.orbit.a, 0.01)
        assertEquals(525.0, Minor.ofNumber(4)!!.radius * 2, 5.0)
        assertEquals(34.8, Minor.ofNumber(2)!!.orbit.i, 0.2)
        assertEquals(3.14, Minor.ofNumber(10)!!.orbit.a, 0.015)
        assertNull(Minor.ofNumber(3_000_000))
        assertEquals(ceres.radius, Belt.largest)
        // The epoch is a moment in 2026, and it is the flight's clock that reads it.
        assertEquals((Belt.epoch - 2_440_587.5) * 86_400 - 69.184, Belt.epochTime)
        assertTrue(abs(Belt.epochTime - day) < 2 * year, "the tables are old: fetch them again")
    }

    @Test fun aMinorIsKeptByItsNumber() {
        // The Swift keeps a Minor alone as its bare number. Here a Minor is only ever kept inside a Body, as
        // {"minor": number}; the number is what names it both ways.
        val two = listOf(Body.minor(ceres), Body.minor(Minor.ofNumber(704)!!))
        val text = Kept.write(two.map { it.kept() })
        assertEquals("[{\"minor\":1},{\"minor\":704}]", text)
        assertEquals(listOf("Ceres", "Interamnia"), Kept.list(Kept.read(text)).map { Kept.body(it).name })
        assertFailsWith<Kept.Bad> { Kept.list(Kept.read("[{\"minor\":3000000}]")).map { Kept.body(it) } }
    }

    @Test fun ceresStaysOnItsOrbit() {
        val period = Belt.period(ceres)
        assertEquals(4.6, period / year, 0.02)
        var low = Double.POSITIVE_INFINITY; var high = 0.0; var steepest = 0.0
        for (k in 0 until 2000) {
            val p = Belt.place(ceres, day + period * k.toDouble() / 2000)
            low = min(low, p.length); high = maxOf(high, p.length)
            steepest = maxOf(steepest, abs(p.lonLat.lat))
        }
        // Perihelion 2.55 au, aphelion 2.98 au, both reached in one turn and neither passed.
        assertEquals(2.55, low / au, 0.01)
        assertEquals(2.98, high / au, 0.01)
        // Never farther from the ecliptic than its orbit tilts, and all the way there twice a turn.
        assertTrue(steepest <= ceres.orbit.i + 1e-9)
        assertEquals(ceres.orbit.i, steepest, 0.01)
        // Back where it was after one turn, and after ten.
        for (turns in listOf(1.0, 10.0)) {
            val a = Belt.place(ceres, day); val b = Belt.place(ceres, day + turns * period)
            assertTrue((a - b).length < 1, "after $turns turns")
        }
        // A third of a turn on, it is somewhere else.
        assertTrue((Belt.place(ceres, day) - Belt.place(ceres, day + period / 3)).length > 2 * au)
    }

    @Test fun atTheEpochEachBodyIsWhereItsElementsSay() {
        val o = Belt.orbits; val table = BeltTable.table
        for (m in Belt.minors) {
            val k = m.index; val row = 8 * k
            val M = table[row + 6] * Math.PI / 180; val e = table[row + 2]; val a = table[row + 1] * au
            val E = Belt.kepler(M, e)
            val p = Belt.place(m, Belt.epochTime)
            assertEquals(a * (1 - e * cos(E)), p.length, 1e-3, m.name)
            // Its height off the ecliptic is r sin(i) sin(argument of perihelion + true anomaly).
            val nu = atan2(sqrt(1 - e * e) * sin(E), cos(E) - e)
            val z = p.length * sin(table[row + 3] * Math.PI / 180) * sin(table[row + 5] * Math.PI / 180 + nu)
            assertEquals(z, p.z, 1e-3, m.name)
            // The orbit's two axes are one long and square to each other.
            val P = V(o.px[k], o.py[k], o.pz[k]); val Q = V(o.qx[k], o.qy[k], o.qz[k])
            assertEquals(1.0, P.length, 1e-12); assertEquals(1.0, Q.length, 1e-12)
            assertEquals(0.0, P.dot(Q), 1e-12)
            // It goes round the way the planets do unless its tilt is past 90 degrees, which none is.
            assertTrue(p.cross(Belt.drift(m, Belt.epochTime)).z > 0, m.name)
        }
    }

    @Test fun driftIsThePlacesChange() {
        for (m in Belt.minors.take(40)) {
            for (t in listOf(day, day + 1.3 * year, day - 7 * year)) {
                val v = Belt.drift(m, t)
                val by = (Belt.place(m, t + 30) - Belt.place(m, t - 30)) * (1.0 / 60)
                assertTrue((v - by).length < 1e-6, m.name)
                // Vis-viva: the speed an orbit of this size has at this distance.
                val r = Belt.place(m, t).length; val a = m.orbit.a * au
                assertEquals(sqrt(Belt.sunGM * (2 / r - 1 / a)), v.length, 1e-9, m.name)
                assertTrue(v.length > 12); assertTrue(v.length < 30)
                assertTrue((Belt.quickDrift(m, t) - v).length < 1e-3, m.name)
            }
        }
    }

    /**
     * JPL Horizons (fetched 2026-12-14): 1 Ceres (solution JPL#48, with the planets' and sixteen asteroids' pulls)
     * from the Sun's center, geometric, ecliptic of J2000.0, km, at 2026-Dec-14 00:00:00.0000 UT (JD 2461388.5).
     */
    private val horizonsAt = V(-7.440633912588476e7, 3.839723235938992e8, 2.586149214521489e7)
    private val horizonsGoing = V(-1.797233101976839e1, -4.850211732731115, 3.156914806406351)

    @Test fun ceresAgainstHorizons() {
        val p = Belt.place(ceres, day); val v = Belt.drift(ceres, day)
        val off = (p - horizonsAt).length; val arc = p.angle(horizonsAt) * 180 / Math.PI * 3600
        println("Transit.Belt: Ceres ${fixed((day - Belt.epochTime) / 86_400, 0)} days after the epoch is ${fixed(off, 0)} km and " +
            "${fixed(arc, 2)} arcseconds (seen from the Sun) from Horizons; drift off by ${fixed((v - horizonsGoing).length, 5)} km/s")
        // Two-body arithmetic half a year from the epoch: about 22,000 km, 11 arcseconds. Jupiter's pull is the
        // difference, and nothing a window shows.
        assertTrue(off < 30_000)
        assertTrue(arc < 15)
        assertTrue((v - horizonsGoing).length < 0.01)
        // At the epoch itself the elements are the truth: the same body from Horizons at JD 2461200.5 TDB, which is
        // also a check of the frame and the clock.
        val p0 = Belt.place(ceres, Belt.epochTime); val v0 = Belt.drift(ceres, Belt.epochTime)
        val h0At = V(2.116668340861368e8, 3.544864090032390e8, -2.777165313608593e7)
        val h0Going = V(-1.572323311353895e1, 7.969369230608958, 3.148974003743604)
        println("Transit.Belt: Ceres at the epoch is ${fixed((p0 - h0At).length, 3)} km from Horizons; drift off by ${(v0 - h0Going).length} km/s")
        assertTrue((p0 - h0At).length < 5)
        assertTrue((v0 - h0Going).length < 1e-5)
        // The clock matters: without TDB's 69 seconds the place is 1,200 km farther along.
        assertEquals(69.184 * v.length, (Belt.place(ceres, day + 69.184) - p).length, 1.0)
    }

    // The kept places

    @Test fun theKeptPlacesAreThePlaces() {
        for (t in listOf(day, day + 123.4, day + 299.999, day + 86_400 * 31.7, day - 3 * year)) {
            val all = Belt.places(t)
            assertEquals(Belt.minors.size, all.size)
            for (m in Belt.minors) {
                val exact = Belt.place(m, t)
                assertTrue((all[m.index] - exact).length < 0.05, m.name)
                assertEquals(all[m.index], Belt.quick(m, t))
            }
        }
        // From many threads at once it gives the same answers.
        val want = Belt.places(day + 5e6)
        val wrong = Collections.synchronizedList(ArrayList<Throwable>())
        val threads = (0 until 8).map { k ->
            Thread {
                try {
                    for (j in 0 until 200) {
                        Belt.places(day + (k * 1000 + j).toDouble() * 311)
                        Belt.near(V(2.7 * au, 0.0, 0.0), day + (k * 50 + j).toDouble() * 86_400, 0.3 * au)
                    }
                    assertEquals(want, Belt.places(day + 5e6))
                } catch (e: Throwable) { wrong.add(e) }
            }
        }
        threads.forEach { it.start() }; threads.forEach { it.join() }
        assertTrue(wrong.isEmpty(), "${wrong.firstOrNull()}")
    }

    // What is near

    @Test fun nearIsTheSameAsAskingEveryBody() {
        val rng = SplitMix(20261214uL)
        var found = 0; var narrowed = 0
        for (trial in 0 until 3000) {
            val t = day + (rng.unit() - 0.3) * 6 * year
            val p: V = when (trial % 4) {
                0 -> {     // beside a body
                    val m = Belt.minors[(rng.unit() * Belt.minors.size.toDouble()).toInt()]
                    val q = Belt.place(m, t)
                    val x = rng.unit() - 0.5; val y = rng.unit() - 0.5; val z = rng.unit() - 0.5
                    q + V(x, y, z) * (if (rng.unit() < 0.5) 2000.0 else 4e7)
                }
                1 -> {     // somewhere in the belt
                    val lon = rng.unit() * 360; val lat = (rng.unit() - 0.5) * 30
                    V.heading(lon, lat) * ((2 + rng.unit() * 1.6) * au)
                }
                2 -> {     // anywhere out to Jupiter, any latitude
                    val lon = rng.unit() * 360; val lat = (rng.unit() - 0.5) * 180
                    V.heading(lon, lat) * (rng.unit() * 5.5 * au)
                }
                else -> {  // near the Sun's axis, where longitude says little
                    val x = (rng.unit() - 0.5) * 0.05 * au; val y = (rng.unit() - 0.5) * 0.05 * au; val z = (rng.unit() - 0.5) * 2 * au
                    V(x, y, z)
                }
            }
            val range = listOf(500.0, 1e5, 3e6, 0.1 * au, 0.6 * au, 4 * au)[(rng.unit() * 6).toInt()]
            val quick = Belt.near(p, t, range); val plain = Belt.nearPlain(p, t, range)
            assertEquals(plain.map { it.minor }, quick.map { it.minor }, "trial $trial")
            assertEquals(plain.map { it.far }, quick.map { it.far }, "trial $trial")
            for ((a, b) in quick.zip(quick.drop(1))) assertTrue(a.far <= b.far)
            found += quick.size
            val rows = Belt.Keeper.rows(p, t, range)
            if (rows != null && Belt.mayHold(p, range)) { narrowed += 1; assertTrue(rows.size < Belt.minors.size) }
        }
        assertTrue(found > 1000)
        assertTrue(narrowed > 500)
        // A step's worth of range in the belt asks a handful of bodies, not the table.
        val p = Belt.place(ceres, day) + V(1000.0, 0.0, 0.0)
        val rows = Belt.Keeper.rows(p, day, 60_000.0)!!
        assertTrue(rows.size < 20)
        assertEquals(ceres, Belt.near(p, day, 60_000.0).firstOrNull()?.minor)
        assertEquals(1000.0, Belt.near(p, day, 60_000.0).first().far, 0.1)
        assertEquals(3, Belt.nearest(p, day, 3).size)
        assertEquals(ceres, Belt.nearest(p, day).firstOrNull()?.minor)
        assertEquals(Belt.minors.size, Belt.nearest(V.zero, day, 500).size)
        // Far from the belt nothing is asked at all.
        assertFalse(Belt.mayHold(V(au, 0.0, 0.0), 1e6))
        assertFalse(Belt.mayHold(V(30 * au, 0.0, 0.0), 1e6))
        assertFalse(Belt.mayHold(V(2.7 * au, 0.0, 3 * au), 1e6))
        assertTrue(Belt.near(V(au, 0.0, 0.0), day, 1e6).isEmpty())
        // No body ever leaves the reach `mayHold` is built on.
        for (m in Belt.minors) {
            for (k in 0 until 60) {
                val q = Belt.place(m, day + Belt.period(m) * k.toDouble() / 60)
                assertTrue(Belt.mayHold(q, 0.0), m.name)
            }
        }
    }

    @Test fun theZone() {
        assertTrue(Belt.inZone(V(2.7 * au, 0.0, 0.0)))
        assertTrue(Belt.inZone(V(0.0, -2.07 * au, 0.1 * au)))
        assertFalse(Belt.inZone(V(2.05 * au, 0.0, 0.0)))
        assertFalse(Belt.inZone(V(3.29 * au, 0.0, 0.0)))
        assertFalse(Belt.inZone(V(2.7 * au, 0.0, 0.41 * au)))
        assertFalse(Belt.inZone(V(2.7 * au, 0.0, -0.41 * au)))
        assertFalse(Belt.inZone(V(au, 0.0, 0.0)))
        assertFalse(Belt.inZone(V(5.2 * au, 0.0, 0.0)))
        // Ceres never leaves the ring, though it rises past the zone's lid at its highest.
        val q = Belt.place(ceres, Belt.epochTime + Belt.period(ceres) * 0.3)
        assertTrue(Belt.inZone(q) || abs(q.z) > Belt.half)
    }

    @Test fun counts() {
        val places = Belt.dustPlaces(day)
        // Everything is within ten au of the Sun, and nothing within one.
        var c = Belt.count(10 * au, V.zero, day)
        assertEquals(Belt.minors.size, c.minors); assertEquals(Belt.dust.count, c.dust)
        c = Belt.count(au, V.zero, day)
        assertEquals(0, c.minors); assertEquals(0, c.dust)
        // In the belt, a third of an au around a point holds some dust; the count agrees with asking each point.
        val p = V.heading(40.0, 0.0) * (2.7 * au)
        c = Belt.count(0.33 * au, p, day)
        assertEquals(places.count { (it - p).length <= 0.33 * au }, c.dust)
        assertEquals(Belt.count(0.33 * au, p, places), c.dust)
        assertTrue(c.dust > 5); assertTrue(c.dust < 500)
        assertEquals(Belt.nearPlain(p, day, 0.33 * au).size, c.minors)
        assertEquals(0, Belt.count(1e6, V(0.0, 0.0, 9 * au), day).dust)
    }

    // The dust

    @Test fun theDustIsTheRealBelt() {
        val d = Belt.dust
        assertEquals(7 * Belt.dustCount, Belt.dustTable.size)
        assertEquals(Belt.dustCount, d.count)
        assertTrue(d.count >= 3000); assertTrue(d.count <= 6000)
        val a = (0 until d.count).map { d.orbit(it).a }; val e = (0 until d.count).map { d.orbit(it).e }; val i = (0 until d.count).map { d.orbit(it).i }
        assertTrue(a.min() >= 2.0); assertTrue(a.max() <= 3.6)
        // Brightest first.
        for (k in 1 until d.count) assertTrue(d.h(k) >= d.h(k - 1))
        assertTrue(d.h(d.count - 1) < 13)
        // The spreads the belt has: eccentricity about 0.13 to 0.15, tilts mostly under 20 degrees with a tail.
        assertEquals(0.14, e.fold(0.0) { s, x -> s + x } / d.count.toDouble(), 0.02)
        assertTrue(e.max() < 0.75)
        assertEquals(10.5, i.fold(0.0) { s, x -> s + x } / d.count.toDouble(), 1.5)
        val flat = i.count { it < 20 }.toDouble() / d.count.toDouble()
        assertTrue(flat > 0.85); assertTrue(flat < 0.99)
        assertTrue(i.max() > 30)
        // The Kirkwood gaps. At 3:1 (2.50 au) far fewer than a tenth of an au either side; next to nothing at
        // 2:1 (3.28) and inside 4:1 (2.06); thinner at 5:2 (2.82) and 7:3 (2.96) than beside them.
        fun around(c: Double, w: Double = 0.02): Int = a.count { abs(it - c) < w }
        println("Transit.Belt: dust within 0.02 au of 2.40, 2.50, 2.60: ${around(2.40)}, ${around(2.50)}, ${around(2.60)}; of 2.82: ${around(2.82)} " +
            "(2.77: ${around(2.77)}); of 2.96: ${around(2.96)} (3.02: ${around(3.02)}); of 3.28: ${around(3.28)}; inside 2.06: ${a.count { it < 2.06 }}")
        assertTrue(around(2.50) * 5 < around(2.40))
        assertTrue(around(2.50) * 5 < around(2.60))
        assertTrue(around(3.28) < 5)
        assertTrue(a.count { it < 2.06 } < 10)
        assertTrue(around(2.82) * 2 < around(2.77))
        assertTrue(around(2.96) * 2 < around(3.02))
        // Most of it is in the main zone at any moment.
        val places = Belt.dustPlaces(day)
        val inside = places.count { Belt.inZone(it) }.toDouble() / places.size.toDouble()
        assertTrue(inside > 0.5)
        // All round the Sun, not bunched: every 30 degrees of longitude holds its share, give or take.
        val slices = IntArray(12)
        for (p in places) slices[min(11, (p.lonLat.lon / 30).toInt())] += 1
        for (n in slices) { assertTrue(n > d.count / 24); assertTrue(n < d.count / 6) }
        // None of the table's bodies is drawn twice: no point shares Ceres's orbit.
        assertFalse(a.zip(e).any { (x, y) -> abs(x - ceres.orbit.a) < 1e-4 && abs(y - ceres.orbit.e) < 1e-4 })
    }

    @Test fun theDustMovesAndIsTheSameEveryTime() {
        val d = Belt.dust
        val once = Belt.dustPlaces(day); val again = Belt.dustPlaces(day)
        assertEquals(once, again)
        assertEquals(d.count, once.size)
        // (The Swift also fills an array handed in; this port only answers a new list.)
        assertEquals(once.take(1000), Belt.dustPlaces(day, 1000))
        assertEquals(d.count, Belt.dustPlaces(day, 1_000_000).size)
        assertEquals(0, Belt.dustPlaces(day, -3).size)
        for (k in listOf(0, 1, 999, d.count - 1)) {
            assertEquals(once[k], Belt.dustPlace(k, day))
            // On its own orbit: between perihelion and aphelion.
            val o = d.orbit(k); val r = once[k].length / au
            assertTrue(r >= o.a * (1 - o.e) - 1e-9); assertTrue(r <= o.a * (1 + o.e) + 1e-9)
        }
        // A fixed check of the whole table and the arithmetic: any change to either shows here.
        val sum = once.fold(V.zero) { s, x -> s + x }
        assertEquals(sum, Belt.dustPlaces(day).fold(V.zero) { s, x -> s + x })
        // It turns the way the planets do, the inside faster than the outside (Kepler's third law).
        val later = Belt.dustPlaces(day + 30 * 86_400)
        var inner = 0.0; var outer = 0.0; var ni = 0.0; var no = 0.0
        for (k in 0 until d.count) {
            var turn = later[k].lonLat.lon - once[k].lonLat.lon
            if (turn < -180) turn += 360; if (turn > 180) turn -= 360
            val o = d.orbit(k)
            if (!(o.i < 60)) continue
            if (o.a < 2.4) { inner += turn; ni += 1 } else if (o.a > 3.1) { outer += turn; no += 1 }
        }
        assertTrue(ni > 100); assertTrue(no > 100)
        assertTrue(outer / no > 4); assertTrue(inner / ni > outer / no * 1.3)
        assertTrue(inner / ni < 12)
    }

    // The cost

    @Test fun whatAskingCosts() {
        Belt.dust; Belt.orbits
        val clock = ManagementFactory.getThreadMXBean()
        fun cpu(): Double = clock.currentThreadCpuTime / 1e9
        var sum = 0.0
        var c0 = cpu()
        for (k in 0 until 20) sum += Belt.dustPlaces(day + k.toDouble() * 600).size
        val dust = (cpu() - c0) / 20
        c0 = cpu()
        for (k in 0 until 200) for (m in Belt.minors) sum += Belt.place(m, day + k.toDouble() * 7).x
        val fresh = (cpu() - c0) / 200
        Belt.places(day)
        c0 = cpu()
        for (k in 0 until 2000) sum += Belt.places(day + k.toDouble() * 0.1)[0].x
        val kept = (cpu() - c0) / 2000
        val p = Belt.place(ceres, day) + V(5000.0, 0.0, 0.0)
        Belt.near(p, day, 60_000.0)
        c0 = cpu()
        for (k in 0 until 2000) sum += Belt.near(p, day + k.toDouble() * 0.01, 60_000.0).size.toDouble()
        val near = (cpu() - c0) / 2000
        val out = V(au, 0.0, 0.0)
        c0 = cpu()
        for (k in 0 until 20_000) sum += Belt.near(out, day + k.toDouble() * 0.01, 60_000.0).size.toDouble()
        val away = (cpu() - c0) / 20_000
        println("Transit.Belt: all ${Belt.dust.count} dust places ${fixed(dust * 1000, 3)} ms; all ${Belt.minors.size} bodies fresh ${fixed(fresh * 1e6, 1)} us, " +
            "kept ${fixed(kept * 1e6, 1)} us; near in the belt ${fixed(near * 1e6, 2)} us, far from it ${fixed(away * 1e6, 3)} us (${fixed(sum, 0)})")
        // Loose limits, for a busy machine.
        assertTrue(dust < 0.05)
        assertTrue(fresh < 0.002)
        assertTrue(kept < 0.001)
        assertTrue(near < 0.0002)
        assertTrue(away < 0.00002)
    }

    /** A small fixed random run for the tests (SplitMix64). */
    private class SplitMix(seed: ULong) {
        private var s: ULong = seed
        fun unit(): Double {
            s += 0x9E37_79B9_7F4A_7C15uL
            var z = s
            z = (z xor (z shr 30)) * 0xBF58_476D_1CE4_E5B9uL
            z = (z xor (z shr 27)) * 0x94D0_49BB_1331_11EBuL
            z = z xor (z shr 31)
            return (z shr 11).toLong().toDouble() / (1L shl 53).toDouble()
        }
    }
}
