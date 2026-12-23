package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.Fill
import com.rossgoodwin.glass.core.draw.PathEl
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.SVG
import java.io.File
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.*

/*
 * The moons, the charted asteroids, the rings and the belt's dust in the view ahead. With TRANSIT_FRAMES set to a
 * folder, the frames a session looks at are written there. From TransitSmallTests.swift; its four tests of what a
 * craft that ends in a body reads back belong with that port and are not here.
 */
class TransitSmallTest {
    private val day = picDay
    private fun body(name: String): Body = Body.named(name)!!

    /** A craft at rest at a place, looking at another. */
    private fun looking(from: V, at: V, up: V = V(0.0, 0.0, 1.0), sky: TransitSky, to: Body? = null): Flight {
        val f = Flight.over(picOrb(Orb.EARTH), 35_786.0, day, sky)
        val nose = (at - from).unit()
        f.craft = Craft(day, from, nose = nose, up = (up - nose * up.dot(nose)).unit(V(1.0, 0.0, 0.0)), speed = 0.0)
        f.status = Status.Flying; f.leaving = null
        f.file(Plan(if (to != null) listOf(Leg.To(to, 1_000.0)) else listOf(Leg.Steer(nose.lonLat.lon, nose.lonLat.lat, 1.0))))
        return f
    }

    // ---- faces

    @Test fun everyPlaceHasAFace() {
        assertEquals(Moons.all.size, SmallFaces.moonFaces.size)
        assertEquals(Belt.minors.size, SmallFaces.minorFaces.size)
        for (o in Orb.entries) assertEquals((o.ordinal + 1).toULong() * 0x2545_F491_4F6C_DD1DuL, Transit.seed(picOrb(o)), "an Orb's detail is where it was")
        assertEquals(Body.all.size, Body.all.map { Transit.seed(it) }.toSet().size)
        // the ones anyone would know: Io yellow, Europa pale, Titan orange behind haze, Enceladus white, Triton pink,
        // Ceres dark, Vesta lighter
        fun base(n: String): RGBA = Transit.face(body(n)).base
        assertTrue(base("io").r - base("io").b > 0.3)
        assertTrue(base("europa").b > 0.7)
        assertTrue(base("titan").r - base("titan").b > 0.4); assertTrue(Transit.face(body("titan")).soft)
        assertTrue(base("enceladus").b > 0.9)
        assertTrue(base("triton").r > base("triton").b + 0.1)
        assertTrue(base("ceres").r < base("vesta").r)
        assertFalse(Transit.face(body("iapetus")).patches.isEmpty(), "Iapetus has its dark half")
        // each pole is one long, and a moon's is its orbit's
        for (b in Body.all) assertEquals(1.0, Transit.pole(b).length, 1e-9, b.key)
    }

    @Test fun theRingsDrawnAreTheRingsFlownThrough() {
        // the pole a ringed planet is drawn about is the ring module's, and Saturn's own pole was within a
        // thousandth of a degree of it already
        for (o in listOf(Orb.SATURN, Orb.URANUS)) {
            val rings = Rings.of(o)!!
            assertEquals(rings.pole, Transit.pole(picOrb(o)))
            val between = acos(min(1.0, Transit.poles[o.ordinal].dot(rings.pole))) * 180 / Math.PI
            assertTrue(between < 0.05, "$o: $between degrees")
            val face = Transit.faces[o.ordinal]
            assertFalse(face.rings.isEmpty())
            // every ring drawn lies inside a band of the module, edge for edge at the ends
            for (r in face.rings) {
                assertNotNull(rings.band((r.inner + r.outer) / 2), "$o ${r.inner}")
                assertTrue(rings.bands.any { it.inner <= r.inner && it.outer >= r.outer } || o == Orb.SATURN, "$o ${r.inner}...${r.outer}")
            }
        }
        val saturn = Transit.faces[Orb.SATURN.ordinal].rings; val module = Rings.saturn
        assertEquals(module.bands.first { it.key == "saturn.c" }.inner, saturn.first().inner)
        assertEquals(module.bands.first { it.key == "saturn.f" }.outer, saturn.last().outer)
        // no band drawn where the module has a gap wide enough to see, and nothing overlapping
        for ((a, b) in saturn.zip(saturn.drop(1))) assertTrue(a.outer <= b.inner)
        val epsilon = Transit.faces[Orb.URANUS.ordinal].rings[0]
        assertEquals(51_149.0, (epsilon.inner + epsilon.outer) / 2, 30.0)
    }

    // ---- in the window

