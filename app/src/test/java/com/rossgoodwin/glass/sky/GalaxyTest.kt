package com.rossgoodwin.glass.sky

import android.graphics.Bitmap
import android.graphics.Canvas
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import kotlin.math.abs
import kotlin.math.sqrt

/*
 * The galaxy on the glass (Galaxy.kt), against the page's own figures:
 *   - the table of dots is whole, and every dot a direction
 *   - the turn from the galaxy's frame to the sky is a turn (three rows square to each other)
 *   - where the galactic centre stands and the band's angle to the horizon, as the page's galFacts gives them for
 *     Cape Town on 2026-08-12 at 20:00 UTC (78.0 up, bearing 290.6, the band at 78.0), worked out there with the
 *     same library's JavaScript build
 *   - the plane's disc: its rim square to the galaxy's pole, the cut where it crosses the screen's plane, its shading
 *   - its eight spokes: flat in the plane, 45 degrees apart, the first toward the centre, each starting at the clearing's edge
 *   - the band's strength: full under a dark sky, GAL_MIN by day, between under a high full Moon
 *   - the five nearest galaxies: each one's dots within its catalogued reach, its place in the galaxy's frame
 *     (Andromeda at longitude 121.17, latitude -21.57), where each stands over Cape Town at that moment as the
 *     page's galFacts gives it, the two hairline ellipses, and the black holes' sizes as shares of Sagittarius A*'s
 *     (apparent 0.354, 0.0233, 0.00633; drawn 0.643, 0.202, 0.116), with no size under them and none raised
 *   - the swarm (the Milky Way's satellite dwarf galaxies): the whole table, each a direction, quieter than the band,
 *     and where five of them stand over Cape Town at that moment as the page's export gives them
 *   - the intergalactic structures: the table whole and true to the size rule, the circle two degrees wide about the
 *     supergalactic plane, the heading at Planck's place; then, on every flight in the answer file, every stroke,
 *     seat, point mark and name, the circle and its name, and the heading, where and as the page drew them (the "ig"
 *     it wrote down); the house rule (no number gives way to the heading or the circle's name); a touch on a structure
 *     names it, one at a time, and a body within reach wins; and the pictures in every view, for the eye
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
open class GalaxyTest {
    /** The answer file this class replays; GalaxyTwinTest replays the iOS twins' copy. */
    protected open val fixture: File get() = Fixtures.SAMPLE
    protected open val tag: String get() = "glass"

    private val MS = 1786564800000L
    private val LAT = -33.92; private val LON = 18.42

    @Test fun dots() {
        assertEquals("every dot in both tables", GalaxyDots.COUNT + GalaxyDots.NEAR_COUNT, Galaxy.V.size)
        assertTrue("some dots", Galaxy.V.size > 100)
        for (v in Galaxy.V) assertEquals("a direction", 1.0, sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]), 1e-9)
        assertTrue("steps of brightness from 1 to 5", Galaxy.LEV.all { it in 1..5 })
    }

    @Test fun turn() {
        val m = Galaxy.rot(MS, LAT, LON)
        for (i in 0 until 3) for (j in 0 until 3) assertEquals("rows $i and $j", if (i == j) 1.0 else 0.0, Sky.dot(m[i], m[j]), 1e-9)
        val c = Galaxy.centre(MS, LAT, LON); val g = Galaxy.mul(m, Galaxy.vec(359.9442, -0.0462))   // Sagittarius A* by its J2000 place and by its galactic one
        assertTrue("the centre by both reckonings", abs(c[0] - g[0]) + abs(c[1] - g[1]) + abs(c[2] - g[2]) < 3e-4)
    }

    @Test fun facts() {
        val f = Galaxy.facts(MS, LAT, LON)
        assertEquals("the centre's height", 78.0, f[0], 0.15)
        assertEquals("its bearing", 290.6, f[1], 0.3)
        assertEquals("the band's angle to the horizon", 78.0, f[2], 0.15)
    }

    @Test fun exportMatchesPage() {
        // galFacts's intergalactic part (Galaxy.exported) against the page's own export for one of the other
        // flights, taken at its take-off: every structure's middle, both headings and the pole, by height and bearing
        val all = JSONObject(fixture.readText())
        val fx = all.getJSONArray("flights").getJSONObject(0)
        val page = fx.getJSONObject("galaxy"); val loc = fx.getJSONObject("state").getJSONObject("loc")
        val me = Galaxy.exported(fx.getLong("takeoff"), loc.getDouble("lat"), loc.getDouble("lon"))
        val tol = 0.11   // the page rounds with toFixed(1), this with Math.round: a tenth either way
        fun gap(a: Double, b: Double): Double { val d = abs(a - b) % 360; return minOf(d, 360 - d) }
        fun same(what: String, mine: DoubleArray, p: org.json.JSONObject) {
            assertTrue("height of $what", abs(mine[0] - p.getDouble("alt")) < tol)
            assertTrue("bearing of $what", gap(mine[1], p.getDouble("bearing")) < tol)
        }
        val ps = page.getJSONArray("structures")
        assertEquals("every structure", Galaxy.IG.size, ps.length()); assertEquals(ps.length(), me.structures.size)
        for (i in 0 until ps.length()) {
            val p = ps.getJSONObject(i)
            assertEquals("the structure's name", p.getString("name"), Galaxy.IG[i].name)
            same(p.getString("name"), me.structures[i], p)
        }
        val hs = page.getJSONArray("headings")
        assertEquals("both headings", hs.length(), me.headings.size)
        for (i in 0 until hs.length()) same(hs.getJSONObject(i).getString("name"), me.headings[i], hs.getJSONObject(i))
        val pole = page.getJSONObject("supergalactic_north_pole")
        assertNotNull("the pole", me.pole)
        same("the supergalactic north pole", me.pole!!, pole)
    }

    @Test fun plane() {
        // the rim lies in the galaxy's plane, square to its pole, whatever the turn
        val m = Galaxy.rot(MS, LAT, LON); val pole = Galaxy.mul(m, doubleArrayOf(0.0, 0.0, 1.0))
        for (g in Galaxy.PL_PTS) assertEquals("a rim point square to the pole", 0.0, Sky.dot(Galaxy.mul(m, g), pole), 1e-9)
        assertEquals("the rim closes", Galaxy.PL_PTS[0][0], Galaxy.PL_PTS[Galaxy.PL_PTS.size - 1][0], 1e-9)
        // the cut: the rim crosses the plane of the screen at l0, stands nearest a quarter turn on, and furthest a quarter turn back
        for (e in arrayOf(doubleArrayOf(0.3, -0.8), doubleArrayOf(-0.6, 0.1), doubleArrayOf(0.0, 0.5), doubleArrayOf(0.7, 0.0))) {
            val l0 = Galaxy.cut(e[0], e[1]); val h = sqrt(e[0] * e[0] + e[1] * e[1])
            assertEquals("on the screen's plane at the cut", 0.0, Galaxy.depth(e[0], e[1], l0), 1e-9)
            assertEquals("nearest a quarter turn on", h, Galaxy.depth(e[0], e[1], l0 + Math.PI / 2), 1e-9)
            assertEquals("furthest a quarter turn back", -h, Galaxy.depth(e[0], e[1], l0 - Math.PI / 2), 1e-9)
        }
        // the shading: weakest at the anticentre, strongest at the centre, half way between at longitude 90
        assertEquals("the anticentre", Galaxy.PL_F[0], Galaxy.core(Galaxy.PL_F[0], Galaxy.PL_F[1], -1.0), 1e-12)
        assertEquals("the centre", Galaxy.PL_F[1], Galaxy.core(Galaxy.PL_F[0], Galaxy.PL_F[1], 1.0), 1e-12)
        assertEquals("longitude 90", (Galaxy.PL_F[0] + Galaxy.PL_F[1]) / 2, Galaxy.core(Galaxy.PL_F[0], Galaxy.PL_F[1], 0.0), 1e-12)
        assertTrue("light enough not to muddy what lies behind", Galaxy.PL_F[1] * Picture.LINE_A < 0.1)
    }

    @Test fun spokes() {
        // eight, 45 degrees apart, flat in the plane, the first toward the galactic centre
        val m = Galaxy.rot(MS, LAT, LON); val pole = Galaxy.mul(m, doubleArrayOf(0.0, 0.0, 1.0)); val c = Galaxy.centre(MS, LAT, LON)
        assertEquals("eight spokes", 8, Galaxy.PL_SP)
        for (j in 0 until Galaxy.PL_SP) {
            val a = Galaxy.mul(m, Galaxy.spokeDir(j)); val b = Galaxy.mul(m, Galaxy.spokeDir((j + 1) % Galaxy.PL_SP))
            assertEquals("spoke $j flat in the plane", 0.0, Sky.dot(a, pole), 1e-9)
            assertEquals("45 degrees to the next", Math.cos(Math.PI / 4), Sky.dot(a, b), 1e-9)
        }
        assertTrue("the first points at the galactic centre", Sky.dot(Galaxy.mul(m, Galaxy.spokeDir(0)), c) > 0.99999)
        assertEquals("and the fifth straight away from it", -1.0, Sky.dot(Galaxy.spokeDir(4), Galaxy.spokeDir(0)), 1e-9)
        // the one toward the centre is the stronger, by weight and by strength; the other seven share one figure each
        assertTrue("heavier", Galaxy.PL_SW[1] > Galaxy.PL_SW[0]); assertTrue("stronger", Galaxy.PL_SO[1] > Galaxy.PL_SO[0])
        // each leaves the rune's clearing at the clearing's own radius on the glass, and one the clearing covers isn't drawn
        assertEquals("a spoke 300 long past a clearing of 30", 0.1, Galaxy.spoke(30.0, 180.0, -240.0), 1e-12)
        assertEquals("where it starts lies on the clearing's edge", 30.0, 0.1 * sqrt(180.0 * 180.0 + 240.0 * 240.0), 1e-9)
        assertTrue("edge-on toward the eye, covered", Galaxy.spoke(30.0, 3.0, 4.0) >= Galaxy.PL_S0)
        assertTrue("no length at all, covered", Galaxy.spoke(30.0, 0.0, 0.0) >= Galaxy.PL_S0)
        assertEquals("no clearing, from the middle", 0.0, Galaxy.spoke(0.0, 100.0, 0.0), 1e-12)
        // one that would cross the clock's place begins where it comes out the far side; one that misses it is untouched
        val clock = doubleArrayOf(475.0, 530.0, 525.0, 590.0)
        assertEquals("straight down, through the clock", 0.3, Galaxy.spoke(30.0, 0.0, 300.0, clock), 1e-12)
        assertEquals("down and across, out through its side", 0.25, Galaxy.spoke(30.0, 100.0, 200.0, clock), 1e-12)
        assertEquals("straight up, clear of it", 0.1, Galaxy.spoke(30.0, 0.0, -300.0, clock), 1e-12)
        assertEquals("level, clear of it", 0.1, Galaxy.spoke(30.0, 300.0, 0.0, clock), 1e-12)
        assertTrue("too short to come out of it, not drawn", Galaxy.spoke(30.0, 0.0, 80.0, clock) >= Galaxy.PL_S0)
        // the two that end on a mark stop at its edge; the rest run to the rim
        assertEquals("toward the centre, short by the black hole's mark", 1 - Galaxy.BH_R / 300, Galaxy.spokeEnd(0, 1.0, 180.0, -240.0), 1e-12)
        assertEquals("the same on a phone, where the mark is larger", 1 - Galaxy.BH_R * 1.5 / 300, Galaxy.spokeEnd(0, 1.5, 180.0, -240.0), 1e-12)
        assertEquals("toward the anticentre, short by its ring", 1 - 4.0 / 300, Galaxy.spokeEnd(4, 1.0, 180.0, -240.0), 1e-12)
        for (j in intArrayOf(1, 2, 3, 5, 6, 7)) assertEquals("spoke $j to the rim", 1.0, Galaxy.spokeEnd(j, 1.5, 180.0, -240.0), 1e-12)
        // the disc's name stands half way between two spokes
        for (l in Galaxy.PL_SEATS) assertEquals("seat $l between spokes", 22.5, l % 45.0, 1e-9)
    }

    @Test fun nearest() {
        // every dot of a galaxy lies within half its catalogued major width of its middle (and a hundredth of a degree for the table's rounding)
        val per = IntArray(Galaxy.NGX.size)
        val m = GalaxyDots.NEAR.trim().split(" ").map { it.toInt() }
        for (i in 0 until GalaxyDots.NEAR_COUNT) {
            val g = m[i * 3 + 2]; per[g]++
            val d = Math.toDegrees(kotlin.math.acos(Sky.dot(Galaxy.V[GalaxyDots.COUNT + i], Galaxy.NG_G[g]).coerceIn(-1.0, 1.0)))
            assertTrue("a dot of ${Galaxy.NGX[g].id} inside its reach ($d)", d <= Galaxy.NG_DIM[g * 3] / 120 + 0.02)
        }
        assertTrue("every galaxy has dots", per.all { it > 0 })
        // the places, in the galaxy's own frame and over Cape Town
        val sg = Galaxy.toGal(Galaxy.eqVec(Galaxy.SGR_RA, Galaxy.SGR_DEC)); val sv = Galaxy.vec(359.9419, -0.0467)
        assertTrue("Sagittarius A* in the galaxy's frame", abs(sg[0] - sv[0]) + abs(sg[1] - sv[1]) + abs(sg[2] - sv[2]) < 1e-4)
        val av = Galaxy.vec(121.1721, -21.5731); val ag = Galaxy.NG_G[Galaxy.M31]
        assertTrue("Andromeda in the galaxy's frame", abs(ag[0] - av[0]) + abs(ag[1] - av[1]) + abs(ag[2] - av[2]) < 1e-4)
        val page = arrayOf(doubleArrayOf(14.6, 173.4), doubleArrayOf(31.1, 159.7), doubleArrayOf(84.9, 49.7), doubleArrayOf(-22.6, 54.3), doubleArrayOf(-27.4, 69.7))
        for (i in Galaxy.NGX.indices) {
            val o = Galaxy.NGX[i]; val f = Galaxy.place(MS, LAT, LON, o.ra, o.dec)
            assertEquals("${o.id}: its height", page[i][0], f[0], 0.15)
            assertEquals("${o.id}: its bearing", page[i][1], f[1], if (page[i][0] > 80) 2.0 else 0.3)   // near straight up a bearing swings wide
            // by the galaxy's turn, as the glass draws it, the same place
            val v = Galaxy.mul(Galaxy.rot(MS, LAT, LON), Galaxy.NG_G[i])
            assertEquals("${o.id}: by the galaxy's turn", f[0], Math.toDegrees(kotlin.math.asin(v[2])), 0.15)
        }
        val f32 = Galaxy.place(MS, LAT, LON, Galaxy.M32.ra, Galaxy.M32.dec)
        assertEquals("M32's height", -22.4, f32[0], 0.15); assertEquals("M32's bearing", 54.7, f32[1], 0.3)
        // the hairlines: only the Sagittarius dwarf and Triangulum, each a closed ellipse reaching half its major width at most and half its minor width at least
        for (i in Galaxy.NGX.indices) {
            val el = Galaxy.NG_EL[i]
            assertEquals("${Galaxy.NGX[i].id}: a hairline or none", Galaxy.NGX[i].ring, el != null)
            if (el == null) continue
            assertEquals("it closes", 0.0, abs(el[0][0] - el[el.size - 1][0]) + abs(el[0][1] - el[el.size - 1][1]) + abs(el[0][2] - el[el.size - 1][2]), 1e-9)
            val reach = el.map { Math.toDegrees(kotlin.math.acos(Sky.dot(it, Galaxy.NG_G[i]).coerceIn(-1.0, 1.0))) }
            assertEquals("its long reach", Galaxy.NG_DIM[i * 3] / 120, reach.maxOrNull()!!, 0.01)
            assertEquals("its short reach", Galaxy.NG_DIM[i * 3 + 1] / 120, reach.minOrNull()!!, 0.01)
        }
        // the black holes: sized among themselves by apparent width against Sagittarius A*, squeezed by the bodies' power
        assertEquals("Sagittarius A* against itself", 1.0, Galaxy.bhDrawn(Galaxy.bhApp(Galaxy.BH_SUN, Galaxy.BH_KPC)), 1e-12)
        val lmc = Galaxy.NGX[0]; val m31 = Galaxy.NGX[Galaxy.M31]
        assertEquals("M31*, apparent", 0.354, Galaxy.bhApp(m31.sun, m31.kpc), 0.001); assertEquals("M31*, drawn", 0.643, Galaxy.bhScale(m31), 0.001)
        assertEquals("the Cloud's candidate, apparent", 0.0233, Galaxy.bhApp(lmc.sun, lmc.kpc), 0.0001); assertEquals("drawn", 0.202, Galaxy.bhScale(lmc), 0.001)
        assertEquals("M32's, apparent", 0.00633, Galaxy.bhApp(Galaxy.M32.sun, Galaxy.M32.kpc), 0.00001); assertEquals("drawn", 0.116, Galaxy.bhScale(Galaxy.M32), 0.001)
        assertTrue("only the Cloud's is a candidate", lmc.cand && Galaxy.NGX.count { it.cand } == 1)
        assertEquals("no mark for the Small Cloud, the Sagittarius dwarf or Triangulum", 0.0, Galaxy.bhScale(Galaxy.NGX[1]) + Galaxy.bhScale(Galaxy.NGX[2]) + Galaxy.bhScale(Galaxy.NGX[4]), 0.0)
        assertEquals("Sagittarius A*'s mark keeps its size", 5.5, Galaxy.BH_R, 0.0)
    }

    @Test fun swarm() {
        // the swarm (GalaxyDots.DWARF): every row a direction, its own neighbour, and where five stand over Cape Town as the page's export gives them
        assertEquals("every dwarf galaxy in the table", GalaxyDots.DWARF_COUNT, Galaxy.Z.size)
        assertTrue("some dwarf galaxies", Galaxy.Z.size > 40)
        for (v in Galaxy.Z) assertEquals("a direction", 1.0, sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]), 1e-9)
        assertTrue("each counts itself among its neighbours", Galaxy.ZN.all { it >= 1 })
        assertTrue("quieter than the band's fainter dots", Galaxy.SW_R < Galaxy.GAL_R[0])
        // the page's galFacts, dwarf_galaxies, for Cape Town at MS: index in the table, height, bearing (Draco II, Segue 1, Leo I, Crater II, Hydrus I)
        val page = arrayOf(doubleArrayOf(10.0, -13.6, 342.9), doubleArrayOf(22.0, -39.8, 262.6), doubleArrayOf(23.0, -37.5, 258.7), doubleArrayOf(40.0, 0.8, 248.0), doubleArrayOf(44.0, 28.4, 169.1))
        val M = Galaxy.rot(MS, LAT, LON)
        for (p in page) {
            val v = Galaxy.mul(M, Galaxy.Z[p[0].toInt()])
            assertEquals("dwarf ${p[0].toInt()}: its height", p[1], Math.toDegrees(kotlin.math.asin(v[2])), 0.15)
            assertEquals("dwarf ${p[0].toInt()}: its bearing", p[2], (Math.toDegrees(kotlin.math.atan2(v[0], v[1])) + 360) % 360, 0.3)
        }
        assertTrue("the label is a seat, not a body", Labels.DW == Labels.NG + Labels.NG_N)
    }

    // ---------------------------------------------------------------- the intergalactic structures
    private fun ang(a: DoubleArray, b: DoubleArray) = Math.toDegrees(kotlin.math.acos(Sky.dot(a, b).coerceIn(-1.0, 1.0)))

    @Test fun igTable() {
        assertEquals("fifteen structures", GalaxyDots.IGS_COUNT, Galaxy.IG.size)
        assertEquals("fifteen", 15, Galaxy.IG.size)
        assertEquals("the six over 40 degrees, at half strength", 6, Galaxy.IG.count { it.big })
        for (o in Galaxy.IG) {
            assertEquals("${o.key}: its middle a direction", 1.0, sqrt(Sky.dot(o.g, o.g)), 1e-9)
            val p = o.pts
            if (o.shape == 4) { assertTrue("${o.key}: a point has no outline", p == null); continue }
            assertTrue("${o.key}: an outline or a line", p != null && p.size >= 3 && p.size % 2 == 1)
            if (o.shape != 2) for (q in p!!) assertEquals("${o.key}: true extent on the sky, half its width out", o.w / 2, ang(q, o.g), 1e-6)
            if (o.shape == 1) assertTrue("${o.key}: a void has no seats", o.seats.isEmpty())
            else assertTrue("${o.key}: seats", o.seats.isNotEmpty())
            if (o.shape == 0 || o.shape == 3) for (q in o.seats) assertTrue("${o.key}: a seat inside", ang(q, o.g) <= o.w / 2 + 0.02)
        }
        assertEquals("contested: the Hercules-Corona Borealis wall, the Dipole Repeller, the Eridanus supervoid, the Great Attractor",
            listOf("hcb", "repeller", "eridanus", "attractor"), Galaxy.IG.filter { it.tier == 0 }.map { it.key })
        assertEquals("Boötes, as the glass names it", "Boötes void", Galaxy.IG.first { it.key == "bootes" }.name)
        // the supergalactic circle: two lines a degree either side of the plane, about the pole at l 47.37, b +6.32
        val pole = Galaxy.vec(47.37, 6.32); val L = Galaxy.SG_LINES!!
        for ((i, l) in L.withIndex()) for (q in l) assertEquals("line $i, a degree off the plane", 90.0 + (if (i == 0) -1 else 1) * Galaxy.IG_SG_GAP / 2, ang(q, pole), 1e-6)
        assertEquals("its zero of longitude at l 137.37", 0.0, ang(Galaxy.sgAt(0.0, 0.0), Galaxy.vec(137.37, 0.0)), 1e-6)
        // the heading: the Sun against the background, Planck 2018
        assertEquals("the Sun's heading", 0.0, ang(Galaxy.HEAD!!, Galaxy.vec(264.021, 48.253)), 1e-6)
        assertEquals("its speed", 369.82, Galaxy.HEAD_KMS, 1e-9)
        // the solar apex: worked out from Schoenrich, Binney and Dehnen's (U, V, W) = (11.1, 12.24, 7.25) km/s
        assertEquals("the solar apex", 0.0, ang(Galaxy.APEX!!, Galaxy.vec(Math.toDegrees(Math.atan2(12.24, 11.1)), Math.toDegrees(Math.asin(7.25 / Math.sqrt(11.1 * 11.1 + 12.24 * 12.24 + 7.25 * 7.25))))), 1e-3)
        assertEquals("its speed", 18.04, Galaxy.APEX_KMS, 1e-9)
    }

    @Test fun igHouseRule() {
        // a house's number doesn't give way to the heading; nor to any seat
        val w = Picture.giveWay()
        assertFalse("not to the Sun's heading", Labels.HD in w)
        assertFalse("not to the circle's name", Labels.SG in w)
        assertFalse("not to the solar apex", Labels.AP in w)
        assertFalse("not to the band's, the plane's or the swarm's names", Labels.NM in w || Labels.PN in w || Labels.DW in w)
        assertTrue("to the black hole's mark and the nearest galaxies, as to a body", Labels.GC in w && (0 until Labels.NG_N).all { Labels.NG + it in w })
        assertTrue("to the ten bodies", (0 until Sky.PL.size).all { it in w })
        val m = Labels(); assertEquals("the heading's word", "CMB dipole", m.marks[Labels.HD].word); assertEquals("the circle's", "Supergalactic plane", m.marks[Labels.SG].word); assertEquals("the apex's", "Solar apex", m.marks[Labels.AP].word)
    }

    /** A scene for a flight in the answer file (GlassPictureTest's own), with its records, settled. */
    private fun sceneOf(fx: JSONObject): Pair<Scene, Long> {
        val st = fx.getJSONObject("state"); val loc = st.optJSONObject("loc")
        val sc = Scene(loc?.getDouble("lat"), loc?.getDouble("lon"))
        val set = fx.optJSONObject("settings") ?: JSONObject(); val b = st.optJSONObject("birth")
        sc.chart(b != null && b.optString("date", "").isNotEmpty(), set.optString("zodiac"), set.optString("wheel"), set.optString("houses"))
        sc.glass.tilt(fx.optDouble("tilt", 90.0)); sc.glass.settle()
        val t = Instant.parse(fx.getString("time")).toEpochMilli()
        val rec = fx.optJSONObject("records") ?: JSONObject()
        val get = { k: String -> if (rec.has(k)) JSONObject(rec.getString(k)) else null }
        val seed = (get(You.SEED)?.getLong("seed") ?: 1L) and 0xffffffffL
        sc.records(get, seed, if (fx.has("takeoff")) fx.getLong("takeoff") else null, fx.optString("tz", ""), t)
        return sc to t
    }
    private fun near(what: String, nx: Double, ny: Double, px: Double, py: Double, tol: Double = 0.3) {
        val d = Math.hypot(nx - px, ny - py)
        assertTrue("$what stands ${"%.2f".format(d)} units from the page's (here ${"%.1f".format(nx)} ${"%.1f".format(ny)}, page $px $py)", d < tol)
    }

    /** Everything igDraw drew, against the "ig" the page wrote down for the same flight. */
    private fun igMatches(what: String, ig: JSONObject, sc: Scene) {
        val G = sc.galaxy; val S = G.strokesSeen
        fun check(label: String, pg: org.json.JSONArray, mine: List<DoubleArray>) {
            assertEquals("$what: $label's strokes", pg.length(), mine.size)
            for (n in 0 until pg.length()) {
                val p = pg.getJSONObject(n); val q = p.getJSONArray("pts"); val m = mine[n]
                for (k in 0 until 3) near("$what: $label's stroke $n, point $k", m[1 + 2 * k], m[2 + 2 * k], q.getJSONArray(k).getDouble(0), q.getJSONArray(k).getDouble(1))
                assertEquals("$what: $label's stroke $n's strength", p.getDouble("op"), m[7], 0.005)
                if (!p.isNull("w")) assertEquals("$what: $label's stroke $n's weight", p.getDouble("w"), m[8], 0.012)
                assertEquals("$what: $label's stroke $n dotted or not", p.optString("dash").let { d -> d.startsWith("0.1 ") || d.startsWith("0.1,") }, m[9] > 0.5)
            }
        }
        check("the supergalactic circle", ig.getJSONArray("circle"), S.filter { it[0] < 0 })
        val list = ig.getJSONArray("list")
        assertEquals("$what: fifteen on the glass", Galaxy.IG.size, list.length())
        for (i in 0 until list.length()) {
            val p = list.getJSONObject(i); val o = Galaxy.IG[i]
            assertEquals("$what: structure $i", p.getString("name"), o.name)
            check(o.name, p.getJSONArray("strokes"), S.filter { it[0].toInt() == i })
            val at = p.getJSONArray("at"); near("$what: ${o.name}'s name", G.igNX[i], G.igNY[i], at.getDouble(0), at.getDouble(1))
            if (p.has("mark") && !p.isNull("mark")) { val mk = p.getJSONArray("mark"); val h = G.hits[i]; near("$what: ${o.name}'s mark", h.x, h.y, mk.getDouble(0), mk.getDouble(1)) }
        }
        val seats = ig.getJSONArray("seats")
        for (j in 0 until 8) {
            val q = seats.getJSONObject(j).getJSONArray("pts"); val mine = G.seatsSeen[j]
            assertEquals("$what: seats in group $j", q.length(), mine.size)
            for (n in 0 until q.length()) near("$what: seat $n of group $j", mine[n][0], mine[n][1], q.getJSONArray(n).getDouble(0), q.getJSONArray(n).getDouble(1))
        }
        for ((key, idx) in listOf("sg" to Labels.SG, "hd" to Labels.HD, "ap" to Labels.AP)) {
            val p = ig.optJSONObject(key) ?: continue; val mk = sc.labels.marks[idx]; val a = p.getJSONArray("at")
            assertTrue("$what: $key on the glass", mk.on)
            near("$what: $key", mk.X, mk.Y, a.getDouble(0), a.getDouble(1))
            assertEquals("$what: $key on the page's side", p.getBoolean("far"), mk.far)
        }
        println("igs: $what: ${S.size} strokes, ${G.seatsSeen.sumOf { it.size }} seats, fifteen names, the circle and the heading match the page")
    }

    @Test fun igMatchesPage() {
        val all = JSONObject(fixture.readText())
        val s = all.getJSONObject("screen"); val dpr = s.getDouble("dpr")
        val w = Math.round(s.getInt("width") * dpr).toInt(); val h = Math.round(s.getInt("height") * dpr).toInt()
        for (fx in Fixtures.flights(all)) {
            val ig = fx.optJSONObject("ig") ?: continue
            val what = fx.getJSONObject("state").getJSONObject("loc").getString("name") + " " + fx.optJSONObject("settings")
            val (sc, t) = sceneOf(fx); sc.galaxy.record = true
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Picture.draw(Canvas(bmp), w, h, Picture.Frame(t, dpr.toFloat(), null, sc))
            Picture.draw(Canvas(bmp), w, h, Picture.Frame(t, dpr.toFloat(), null, sc))   // twice, so the circle's seat has had its look while hidden, as the page's had
            igMatches(what, ig, sc)
        }
    }

    @Test fun igTouch() {
        val all = JSONObject(fixture.readText())
        val s = all.getJSONObject("screen"); val dpr = s.getDouble("dpr")
        val w = Math.round(s.getInt("width") * dpr).toInt(); val h = Math.round(s.getInt("height") * dpr).toInt(); val ppu = minOf(w, h) / 1000.0 / dpr
        val reach = 22 / ppu
        // a flight where one of the two points stands clear of every body and sign, so the touch can be on it alone
        val flights = Fixtures.flights(all)
        var found: Triple<Scene, Long, Galaxy.IgHit>? = null
        for (fx in flights) {
            val (s0, t0) = sceneOf(fx)
            Picture.draw(Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)), w, h, Picture.Frame(t0, dpr.toFloat(), null, s0))
            fun clear(x: Double, y: Double) = s0.labels.marks.none { it.on && it.word == null && Math.hypot(x - it.X, y - it.Y) < it.r + reach + 2 } && s0.zodiac.signAt(x, y, reach + 2, true) == null
            val hit = Galaxy.IG.filter { it.shape == 4 }.map { s0.galaxy.hits[it.i] }.firstOrNull { clear(it.x, it.y) }
            if (hit != null) { found = Triple(s0, t0, hit); break }
        }
        assertTrue("a point clear of every body and sign on one of the flights", found != null)
        val (sc, t, p) = found!!
        val before = sc.labels.marks.map { doubleArrayOf(it.X, it.Y, it.ox, it.oy) }
        assertTrue("a touch on ${p.o.name} names it", sc.bodyName(p.x, p.y, ppu, t))
        assertEquals("one name: ${p.o.name}'s", p.o.i, sc.igNamed(t)); assertEquals("no sign's", -1, sc.signNamed(t))
        assertEquals("for seven seconds", -1, sc.igNamed(t + Scene.NAME_MS + 1))
        val after = sc.labels.marks.map { doubleArrayOf(it.X, it.Y, it.ox, it.oy) }
        for (i in before.indices) assertTrue("nothing moved for a name", before[i].contentEquals(after[i]))
        // a body within reach wins over any structure under it
        val b = sc.labels.marks[0]
        assertTrue("a touch on the Sun", sc.bodyName(b.X, b.Y, ppu, t)); assertEquals("names the Sun, not a structure", -1, sc.igNamed(t)); assertEquals(0, sc.named)
        // inside a disc counts as half the reach: a point within reach inside one wins over the disc
        for (o in Galaxy.IG.filter { it.shape == 0 }) {
            val hh = sc.galaxy.hits[o.i]
            val got = sc.galaxy.igHit(hh.x, hh.y, reach)
            assertTrue("a touch at ${o.name}'s middle names it or a smaller thing in it", got != null)
            break
        }
        assertEquals("nothing near empty glass", null, sc.galaxy.igHit(-500.0, -500.0, reach))
    }

    /** The native glass with the structures in every view, night and day, the labels up and down, and one with a touch on a structure, for the eye (build/glass-pictures). */
    @Test open fun igPictures() {
        val f = File("src/main/assets/" + Picture.MONO_ASSET); if (f.exists()) Picture.mono = android.graphics.Typeface.createFromFile(f)
        val dpr = 2.625; val w = Math.round(412 * dpr).toInt(); val h = Math.round(915 * dpr).toInt()
        val views = listOf("nobirth" to arrayOf<String?>(null, null, null), "trad" to arrayOf<String?>("trop", "trad", "plac"), "true" to arrayOf<String?>("trop", "true", "plac"), "con" to arrayOf<String?>("con", "true", "plac"))
        val times = listOf("night" to 1786564800000L, "day" to 1786528800000L)   // Cape Town, 2026-08-12, 22:00 and 12:00 local
        var n = 0
        for ((vn, v) in views) for ((tn, t) in times) for (up in listOf(false, true)) {
            val sc = Scene(LAT, LON); sc.chart(v[0] != null, v[0], v[1], v[2]); sc.glass.tilt(90.0); sc.glass.settle()
            sc.records({ null }, 3141592653L, t - 3600000, "Africa/Johannesburg", t)   // a rune at the middle and a flight in the air, as the picture test's
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Picture.draw(Canvas(bmp), w, h, Picture.Frame(t, dpr.toFloat(), null, sc))
            var at = t
            if (up) { sc.touched(t); at = t + 1500 }
            Picture.draw(Canvas(bmp), w, h, Picture.Frame(at, dpr.toFloat(), null, sc))
            FileOutputStream(Fixtures.picture("$tag-ig-%02d-$vn-$tn-${if (up) "labels" else "still"}.png".format(++n))).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            println("igs: picture $n, $vn, $tn, labels ${if (up) "up" else "down"}")
        }
        // a touch on a structure, true bearings at night: its name up with the labels
        val sc = Scene(LAT, LON); sc.chart(true, "trop", "true", "plac"); sc.glass.tilt(90.0); sc.glass.settle()
        val t = times[0].second; sc.records({ null }, 3141592653L, t - 3600000, "Africa/Johannesburg", t); val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Picture.draw(Canvas(bmp), w, h, Picture.Frame(t, dpr.toFloat(), null, sc))
        val ppu = minOf(w, h) / 1000.0 / dpr
        // a touch where it names a structure (a body or a sign within reach would win, as on the page): the points' marks
        // first, then each line's and outline's points, then the discs' middles
        sc.touched(t)
        val tries = Galaxy.IG.sortedBy { if (it.shape == 4) 0 else if (it.shape == 0) 2 else 1 }.flatMap { o -> val hh = sc.galaxy.hits[o.i]; (listOf(doubleArrayOf(hh.x, hh.y)) + (hh.pts?.toList() ?: emptyList())).map { o to it } }
        val (o, at) = tries.first { (o, q) -> sc.bodyName(q[0], q[1], ppu, t) && sc.igNamed(t) == o.i }
        Picture.draw(Canvas(bmp), w, h, Picture.Frame(t + 1500, dpr.toFloat(), null, sc))
        FileOutputStream(Fixtures.picture("$tag-ig-%02d-touch.png".format(++n))).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("igs: picture $n, a touch on ${o.name} at ${"%.1f".format(at[0])} ${"%.1f".format(at[1])}")
    }

    @Test fun strength() {
        assertEquals("a dark sky", 1.0, Galaxy.dim(-40.0, -10.0, 0.5), 1e-9)
        assertEquals("by day", Galaxy.GAL_MIN, Galaxy.dim(50.0, 20.0, 1.0), 1e-9)
        assertEquals("a full Moon, high", 0.475, Galaxy.dim(-40.0, 50.0, 1.0), 1e-9)
        assertTrue("it never goes out", Galaxy.dim(90.0, 90.0, 1.0) >= Galaxy.GAL_MIN)
    }
}
