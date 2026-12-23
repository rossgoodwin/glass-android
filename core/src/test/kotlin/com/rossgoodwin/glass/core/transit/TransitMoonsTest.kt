package com.rossgoodwin.glass.core.transit

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The moons: each held against JPL Horizons on two days the fit never saw, and the arithmetic's own promises (a moon
 * stays on its ellipse, goes round in its real time and the right way, and is kept by its code).
 * From TransitMoonsTests.swift.
 */
class TransitMoonsTest {
    /** 2026-12-14 and 2030-06-01, 0h UTC, seconds since 1970 (Julian days 2461388.5 and 2462653.5). */
    private val first = 1_797_206_400.0
    private val second = 1_906_502_400.0

    private class Row(val code: Int, val a: V, val b: V, val within: Double)

    // Each moon's middle from its planet's center, km, ecliptic J2000, geometric, at the two moments above, from JPL
    // Horizons, asked on 2026-12-14. The last figure is the error allowed, as a part of the orbit's semi-major axis:
    // a little over the worst the fit leaves anywhere in 2020 to 2040, so a table written again from fresh answers
    // still passes.
    private val horizons: List<Row> = listOf(
        Row(401, V(1504.5, -9224.1, -1203.8), V(-7062.0, 4595.5, 4008.4), 0.004),   // Phobos
        Row(402, V(21066.8, 5069.9, -8995.0), V(20026.8, 8857.2, -8422.8), 0.004),   // Deimos
        Row(501, V(389190.3, 159390.6, 11372.7), V(345156.3, 241299.2, 13681.1), 0.004),   // Io
        Row(502, V(-663299.4, 53585.8, -11643.5), V(-192615.9, -637268.6, -20588.0), 0.004),   // Europa
        Row(503, V(-1016892.5, 342923.5, -1785.9), V(-64053.2, 1067638.5, 39685.3), 0.004),   // Ganymede
        Row(504, V(1812486.5, 454698.0, 38617.3), V(959590.6, -1614437.8, -37409.5), 0.004),   // Callisto
        Row(601, V(-158520.8, -82644.2, 61343.7), V(142235.3, -111351.8, 40811.5), 0.025),   // Mimas
        Row(602, V(15817.9, -211424.3, 109226.3), V(233691.1, -46889.9, 1920.5), 0.012),   // Enceladus
        Row(603, V(163232.5, 210829.2, -125523.3), V(5913.5, 263274.5, -132193.8), 0.008),   // Tethys
        Row(604, V(-332094.5, 169326.9, -56590.3), V(-271447.8, -219566.1, 141422.9), 0.004),   // Dione
        Row(605, V(-520690.3, 85279.6, 3698.9), V(-525604.1, 22314.2, 39549.8), 0.004),   // Rhea
        Row(606, V(-387108.6, -1017179.4, 562969.7), V(1139355.4, 246040.0, -240153.2), 0.004),   // Titan
        Row(607, V(535031.7, -1177340.2, 541911.0), V(265686.0, 1259331.6, -658108.1), 0.08),   // Hyperion
        Row(608, V(-1485295.9, -3141281.3, 1020243.6), V(-2455524.3, -2476429.6, 1058070.4), 0.004),   // Iapetus
        Row(609, V(-4152572.0, -9933697.7, 553726.9), V(-8782817.5, 10896169.9, 1012618.3), 0.045),   // Phoebe
        Row(705, V(-111132.2, 24737.8, -62467.6), V(-92382.6, 17061.2, -89892.3), 0.04),   // Miranda
        Row(701, V(-137501.7, 47253.1, 123882.8), V(-183937.9, 43884.9, 26275.2), 0.004),   // Ariel
        Row(702, V(-246028.1, 40806.6, -91756.2), V(-85274.4, 52600.0, 245165.2), 0.004),   // Umbriel
        Row(703, V(402171.3, -66528.9, 154584.0), V(-3456.2, -59364.6, -431105.2), 0.004),   // Titania
        Row(704, V(-441545.0, 146409.4, 353221.8), V(-518971.0, 145188.1, 225397.2), 0.004),   // Oberon
        Row(808, V(-107259.5, -36966.6, 31228.7), V(-54224.9, -103293.5, -15021.1), 0.004),   // Proteus
        Row(801, V(-244422.8, 52284.0, 251703.8), V(176520.1, 288779.0, 106202.7), 0.004),   // Triton
        Row(802, V(-2760028.1, 2085150.3, -18999.8), V(2934390.9, 9068990.6, 774994.1), 0.015),   // Nereid
        Row(901, V(-13771.3, -13822.6, 1844.0), V(-14399.6, -10994.1, 7475.3), 0.004),   // Charon
    )

    private fun moon(name: String): Moon = testMoon(name)

