package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.Fill
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.PathEl
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.SVG
import java.io.File
import java.lang.management.ManagementFactory
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.test.*

/** 2026-12-14 00:00 UTC. */
internal const val picDay = 1_797_206_400.0
internal const val picW = 402.0
internal const val picH = 874.0

internal fun picOrb(o: Orb): Body = Body.OfOrb(o)

/** This thread's own CPU clock, seconds. */
internal fun picThreadCPU(): Double = ManagementFactory.getThreadMXBean().currentThreadCpuTime / 1e9

/**
 * A sky that stands still: the Sun at the middle, the planets in a row at round distances, the Moon beside the
 * Earth; each moon where the table has it around its planet on `picDay`, each asteroid where the table has it then,
 * unless a test moves one.
 */
internal class PicStill : TransitSky {
    val places: MutableMap<Orb, V> = mutableMapOf(
        Orb.SUN to V.zero, Orb.MERCURY to V(0.0, 0.4, 0.0) * Transit.au, Orb.VENUS to V(0.0, 0.7, 0.0) * Transit.au,
        Orb.EARTH to V(1.0, 0.0, 0.0) * Transit.au, Orb.MOON to V(1.0, 0.0, 0.0) * Transit.au + V(0.0, 384_400.0, 0.0),
        Orb.MARS to V(0.0, -1.5, 0.0) * Transit.au, Orb.JUPITER to V(0.0, 5.2, 0.0) * Transit.au, Orb.SATURN to V(0.0, -9.5, 0.0) * Transit.au,
        Orb.URANUS to V(0.0, 19.0, 0.0) * Transit.au, Orb.NEPTUNE to V(0.0, -30.0, 0.0) * Transit.au, Orb.PLUTO to V(0.0, 39.0, 0.0) * Transit.au,
    )
    val moons: MutableMap<Moon, V> = mutableMapOf()
    val minors: MutableMap<Minor, V> = mutableMapOf()
    override fun place(o: Orb, t: Double): V = places.getValue(o)
    override fun offset(m: Moon, t: Double): V = moons[m] ?: moonsAtRest[m.index]
    override fun place(m: Minor, t: Double): V = minors[m] ?: minorsAtRest[m.index]
    override fun moons(near: V, t: Double, range: Double): List<MoonFar> = everyMoon(near, t, range)
    override fun minors(near: V, t: Double, range: Double): List<MinorFar> = everyMinor(near, t, range)

    companion object {
        val moonsAtRest: List<V> by lazy { Moons.all.map { Moons.offset(it, picDay) } }
        val minorsAtRest: List<V> by lazy { Belt.minors.map { Belt.place(it, picDay) } }
    }
}

