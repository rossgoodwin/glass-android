package com.rossgoodwin.glass.sky

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.cos

/*
 * The twins: the answer file Glass for iOS is checked against (twins/sample-flight.json, the page's sample flight
 * and five others), replayed through this app's Kotlin with the same tolerances, so both apps hold the same answers.
 *
 * SkyTwinTest runs every check GlassPictureTest makes, on that file: each body within a unit of the glass and on the
 * page's side; the zodiac (the sphere's radius, the hoop or the ring, each sign's stroke, glyph, strength, place and
 * side, each house's stroke and number, the ring's marks); the rune at the middle (clearing to 0.06, stroke to 0.006,
 * every piece to 0.02) and the clock (figures, places to 0.06, the hour ring's sweep to 0.2 degrees, its boxes to 2
 * units); the instruments (places to 0.08, ages to 0.015, holes to 0.03, needles, arcs and the wind to 0.06, the sea's
 * line to 0.006); and the rune answers the file carries.
 *
 * GalaxyTwinTest runs GalaxyTest on it (the structures' strokes within 0.3 of a unit, strengths within 0.005, weights
 * within 0.012) and adds the rest of the page's galaxy export: the five nearest galaxies, the black holes and their
 * shares, the whole swarm, the centre and the band, each within a tenth of a degree.
 *
 * SkyMathTest holds the arithmetic with no answer file of its own, by the figures iOS holds it by: the houses, the
 * zodiac's divisions, the balls, the magnetic declination.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SkyTwinTest : GlassPictureTest() {
    override val fixture: File get() = Fixtures.twin("sample-flight.json")
    override val tag: String get() = "twin"

    @Test fun theFileIsFresh() {
        val all = JSONObject(fixture.readText())
        assertTrue("the sample flight and five others", Fixtures.flights(all).size >= 6)
        assertNotNull("the file carries the page's galaxy export", all.getJSONArray("flights").getJSONObject(0).optJSONObject("galaxy"))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class GalaxyTwinTest : GalaxyTest() {
    override val fixture: File get() = Fixtures.twin("sample-flight.json")
    override val tag: String get() = "twin"

    /** The pictures for the eye come from no answer file; GalaxyTest draws them once. */
    override fun igPictures() {}

    @Test fun wholeExportMatchesPage() {
        val fl = JSONObject(fixture.readText()).getJSONArray("flights"); var seen = 0
        for (n in 0 until fl.length()) {
            val fx = fl.getJSONObject(n); val page = fx.optJSONObject("galaxy") ?: continue
            val loc = fx.getJSONObject("state").optJSONObject("loc") ?: continue
            seen++
            val ms = fx.getLong("takeoff"); val la = loc.getDouble("lat"); val lo = loc.getDouble("lon")
            val tol = 0.11   // the page rounds with toFixed(1), this with Math.round: a tenth either way
            fun gap(a: Double, b: Double): Double { val d = abs(a - b) % 360; return minOf(d, 360 - d) }
            fun same(what: String, mine: DoubleArray, p: JSONObject) {
                assertTrue("flight $n: height of $what (${mine[0]}, page ${p.getDouble("alt")})", abs(mine[0] - p.getDouble("alt")) < tol)
                assertTrue("flight $n: bearing of $what (${mine[1]}, page ${p.getDouble("bearing")})", gap(mine[1], p.getDouble("bearing")) < tol)
            }
            val gs = page.getJSONArray("galaxies")
            assertEquals("the five nearest galaxies", Galaxy.NGX.size, gs.length())
            for (i in 0 until gs.length()) {
                val o = Galaxy.NGX[i]; assertEquals(gs.getJSONObject(i).getString("name"), o.name)
                same(o.name, Galaxy.place(ms, la, lo, o.ra, o.dec), gs.getJSONObject(i))
            }
            val lmc = Galaxy.NGX[0]; val m31 = Galaxy.NGX[Galaxy.M31]; val m32 = Galaxy.M32
            val holes = listOf(
                doubleArrayOf(Galaxy.SGR_RA, Galaxy.SGR_DEC, 1.0, 1.0),
                doubleArrayOf(lmc.ra, lmc.dec, Galaxy.bhApp(lmc.sun, lmc.kpc), Galaxy.bhScale(lmc)),
                doubleArrayOf(m31.ra, m31.dec, Galaxy.bhApp(m31.sun, m31.kpc), Galaxy.bhScale(m31)),
                doubleArrayOf(m32.ra, m32.dec, Galaxy.bhApp(m32.sun, m32.kpc), Galaxy.bhScale(m32)))
            val bh = page.getJSONArray("black_holes")
            assertEquals("the black holes", holes.size, bh.length())
            for (i in holes.indices) {
                val b = bh.getJSONObject(i); val nm = b.getString("name"); val h = holes[i]
                same(nm, Galaxy.place(ms, la, lo, h[0], h[1]), b)
                assertEquals("$nm: apparent share", b.getDouble("apparent"), h[2], maxOf(1e-5, h[2] * 0.002))
                assertEquals("$nm: drawn share", b.getDouble("drawn"), h[3], 0.001)
            }
            val each = page.optJSONObject("dwarf_galaxies")?.optJSONArray("each")
            if (each != null) {
                assertEquals("the swarm", Galaxy.Z.size, each.length())
                val M = Galaxy.rot(ms, la, lo)
                for (i in 0 until each.length()) same(each.getJSONObject(i).getString("name"), Galaxy.hzOf(M, Galaxy.Z[i]), each.getJSONObject(i))
            }
            if (page.has("centre_alt")) {
                val f = Galaxy.facts(ms, la, lo)
                assertEquals("the centre's height", page.getDouble("centre_alt"), f[0], 0.11)
                assertTrue("the centre's bearing", gap(f[1], page.getDouble("centre_bearing")) < 0.11)
                assertEquals("the band's angle", page.getDouble("band_angle"), f[2], 0.11)
            }
        }
        assertTrue("a flight with the page's galaxy export", seen > 0)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkyMathTest {
    private val MS = 1786564800000L
    private fun w(x: Double): Double { val r = x % 360; return if (r < 0) r + 360 else r }

    @Test fun placidus() {
        val c = Houses.placidus(MS, -33.92, 18.42)!!
        assertEquals(12, c.size)
        assertEquals("the descendant opposite the ascendant", w(c[0] + 180), c[6], 1e-9)
        assertEquals("the IC opposite the MC", w(c[9] + 180), c[3], 1e-9)
        for (i in 0 until 12) assertEquals("just past cusp ${i + 1}", i + 1, Houses.houseOf(c[i] + 0.01, c))
        assertNull("no Placidus past the polar circle", Houses.placidus(MS, 69.65, 18.96))
        // a point of the zodiac at the ascendant stands on the horizon in the east
        val h = Houses.eclHor(c[0], 0.0, MS, -33.92, 18.42)
        assertEquals("the ascendant on the horizon", 0.0, h[1], 1e-6)
        assertTrue("in the east", h[0] < 180)
    }

    @Test fun divisions() {
        for (mode in listOf("trop", "sid", "con")) {
            val s = Zodiac.zSegs(MS, mode)
            assertEquals("$mode: the signs", if (mode == "con") 13 else 12, s.size)
            assertEquals("$mode: the whole circle", 360.0, s.sumOf { it.w }, 1e-6)
            assertEquals("$mode: from Aries", 0, s[0].k)
        }
        assertTrue("Ophiuchus by the constellations", Zodiac.zSegs(MS, "con").any { it.k == Zodiac.OPH })
        // the division is worked out once a month, so an earlier test may have asked for this month at another
        // moment: Lahiri's figure moves about 0.0012 degrees a month
        assertEquals("Lahiri's reckoning", Zodiac.ayan(MS), Zodiac.zSegs(MS, "sid")[0].from, 0.002)
        assertEquals(Zodiac.lonOf("Sun", MS), Zodiac.lonOf("Sun", MS + 1), 0.001)
    }

    @Test fun balls() {
        val g = Glass(); g.tilt(90.0); g.settle()
        val M = g.mat(); val q = 1 - cos(50 * Math.PI / 180)
        assertEquals(1.0, M.a, 1e-12); assertEquals("upright: the card narrows by the lean", 1 - q, M.d, 1e-12)
        g.aim = 40.0; var rest = false; var n = 0
        while (!rest && n < 4000) { rest = g.step(1.0 / 60); n++ }
        assertTrue("the balls come to rest", rest); assertEquals(40.0, g.big.shown!!, 1e-9)
    }

    @Test fun declination() {
        // the page's own declination() run in node on these places and this moment (WMM-2025)
        assertEquals(13.474311152962208, Wmm.declination(39.45, -123.8, MS), 1e-9)
        assertEquals(-26.930453583716048, Wmm.declination(-33.92, 18.42, MS), 1e-9)
    }
}