    @Test fun everyMoonIsWhereHorizonsSaysOnTwoDays() {
        assertEquals(Moons.all.size, horizons.size)
        var close = 0
        for (row in horizons) {
            val m = Moon.ofCode(row.code) ?: throw AssertionError("no moon ${row.code}")
            val a = m.orbit.a
            for ((t, truth) in listOf(first to row.a, second to row.b)) {
                val miss = (Moons.offset(m, t) - truth).length
                assertTrue(miss / a < row.within, "${m.name} is ${miss.toInt()} km out")
                if (miss / a < 0.0025) close += 1
            }
        }
        // Most are far inside their allowance: within a quarter of a percent of the orbit's radius.
        assertTrue(close >= 34, "$close")
    }

    @Test fun theTable() {
        assertEquals(24, Moons.all.size)
        assertEquals(24 * Moons.width, MoonTable.table.size)
        assertEquals(24, Moons.all.map { it.code }.toSet().size)
        assertEquals(listOf("Io", "Europa", "Ganymede", "Callisto"), Moons.of(Orb.JUPITER).map { it.name })
        assertEquals(listOf("Mimas", "Enceladus", "Tethys", "Dione", "Rhea", "Titan", "Hyperion", "Iapetus", "Phoebe"),
            Moons.of(Orb.SATURN).map { it.name })
        assertEquals(listOf("Miranda", "Ariel", "Umbriel", "Titania", "Oberon"), Moons.of(Orb.URANUS).map { it.name })
        assertEquals(listOf("Proteus", "Triton", "Nereid"), Moons.of(Orb.NEPTUNE).map { it.name })
        assertEquals(listOf("Phobos", "Deimos"), Moons.of(Orb.MARS).map { it.name })
        assertEquals(listOf("Charon"), Moons.of(Orb.PLUTO).map { it.name })
        assertTrue(Moons.of(Orb.EARTH).isEmpty())       // the Earth's Moon is an Orb
        assertTrue(Moons.of(Orb.SUN).isEmpty())
        for (m in Moons.all) {
            assertTrue(m.radius > 5)
            assertTrue(m.radius < m.parent.radius)
            assertTrue(m.orbit.a > m.parent.radius, "${m.name} is outside its planet")
            assertTrue(m.orbit.e < 0.8)
        }
        // each planet's are in order of distance
        for (o in Orb.entries) {
            val a = Moons.of(o).map { it.orbit.a }
            assertEquals(a.sorted(), a)
        }
        assertEquals(606, Moon.named("Titan")?.code)
        assertEquals(2574.7, Moon.named("Titan")?.radius ?: 0.0, 0.5)
        assertEquals(Moon.named("Ganymede")?.radius, Moons.largest)
        assertNull(Moon.ofCode(301))
    }

    @Test fun aMoonStaysOnItsEllipse() {
        for (m in Moons.all) {
            val (a, e, _) = m.orbit
            var low = Double.POSITIVE_INFINITY; var high = 0.0
            val step = Moons.period(m) / 37
            for (k in 0 until 400) {
                val r = Moons.offset(m, first + k.toDouble() * step + (k * k).toDouble() * 3_000).length
                low = min(low, r); high = max(high, r)
            }
            assertTrue(low >= a * (1 - e) * 0.999_999, m.name)
            assertTrue(high <= a * (1 + e) * 1.000_001, m.name)
            assertTrue(high <= Moons.reach(m) * 1.000_001)
            assertTrue(Moons.reach(m) <= Moons.reach(m.parent))
            // and it uses the ellipse: both ends are reached to within a fifth of the way
            assertTrue(low < a * (1 - 0.8 * e) + 1, m.name)
            assertTrue(high > a * (1 + 0.8 * e) - 1, m.name)
        }
        assertEquals(0.0, Moons.reach(Orb.EARTH))
    }

    @Test fun periods() {
        val day = 86_400.0
        fun period(name: String): Double = Moons.period(moon(name)) / day
        assertEquals(1.769, period("Io"), 0.001)
        assertEquals(3.551, period("Europa"), 0.001)
        assertEquals(7.155, period("Ganymede"), 0.001)
        assertEquals(16.689, period("Callisto"), 0.001)
        assertEquals(15.945, period("Titan"), 0.001)
        assertEquals(5.877, period("Triton"), 0.001)
        assertEquals(6.387, period("Charon"), 0.001)
        assertEquals(0.3189, period("Phobos"), 0.0002)
        // After one period a moon is back where it was, near enough (the ellipse turns a little meanwhile).
        for (m in Moons.all) {
            if (!(m.orbit.e < 0.1)) continue
            val p = Moons.period(m)
            val gap = (Moons.offset(m, first + p) - Moons.offset(m, first)).length
            assertTrue(gap < 0.03 * m.orbit.a, m.name)
            val half = (Moons.offset(m, first + p / 2) - Moons.offset(m, first)).length
            assertTrue(half > 1.5 * m.orbit.a, m.name)
        }
    }

