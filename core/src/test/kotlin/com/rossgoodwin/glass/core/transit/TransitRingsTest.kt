package com.rossgoodwin.glass.core.transit

import io.github.cosinekitty.astronomy.Body as AstroBody
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.rotationAxis
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The rings: the planes against the sky as it was and will be seen from the Earth, the bands' order, where a path
 * goes through, and the figures of a crossing. From TransitRingsTests.swift.
 */
class TransitRingsTest {
    /** Seconds since 1970 for a day at 0h UTC. */
    private fun day(y: Int, m: Int, d: Int): Double = LocalDate.of(y, m, d).toEpochDay() * 86_400.0

    /** The tilt of a planet's rings as the Earth sees them, degrees, positive for the north face. */
    private fun fromEarth(r: Rings, t: Double): Double {
        val sky = Ephemeris.shared
        return r.tilt(sky.place(Orb.EARTH, t) - sky.place(r.planet, t))
    }

    // Held against what observers record (the Earth's latitude over Saturn's ring plane): the rings were widest open
    // with the north face showing in October 2017, at +27.0 degrees; the Earth went through the plane on 2025-03-23;
    // after it the south face shows, still nearly edge on through 2026; and they are widest open again, south face,
    // in 2032, near -27 degrees.
    @Test fun saturnsRingsFromTheEarth() {
        val s = Rings.saturn
        assertEquals(27.0, fromEarth(s, day(2017, 10, 15)), 0.3)
        assertTrue(fromEarth(s, day(2025, 3, 21)) > 0)
        assertTrue(fromEarth(s, day(2025, 3, 25)) < 0)
        assertEquals(0.0, fromEarth(s, day(2025, 3, 23)), 0.1)
        val now = fromEarth(s, day(2026, 12, 14))
        assertTrue(now < -3); assertTrue(now > -12)
        // The widest of 2032 and 2033.
        var widest = Double.POSITIVE_INFINITY
        val from = day(2032, 1, 1); val to = day(2034, 1, 1)
        var i = 0
        while (true) { val t = from + i * (5 * 86_400.0); if (t >= to) break; widest = min(widest, fromEarth(s, t)); i += 1 }
        assertEquals(-27.0, widest, 0.7)
        // Never wider than the planet's own tilt and the Earth's wander allow.
        for (y in 2020..2040) assertTrue(abs(fromEarth(s, day(y, 6, 1))) < 28.2)
    }

    // Uranus's rings were edge on to the Earth in 2007 (it went through the plane three times, 2007-05-03,
    // 2007-08-16 and 2008-02-20) and are nearly face on around its 2030 solstice, the IAU's north pole toward us.
    @Test fun uranussRingsFromTheEarth() {
        val u = Rings.uranus
        assertEquals(0.0, fromEarth(u, day(2007, 8, 16)), 0.3)
        assertEquals(0.0, fromEarth(u, day(2007, 5, 3)), 0.3)
        assertTrue(fromEarth(u, day(1986, 1, 24)) < -75)       // Voyager 2 met the south pole in sunlight
        assertTrue(fromEarth(u, day(2030, 6, 1)) > 75)
    }

    @Test fun thePolesAgreeWithAstronomyEngine() {
        // Astronomy Engine carries the same IAU poles; the planets' globes are drawn by them.
        val ct = cos(Transit.tilt); val st = sin(Transit.tilt)
        val pairs = listOf(Rings.jupiter to AstroBody.Jupiter, Rings.saturn to AstroBody.Saturn, Rings.uranus to AstroBody.Uranus,
            Rings.neptune to AstroBody.Neptune)
        for ((r, b) in pairs) {
            val e = rotationAxis(b, Time.fromMillisecondsSince1970((day(2027, 1, 1) * 1000).toLong())).north
            val pole = V(e.x, e.y * ct + e.z * st, -e.y * st + e.z * ct).unit()
            assertTrue(r.pole.angle(pole) * 180 / Math.PI < 0.05, r.planet.key)
            assertEquals(1.0, r.pole.length, 1e-12)
        }
        // Saturn's equator is tilted 26.7 degrees to its orbit; its pole stands about 28 from the ecliptic's.
        assertEquals(28.05, Rings.saturn.pole.angle(Transit.north) * 180 / Math.PI, 0.1)
        // Uranus lies on its side. The IAU names as north the pole on the ecliptic's north side, 82 degrees from
        // the ecliptic's own; the planet turns backward about it, which is the 98 degrees the handbooks give.
        assertEquals(82.2, Rings.uranus.pole.angle(Transit.north) * 180 / Math.PI, 0.2)
    }