/** Reading a picture. */
internal object PicRead {
    /** Every corner of a path, circles as their four ends. */
    fun points(p: GPath): List<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        for (e in p.els) {
            when (e) {
                is PathEl.Move -> out.add(doubleArrayOf(e.x, e.y))
                is PathEl.Line -> out.add(doubleArrayOf(e.x, e.y))
                is PathEl.Curve -> out.add(doubleArrayOf(e.x, e.y))
                is PathEl.Circle -> { out.add(doubleArrayOf(e.x - e.r, e.y)); out.add(doubleArrayOf(e.x + e.r, e.y)); out.add(doubleArrayOf(e.x, e.y - e.r)); out.add(doubleArrayOf(e.x, e.y + e.r)) }
                PathEl.Close -> {}
            }
        }
        return out
    }

    /** A closed shape's area, from its corners. */
    fun area(p: List<DoubleArray>): Double {
        var a = 0.0
        for (i in p.indices) { val q = p[(i + 1) % p.size]; a += p[i][0] * q[1] - q[0] * p[i][1] }
        return abs(a) / 2
    }

    /** Every line of text in a picture. */
    fun texts(p: Pict): List<String> = p.flat.mapNotNull { (it as? DrawOp.Text)?.words?.text }

    /** How many separate shapes a picture fills. */
    fun subpaths(p: Pict): Int {
        var n = 0
        for (o in p.flat) {
            if (o !is DrawOp.FillPath) continue
            for (e in o.path.els) { if (e is PathEl.Move || e is PathEl.Circle) n += 1 }
        }
        return n
    }

    val proper: Set<String> by lazy { Body.all.mapNotNull { it.name }.toSet() }

    /** A craft `seconds` from going into a body at a speed, nose at its middle, coming in over the lit side. */
    fun approach(o: Orb, speed: Double, seconds: Double, sky: TransitSky): Flight {
        val f = Flight.over(picOrb(o), 1000.0, picDay, sky)
        val p = sky.place(o, picDay)
        val sun = (sky.place(Orb.SUN, picDay) - p).unit(); val pole = Transit.poles[o.ordinal]
        val from = (sun + pole * -0.35 + sun.cross(pole) * 0.45).unit()
        f.craft = Craft(picDay, p + from * (o.radius + speed * seconds), nose = -from, up = pole, speed = speed)
        f.status = Status.Flying
        return f
    }

    /** The frames a session looks at, by name. */
    fun frames(sky: TransitSky): List<Pair<String, Flight>> {
        val day = picDay
        val out = ArrayList<Pair<String, Flight>>()
        // a: holding 35,786 km over the Earth, on its lit side, the Moon in view
        val a = Flight.over(picOrb(Orb.EARTH), 35_786.0, day, sky)
        val e = sky.place(Orb.EARTH, day); val toMoon = (sky.place(Orb.MOON, day) - e).unit(); val toSun = (V.zero - e).unit()
        // a little round from behind the Earth as the Moon sees it, on whichever side is sunnier, so the two are
        // some twenty-five degrees apart; the nose between them
        val turn = listOf(-1.0, 1.0).map { (-toMoon).turned(Transit.north, it * 0.5) }.maxByOrNull { it.dot(toSun) }!!
        val off = turn * (Orb.EARTH.radius + 35_786)
        a.status = Status.Held(picOrb(Orb.EARTH), off)
        val moon = (sky.place(Orb.MOON, day) - (e + off)).unit()
        a.craft = Craft(day, e + off, nose = moon - turn, up = Transit.north, own = 1800.0)
        out.add("a-earth" to a)
        // b: cruising at the limit toward Jupiter, mid-flight
        val b = Flight.over(picOrb(Orb.EARTH), 35_786.0, day, sky)
        b.file(Plan(listOf(Leg.To(picOrb(Orb.JUPITER), 500_000.0))))
        b.advance(day + 5400, sky)
        out.add("b-cruise" to b)
        // c: 300,000 km over Jupiter on the way past
        val c = Flight.over(picOrb(Orb.JUPITER), 300_000.0, day, sky)
        val j = sky.place(Orb.JUPITER, day); val jsun = (V.zero - j).unit()
        val from = (jsun * 0.75 + jsun.cross(Transit.north) * 0.6 + Transit.north * 0.2).unit()
        c.craft = Craft(day, j + from * (Orb.JUPITER.radius + 300_000), nose = (-from).turned(Transit.north, 0.3), up = Transit.north, speed = Transit.topSpeed, own = 9000.0)
        c.status = Status.Flying
        c.plan = Plan(listOf(Leg.Past(picOrb(Orb.JUPITER), 300_000.0), Leg.To(picOrb(Orb.SATURN), 200_000.0)))
        out.add("c-jupiter" to c)
        // d: on a course into the Sun, ninety seconds out
        val d = Flight.over(picOrb(Orb.MERCURY), 5000.0, day, sky)
        val m = sky.place(Orb.MERCURY, day).unit()
        d.craft = Craft(day, m * (Orb.SUN.radius + Transit.topSpeed * 90), nose = -m, up = Transit.north, speed = Transit.topSpeed, own = 4000.0)
        d.status = Status.Flying
        d.plan = Plan(listOf(Leg.To(picOrb(Orb.VENUS), 20_000.0)))
        out.add("d-sun" to d)
        // e: near Saturn, pitched up fifteen degrees and banked thirty
        val s = Flight.over(picOrb(Orb.SATURN), 900_000.0, day, sky)
        val sat = sky.place(Orb.SATURN, day)
        val craft = Craft(day, V.zero, nose = V.heading((V.zero - sat).lonLat.lon + 150, 15.0), up = Transit.north, speed = Transit.topSpeed * 0.4, own = 30_000.0)
        craft.up = craft.up.turned(craft.nose, 30 * Math.PI / 180)
        craft.at = sat - craft.nose.turned(craft.up, 0.1) * 1_400_000.0
        s.craft = craft; s.status = Status.Flying
        s.plan = Plan(listOf(Leg.Past(picOrb(Orb.SATURN), 400_000.0)), cruise = 0.4)
        out.add("e-saturn" to s)
        return out
    }
}

/*
 * The flight's picture: the camera, what is seen and how big, the lit side, the look ahead, the display's figures,
 * and the picture itself, held on its own rules. With TRANSIT_FRAMES set to a folder, the frames a session looks at
 * are written there as SVG. From TransitPictureTests.swift.
 */
class TransitPictureTest {
    private val day = picDay
    private val jupiter = picOrb(Orb.JUPITER)

    private fun view(craft: Craft, fov: Double = 60.0): View = View(craft, picW, picH, fov)

    // ---- the camera