    @Test fun tritonGoesRoundBackward() {
        val triton = moon("Triton")
        // Horizons' velocity of Triton about Neptune, km/s, at the first moment (the same answer as its place).
        val v = V(2.178637345276852, 3.554267971180148, 1.376774501544734)
        val drift = Moons.drift(triton, first)
        assertEquals(v.length, drift.length, 0.01)
        assertTrue(drift.angle(v) * 180 / Math.PI < 0.5)
        // Against Neptune's spin, and against the way the planets go round the Sun.
        val spin = Moons.offset(triton, first).cross(drift).unit()
        assertTrue(spin.dot(Rings.neptune.pole) < -0.9)
        assertTrue(triton.orbit.i > 150)
        assertTrue(spin.z < 0)
        // The rest of Neptune's and all of Jupiter's go the usual way.
        for (name in listOf("Proteus", "Nereid", "Io", "Callisto", "Titan")) {
            val m = moon(name)
            assertTrue(Moons.offset(m, first).cross(Moons.drift(m, first)).z > 0, name)
        }
        // Uranus lies on its side: its moons circle nearly square to the planets' plane.
        val titania = moon("Titania")
        val axis = Moons.offset(titania, first).cross(Moons.drift(titania, first)).unit()
        assertTrue(abs(axis.z) < 0.2)
        assertTrue(axis.dot(Rings.uranus.pole) < -0.99)     // the IAU's north is Uranus's backward pole
    }

    @Test fun charonAndTheRegularMoonsLieWhereTheyShould() {
        val charon = moon("Charon")
        for (k in 0 until 20) {
            assertEquals(19_600.0, Moons.offset(charon, first + k.toDouble() * 40_000).length, 30.0)
        }
        // Saturn's inner moons stay in its ring plane, Iapetus and Phoebe do not.
        val pole = Rings.saturn.pole
        for (m in Moons.of(Orb.SATURN)) {
            val off = Moons.offset(m, second)
            val lat = abs(asin(off.unit().dot(pole))) * 180 / Math.PI
            if (m.name in listOf("Iapetus", "Phoebe")) continue
            assertTrue(lat < 2, m.name)
        }
        // Jupiter's four stay near its equator, which is near the ecliptic.
        for (m in Moons.of(Orb.JUPITER)) {
            assertTrue(abs(Moons.offset(m, second).lonLat.lat) < 4, m.name)
        }
    }

    @Test fun placeIsThePlanetsPlaceAndTheOffset() {
        val sky = TestStill()
        val titan = moon("Titan")
        val t = first
        assertEquals(sky.place(Orb.SATURN, t) + Moons.offset(titan, t), Moons.place(titan, t, sky))
        // a still planet lends no drift
        assertEquals(0.0, (Moons.drift(titan, t, sky) - Moons.drift(titan, t)).length, 1e-9)
        assertEquals(5.57, Moons.drift(titan, t).length, 0.25)       // Titan's 5.57 km/s
        assertEquals(17.33, Moons.drift(moon("Io"), t).length, 0.15)
    }

    @Test fun nearAndNearest() {
        val sky = TestStill()
        val t = second
        val titan = moon("Titan")
        val at = Moons.place(titan, t, sky) + V(0.0, 0.0, 5_000.0)
        val one = Moons.nearest(at, t, sky = sky)
        assertEquals(titan, one.firstOrNull()?.moon)
        assertEquals(5_000.0, one.firstOrNull()?.far ?: 0.0, 1e-6)
        val three = Moons.nearest(at, t, 3, sky)
        assertEquals(3, three.size)
        assertTrue(three.all { it.moon.parent == Orb.SATURN })
        assertEquals(three.map { it.far }.sorted(), three.map { it.far })
        assertEquals(24, Moons.nearest(at, t, 100, sky).size)
        assertEquals(listOf(titan), Moons.near(at, t, 6_000.0, sky).map { it.moon })
        assertTrue(Moons.near(at, t, 4_000.0, sky).isEmpty())
        // `near` is `nearest` cut at the range, whatever the range
        for (range in listOf(1e5, 1e6, 5e6, 1e9, 1e10)) {
            val all = Moons.nearest(at, t, 100, sky).filter { it.far <= range }.map { it.moon }
            assertEquals(all, Moons.near(at, t, range, sky).map { it.moon })
        }
    }

    @Test fun aMoonIsKeptByItsCode() {
        // The Swift keeps a Moon alone as its bare code. Here a Moon is only ever kept inside a Body, as
        // {"moon": code}; the code is what names it both ways.
        val titan = moon("Titan")
        val text = Kept.write(listOf(Body.satellite(titan).kept()))
        assertEquals("[{\"moon\":606}]", text)
        assertEquals(listOf(Body.satellite(titan)), Kept.list(Kept.read(text)).map { Kept.body(it) })
        assertFailsWith<Kept.Bad> { Kept.list(Kept.read("[{\"moon\":301}]")).map { Kept.body(it) } }
    }

    @Test fun askingEveryMoonIsCheap() {
        // A flight asks every moon each step. Ten thousand steps of all twenty-four in well under a second.
        val began = System.nanoTime()
        var sum = 0.0
        for (k in 0 until 10_000) {
            for (m in Moons.all) sum += Moons.offset(m, first + k.toDouble() * 60).x
        }
        assertTrue(sum.isFinite())
        assertTrue((System.nanoTime() - began) / 1e9 < 5)
    }
}
