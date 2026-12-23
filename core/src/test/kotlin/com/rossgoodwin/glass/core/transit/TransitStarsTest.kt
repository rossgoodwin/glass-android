package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.Fill
import com.rossgoodwin.glass.core.draw.Look
import com.rossgoodwin.glass.core.draw.PathEl
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.SVG
import java.io.File
import java.util.Collections
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.test.*

/*
 * The flight's stars: the catalog's table, where known stars stand in the flight's frame, how a star is drawn (size,
 * strength, color), what the craft's speed does to them, and what a frame costs. With TRANSIT_FRAMES set to a
 * folder, the frame of Orion a session looks at is written there as SVG. From TransitStarsTests.swift.
 */
class TransitStarsTest {
    private val day = picDay
    private val wideW = 874.0
    private val wideH = 402.0

    // Harvard Revised numbers, as the catalog names them.
    private val sirius = 2491; private val vega = 7001; private val betelgeuse = 2061; private val rigel = 1713; private val polaris = 424; private val regulus = 3982
    private val antares = 6134; private val alnitak = 1948; private val alnilam = 1903; private val mintaka = 1852; private val deneb = 7924; private val canopus = 2326

    private class Circle(val x: Double, val y: Double, val r: Double, val c: RGBA)

    private fun dir(hr: Int): V {
        val i = Stars.catalog.index(hr) ?: fail("HR $hr is not in the table")
        return Stars.catalog.dir(i)
    }

    /** A J2000 direction (degrees) in the flight's frame, worked out here on its own. */
    private fun equator(ra: Double, dec: Double): V {
        val a = ra * Math.PI / 180; val d = dec * Math.PI / 180; val t = 23.4392911 * Math.PI / 180
        val e = V(cos(d) * cos(a), cos(d) * sin(a), sin(d))
        return V(e.x, e.y * cos(t) + e.z * sin(t), -e.y * sin(t) + e.z * cos(t))
    }

    /** A craft at rest well clear of the Earth, the Earth behind it, looking along `nose` with the sky's north up. */
    private fun looking(nose: V, speed: Double = 0.0, sky: TransitSky): Flight {
        val f = Flight.over(picOrb(Orb.EARTH), 35_786.0, day, sky)
        f.craft = Craft(day, sky.place(Orb.EARTH, day) + nose.unit() * 200_000.0, nose = nose, up = equator(0.0, 90.0), speed = speed)
        f.status = Status.Flying
        return f
    }

    /** Every circle a picture fills: its middle, radius and color. */
    private fun circles(p: Pict): List<Circle> {
        val out = ArrayList<Circle>()
        for (o in p.flat) {
            if (o !is DrawOp.FillPath) continue
            val c = (o.fill as? Fill.Solid)?.color ?: continue
            for (e in o.path.els) { if (e is PathEl.Circle) out.add(Circle(e.x, e.y, e.r, c)) }
        }
        return out
    }

    // ---- the table

    @Test fun theTableIsTheCatalogs() {
        val c = Stars.catalog
        assertEquals(5080, Stars.tableCount)
        assertEquals(5 * Stars.tableCount, Stars.table.size)
        assertEquals(Stars.tableCount, c.count)
        // Sirius first, then Canopus; brightest first all the way down, none past the limit
        assertEquals(sirius, c.hr[0])
        assertEquals(-1.46, c.mag[0])
        assertEquals(0.00, c.bv[0])
        assertEquals(canopus, c.hr[1])
        assertContentEquals(c.mag.sortedArray(), c.mag)
        assertTrue(c.mag.last() <= Stars.faintest)
        assertEquals(c.count, c.hr.toSet().size, "no star twice")
        for (i in 0 until c.count) assertEquals(1.0, c.dir(i).length, 1e-12)
        // the counts the real sky has: 23 entries of first magnitude or brighter (Alpha Centauri is two), some 500
        // to the fourth
        assertEquals(23, c.count(1.5))
        assertEquals(518, c.count(4.0))
        assertEquals(0, c.count(-2.0)); assertEquals(c.count, c.count(99.0))
        // the figures the catalog prints for a few
        fun mag(hr: Int): Double = c.mag[c.index(hr)!!]
        fun bv(hr: Int): Double? = c.bv[c.index(hr)!!]
        assertEquals(0.03, mag(vega)); assertEquals(0.00, bv(vega))
        assertEquals(0.50, mag(betelgeuse)); assertEquals(1.85, bv(betelgeuse))
        assertEquals(2.02, mag(polaris)); assertEquals(0.60, bv(polaris))
        assertEquals(-0.03, bv(rigel))
        assertEquals(53, c.bv.count { it == null }, "the stars the catalog gives no color for")
    }