    @Test fun aBodyDeadAheadLandsAtTheCentre() {
        val sky = PicStill()
        val from = V(1.0, 0.0, 0.0) * Transit.au; val to = sky.places.getValue(Orb.JUPITER)
        for (speed in listOf(0.0, Transit.topSpeed)) {
            val s = view(Craft(0.0, from, nose = to - from, speed = speed)).sight(jupiter, sky)
            assertTrue(s.front)
            assertEquals(201.0, s.x, 1e-6)
            assertEquals(437.0, s.y, 1e-6)
            assertEquals((to - from).length, s.km, 1.0)
            assertEquals(Transit.lightTime((to - from).length), s.age, 1e-3)
        }
        // up the screen is the craft's roof, right its right wing
        val c = Craft(0.0, V.zero, nose = V(1.0, 0.0, 0.0))
        val v = view(c)
        assertTrue(v.spot(V(1.0, 0.0, 0.1)).y < 437)
        assertTrue(v.spot(V(1.0, -0.1, 0.0)).x > 201)
        // sixty degrees across the shorter side
        assertEquals(402.0, v.spot(V.heading(-30.0, 0.0)).x, 1e-6)
        assertEquals(402.0, view(c, fov = 90.0).spot(V.heading(-45.0, 0.0)).x, 1e-6)
    }

    @Test fun aberrationMovesABodyAbeamTowardTheNose() {
        // Jupiter straight off the left wing
        val sky = PicStill()
        val at = V(1.0, 0.0, 0.0) * Transit.au; val left = sky.places.getValue(Orb.JUPITER) - at
        val nose = left.cross(V(0.0, 0.0, 1.0))
        val rest = view(Craft(0.0, at, nose = nose)).sight(jupiter, sky)
        assertEquals(90.0, rest.off * 180 / Math.PI, 1e-6)
        assertFalse(rest.front, "abeam is in the window's own plane")
        val fast = view(Craft(0.0, at, nose = nose, speed = Transit.topSpeed)).sight(jupiter, sky)
        assertEquals(90 - 11.537, fast.off * 180 / Math.PI, 0.001)
        assertTrue(fast.front)
        assertTrue(fast.x < 201, "still to the left")
        assertEquals(Transit.doppler(fast.off, Transit.topSpeed), fast.doppler, 1e-12)
    }

    @Test fun theQuickTurnIsTheClocksOwn() {
        // the view's aberration without trigonometry against the clock's with
        val c = Craft(0.0, V.zero, nose = V.heading(40.0, 20.0), speed = Transit.topSpeed * 0.7)
        val v = view(c)
        var deg = 0.0
        while (deg <= 180) {
            val d = c.nose.turned(c.up, deg * Math.PI / 180)
            val s = v.seen(d)
            assertEquals(1.0, s.dir.length, 1e-12)
            assertEquals(Transit.aberrated(deg * Math.PI / 180, c.speed), s.dir.angle(c.nose), 1e-9)
            assertEquals(Transit.doppler(s.dir.angle(c.nose), c.speed), s.doppler, 1e-9)
            assertEquals(s.dir.angle(c.nose), v.spot(d).off, 1e-7)
            deg += 7.5
        }
        val still = view(Craft(0.0, V.zero))
        assertEquals(V(0.0, 1.0, 0.0), still.seen(V(0.0, 1.0, 0.0)).dir)
        assertEquals(1.0, still.seen(V(0.0, 1.0, 0.0)).doppler)
    }

    @Test fun apparentSizes() {
        val sky = PicStill()
        // the Sun from one astronomical unit: 0.533 degrees across
        val sun = view(Craft(0.0, V(1.0, 0.0, 0.0) * Transit.au, nose = V(-1.0, 0.0, 0.0))).sight(Body.sun, sky)
        val focal = 201 / tan(30 * Math.PI / 180)
        assertEquals(0.533, 2 * atan(sun.radius / focal) * 180 / Math.PI, 0.0005)
        assertEquals(1.619, sun.radius, 0.001)
        assertEquals(sun.radius, sun.drawn)
        // Jupiter from a million km: 8.02 degrees across
        val j = sky.places.getValue(Orb.JUPITER)
        val near = Craft(0.0, j - V(1_000_000.0, 0.0, 0.0), nose = V(1.0, 0.0, 0.0))
        val jup = view(near).sight(jupiter, sky)
        assertEquals(focal * tan(asin(69_911.0 / 1_000_000)), jup.radius, 1e-6)
        assertEquals(24.40, jup.radius, 0.01)
        // a narrower window makes it larger
        assertEquals(tan(30 * Math.PI / 180) / tan(15 * Math.PI / 180), view(near, fov = 30.0).sight(jupiter, sky).radius / jup.radius, 1e-9)
        // at the limit, what lies ahead is smaller by the Doppler factor there
        val fast = near.copy(); fast.speed = Transit.topSpeed
        assertEquals(focal * tan(asin(69_911.0 / 1_000_000) / sqrt(1.5)), view(fast).sight(jupiter, sky).radius, 1e-6)
        // from far off it is under the least dot, and drawn as one
        val far = view(Craft(0.0, V(1.0, 0.0, 0.0) * Transit.au, nose = j - V(1.0, 0.0, 0.0) * Transit.au)).sight(jupiter, sky)
        assertTrue(far.radius < 0.1)
        assertEquals(View.minDot, far.drawn)
        // the drawn limb agrees with the figure
        val globe = Globe(view(near), j, Orb.JUPITER.radius, Transit.north, V(1.0, 0.0, 0.0))
        val limb = PicRead.points(globe.disc()).map { sqrt((it[0] - 201) * (it[0] - 201) + (it[1] - 437) * (it[1] - 437)) }
        assertEquals(jup.radius, limb.max(), 1e-6)
        assertEquals(jup.radius, limb.min(), 1e-6)
    }

