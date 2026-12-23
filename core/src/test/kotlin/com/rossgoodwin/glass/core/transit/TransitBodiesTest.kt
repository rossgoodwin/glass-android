package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.Fill
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.PathEl
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.SVG
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.*

/** Helpers for posing one body under the Sun and a craft over it. */
internal object PicPose {
    /** A direction in a body's own frame, as the picture sets it (the Moon's aside: it follows the Earth). */
    fun dir(o: Orb, lat: Double, lon: Double): V {
        val pole = Transit.poles[o.ordinal]; val prime = (V(1.0, 0.0, 0.0) - pole * pole.x).unit(); val east = pole.cross(prime)
        val b = lat * Math.PI / 180; val l = lon * Math.PI / 180
        return pole * sin(b) + prime * (cos(b) * cos(l)) + east * (cos(b) * sin(l))
    }

    /** A sky standing still with one body placed so that the Sun is over a chosen latitude and longitude of it. */
    fun posed(o: Orb, sunLat: Double, sunLon: Double): PicStill {
        val sky = PicStill()
        if (o == Orb.SUN) return sky
        val at = dir(o, sunLat, sunLon) * -sky.places.getValue(o).length
        sky.places[o] = at
        if (o == Orb.MOON) sky.places[Orb.EARTH] = at + dir(o, 0.0, 0.0) * 384_400.0
        if (o == Orb.EARTH) sky.places[Orb.MOON] = at + V(0.0, 0.0, 384_400.0)
        return sky
    }

    /** A craft over a latitude and longitude of a body, `radii` of it from its middle, looking at the middle. */
    fun over(o: Orb, lat: Double, lon: Double, radii: Double, speed: Double = 0.0, sky: TransitSky): Flight {
        val f = Flight.over(picOrb(o), 1000.0, picDay, sky)
        val from = dir(o, lat, lon)
        f.craft = Craft(picDay, sky.place(o, picDay) + from * (o.radius * radii), nose = -from, up = Transit.poles[o.ordinal], speed = speed)
        f.status = Status.Flying
        return f
    }

    /** The place on each body a review frame looks down on: latitude, longitude. */
    val best: Map<Orb, Pair<Double, Double>> = mapOf(Orb.SUN to (5.0 to 0.0), Orb.MERCURY to (15.0 to 140.0), Orb.VENUS to (10.0 to 0.0), Orb.EARTH to (20.0 to 15.0),
        Orb.MOON to (0.0 to 0.0), Orb.MARS to (-8.0 to 55.0), Orb.JUPITER to (-10.0 to -8.0), Orb.SATURN to (24.0 to 0.0), Orb.URANUS to (30.0 to 0.0),
        Orb.NEPTUNE to (-18.0 to 22.0), Orb.PLUTO to (15.0 to 172.0))

    fun plain(): Picture.Options = Picture.Options(hud = false, stars = false)

    fun view(f: Flight): View = View(f.craft, picW, picH)

    fun globe(o: Orb, f: Flight, sky: TransitSky): Globe {
        val pole = Transit.poles[o.ordinal]; val prime = (V(1.0, 0.0, 0.0) - pole * pole.x).unit()
        return Globe(view(f), sky.place(o, f.craft.t), o.radius, pole, prime)
    }

    /** Twice a path's area by the shoelace sum, each subpath on its own: the sign is the way round it runs. */
    fun turns(p: GPath): List<Double> {
        val out = ArrayList<Double>(); var pts = ArrayList<DoubleArray>()
        fun shut() {
            if (pts.size <= 2) { pts = ArrayList(); return }
            var a = 0.0
            for (i in pts.indices) { val q = pts[(i + 1) % pts.size]; a += pts[i][0] * q[1] - q[0] * pts[i][1] }
            out.add(a); pts = ArrayList()
        }
        for (e in p.els) {
            when (e) {
                is PathEl.Move -> { shut(); pts.add(doubleArrayOf(e.x, e.y)) }
                is PathEl.Line -> pts.add(doubleArrayOf(e.x, e.y))
                is PathEl.Curve -> pts.add(doubleArrayOf(e.x, e.y))
                is PathEl.Circle, PathEl.Close -> {}
            }
        }
        shut()
        return out
    }
}