    @Test fun knownStarsStandWhereTheyDo() {
        // Sirius by its J2000 place: 06h45m08.9s, -16d42m58s
        val s = equator((6 + 45 / 60.0 + 8.9 / 3600) * 15, -(16 + 42 / 60.0 + 58 / 3600.0))
        assertTrue(dir(sirius).angle(s) * 180 / Math.PI < 0.006, "to the table's 20 arcseconds")
        // ecliptic latitudes and longitudes (J2000) from any almanac
        assertEquals(66.10, dir(polaris).lonLat.lat, 0.02)
        assertEquals(88.57, dir(polaris).lonLat.lon, 0.05)
        assertEquals(0.46, dir(regulus).lonLat.lat, 0.02)
        assertEquals(149.83, dir(regulus).lonLat.lon, 0.02)
        assertEquals(-4.57, dir(antares).lonLat.lat, 0.02)
        assertEquals(249.76, dir(antares).lonLat.lon, 0.02)
        assertEquals(-39.61, dir(sirius).lonLat.lat, 0.02)
        // the celestial pole is the tilt from the ecliptic's, and Polaris three quarters of a degree from it
        assertEquals(Transit.tilt, equator(0.0, 90.0).angle(Transit.north), 1e-12)
        assertEquals(0.74, dir(polaris).angle(equator(0.0, 90.0)) * 180 / Math.PI, 0.01)
        // the planets keep to the same frame: the Earth's own pole is the stars' pole
        assertEquals(0.0, Transit.poles[Orb.EARTH.ordinal].angle(equator(0.0, 90.0)) * 180 / Math.PI, 0.01)
    }

    @Test fun orionsBeltIsAStraightEvenLine() {
        val sky = PicStill()
        val f = looking(dir(alnilam), sky = sky)
        val v = View(f.craft, wideW, wideH)
        val a = v.spot(dir(alnitak)); val m = v.spot(dir(alnilam)); val b = v.spot(dir(mintaka))
        assertTrue(a.front && m.front && b.front)
        assertEquals(437.0, m.x, 1e-9); assertEquals(201.0, m.y, 1e-9)
        val am = hypot(a.x - m.x, a.y - m.y); val mb = hypot(b.x - m.x, b.y - m.y); val ab = hypot(a.x - b.x, a.y - b.y)
        // 2.74 degrees end to end through this window, the middle star halfway and nearly on the line
        assertEquals(v.focal * 2.736 * Math.PI / 180, ab, 0.05)
        assertEquals(1.0, am / mb, 0.05)
        val offLine = abs((b.x - a.x) * (a.y - m.y) - (a.x - m.x) * (b.y - a.y)) / ab
        assertTrue(offLine / ab < 0.04, "the middle star is $offLine points off a $ab point line")
        // north up: Alnitak, the eastern end, is to the left and lower; Betelgeuse above the belt, Rigel below
        assertTrue(a.x < m.x); assertTrue(a.y > m.y)
        assertTrue(b.x > m.x); assertTrue(b.y < m.y)
        val bet = v.spot(dir(betelgeuse)); val rig = v.spot(dir(rigel))
        assertTrue(bet.y < m.y); assertTrue(bet.x < m.x)
        assertTrue(rig.y > m.y); assertTrue(rig.x > m.x)
        // and the picture puts them there, the three within a pixel of the camera's own answer
        val o = Picture.Options(hud = false)
        val seen = circles(Picture.draw(f, sky, wideW, wideH, day, options = o))
        for ((hr, s) in listOf(alnitak to a, alnilam to m, mintaka to b, betelgeuse to bet, rigel to rig)) {
            val i = Stars.catalog.index(hr)!!
            assertTrue(seen.any { abs(it.x - s.x) < 1e-6 && abs(it.y - s.y) < 1e-6 && it.r == Stars.catalog.r[i] }, "HR $hr")
        }
    }