    // ---- the lit side

    @Test fun theLitSideFacesTheSun() {
        val sky = PicStill()
        val j = sky.places.getValue(Orb.JUPITER)
        // over Jupiter's north, looking down, the roof toward +x: the Sun (toward -y from Jupiter) is to the right
        val c = Craft(0.0, j + V(0.0, 0.0, 1_000_000.0), nose = V(0.0, 0.0, -1.0), up = V(1.0, 0.0, 0.0))
        val v = view(c); val s = v.sight(jupiter, sky)
        assertEquals(-1.0, s.sunward.y, 1e-6)
        assertEquals(0.0, s.sunAngle, 1e-6, "toward three o'clock")
        assertEquals(0.5, s.lit, 1e-6)
        // the night's shape lies on the side away from the Sun, and covers half the disc
        val globe = Globe(v, j, Orb.JUPITER.radius, Transit.north, V(1.0, 0.0, 0.0))
        val night = GPath()
        assertEquals(Globe.Cover.PART, globe.cap(-s.sunward, 90.0, night))
        val pts = PicRead.points(night)
        assertTrue(pts.maxOf { it[0] } <= s.x + 0.01)
        assertEquals(s.x - s.radius, pts.minOf { it[0] }, 0.5)
        assertEquals(Math.PI * s.radius * s.radius / 2, PicRead.area(pts), s.radius * s.radius * 0.06)
        // rolled a quarter turn, the Sun is down the screen
        val rolled = view(Craft(0.0, c.at, nose = c.nose, up = V(0.0, 1.0, 0.0))).sight(jupiter, sky)
        assertEquals(90.0, rolled.sunAngle, 1e-6)
        // between the Sun and Jupiter it is full; beyond Jupiter, new
        val sunSide = view(Craft(0.0, j - V(0.0, 1_000_000.0, 0.0), nose = V(0.0, 1.0, 0.0)))
        assertEquals(1.0, sunSide.sight(jupiter, sky).lit, 1e-9)
        val globeFull = Globe(sunSide, j, Orb.JUPITER.radius, Transit.north, V(1.0, 0.0, 0.0))
        assertEquals(Globe.Cover.NONE, globeFull.cap(V(0.0, 1.0, 0.0), 90.0, night), "no night in sight")
        val beyond = view(Craft(0.0, j + V(0.0, 1_000_000.0, 0.0), nose = V(0.0, -1.0, 0.0)))
        assertEquals(0.0, beyond.sight(jupiter, sky).lit, 1e-9)
        val globeNew = Globe(beyond, j, Orb.JUPITER.radius, Transit.north, V(1.0, 0.0, 0.0))
        assertEquals(Globe.Cover.ALL, globeNew.cap(V(0.0, 1.0, 0.0), 90.0, night), "all night")
        // the Sun itself is always lit
        assertEquals(1.0, beyond.sight(Body.sun, sky).lit)
    }

    // ---- the surface

    @Test fun featuresStayWhereTheyAreOnTheSurface() {
        // the same spot of Jupiter from two distances: the same direction on the body, nearer the middle of the
        // screen's disc by the same share
        val sky = PicStill(); val j = sky.places.getValue(Orb.JUPITER)
        val seen = ArrayList<Double>()
        for (km in listOf(2_000_000.0, 400_000.0)) {
            val v = view(Craft(0.0, j - V(km, 0.0, 0.0), nose = V(1.0, 0.0, 0.0)))
            val globe = Globe(v, j, Orb.JUPITER.radius, Transit.poles[Orb.JUPITER.ordinal], V(1.0, 0.0, 0.0))
            val spot = globe.dir(-22.0, 180.0)
            assertEquals(Globe(view(Craft(0.0, V.zero)), j, 1.0, Transit.poles[Orb.JUPITER.ordinal], V(1.0, 0.0, 0.0)).dir(-22.0, 180.0), spot)
            val p = globe.point(spot)
            seen.add((p.sy - 437) / globe.size)
        }
        assertTrue(seen[0] > 0.2, "south of the equator is down the screen")
        assertEquals(seen[0], seen[1], 0.08)
        // the fine detail is the cell's own: the same figures whenever asked
        val cell = Globe.Cell(3, 9, 200, 31)
        assertEquals(Globe.hash(7uL, cell, 2uL), Globe.hash(7uL, cell, 2uL))
        assertNotEquals(Globe.hash(7uL, cell, 2uL), Globe.hash(7uL, cell, 3uL))
        // the poles are the real ones: Uranus lies on its side, Jupiter stands nearly straight
        assertTrue(abs(Transit.poles[Orb.URANUS.ordinal].z) < 0.2)
        assertTrue(Transit.poles[Orb.JUPITER.ordinal].z > 0.99)
        assertEquals(cos(23.4392911 * Math.PI / 180), Transit.poles[Orb.EARTH.ordinal].z, 1e-9)
    }