/*
 * The flight's bodies: the outlines on each, how they are cut by the limb, the light, and the fine detail. With
 * TRANSIT_FRAMES set to a folder, the frames a session reviews the bodies by are written there as SVG. From
 * TransitBodiesTests.swift.
 */
class TransitBodiesTest {
    private val day = picDay

    @Test fun theEarthTableKnowsLandFromSea() {
        assertTrue(Transit.isLand(0.0, 20.0), "the Congo")
        assertFalse(Transit.isLand(0.0, -150.0), "the middle of the Pacific")
        for ((lat, lon, name) in listOf(Triple(23.0, 10.0, "the Sahara"), Triple(-25.0, 135.0, "Australia"), Triple(40.0, -100.0, "Kansas"), Triple(60.0, 100.0, "Siberia"),
            Triple(-10.0, -55.0, "Brazil"), Triple(-85.0, 0.0, "Antarctica"), Triple(75.0, -40.0, "Greenland"))) {
            assertTrue(Transit.isLand(lat, lon), name)
        }
        for ((lat, lon, name) in listOf(Triple(30.0, -40.0, "the Atlantic"), Triple(-30.0, 80.0, "the Indian Ocean"), Triple(35.0, 18.0, "the Mediterranean"),
            Triple(88.0, 0.0, "the Arctic Ocean"), Triple(-55.0, -120.0, "the Southern Ocean"), Triple(42.0, 51.0, "the Caspian"))) {
            assertFalse(Transit.isLand(lat, lon), name)
        }
        // the table is small enough to carry and draw: each ring a kind, a count, then its corners
        var i = 0; var rings = 0; var corners = 0
        val t = Transit.earthRings
        while (i + 1 < t.size) { val n = t[i + 1].toInt(); assertTrue(n > 2); rings += 1; corners += n; i += 2 + 2 * n }
        assertEquals(t.size, i, "the table ends on a whole ring")
        assertEquals(Transit.earth.size, rings)
        assertTrue(corners < 2500)
        assertTrue(corners > 1200, "enough left to know the continents by")
    }

    @Test fun everyBodyHasAFaceAndAnAxis() {
        assertEquals(Orb.entries.size, Transit.faces.size)
        assertEquals(Orb.entries.size, Transit.poles.size)
        for (o in Orb.entries) {
            assertEquals(1.0, Transit.poles[o.ordinal].length, 1e-9)
            val f = Transit.faces[o.ordinal]
            assertEquals(1.0, f.base.a, "$o: the ground is solid")
            assertTrue(f.inks.size <= 6, "$o: no more tones of fine detail than the globe keeps paths for")
            for (p in f.patches + f.over) { assertTrue(p.pts.size > 2); for (q in p.pts) assertEquals(1.0, q.length, 1e-9) }
        }
        // the rings are Saturn's alone, with the Cassini Division's gap in them
        assertFalse(Transit.faces[Orb.SATURN.ordinal].rings.isEmpty())
        for (o in Orb.entries) { if (o != Orb.SATURN && o != Orb.URANUS) assertTrue(Transit.faces[o.ordinal].rings.isEmpty(), "$o") }
    }

    @Test fun aFrameIsTheSameEveryTimeItIsDrawn() {
        val o = PicPose.plain()
        for (orb in Orb.entries) {
            val at = PicPose.best.getValue(orb)
            val sky = PicPose.posed(orb, at.first * 0.5, at.second + 50)
            for (radii in listOf(3.07, 1.08, 1.004)) {
                val f = PicPose.over(orb, at.first, at.second, radii, sky = sky)
                val a = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
                // something else drawn in between leaves nothing behind
                val other = PicPose.over(Orb.MOON, 10.0, 10.0, 1.3, sky = sky)
                Picture.draw(other, sky, picW, picH, f.craft.t, options = o)
                val b = Picture.draw(f, sky, picW, picH, f.craft.t + 40, options = o)
                assertEquals(a.flat, b.flat, "$orb from $radii radii")
            }
        }
    }