    @Test fun theBands() {
        for (r in Rings.all) {
            assertEquals(r.bands, Rings.of(r.planet)?.bands)
            assertTrue(r.inner > r.planet.radius, r.planet.key)
            for ((a, b) in r.bands.zip(r.bands.drop(1))) assertTrue(a.outer <= b.inner, "${a.key} ${b.key}")
            for (b in r.bands) {
                assertTrue(b.outer > b.inner, b.key)
                assertTrue(b.depths.contains(b.depth), b.key)
                assertTrue(b.densities.contains(b.density), b.key)
                assertTrue(b.key.startsWith("${r.planet.key}."), b.key)
                assertTrue(b.opacity >= 0); assertTrue(b.opacity < 1)
            }
            assertEquals(r.bands.size, r.bands.map { it.key }.toSet().size)
        }
        assertNull(Rings.of(Orb.EARTH)); assertNull(Rings.of(Orb.MARS))
        assertTrue(Rings.jupiter.faint); assertTrue(Rings.neptune.faint)
        assertFalse(Rings.saturn.faint); assertFalse(Rings.uranus.faint)
        assertEquals(listOf("C", "B", "Cassini Division", "A", "Encke Gap", "A", "Keeler Gap", "A", "F"), Rings.saturn.seen.map { it.name })
        assertEquals(13, Rings.uranus.bands.size)
        assertEquals(listOf("6", "5", "4", "Alpha", "Beta", "Eta", "Gamma", "Delta", "Epsilon"), Rings.uranus.seen.map { it.name })
        // The B ring is the bright, dense one; epsilon is Uranus's widest of the nine.
        val b = assertNotNull(Rings.saturn.band(105_000.0)); val eps = assertNotNull(Rings.uranus.band(51_149.0))
        assertEquals("saturn.b", b.key); assertEquals("uranus.epsilon", eps.key)
        assertEquals("saturn.b", Rings.saturn.seen.maxByOrNull { it.opacity }?.key)
        assertEquals("uranus.epsilon", Rings.uranus.seen.maxByOrNull { it.width }?.key)
        assertEquals("saturn.encke", Rings.saturn.band(133_500.0)?.key)
        assertEquals("saturn.cassini", Rings.saturn.band(120_000.0)?.key)
        assertNull(Rings.saturn.band(138_000.0))       // between the A ring and the F ring
        assertNull(Rings.saturn.band(60_000.0)); assertNull(Rings.saturn.band(500_000.0))
        assertNull(Rings.uranus.band(46_500.0))        // between Beta and Eta
        // Seen on a slant a ring hides more, and edge on everything.
        assertEquals(b.opacity, b.opacity(90.0), 1e-12)
        assertTrue(b.opacity(10.0) > b.opacity)
        assertEquals(1.0, assertNotNull(Rings.saturn.band(80_000.0)).opacity(0.001), 1e-9)
    }

    @Test fun tilt() {
        val s = Rings.saturn
        assertEquals(90.0, s.tilt(s.pole * 1e6), 1e-6)
        assertEquals(-90.0, s.tilt(s.pole * -1e6), 1e-6)
        val side = s.pole.cross(V(1.0, 0.0, 0.0)).unit()
        assertEquals(0.0, s.tilt(side * 5e5), 1e-9)
        assertEquals(30.0, s.tilt((side + s.pole * tan(30 * Math.PI / 180)) * 7e5), 1e-9)
        assertEquals(90.0, s.tilt(V.zero), 1e-9)       // nowhere to look from: no number that could break a picture
    }

    @Test fun crossing() {
        val s = Rings.saturn; val at = V(1e9, -2e8, 3e7)
        val side = s.pole.cross(V(1.0, 0.0, 0.0)).unit()
        // straight down through the B ring
        val p = at + side * 100_000.0
        val c = assertNotNull(s.crossing(p + s.pole * 3_000.0, p - s.pole * 1_000.0, at))
        assertEquals("saturn.b", c.band.key)
        assertEquals(0.75, c.part, 1e-9)
        assertEquals(100_000.0, c.radius, 1e-6)
        assertEquals(1.0, c.cosIncidence, 1e-12)
        assertTrue(c.southward)
        assertTrue((c.at - p).length < 1e-6)
        // and back up: the same place, the other way
        val up = assertNotNull(s.crossing(p - s.pole * 1_000.0, p + s.pole * 3_000.0, at))
        assertFalse(up.southward); assertEquals(0.25, up.part, 1e-9)
        // on a slant of 60 degrees from the pole, through the C ring
        val q = at + side * 80_000.0; val slant = (s.pole * 0.5 + side * (sqrt(3.0) / 2))
        val d = assertNotNull(s.crossing(q - slant * 500.0, q + slant * 500.0, at))
        assertEquals("saturn.c", d.band.key)
        assertEquals(0.5, d.cosIncidence, 1e-9)
        assertEquals(2 * d.band.density, d.column, 1e-9)
        assertEquals(1 - exp(-0.2), d.covered, 1e-9)
        // one side only, the gaps between rings, inside and outside: nothing
        assertNull(s.crossing(p + s.pole * 3_000.0, p + s.pole * 1_000.0, at))
        assertNull(s.crossing(p - s.pole * 3_000.0, p - s.pole * 1_000.0, at))
        for (r in listOf(10_000.0, 138_000.0, 150_000.0, 600_000.0)) {
            val x = at + side * r
            assertNull(s.crossing(x + s.pole * 10.0, x - s.pole * 10.0, at), "$r")
        }
        // through the planet's shadow side: radius is measured in the plane, whichever way round
        val far = at - side * 125_000.0
        assertEquals("saturn.a.inner", s.crossing(far + s.pole, far - s.pole, at)?.band?.key)
        // the Encke Gap is a crossing with nothing in it
        val gap = assertNotNull(s.crossing(at + side * 133_500.0 + s.pole, at + side * 133_500.0 - s.pole, at))
        assertTrue(gap.band.gap); assertEquals(0.0, gap.column); assertEquals(0.0, gap.covered)
        // a path in the plane is no crossing; one that ends on it is counted once, by the step that leaves it
        assertNull(s.crossing(p, p + side * 500.0, at))
        assertNull(s.crossing(p + s.pole * 10.0, p, at))
        assertNotNull(s.crossing(p, p - s.pole * 10.0, at))
        // a step at the craft's limit across a real Saturn
        val sky = Ephemeris.shared; val t = testDay
        val saturn = sky.place(Orb.SATURN, t); val edge = saturn + s.pole.cross(V(0.0, 0.0, 1.0)).unit() * 110_000.0
        val step = assertNotNull(s.crossing(edge + s.pole * Transit.topSpeed, edge - s.pole * Transit.topSpeed, saturn))
        assertEquals("saturn.b", step.band.key); assertEquals(0.5, step.part, 1e-6)
    }