    @Test fun theGroundComesUp() {
        val sky = Ephemeris()
        val o = Picture.Options(hud = false, stars = false)
        val shapes = ArrayList<Int>()
        for (seconds in listOf(5.0, 3.0, 2.0, 1.0, 0.5, 0.1)) {
            val f = PicRead.approach(Orb.JUPITER, Transit.topSpeed, seconds, sky)
            val hit = Transit.ahead(f, 10.0, sky)
            assertEquals(jupiter, hit?.body)
            assertEquals(seconds, hit?.seconds ?: -1.0, 0.01, "the seconds to cut the picture on")
            val p = Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
            val count = PicRead.subpaths(p)
            shapes.add(count)
            assertTrue(count < 3 * 2 * o.detail + 400, "$seconds s out: $count shapes")
            // from half a second in the disc is wider than the screen
            val s = view(f.craft).sight(jupiter, sky)
            if (seconds <= 0.5) assertTrue(s.radius > 201)
        }
        assertTrue(shapes.min() > 150, "something to see all the way in: $shapes")
        // gone in: the last frame is the surface and nothing else
        val f = PicRead.approach(Orb.JUPITER, Transit.topSpeed, 0.5, sky)
        f.advance(f.craft.t + 5, sky)
        assertEquals<Status>(Status.Crashed(jupiter), f.status)
        assertEquals(0.0, Transit.ahead(f, 10.0, sky)?.seconds)
        val v = view(f.craft)
        val s = v.sight(jupiter, sky)
        val globe = Globe(v, s.place, Orb.JUPITER.radius, Transit.north, V(1.0, 0.0, 0.0))
        val pts = PicRead.points(globe.disc())
        assertTrue(pts.minOf { it[0] } <= 0); assertTrue(pts.maxOf { it[0] } >= 402)
        assertTrue(pts.minOf { it[1] } <= 0); assertTrue(pts.maxOf { it[1] } >= 874)
        val last = Picture.draw(f, sky, picW, picH, f.craft.t + 3, options = o)
        assertFalse(last.ops.isEmpty())
        assertEquals(SVG.render(last), SVG.render(Picture.draw(f, sky, picW, picH, f.craft.t + 60, options = o)), "a crashed craft stays where it went in")
    }

    @Test fun aLimbCutByTheWindowStillCoversItsSide() {
        // low over the Moon, looking along the ground: the horizon crosses the screen and everything under it is Moon
        val sky = PicStill(); val m = sky.places.getValue(Orb.MOON)
        val c = Craft(0.0, m + V(0.0, 0.0, Orb.MOON.radius + 20), nose = V(1.0, 0.0, 0.0))
        val globe = Globe(view(c), m, Orb.MOON.radius, Transit.north, V(1.0, 0.0, 0.0))
        val pts = PicRead.points(globe.disc())
        assertTrue(pts.maxOf { it[1] } > 874 * 4, "carried well below the screen")
        val horizon = pts.minOf { it[1] }
        assertTrue(horizon > 437); assertTrue(horizon < 437 + 80, "the horizon dips a little under level")
        assertTrue(pts.minOf { it[0] } < 0); assertTrue(pts.maxOf { it[0] } > 402)
    }

    // ---- the look ahead