    // A feature belongs to its place on the body and not to the screen. Rolling the craft about its nose turns the
    // whole picture about the middle of the screen and changes nothing else, so every point drawn keeps its distance
    // from the middle.
    @Test fun featuresStayWhereTheyAreOnTheBody() {
        val o = PicPose.plain()
        fun reaches(p: Pict): List<Double> {
            val out = ArrayList<Double>()
            for (op in p.flat) {
                if (op !is DrawOp.FillPath) continue
                for (q in PicRead.points(op.path)) out.add(sqrt((q[0] - picW / 2) * (q[0] - picW / 2) + (q[1] - picH / 2) * (q[1] - picH / 2)))
            }
            return out.sorted()
        }
        for ((orb, radii) in listOf(Orb.MOON to 1.05, Orb.MARS to 1.03, Orb.JUPITER to 1.02, Orb.SUN to 1.1, Orb.EARTH to 1.04)) {
            val at = PicPose.best.getValue(orb)
            val sky = PicPose.posed(orb, at.first * 0.5, at.second + 40)
            val f = PicPose.over(orb, at.first, at.second, radii, sky = sky)
            val a = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
            val up = f.craft.up; val side = f.craft.nose.cross(up).unit()
            f.craft = Craft(f.craft.t, f.craft.at, nose = f.craft.nose, up = (up * cos(0.7) + side * sin(0.7)).unit(), speed = 0.0)
            val b = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
            // only what falls inside the widest circle that fits the screen is sure to be drawn both times
            val ra = reaches(a).filter { it < 180 }; val rb = reaches(b).filter { it < 180 }
            assertTrue(ra.size > 300, "$orb: fine detail in sight")
            assertEquals(ra.size.toDouble(), rb.size.toDouble(), ra.size.toDouble() * 0.08, "$orb: the same features after a roll")
            // and the same ones: the nearest drawn points to the middle sit as far from it as before
            var i = 0
            while (i < min(min(ra.size, rb.size), 60)) { assertEquals(ra[i], rb[i], 3.0, "$orb, point $i"); i += 6 }
        }
    }

    @Test fun theCapHoldsOnEveryBodyAllTheWayDown() {
        val o = PicPose.plain()
        for (orb in Orb.entries) {
            val at = PicPose.best.getValue(orb)
            val sky = PicPose.posed(orb, at.first * 0.5, at.second + 40)
            val counts = ArrayList<Int>()
            for (height in listOf(2.07, 1.0, 0.3, 0.08, 0.02, 0.004, 0.0005, 0.00002)) {
                val f = PicPose.over(orb, at.first, at.second, 1 + height, sky = sky)
                val p = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
                val n = PicRead.subpaths(p)
                counts.add(n)
                assertTrue(n < 3 * 2 * o.detail + 400, "$orb from $height radii up")
                // a fill is a cover on the GPU, so shapes are gathered into few of them
                assertTrue(p.flat.size < 140, "$orb from $height radii up: ${p.flat.size} ops")
                var depth = 0; var deepest = 0
                for (op in p.flat) {
                    when (op) {
                        DrawOp.Save -> depth += 1
                        DrawOp.Restore -> depth -= 1
                        else -> {}
                    }
                    deepest = max(deepest, depth)
                }
                var clips = 0
                for (op in p.flat) { if (op is DrawOp.Clip) clips += 1 }
                assertEquals(0, depth); assertTrue(deepest <= 3, "$orb: no more clips at once than the GPU keeps")
                assertTrue(clips > 0)
            }
            // there is always something below to see coming
            assertTrue(counts.takeLast(6).min() > 60, "$orb: $counts")
        }
    }