    @Test fun aMoonIsDrawnWhereItIsAndNamed() {
        val sky = Ephemeris()
        val titan = body("titan"); val there = Transit.place(titan, day, sky)
        // from 300,000 km sunward of Titan, off to the side of Saturn
        val from = there + ((sky.place(Orb.SUN, day) - there).unit() + V(0.0, 0.0, 0.4)).unit() * 300_000.0
        val f = looking(from, there, sky = sky, to = titan)
        val o = Picture.Options(began = day)
        val p = Picture.draw(f, sky, picW, picH, day, options = o)
        val texts = PicRead.texts(p)
        assertTrue(texts.contains("Titan"), "$texts")
        // its disc is in the middle of the window, the size its distance makes it, and orange
        val view = View(f.craft, picW, picH)
        val s = view.sight(titan, sky)
        assertEquals(201.0, s.x, 2.0); assertEquals(437.0, s.y, 2.0)
        assertEquals(view.focal * titan.radius / 300_000 / sqrt(1 - (titan.radius / 300_000).pow(2)), s.radius, 0.6)
        var orange = 0
        for (op in p.flat) {
            if (op !is DrawOp.FillPath) continue
            val c = (op.fill as? Fill.Solid)?.color ?: continue
            if (c.r > c.b + 0.25 && c.r > 0.5 && PicRead.points(op.path).any { abs(it[0] - 201) < s.radius && abs(it[1] - 437) < s.radius }) orange += 1
        }
        assertTrue(orange > 0)
        // the sights hold the moons near enough to show and the flight's own, and none of the far ones
        val sights = view.sights(sky, listOf(body("ceres")))
        assertTrue(sights.any { it.body == titan }); assertTrue(sights.any { it.body == body("ceres") })
        assertFalse(sights.any { it.body == body("io") }, "Io is a point from Saturn, and not drawn")
        assertEquals(11, sights.count { it.body.orb != null })
    }

    @Test fun noNameIsWrittenThroughANearerBody() {
        // the Sun straight behind the Earth: its name and its ring are not drawn on the Earth
        val sky = PicStill()
        val earth = sky.places.getValue(Orb.EARTH); val out = earth.unit()
        val f = looking(earth + out * 60_000.0, earth, sky = sky)
        val view = View(f.craft, picW, picH)
        val sights = view.sights(sky)
        val sun = sights.first { it.body == Body.sun }; val e = sights.first { it.body == picOrb(Orb.EARTH) }
        assertTrue(sun.front); assertTrue(abs(sun.x - e.x) < 1)
        assertTrue(View.hidden(sun, sights)); assertFalse(View.hidden(e, sights))
        val o = Picture.Options(began = day)
        val l = Legends.draft
        var texts = PicRead.texts(Picture.draw(f, sky, picW, picH, f.craft.t, l, o))
        assertFalse(texts.contains(l.name(Body.sun)), "$texts")
        // step aside until the Sun clears the Earth's limb: its name comes back
        val side = out.cross(V(0.0, 0.0, 1.0)).unit()
        val g = looking(earth + out * 60_000.0 + side * 30_000.0, earth + out * 60_000.0 + side * 30_000.0 - out, sky = sky)
        val v2 = View(g.craft, picW, picH)
        assertFalse(View.hidden(v2.sight(Body.sun, sky), v2.sights(sky)))
        texts = PicRead.texts(Picture.draw(g, sky, picW, picH, g.craft.t, l, o))
        assertTrue(texts.contains(l.name(Body.sun)), "$texts")
        // a far body hides nothing nearer
        assertFalse(View.hidden(e, listOf(sun, e)))
    }

    @Test fun onlyAFewSmallBodiesAreNamedAtOnce() {
        // in the middle of the belt, looking along it: asteroids all round, and no more than the leg's own and the
        // nearest few are named
        val sky = Ephemeris()
        val ceres = body("ceres"); val there = Transit.place(ceres, day, sky)
        val from = there * 0.97 + V(0.0, 0.0, 3_000_000.0)
        val f = looking(from, there, sky = sky, to = ceres)
        val o = Picture.Options(began = day, dust = PictureDust(day))
        val texts = PicRead.texts(Picture.draw(f, sky, picW, picH, day, options = o))
        val names = texts.filter { it in PicRead.proper }
        assertTrue(names.contains("Ceres"), "$names")
        // the leg's own name is in the readouts too
        assertTrue(names.toSet().size <= 1 + smallNames, "$names")
    }