    @Test fun theLookAheadSeesTheSun() {
        val sky = PicStill()
        val c = Craft(0.0, V(-1.0, 0.0, 0.0) * Transit.au, nose = V(1.0, 0.0, 0.0), speed = Transit.topSpeed)
        val through = (Transit.au - Orb.SUN.radius) / Transit.topSpeed
        val hit = Transit.ahead(c, 3600.0, sky = sky)
        assertEquals(Body.sun, hit?.body)
        assertEquals(through, hit?.seconds ?: 0.0, 1e-6)
        assertNull(Transit.ahead(c, through - 1, sky = sky), "not yet within the look ahead")
        // a degree off misses it by two and a half million km
        c.nose = V.heading(1.0, 0.0)
        assertNull(Transit.ahead(c, 3600.0, sky = sky))
        // just inside the limb hits, just outside misses
        val limb = asin(Orb.SUN.radius / Transit.au) * 180 / Math.PI
        c.nose = V.heading(limb * 0.99, 0.0); assertEquals(Body.sun, Transit.ahead(c, 3600.0, sky = sky)?.body)
        c.nose = V.heading(limb * 1.01, 0.0); assertNull(Transit.ahead(c, 3600.0, sky = sky))
        // standing still, nothing is ahead; the nearer of two in a row comes first
        c.nose = V(1.0, 0.0, 0.0); c.speed = 0.0
        assertNull(Transit.ahead(c, 3600.0, sky = sky))
        val row = Craft(0.0, V(1.0, 0.0, 0.0) * Transit.au + V(0.0, -1_000_000.0, 0.0), nose = V(0.0, 1.0, 0.0), speed = 2000.0)
        assertEquals(picOrb(Orb.EARTH), Transit.ahead(row, 3600.0, sky = sky)?.body)
        assertEquals(picOrb(Orb.MOON), Transit.ahead(row, 3600.0, except = picOrb(Orb.EARTH), sky = sky)?.body)

        // the same as the flight finds it: the warning's seconds are the crash's
        val moved = PicStill(); moved.places[Orb.MARS] = V(-1.5, 0.0, 0.0) * Transit.au
        val f = Flight.over(picOrb(Orb.EARTH), 35_786.0, 0.0, moved)
        f.file(Plan(listOf(Leg.To(picOrb(Orb.MARS), 10_000.0))))
        f.advance(2000.0, moved)
        val end = f.fate(86_400.0, moved).lastOrNull()
        if (end !is Event.Crashed || end.body != Body.sun) fail("$end")
        assertEquals(end.t - f.craft.t, Transit.ahead(f, 3600.0, moved)?.seconds ?: 0.0, 0.5)
        // and the picture says so in the legend's words, only while it is true
        val o = Picture.Options(warn = 3600.0)
        assertTrue(PicRead.texts(Picture.draw(f, moved, picW, picH, f.craft.t, options = o)).any { it.startsWith("Sun ahead") })
        o.warn = 60.0
        assertFalse(PicRead.texts(Picture.draw(f, moved, picW, picH, f.craft.t, options = o)).any { it.contains("ahead") })
        // a held craft rides with its body
        val held = Flight.over(picOrb(Orb.EARTH), 400.0, 0.0, sky)
        assertNull(Transit.ahead(held, 3600.0, sky))
    }

    // ---- the figures

    @Test fun figures() {
        val l = Legends.draft
        val F = Figures
        assertEquals("0", F.grouped(0)); assertEquals("999", F.grouped(999)); assertEquals("1,000", F.grouped(1000))
        assertEquals("59,958", F.grouped(59_958)); assertEquals("1,234,567", F.grouped(1_234_567)); assertEquals("-1,234", F.grouped(-1234))
        assertEquals("0.200", F.partOfLight(Transit.topSpeed)); assertEquals("0.000", F.partOfLight(0.0))
        assertEquals("0.007", F.partOfLight(2000.0))
        // the range changes unit where the figure would get long
        assertEquals("0 km", F.rangeLine(0.0, l)); assertEquals("0 km", F.rangeLine(-5.0, l))
        assertEquals("742 km", F.rangeLine(742.4, l)); assertEquals("9,999 km", F.rangeLine(9_999.0, l))
        assertEquals("10.0 thousand km", F.rangeLine(10_000.0, l)); assertEquals("35.8 thousand km", F.rangeLine(35_786.0, l))
        assertEquals("384 thousand km", F.rangeLine(384_400.0, l)); assertEquals("999 thousand km", F.rangeLine(999_499.0, l))
        assertEquals("1.00 million km", F.rangeLine(999_500.0, l)); assertEquals("12.3 million km", F.rangeLine(12_345_678.0, l))
        assertEquals("0.100 AU", F.rangeLine(Transit.au / 10, l)); assertEquals("1.000 AU", F.rangeLine(Transit.au, l))
        assertEquals("5.200 AU", F.rangeLine(5.2 * Transit.au, l)); assertEquals("30.07 AU", F.rangeLine(30.07 * Transit.au, l))
        assertEquals("thousand km", F.range(35_786.0, l).unit); assertEquals("35.8", F.range(35_786.0, l).figure)
        // a span in its two largest units
        assertEquals("0.0 s", F.span(0.0, l)); assertEquals("1.3 s", F.span(1.28, l)); assertEquals("10 s", F.span(9.96, l))
        assertEquals("42 s", F.span(42.4, l)); assertEquals("1 min 00 s", F.span(59.6, l)); assertEquals("8 min 19 s", F.span(499.0, l))
        assertEquals("4 h 09 min", F.span(4.0 * 3600 + 9 * 60 + 10, l)); assertEquals("1 h 00 min", F.span(3599.6, l))
        assertEquals("2 d 03 h", F.span(2.0 * 86_400 + 3 * 3600, l)); assertEquals("0.0 s", F.span(-3.0, l))
        // the clocks
        assertEquals("00:00:00", F.clock(day)); assertEquals("04:09:07", F.clock(day + 4 * 3600 + 9 * 60 + 7.9))
        assertEquals("23:59:59", F.clock(day - 1))
        assertEquals("00:00:00", F.elapsed(0.0, l)); assertEquals("01:02:03", F.elapsed(3723.9, l))
        assertEquals("1 d 00:01:01", F.elapsed(86_400.0 + 61, l))
        assertEquals("000", F.heading(0.0)); assertEquals("082", F.heading(82.4)); assertEquals("000", F.heading(359.6)); assertEquals("350", F.heading(-10.0))
        // time to go: cruising, and the brake at the end of a leg that stops
        assertEquals(100.0, F.toGo(Transit.topSpeed * 100, Transit.topSpeed, false), 1e-9)
        assertEquals(100 + 18.75, F.toGo(Transit.topSpeed * 100, Transit.topSpeed, true), 1e-9)
        assertEquals(0.0, F.toGo(0.0, Transit.topSpeed, true))
        assertEquals(37.5, F.toGo(Transit.topSpeed * 18.75, Transit.topSpeed, true), 1e-9)
    }