    @Test fun theNightIsOnTheSideAwayFromTheSun() {
        for (orb in Orb.entries) {
            if (orb == Orb.SUN) continue
            val sky = PicPose.posed(orb, 0.0, 90.0)
            val f = PicPose.over(orb, 0.0, 0.0, 3.07, sky = sky)
            val globe = PicPose.globe(orb, f, sky); val v = PicPose.view(f)
            val sun = (sky.place(Orb.SUN, f.craft.t) - sky.place(orb, f.craft.t)).unit()
            assertEquals(1.0, sun.dot(PicPose.dir(orb, 0.0, 90.0)), 1e-9)
            val night = GPath()
            assertEquals(Globe.Cover.PART, globe.cap(-sun, 90.0, night))
            val pts = PicRead.points(night)
            val mid = v.window(sky.place(orb, f.craft.t) - f.craft.at); val lit = v.window(sky.place(orb, f.craft.t) + sun * orb.radius - f.craft.at)
            val cx = v.w / 2 + v.focal * mid.x / mid.z; val lx = v.w / 2 + v.focal * lit.x / lit.z
            val mean = pts.sumOf { it[0] } / pts.size
            assertTrue(abs(lx - cx) > 50)
            assertTrue((mean - cx) * (lx - cx) < 0, "$orb: the dark half lies away from the Sun")
            // the light as the picture lays it: every step of shade short of the whole face is on that half, with
            // the gradient or without it
            for (limb in listOf(globe.limb(), null)) {
                val g = Pict(picW, picH); val disc = globe.disc()
                Picture.light(g, globe, disc, limb, sun, Transit.faces[orb.ordinal].soft, RGBA(0.0, 0.0, 0.0))
                var steps = 0
                for (op in g.flat) {
                    if (op !is DrawOp.FillPath) continue
                    val ink = (op.fill as? Fill.Solid)?.color ?: continue
                    if (op.path == disc) continue
                    assertTrue(ink.a > 0)
                    val xs = PicRead.points(op.path).map { it[0] }
                    // a step that reaches round past the middle of the lit half is a faint one
                    val m = xs.sum() / xs.size
                    if ((m - cx) * (lx - cx) < 0) steps += 1 else assertTrue(ink.a < 0.2, "$orb")
                }
                assertTrue(steps >= 4, "$orb")
            }
        }
    }

    @Test fun aLoopIsCutByTheLimbAndKeepsItsWayRound() {
        val sky = PicStill()
        val f = PicPose.over(Orb.EARTH, 0.0, 0.0, 3.0, sky = sky)
        val globe = PicPose.globe(Orb.EARTH, f, sky)
        fun loop(lat: Double, lon: Double, r: Double, backward: Boolean = false): List<V> {
            val c = PicPose.dir(Orb.EARTH, lat, lon); val pole = Transit.poles[Orb.EARTH.ordinal]
            val a = pole.cross(c).unit(); val b = c.cross(a)
            val out = ArrayList<V>()
            for (i in 0 until 48) {
                val t = (if (backward) 48 - i else i).toDouble() / 48 * 2 * Math.PI
                out.add((c * cos(r) + (a * cos(t) + b * sin(t)) * sin(r)).unit())
            }
            return out
        }
        fun cut(pts: List<V>): Pair<Globe.Cover, GPath> {
            globe.begin(); for (p in pts) globe.add(p)
            val path = GPath(); val cover = globe.end(path); return cover to path
        }
        globe.disc()
        val whole = cut(loop(0.0, 0.0, 0.3)); val far = cut(loop(0.0, 180.0, 0.3)); val edge = cut(loop(0.0, 70.0, 0.3))
        assertEquals(Globe.Cover.PART, whole.first); assertEquals(Globe.Cover.NONE, far.first); assertTrue(far.second.els.isEmpty())
        assertEquals(Globe.Cover.PART, edge.first)
        // the cut loop is smaller than the whole one would be, and every corner of it is on or inside the disc
        val disc = PicRead.points(globe.disc())
        val cx = disc.sumOf { it[0] } / disc.size; val cy = disc.sumOf { it[1] } / disc.size
        val r = disc.maxOf { sqrt((it[0] - cx) * (it[0] - cx) + (it[1] - cy) * (it[1] - cy)) }
        for (q in PicRead.points(edge.second)) assertTrue(sqrt((q[0] - cx) * (q[0] - cx) + (q[1] - cy) * (q[1] - cy)) <= r + 1)
        assertTrue(abs(PicPose.turns(edge.second)[0]) < abs(PicPose.turns(whole.second)[0]))
        // every piece runs the same way round on the screen, so pieces gathered in one fill never cancel
        val way = PicPose.turns(whole.second)[0]
        for (t in PicPose.turns(edge.second)) assertTrue(t * way > 0)
        // a loop round the far side, the near side inside it, covers the whole face
        val round = cut(loop(0.0, 180.0, 0.3, backward = true))
        assertEquals(Globe.Cover.ALL, round.first)
        // the same on the picture as by the cap, which is worked out another way
        val cap = GPath(); globe.cap(PicPose.dir(Orb.EARTH, 0.0, 70.0), 0.3 * 180 / Math.PI, cap)
        val one = PicRead.points(cap); val two = PicRead.points(edge.second)
        assertEquals(one.minOf { it[0] }, two.minOf { it[0] }, 1.5); assertEquals(one.maxOf { it[0] }, two.maxOf { it[0] }, 1.5)
        assertEquals(one.minOf { it[1] }, two.minOf { it[1] }, 1.5); assertEquals(one.maxOf { it[1] }, two.maxOf { it[1] }, 1.5)
    }