    // ---- the look

    @Test fun sizeAndStrengthFollowMagnitude() {
        assertEquals(Stars.least, Stars.radius(Stars.faintest))
        assertEquals(Stars.largest, Stars.radius(-1.46), "Sirius is at the cap")
        assertTrue(Stars.radius(0.03) < Stars.largest, "and Vega just under it")
        var lastR = 0.0; var lastA = 0.0
        var m = Stars.faintest
        while (m >= -1.5) {
            val r = Stars.radius(m); val a = Stars.strengths[Stars.strength(m)]
            assertTrue(r >= lastR); assertTrue(a >= lastA)
            lastR = r; lastA = a
            m -= 0.25
        }
        assertEquals(1.0, Stars.strengths[Stars.strength(1.0)])
        // the faintest is still a dot a phone shows: a point across, at no less than a quarter strength
        assertTrue(2 * Stars.radius(6.0) >= 1)
        assertTrue(Stars.strengths[Stars.strength(6.0)] >= 0.25)
        assertEquals(0, Stars.strength(-1.46)); assertEquals(Stars.strengths.size - 1, Stars.strength(9.0))
    }

    @Test fun colorFollowsBV() {
        val look = Look()
        fun color(bv: Double?): RGBA = Stars.color(Stars.hue(bv), look)
        // blue-white, white, yellow, orange, red: red falls and blue rises with temperature, a step at a time
        val run = listOf(-0.3, 0.0, 0.3, 0.65, 1.2, 1.8).map { color(it) }
        for ((a, b) in run.zip(run.drop(1))) {
            assertTrue(b.b <= a.b); assertTrue(b.r >= a.r)
            assertTrue(b.r - b.b > a.r - a.b)
        }
        assertTrue(run[0].b - run[0].r > 0.2, "blue-white")
        assertTrue(abs(run[2].b - run[2].r) < 0.08, "white")
        assertTrue(run[3].r - run[3].b > 0.12, "yellow"); assertTrue(run[3].g > 0.85)
        assertTrue(run[5].r - run[5].b > 0.4, "red"); assertTrue(run[5].g < 0.72)
        // past either end it stays the end's; with no B-V it is white
        assertEquals(run[0], color(-0.6)); assertEquals(run[5], color(5.7)); assertEquals(run[2], color(null))
        // Betelgeuse orange-red, Rigel blue-white, as the table has them
        val c = Stars.catalog
        val bet = Stars.color(c.look[c.index(betelgeuse)!!] % Stars.hues.size, look)
        val rig = Stars.color(c.look[c.index(rigel)!!] % Stars.hues.size, look)
        assertTrue(bet.r - bet.b > 0.35); assertTrue(rig.b > rig.r)
        // never far from the glass's own line color, and on Brightly's paper the stars are its ink
        for (h in Stars.hues.indices) assertEquals(Look.INK, Stars.color(h, Look(bright = 1.0)))
        // the speed's tint goes on top: bluer ahead, redder astern, whatever the star's own color
        for (h in Stars.hues.indices) {
            val base = Stars.color(h, look)
            assertEquals(base, Stars.tint(base, 0))
            assertTrue(Stars.tint(base, 3).b - Stars.tint(base, 3).r > base.b - base.r)
            assertTrue(Stars.tint(base, -3).b - Stars.tint(base, -3).r < base.b - base.r)
        }
    }