    @Test fun everyWordOnTheDisplayIsALegend() {
        // legends with no letters in them: then no letter may reach the screen
        val l = Legends.draft.copy(
            names = Orb.entries.associateWith { "#${it.ordinal}" },
            c = "%1", kmPerSecond = "%2", km = "%3", thousandKm = "%4", millionKm = "%5", au = "%6",
            seconds = "%7", minutes = "%8", hours = "%9", days = "%10", ago = "%11", toGo = "%12",
            ahead = "%13", system = "%14", own = "%15", behind = "%16",
        )
        val sky = Ephemeris()
        for ((name, f) in PicRead.frames(sky)) {
            val o = Picture.Options(began = day - 5000, warn = 600.0)
            val texts = PicRead.texts(Picture.draw(f, sky, picW, picH, f.craft.t, l, o))
            assertTrue(texts.size > 8, name)
            // a moon's or an asteroid's proper name is the table's data, not a word of the app's
            for (t in texts) { if (t !in PicRead.proper) assertFalse(t.any { it.isLetter() }, "$name: \"$t\" has words of its own") }
        }
    }

    // ---- the picture

    @Test fun theCraftIsCarriedOnFromItsLastStep() {
        val sky = Ephemeris()
        val f = Flight.over(picOrb(Orb.EARTH), 35_786.0, day, sky)
        // holding: it follows the Earth
        val held = Picture.craft(f, day + 5, sky)
        assertEquals(35_786.0, (held.at - sky.place(Orb.EARTH, day + 5)).length - Orb.EARTH.radius, 1e-3)
        assertEquals(day + 5, held.t); assertEquals(5.0, held.own)
        // flying: along its nose at its speed, its own clock slower
        f.file(Plan(listOf(Leg.To(picOrb(Orb.MARS), 10_000.0))))
        f.advance(day + 600, sky)
        val c = Picture.craft(f, f.craft.t + 0.5, sky)
        assertEquals(Transit.topSpeed * 0.5, (c.at - f.craft.at).length, 1e-3)
        assertEquals(1.0, (c.at - f.craft.at).unit().dot(f.craft.nose), 1e-9)
        assertEquals(0.5 * sqrt(0.96), c.own - f.craft.own, 1e-9)
        // never back, never more than a step's worth on
        assertEquals(f.craft, Picture.craft(f, f.craft.t - 100, sky))
        assertEquals(f.craft.t + 10, Picture.craft(f, f.craft.t + 1e6, sky).t)
    }