    @Test fun theDust() {
        val dust = PictureDust(day)
        assertEquals(Belt.dust.count, dust.count)
        val hs = (0 until dust.count).map { Belt.dust.h(it) }
        println("Small: dust H from ${hs.min()} to ${hs.max()}, median ${hs.sorted()[hs.size / 2]}")
        // due again after ten minutes outside the belt, after one inside it
        val inside = V(2.7 * Transit.au, 0.0, 0.0); val outside = V(1 * Transit.au, 0.0, 0.0)
        assertTrue(Belt.inZone(inside)); assertFalse(Belt.inZone(outside))
        assertFalse(dust.stale(day + 59, inside)); assertTrue(dust.stale(day + 60, inside))
        assertFalse(dust.stale(day + 599, outside)); assertTrue(dust.stale(day + 600, outside))
        assertTrue(dust.stale(day - 700, outside))
        // from over the Sun's pole at 3 au the whole belt is below: hundreds of points, every one on the screen, and
        // none without the dust handed in
        val sky = Ephemeris()
        val f = looking(V(0.0, 0.0, 3 * Transit.au), V.zero, up = V(0.0, 1.0, 0.0), sky = sky)
        val o = Picture.Options(began = day, stars = false)
        val bare = Picture.draw(f, sky, picW, picH, day, options = o)
        o.dust = dust
        val dusty = Picture.draw(f, sky, picW, picH, day, options = o)
        fun dots(p: Pict): List<DoubleArray> = p.flat.flatMap { op ->
            if (op !is DrawOp.FillPath) emptyList()
            else op.path.els.mapNotNull { e -> if (e is PathEl.Circle && e.r < 1) doubleArrayOf(e.x, e.y, e.r) else null }
        }
        val n = dots(dusty).size - dots(bare).size
        assertTrue(n > 300); assertTrue(n <= dustCap)
        for (d in dots(dusty)) assertTrue(d[0] > -2 && d[0] < picW + 2 && d[1] > -2 && d[1] < picH + 2)
        // a ring of them round the Sun: few within the belt's inner edge on the screen
        val view = View(f.craft, picW, picH)
        val inner = view.focal * Belt.inner / (3 * Transit.au)
        val middle = dots(dusty).count { (it[0] - 201).pow(2) + (it[1] - 437).pow(2) < inner * inner * 0.7 } - dots(bare).size
        assertTrue(middle.toDouble() < n.toDouble() * 0.05)
        // the same picture every time, and the same at any moment until the dust is made again
        assertEquals(dusty.flat, Picture.draw(f, sky, picW, picH, day, options = o).flat)
        // behind the craft: none
        val away = looking(V(0.0, 0.0, 3 * Transit.au), V(0.0, 0.0, 6 * Transit.au), up = V(0.0, 1.0, 0.0), sky = sky)
        assertEquals(dots(bare).size - dots(bare).size, dots(Picture.draw(away, sky, picW, picH, day, options = o)).size)
    }

    @Test fun theDustCostsLittle() {
        // the cruise frame of the picture's timing, with the dust and without, and making the dust itself
        val sky = Ephemeris()
        val o = Picture.Options(began = day)
        val f = Flight.over(picOrb(Orb.EARTH), 35_786.0, day, sky)
        f.file(Plan(listOf(Leg.To(picOrb(Orb.JUPITER), 500_000.0))))
        f.advance(day + 3000, sky)
        fun time(): Double {
            Picture.draw(f, sky, picW, picH, f.craft.t, options = o)
            val c0 = picThreadCPU()
            for (i in 0 until 200) Picture.draw(f, sky, picW, picH, f.craft.t + i.toDouble() / 120, options = o)
            return (picThreadCPU() - c0) / 200
        }
        val without = time()
        var c0 = picThreadCPU()
        o.dust = PictureDust(f.craft.t)
        val making = picThreadCPU() - c0
        val with = time()
        // and in the thick of it, mid-belt, looking along the belt
        val g = f.copy()
        g.craft.at = V(2.7 * Transit.au, 0.0, 0.0); g.craft.nose = V(0.0, 1.0, 0.0); g.craft.up = V(0.0, 0.0, 1.0)
        Picture.draw(g, sky, picW, picH, g.craft.t, options = o)
        c0 = picThreadCPU()
        for (i in 0 until 200) Picture.draw(g, sky, picW, picH, g.craft.t + i.toDouble() / 120, options = o)
        val thick = (picThreadCPU() - c0) / 200
        println("Small: a cruise frame %.2f ms without the dust, %.2f ms with it, %.2f ms in the belt; making the dust %.2f ms".format(without * 1000, with * 1000, thick * 1000, making * 1000))
        assertTrue(with < 0.002 * 4, "four times 2 ms, for a slow machine: $with")
        assertTrue(thick < 0.02, "$thick")
    }