    // ---- speed

    @Test fun aStarAbeamMovesTowardTheNose() {
        // Sirius straight off the wing: at rest in the window's own plane, at 0.2 c 11.537 degrees ahead of it
        val star = dir(sirius); val nose = star.cross(Transit.north).unit()
        val rest = View(Craft(0.0, V.zero, nose = nose), wideW, wideH)
        assertEquals(90.0, rest.spot(star).off * 180 / Math.PI, 1e-9)
        assertFalse(rest.spot(star).front)
        val fast = View(Craft(0.0, V.zero, nose = nose, speed = Transit.topSpeed), wideW, wideH, 170.0)
        val s = fast.spot(star)
        assertEquals(90 - 11.537, s.off * 180 / Math.PI, 0.001)
        assertEquals(90 - 11.537, fast.seen(star).dir.angle(nose) * 180 / Math.PI, 0.001)
        assertEquals(Transit.doppler(s.off, Transit.topSpeed), s.doppler, 1e-12)
        // the sky draws it there: Sirius alone (nothing else is brighter than -1), in a window wide enough to hold it
        val g = Pict(wideW, wideH)
        Stars.stars(g, fast, Look(), -1.0, 10)
        val seen = circles(g)
        assertEquals(1, seen.size)
        assertEquals(s.x, seen[0].x, 1e-6); assertEquals(s.y, seen[0].y, 1e-6)
        assertEquals(Stars.largest, seen[0].r)
        // abeam the light is a little reddened (the Doppler factor is 1.0206 there: under half a step): its own color
        assertEquals(Stars.color(Stars.hue(0.0), Look()).at(1.0), seen[0].c)
        // at rest it is not drawn at all
        val still = Pict(wideW, wideH)
        Stars.stars(still, rest, Look(), -1.0, 10)
        assertTrue(circles(still).isEmpty())
        // dead ahead at the limit a star is tinted blue, dead astern red
        val ahead = View(Craft(0.0, V.zero, nose = star, speed = Transit.topSpeed), wideW, wideH)
        val front = Pict(wideW, wideH)
        Stars.stars(front, ahead, Look(), -1.0, 10)
        assertEquals(Stars.tint(Stars.color(Stars.hue(0.0), Look()), Stars.steps).at(1.0), circles(front).firstOrNull()?.c)
    }

    // ---- the frame

    @Test fun onlyWhatTheWindowHoldsIsDrawn() {
        // the quick loop against the camera's own answer for every star, at rest and at speed, in three windows
        val c = Stars.catalog
        for (q in listOf(doubleArrayOf(83.0, -24.0, 0.0, 60.0), doubleArrayOf(200.0, 40.0, Transit.topSpeed, 60.0),
            doubleArrayOf(310.0, -70.0, Transit.topSpeed * 0.5, 120.0), doubleArrayOf(10.0, 5.0, 0.0, 170.0))) {
            val lon = q[0]; val lat = q[1]; val speed = q[2]; val fov = q[3]
            for (size in listOf(wideW to wideH, picW to picH)) {
                val craft = Craft(0.0, V.zero, nose = V.heading(lon, lat), speed = speed)
                craft.up = craft.up.turned(craft.nose, 0.4)
                val v = View(craft, size.first, size.second, fov)
                val g = Pict(size.first, size.second)
                Stars.stars(g, v, Look(), Stars.faintest, Int.MAX_VALUE)
                val seen = circles(g)
                var want = 0
                for (i in 0 until c.count) {
                    val s = v.spot(c.dir(i))
                    if (s.front && v.shows(s.x, s.y, Stars.largest)) want += 1
                }
                assertEquals(want, seen.size, "$lon $lat $fov")
                assertTrue(seen.size > 100)
                for (s in seen) assertTrue(v.shows(s.x, s.y, Stars.largest))
            }
        }
    }