    @Test fun thePictureIsTheSameForTheSameMoment() {
        val sky = Ephemeris()
        for ((name, f) in PicRead.frames(sky)) {
            for (size in listOf(picW to picH, 874.0 to 402.0)) {
                val a = Picture.draw(f, sky, size.first, size.second, f.craft.t + 0.004)
                val b = Picture.draw(f, sky, size.first, size.second, f.craft.t + 0.004)
                assertEquals(a.ops, b.ops, name)
                assertEquals(SVG.render(a), SVG.render(b), name)
                assertEquals(size.first, a.w); assertEquals(size.second, a.h)
                // nothing drawn is off the rails
                for (p in a.flat) { if (p is DrawOp.FillPath) { for (q in PicRead.points(p.path)) assertTrue(q[0].isFinite() && q[1].isFinite(), name) } }
            }
        }
        // the sky is the glass's own galaxy and the catalog's stars, crowded toward the nose at speed
        assertEquals(Stars.galaxy.size, Stars.band.size)
        assertEquals(Stars.tableCount, Stars.catalog.count)
        val o = Picture.Options(hud = false)
        val f = Flight.over(picOrb(Orb.PLUTO), 5e6, day, sky)
        f.status = Status.Flying
        val slow = PicRead.subpaths(Picture.draw(f, sky, picW, picH, day, options = o))
        f.craft.speed = Transit.topSpeed
        val fast = PicRead.subpaths(Picture.draw(f, sky, picW, picH, day, options = o))
        assertTrue(fast > slow, "more of the sky is in the window at speed")
        // in the glass's accent alone when asked
        o.tinted = false; o.stars = false
        val plain = Picture.draw(PicRead.frames(sky)[2].second, sky, picW, picH, day, options = o)
        for (p in plain.flat) {
            val fill = (p as? DrawOp.FillPath)?.fill as? Fill.Solid ?: continue
            val c = fill.color
            if (c.r > 0.2) assertTrue(c.r + 1e-9 >= c.b, "warm or neutral, never blue")
        }
    }

    @Test fun drawingAFrameIsQuickEnough() {
        // a budget for a slow machine, not the phone's: the frame time on a phone is measured there. Timed on this
        // thread's own CPU clock.
        val sky = Ephemeris()
        val o = Picture.Options(began = day)
        val f = Flight.over(picOrb(Orb.EARTH), 35_786.0, day, sky)
        f.file(Plan(listOf(Leg.To(picOrb(Orb.JUPITER), 500_000.0))))
        f.advance(day + 3000, sky)
        Picture.draw(f, sky, picW, picH, f.craft.t, options = o)   // the tables, once
        var c0 = picThreadCPU()
        var ops = 0
        for (i in 0 until 200) ops += Picture.draw(f, sky, picW, picH, f.craft.t + i.toDouble() / 120, options = o).ops.size
        val cruise = (picThreadCPU() - c0) / 200
        // the last five seconds into Jupiter and into the Moon: the most there is to draw
        var worst = 0.0; var close = 0.0; var n = 0
        for ((orb, speed) in listOf(Orb.JUPITER to Transit.topSpeed, Orb.MOON to 2000.0)) {
            for (k in 0 until 50) {
                val g = PicRead.approach(orb, speed, 5 * 0.9.pow(k.toDouble()), sky)
                c0 = picThreadCPU()
                ops += Picture.draw(g, sky, picW, picH, g.craft.t, options = o).ops.size
                val cost = picThreadCPU() - c0
                worst = max(worst, cost); close += cost; n += 1
            }
        }
        println("Picture: %.2f ms a frame cruising, %.2f ms on the way in (worst %.2f ms), %d ops in all".format(cruise * 1000, close / n * 1000, worst * 1000, ops))
        assertTrue(cruise < 0.02, "cruise $cruise")
        assertTrue(close / n < 0.04, "close ${close / n}")
        assertTrue(worst < 0.12, "worst $worst")
    }

    // ---- the frames

    @Test fun writeTheFramesWhenAsked() {
        val dir = System.getenv("TRANSIT_FRAMES")
        if (dir.isNullOrEmpty()) return
        File(dir).mkdirs()
        val sky = Ephemeris()
        fun write(name: String, f: Flight, portrait: Boolean, warn: Double = 120.0) {
            val o = Picture.Options(began = f.craft.t - f.craft.own / sqrt(0.96), warn = warn)
            if (portrait) { o.top = 62.0; o.bottom = 34.0 } else { o.left = 62.0; o.right = 62.0; o.bottom = 21.0 }
            val p = if (portrait) Picture.draw(f, sky, picW, picH, f.craft.t, options = o) else Picture.draw(f, sky, 874.0, 402.0, f.craft.t, options = o)
            File("$dir/$name-${if (portrait) "portrait" else "landscape"}.svg").writeText(SVG.render(p))
        }
        for ((name, f) in PicRead.frames(sky)) { write(name, f, true); write(name, f, false) }
        for ((i, seconds) in listOf(5.0, 3.0, 2.0, 1.0, 0.5, 0.1).withIndex()) {
            write("f-jupiter-${i + 1}", PicRead.approach(Orb.JUPITER, Transit.topSpeed, seconds, sky), true, warn = 10.0)
            write("g-moon-${i + 1}", PicRead.approach(Orb.MOON, 2000.0, seconds, sky), true, warn = 10.0)
        }
    }
}