    @Test fun aWideCapLeavesAHole() {
        val sky = PicStill()
        val f = PicPose.over(Orb.MOON, 0.0, 0.0, 3.0, sky = sky)
        val globe = PicPose.globe(Orb.MOON, f, sky)
        var path = GPath()
        // all but a small patch right under the craft
        assertEquals(Globe.Cover.HOLE, globe.cap(PicPose.dir(Orb.MOON, 0.0, 180.0), 170.0, path))
        assertFalse(path.els.isEmpty())
        path = GPath()
        assertEquals(Globe.Cover.ALL, globe.cap(PicPose.dir(Orb.MOON, 0.0, 180.0), 180.0, path))
        assertEquals(Globe.Cover.NONE, globe.cap(PicPose.dir(Orb.MOON, 0.0, 180.0), 60.0, path))
    }

    @Test fun plainPicturesCarryNoColor() {
        val o = PicPose.plain(); o.tinted = false
        for (orb in Orb.entries) {
            val at = PicPose.best.getValue(orb)
            val sky = PicPose.posed(orb, at.first * 0.5, at.second + 40)
            for (radii in listOf(3.07, 1.05)) {
                val f = PicPose.over(orb, at.first, at.second, radii, sky = sky)
                val p = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
                for (op in p.flat) {
                    val ink = ((op as? DrawOp.FillPath)?.fill as? Fill.Solid)?.color ?: continue
                    assertFalse(ink.b > ink.r + 0.02, "$orb: a blue ink in a plain picture")
                }
            }
        }
    }