    // ---- frames to look at

    @Test fun writeTheFramesWhenAsked() {
        val dir = System.getenv("TRANSIT_FRAMES")
        if (dir.isNullOrEmpty()) return
        File(dir).mkdirs()
        val sky = Ephemeris(); val t = day
        val dust = PictureDust(t)
        fun write(name: String, f: Flight, portrait: Boolean = true) {
            val o = Picture.Options(began = t - 4000, warn = 120.0, dust = dust)
            if (portrait) { o.top = 62.0; o.bottom = 34.0 } else { o.left = 62.0; o.right = 62.0; o.bottom = 21.0 }
            val p = if (portrait) Picture.draw(f, sky, picW, picH, f.craft.t, options = o) else Picture.draw(f, sky, 874.0, 402.0, f.craft.t, options = o)
            File("$dir/$name-${if (portrait) "portrait" else "landscape"}.svg").writeText(SVG.render(p))
        }
        fun sunward(p: V): V = (sky.place(Orb.SUN, t) - p).unit()
        // Saturn, its rings and its moons from 2 million km, from 20 degrees over the ring plane on the lit side
        val saturn = sky.place(Orb.SATURN, t); val pole = Rings.saturn.pole
        var out = sunward(saturn); out = (out - pole * out.dot(pole)).unit()
        val lit = if (pole.dot(sunward(saturn)) >= 0) 1.0 else -1.0
        for (portrait in listOf(true, false)) {
            write("m-saturn-2Mkm", looking(saturn + (out.turned(pole, 0.5) * cos(0.35) + pole * lit * sin(0.35)) * 2_000_000.0, saturn, up = pole, sky = sky, to = body("titan")), portrait)
            // Jupiter and the four Galileans from 4 million km, a little over their plane
            val jupiter = sky.place(Orb.JUPITER, t); val jp = Transit.pole(picOrb(Orb.JUPITER))
            var jo = sunward(jupiter); jo = (jo - jp * jo.dot(jp)).unit()
            write("n-jupiter-galileans", looking(jupiter + (jo.turned(jp, 0.4) * cos(0.12) + jp * sin(0.12)) * 4_500_000.0, jupiter, up = jp, sky = sky, to = body("io")), portrait)
        }
        // the way in to Titan: 200,000, 40,000 and 9,000 km
        val titan = body("titan"); val tp = Transit.place(titan, t, sky)
        for ((i, km) in listOf(200_000.0, 40_000.0, 9_000.0).withIndex()) {
            write("o-titan-${i + 1}", looking(tp + (sunward(tp).turned(pole, 0.7)) * km, tp, up = pole, sky = sky, to = titan))
        }
        // Ceres close, and Vesta, Io, Europa, Iapetus, Triton and Enceladus each from three radii up
        for (name in listOf("ceres", "vesta", "io", "europa", "iapetus", "triton", "enceladus", "ganymede", "charon")) {
            val b = body(name); val p = Transit.place(b, t, sky); val up = Transit.pole(b)
            write("p-$name", looking(p + sunward(p).turned(up, 0.6) * (b.radius * 4.2), p, up = up, sky = sky, to = b))
        }
        // across the belt from 3 au over the Sun, and from inside it looking along it
        write("q-belt-from-above", looking(V(0.0, 0.0, 3 * Transit.au), V.zero, up = V(0.0, 1.0, 0.0), sky = sky))
        write("q-belt-from-above", looking(V(0.0, 0.0, 3 * Transit.au), V.zero, up = V(0.0, 1.0, 0.0), sky = sky), portrait = false)
        val ceres = Transit.place(body("ceres"), t, sky)
        write("q-belt-inside", looking(ceres * 0.9 + V(0.0, 0.0, 0.05 * Transit.au), ceres, sky = sky, to = body("ceres")))
        // Uranus and its epsilon ring
        val uranus = sky.place(Orb.URANUS, t); val upole = Rings.uranus.pole
        write("r-uranus", looking(uranus + (sunward(uranus) + upole * 0.5).unit() * 400_000.0, uranus, up = upole, sky = sky, to = picOrb(Orb.URANUS)))
        // the Sun behind the Earth: no name through the disc
        val earth = sky.place(Orb.EARTH, t)
        write("s-sun-behind-earth", looking(earth - sunward(earth).turned(V(0.0, 0.0, 1.0), 0.05) * 80_000.0, earth, sky = sky, to = Body.sun))
    }
}