    @Test fun whatACrossingDoes() {
        val s = Rings.saturn
        val b = assertNotNull(s.band(100_000.0)); val a = assertNotNull(s.band(125_000.0)); val c = assertNotNull(s.band(80_000.0))
        val cd = assertNotNull(s.band(120_000.0)); val eps = assertNotNull(Rings.uranus.band(51_149.0))
        // the part of the craft's nose that meets ring matter, straight through
        assertEquals(0.777, b.covered(), 0.001)
        assertEquals(0.393, a.covered(), 0.001)
        assertEquals(0.095, c.covered(), 0.001)
        assertEquals(0.095, cd.covered(), 0.001)
        assertEquals(0.753, eps.covered(), 0.001)
        // at the B ring's densest on record, and on a slant, it is a wall
        assertTrue(1 - exp(-b.depths.endInclusive) > 0.9)
        assertTrue(b.covered(0.5) > 0.95)
        // the matter swept, as a part of the craft's own column: a few percent at most, straight through
        assertEquals(0.03, b.swept(areal = 20_000.0), 1e-9)
        assertEquals(0.0175, a.swept(areal = 20_000.0), 1e-9)
        assertEquals(0.0015, c.swept(areal = 20_000.0), 1e-9)
        assertEquals(0.0015, cd.swept(areal = 20_000.0), 1e-9)
        assertEquals(0.0125, eps.swept(areal = 20_000.0), 1e-9)
        assertEquals(b.density / Wreck.craftAreal, b.swept(), 1e-12)
        // only a path within two degrees of the plane sweeps the craft's whole column from the B ring
        assertTrue(b.swept(0.03, 20_000.0) >= 1)
        assertTrue(b.swept(0.04, 20_000.0) < 1)
        // the pieces: their shadows add up to the optical depth, whatever the sizes
        for (band in listOf(b, a, c, cd, eps)) {
            val lo = band.grains.start; val hi = band.grains.endInclusive
            var shadow = 0.0; var r = lo
            while (r < hi) {
                val next = min(hi, r * 1.01); val mid = (r + next) / 2
                shadow += (band.count(r) - band.count(next)) * Math.PI * mid * mid
                r = next
            }
            assertEquals(band.depth, shadow, band.depth * 0.001, band.key)
            assertEquals(0.0, band.count(hi))
            assertEquals(band.count(lo), band.count(0.0))
            assertTrue(band.grain > lo); assertTrue(band.grain < hi)
        }
        // boulders over a meter across a 100 m^2 nose: several in the B ring, a few in a thousand crossings' worth
        // of the D ring's dust
        assertEquals(0.0407, b.count(1.0), 0.0005)
        assertEquals(4.07, b.strikes(1.0, 100.0), 0.05)
        assertTrue(b.meeting(1.0, 100.0) > 0.98)
        assertTrue(c.meeting(1.0, 100.0) > 0.2); assertTrue(c.meeting(1.0, 100.0) < 0.4)
        assertEquals(0.0, assertNotNull(s.band(70_000.0)).meeting(0.01, 100.0))
        assertEquals(0.0, assertNotNull(s.band(139_826.0)).meeting(0.02, 100.0))
        // no ring holds a piece that ends the craft alone: that takes an ice ball 11 m in radius at 20,000 kg/m^2
        assertEquals(11.1, Rings.Band.fatalGrain(20_000.0), 0.05)
        assertTrue(b.grains.endInclusive < Rings.Band.fatalGrain(20_000.0))
        // dust weighs next to nothing
        for (r in Rings.all) for (band in r.bands) if (band.faint) assertTrue(band.swept(areal = 20_000.0) < 1e-6, band.key)
    }
}