    @Test fun writeTheReviewFramesWhenAsked() {
        val dir = System.getenv("TRANSIT_FRAMES")
        if (dir.isNullOrEmpty()) return
        File(dir).mkdirs()
        fun write(name: String, f: Flight, sky: TransitSky, tinted: Boolean = true) {
            val o = Picture.Options(hud = false, tinted = tinted)
            val p = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
            File("$dir/r-$name.svg").writeText(SVG.render(p))
        }
        // each body filling six tenths of the screen's width, at half phase and nearly full
        for (o in Orb.entries) {
            val at = PicPose.best.getValue(o)
            for ((name, round) in listOf("half" to 90.0, "full" to 24.0)) {
                val sky = PicPose.posed(o, at.first * 0.6, at.second + round)
                write("${o.ordinal}-${o.key}-$name", PicPose.over(o, at.first, at.second, 3.07, sky = sky), sky)
            }
        }
        var sky = PicPose.posed(Orb.EARTH, -20.0, -20.0)
        write("earth-geo", PicPose.over(Orb.EARTH, 10.0, 15.0, (Orb.EARTH.radius + 35_786) / Orb.EARTH.radius, sky = sky), sky)
        sky = PicPose.posed(Orb.EARTH, 10.0, -60.0)
        write("earth-west", PicPose.over(Orb.EARTH, 20.0, -90.0, 3.07, sky = sky), sky)
        sky = PicPose.posed(Orb.EARTH, 10.0, 150.0)
        write("earth-east", PicPose.over(Orb.EARTH, 15.0, 115.0, 3.07, sky = sky), sky)
        sky = PicPose.posed(Orb.SATURN, 22.0, 50.0)
        write("saturn-far", PicPose.over(Orb.SATURN, 24.0, 0.0, 1_500_000 / Orb.SATURN.radius, sky = sky), sky)
        write("saturn-under", PicPose.over(Orb.SATURN, -14.0, 0.0, 6.0, sky = sky), sky)
        // Saturn whole, the rings' shadow on its face with the Sun above and below the rings and from either side
        for ((sunLat, sunLon) in listOf(26.0 to 40.0, 26.0 to -70.0, 12.0 to 30.0, -20.0 to 50.0, 4.0 to 35.0)) {
            sky = PicPose.posed(Orb.SATURN, sunLat, sunLon)
            write("saturn-sun${sunLat.toInt()}-${sunLon.toInt()}", PicPose.over(Orb.SATURN, 18.0, 0.0, 3.6, sky = sky), sky)
        }
        sky = PicPose.posed(Orb.SATURN, 26.0, 40.0)
        write("saturn-close", PicPose.over(Orb.SATURN, 8.0, 10.0, 2.6, sky = sky), sky)
        sky = PicPose.posed(Orb.MARS, -10.0, -60.0)
        write("mars-west", PicPose.over(Orb.MARS, -5.0, -95.0, 3.07, sky = sky), sky)
        sky = PicPose.posed(Orb.MOON, 0.0, 150.0)
        write("moon-far", PicPose.over(Orb.MOON, 0.0, 180.0, 3.07, sky = sky), sky)
        sky = PicPose.posed(Orb.SUN, 0.0, 0.0)
        write("sun-tenth", PicPose.over(Orb.SUN, 5.0, 0.0, 0.1 * Transit.au / Orb.SUN.radius, sky = sky), sky)
        sky = PicPose.posed(Orb.JUPITER, 0.0, 40.0)
        write("jupiter-plain", PicPose.over(Orb.JUPITER, -10.0, -8.0, 3.07, sky = sky), sky, tinted = false)
        // low over each, looking along the ground to the horizon
        for (o in Orb.entries) {
            val at = PicPose.best.getValue(o)
            val s = PicPose.posed(o, at.first * 0.5, at.second + 60)
            for ((i, height) in listOf(0.15, 0.01).withIndex()) {
                val f = PicPose.over(o, at.first, at.second, 1 + height, speed = 2000.0, sky = s)
                val down = f.craft.nose; val east = Transit.poles[o.ordinal].cross(-down).unit()
                f.craft = Craft(day, f.craft.at, nose = (east + down * (if (i == 0) 0.55 else 0.2)).unit(), up = -down, speed = 2000.0)
                write("graze-${o.key}-${i + 1}", f, s)
            }
        }
        // the last seconds into each at the limit
        for (o in Orb.entries) {
            val at = PicPose.best.getValue(o)
            val s = PicPose.posed(o, at.first * 0.5, at.second + 50)
            for ((i, seconds) in listOf(5.0, 2.0, 1.0, 0.3, 0.1, 0.03).withIndex()) {
                write("in-${o.key}-${i + 1}", PicPose.over(o, at.first, at.second, 1 + Transit.topSpeed * seconds / o.radius, speed = Transit.topSpeed, sky = s), s)
            }
            // and low over it, lower each time
            for ((i, height) in listOf(1.0, 0.3, 0.08, 0.02, 0.004).withIndex()) {
                write("low-${o.key}-${i + 1}", PicPose.over(o, at.first, at.second, 1 + height, speed = 2000.0, sky = s), s)
            }
        }
    }
}