    @Test fun theCountInAFrameIsBounded() {
        val sky = PicStill()
        val f = looking(dir(alnilam), sky = sky)
        val v = View(f.craft, wideW, wideH)
        fun drawn(limit: Double, cap: Int): List<Circle> {
            val g = Pict(wideW, wideH)
            Stars.stars(g, v, Look(), limit, cap)
            return circles(g)
        }
        val all = drawn(Stars.faintest, Int.MAX_VALUE)
        assertTrue(all.size > 400); assertTrue(all.size < 1500)
        // a cap keeps the brightest: one star toward Orion is Sirius, four add Rigel, Procyon and Betelgeuse
        assertEquals(100, drawn(Stars.faintest, 100).size)
        val one = drawn(Stars.faintest, 1)
        val sir = v.spot(dir(sirius))
        assertEquals(1, one.size); assertEquals(sir.x, one[0].x, 1e-6)
        val four = drawn(Stars.faintest, 4)
        for (hr in listOf(rigel, 2943, betelgeuse)) { val s = v.spot(dir(hr)); assertTrue(four.any { abs(it.x - s.x) < 1e-6 }) }
        // a magnitude limit does the same by brightness
        val bright = drawn(2.5, Int.MAX_VALUE)
        assertTrue(bright.size < 40); assertTrue(bright.size > 12)
        assertTrue(bright.all { it.r >= Stars.radius(2.5) })
        assertTrue(drawn(Stars.faintest, 0).isEmpty()); assertTrue(drawn(-5.0, 100).isEmpty())
        // a frame is a few shapes however many stars: no more fills than looks times tints
        val g = Pict(wideW, wideH)
        Stars.draw(g, v, Look())
        assertTrue(g.flat.size <= Stars.looks + Stars.tiers.size)
        // and the picture leaves them out when asked
        val o = Picture.Options(hud = false)
        val with = circles(Picture.draw(f, sky, wideW, wideH, day, options = o)).size
        o.stars = false
        val without = circles(Picture.draw(f, sky, wideW, wideH, day, options = o)).size
        assertTrue(with - without >= all.size)
    }

    @Test fun theSkyIsTheSameEveryTime() {
        val sky = PicStill()
        val o = Picture.Options(hud = false)
        for (speed in listOf(0.0, Transit.topSpeed)) {
            val f = looking(V.heading(120.0, 30.0), speed = speed, sky = sky)
            val a = Picture.draw(f, sky, wideW, wideH, day, options = o)
            val b = Picture.draw(f, sky, wideW, wideH, day, options = o)
            assertEquals(a.ops, b.ops)
            assertEquals(SVG.render(a), SVG.render(b))
        }
        assertContentEquals(Stars.catalog.x, Stars.catalog.x); assertContentEquals(Stars.catalog.look, Stars.catalog.look)
        // asked from many threads at once, the table is worked out once and everyone reads the same
        val counts = Collections.synchronizedList(ArrayList<Int>())
        val threads = (0 until 8).map { Thread { counts.add(Stars.catalog.count + Stars.band.size) } }
        threads.forEach { it.start() }; threads.forEach { it.join() }
        assertEquals(List(8) { Stars.tableCount + Stars.galaxy.size }, counts.toList())
    }

    // ---- the Milky Way beside the stars

    @Test fun theMilkyWayAndTheStarsShareOneSky() {
        // the galaxy's pole and middle by their J2000 places (IAU 1958, as every catalog gives them), through the
        // stars' turn: the band's own frame must put them in the same directions
        val pole = equator(192.85948, 27.12825); val middle = equator(266.40499, -28.93617)
        fun turned(e: DoubleArray): V { val t = Transit.tilt; return V(e[0], e[1] * cos(t) + e[2] * sin(t), -e[1] * sin(t) + e[2] * cos(t)) }
        assertTrue(turned(Stars.galaxyAxes[2]).angle(pole) * 180 / Math.PI < 0.01)
        assertTrue(turned(Stars.galaxyAxes[0]).angle(middle) * 180 / Math.PI < 0.01)
        // the band's dots (the table's first, before the near galaxies') lie along that plane
        val band = Stars.band.take(Stars.bandCount)
        assertEquals(Stars.bandCount, band.size)
        val lats = band.map { abs(90 - it.dir.angle(pole) * 180 / Math.PI) }
        assertTrue(lats.max() < 30)
        assertTrue(lats.sorted()[lats.size / 2] < 10, "half the dots within ten degrees of the plane")
        // stars known to stand in the Milky Way are in it: Deneb, Sadr, Altair's neighbor Tarazed, Kaus Australis
        // toward the middle, Acrux and Alpha Centauri in the south; Arcturus and Spica are far out of it
        fun lat(hr: Int): Double = 90 - dir(hr).angle(pole) * 180 / Math.PI
        fun nearestDot(hr: Int): Double = band.minOf { it.dir.angle(dir(hr)) } * 180 / Math.PI
        assertEquals(2.0, lat(deneb), 0.1)
        for (hr in listOf(deneb, 7796, 7525, 6879, 4730, 5459)) {
            assertTrue(abs(lat(hr)) < 12, "HR $hr")
            assertTrue(nearestDot(hr) < 6, "HR $hr has a dot of the band beside it")
        }
        assertEquals(69.1, lat(5340), 0.1, "Arcturus")
        assertTrue(nearestDot(5340) > 30); assertTrue(nearestDot(5056) > 20)
        // Sagittarius A* lies between the Archer's stars and the Scorpion's tail
        assertTrue(dir(6746).angle(middle) * 180 / Math.PI < 6, "Gamma Sagittarii, the spout of the Teapot")
    }

    // ---- the cost

    @Test fun theStarsAreQuickEnough() {
        // the sky alone, at rest and at the limit, toward the Milky Way's middle where it is fullest
        val nose = equator(266.4, -28.9)
        var worst = 0.0
        for (speed in listOf(0.0, Transit.topSpeed)) {
            val v = View(Craft(0.0, V.zero, nose = nose, speed = speed), 402.0, 874.0)
            Stars.draw(Pict(402.0, 874.0), v, Look())
            val c0 = picThreadCPU()
            var n = 0
            for (i in 0 until 200) { val g = Pict(402.0, 874.0); Stars.draw(g, v, Look()); n += g.ops.size }
            val cost = (picThreadCPU() - c0) / 200
            println("Stars: %.3f ms a frame at %.1f c, %d fills".format(cost * 1000, speed / Transit.c, n / 200))
            worst = max(worst, cost)
        }
        assertTrue(worst < 0.01, "$worst")
    }

    // ---- the frame a session looks at

    @Test fun writeOrionWhenAsked() {
        val dir = System.getenv("TRANSIT_FRAMES")
        if (dir.isNullOrEmpty()) return
        File(dir).mkdirs()
        val sky = Ephemeris()
        val o = Picture.Options(hud = false)
        // h: at rest at the Earth, looking at Orion, the sky's north up
        val orion = looking(equator(83.8, 0.0), sky = sky)
        File("$dir/h-orion-landscape.svg").writeText(SVG.render(Picture.draw(orion, sky, wideW, wideH, day, options = o)))
        // i, j: the same toward the Swan and toward the Milky Way's middle, to see the band and the stars agree
        for ((name, at) in listOf("i-cygnus" to (305.0 to 40.0), "j-sagittarius" to (266.4 to -28.9))) {
            val f = looking(equator(at.first, at.second), sky = sky)
            File("$dir/$name-landscape.svg").writeText(SVG.render(Picture.draw(f, sky, wideW, wideH, day, options = o)))
        }
    }
}
