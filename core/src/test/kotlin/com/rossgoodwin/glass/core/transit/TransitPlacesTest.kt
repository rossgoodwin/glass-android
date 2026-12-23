package com.rossgoodwin.glass.core.transit

import kotlin.math.min
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * A place is a Body (an Orb, a moon of the table, a charted asteroid), and the flight speaks it throughout: how one
 * is kept, how the craft is flown to one, past one and away from one, what it can hit, and what the rings do to it.
 * From TransitPlacesTests.swift.
 */
class TransitPlacesTest {
    private val day = testDay
    private val titan = testBody("titan")
    private val io = testBody("io")
    private val mimas = testBody("mimas")
    private val ceres = testBody("ceres")
    private val vesta = testBody("vesta")

    // The type

    @Test fun everyPlaceHasAKeyOfItsOwn() {
        assertEquals(11 + 24 + 202, Body.all.size)
        assertEquals(Body.all.size, Body.all.map { it.key }.toSet().size)
        assertEquals("jupiter", Body.jupiter.key); assertEquals("moon.io", io.key); assertEquals("minor.1", ceres.key)
        assertEquals(Body.orb(Orb.MOON), Body.moon, "the Moon is the Earth's, an Orb as it always was")
        assertNull(Body.earth.name); assertEquals("Titan", titan.name); assertEquals("Ceres", ceres.name)
        assertNull(Body.sun.parent); assertEquals(Body.sun, Body.earth.parent); assertEquals(Body.earth, Body.moon.parent)
        assertEquals(Body.saturn, titan.parent); assertEquals(Body.sun, ceres.parent)
        assertEquals(Orb.SATURN, titan.planet); assertNull(ceres.planet); assertNull(Body.mars.planet)
        assertEquals(2574.76, titan.radius, 1.0); assertEquals(469.7, ceres.radius, 1.0)
        assertEquals(Orb.SATURN.radius, Body.saturn.radius)
        // by name, whatever the capitals; a name two bodies share is the moon's
        assertEquals(Body.earth, Body.named("Earth")); assertEquals(titan, Body.named("TITAN")); assertEquals(vesta, Body.named("vesta"))
        assertEquals(Body.satellite(testMoon("Europa")), Body.named("europa"))
        assertNull(Body.named("vulcan"))
        // where each is: an Orb where the sky has it, a moon beside its planet, an asteroid where the belt has it
        val sky = Ephemeris(); val t = day
        assertEquals(sky.place(Orb.MARS, t), Transit.place(Body.mars, t, sky))
        assertEquals(Moons.place(testMoon("Titan"), t, sky), Transit.place(titan, t, sky))
        assertEquals(Belt.quick(Minor.ofNumber(1)!!, t), Transit.place(ceres, t, sky))
        assertEquals(17.3, (Transit.drift(io, t, sky) - sky.drift(Orb.JUPITER, t)).length, 0.2, "Io goes round at 17 km/s")
        assertEquals(17.9, Transit.drift(ceres, t, sky).length, 1.5)
        val seen = Transit.seen(titan, sky.place(Orb.EARTH, t), t, sky)
        assertEquals((seen.place - sky.place(Orb.EARTH, t)).length / Transit.c, seen.age, 1e-6)
    }

    @Test fun aPlaceIsKeptSmallAndTheOldShapeStillReads() {
        fun json(bodies: List<Body>): String = Kept.write(bodies.map { it.kept() })
        fun bodies(text: String): List<Body> = Kept.list(Kept.read(text)).map { Kept.body(it) }
        // an Orb is its bare number, as it was when a bare Orb stood here; a moon its NAIF code; an asteroid its number
        assertEquals("[6]", json(listOf(Body.jupiter)))
        assertEquals("[{\"moon\":606}]", json(listOf(titan)))
        assertEquals("[{\"minor\":1}]", json(listOf(ceres)))
        for (b in Body.all) assertEquals(listOf(b), bodies(json(listOf(b))))
        assertFailsWith<Kept.Bad> { bodies("[11]") }
        assertFailsWith<Kept.Bad> { bodies("[{\"moon\":999}]") }
        // The Swift holds this against a leg whose place is a bare Orb; here that leg's text is written out.
        assertEquals("{\"to\":{\"_0\":5,\"hold\":5}}", Kept.write(Leg.To(Body.mars, 5.0).kept()), "a leg to an Orb is written as it was")

        // Four flights as an earlier iOS build wrote them (captured from it on 2026-12-14): under way on a plan of
        // all three kinds of leg; the same flown out; crashed into the Sun; and holding over the Sun.
        val flying = Flight.fromJson(testFixture("kept_flying.json"))
        assertEquals(Status.Flying, flying.status)
        assertEquals(listOf(Leg.Past(Body.mercury, 5000.0), Leg.To(Body.venus, 400.0), Leg.Steer(10.0, 5.0, 60.0)), flying.plan.legs)
        assertEquals(Body.earth, flying.filed.over); assertEquals(listOf<Event>(Event.Left(Body.earth, 1000.0)), flying.log)
        assertEquals(0.0, flying.worn, "a flight kept before the rings were felt has swept nothing")
        assertEquals(59958.4916, flying.craft.speed); assertEquals(127453142.80810526, flying.nearest)
        val flown = Flight.fromJson(testFixture("kept_flown.json"))
        assertEquals(6, flown.log.size)
        assertEquals(Event.Passed(Body.mercury, 3707.8913292554107, 5006.0886875330325), flown.log[1])
        assertEquals(Event.Reached(Body.venus, 4478.311367213768), flown.log[2])
        assertEquals(Body.venus, flown.landed?.over); assertEquals(3, flown.leg)
        val crashed = Flight.fromJson(testFixture("kept_crashed.json"))
        assertEquals(Status.Crashed(Body.sun), crashed.status); assertTrue(crashed.crashed)
        assertEquals(Event.Crashed(Body.sun, 3749.531845560705, 59958.4916), crashed.log.last())
        assertNull(crashed.filed.over)
        val held = Flight.fromJson(testFixture("kept_held.json"))
        assertEquals(Status.Held(Body.sun, V(0.0, -705699.9998310771, 15.440790595479312)), held.status)
        assertTrue(held.settled)
        // and each goes on from there: the kept one flown on lands where it did in the build that kept it
        val on = flying.copy()
        on.advance(86_400.0, TestStill())
        // the same events at the same moments; the miss to a millimeter, since math libraries differ in its last bit
        assertEquals(flown.log[0], on.log[0]); assertEquals(flown.log[2], on.log[2])
        val p1 = on.log[1]; val p2 = flown.log[1]
        if (!(p1 is Event.Passed && p1.body == Body.mercury && p2 is Event.Passed && p2.body == Body.mercury)) fail("${on.log}")
        assertEquals(p2.t, p1.t); assertEquals(p2.miss, p1.miss, 1e-6)
        // a flight to a moon past an asteroid survives being kept, with what the rings have cost it
        val f = Flight.over(titan, 5_000.0, day, TestStill())
        f.file(Plan(listOf(Leg.Past(ceres, 20_000.0), Leg.To(io, 3_000.0))))
        f.worn = 0.25; f.log.add(Event.Ringed(Orb.SATURN, "saturn.c", 1.0, 80_000.0, 12.0, 0.25))
        assertEquals(f, Flight.fromJson(f.toJson()))
    }

    /** Not in the Swift tests: a kept flight is the same flight to the bit, a zero's sign included. */
    @Test fun aKeptFlightIsTheSameToTheBit() {
        val sky = TestStill()
        val f = testCoasting(V(3e8, 1e7, 0.0), V(0.6, -0.8, -0.0), 500.0, sky, 0.0)
        assertEquals("-0.0", Kept.write(-0.0)); assertEquals("0", Kept.write(0.0)); assertEquals("1.0E300", Kept.write(1e300))
        f.advance(300.0, sky)
        val back = Flight.fromJson(f.toJson())
        assertEquals(f, back)
        for ((a, b) in listOf(f.craft.at to back.craft.at, f.craft.nose to back.craft.nose, f.craft.up to back.craft.up)) {
            assertEquals(a.x.toRawBits(), b.x.toRawBits()); assertEquals(a.y.toRawBits(), b.y.toRawBits()); assertEquals(a.z.toRawBits(), b.z.toRawBits())
        }
        val c = f.copy()
        assertEquals(f.craft.nose.x.toRawBits(), c.craft.nose.x.toRawBits()); assertEquals(f.craft.up.z.toRawBits(), c.craft.up.z.toRawBits())
        f.advance(900.0, sky); back.advance(900.0, sky); c.advance(900.0, sky)
        assertEquals(f, back); assertEquals(f, c)
    }

    // Flying to them

    @Test fun nothingChartedIsFlownThrough() {
        // straight at Ceres and at Mimas from far away at full speed, where each will be: 600,000 km a step at
        // the start against a body a few hundred km across
        val sky = Ephemeris()
        val cases = listOf(Triple(ceres, 3.0e8, V(0.0, 0.0, 1.0)), Triple(mimas, 2.0e8, V(0.0, 0.0, 1.0)),
            Triple(vesta, 5.0e7, V(1.0, 0.0, 0.0)), Triple(testBody("phobos"), 4.0e7, V(0.0, 0.0, 1.0)))
        for ((b, km, side) in cases) {
            val seconds = km / Transit.topSpeed
            val there = Transit.place(b, day + seconds, sky)
            // from off the plane of the planets (and of Saturn's rings), so nothing else is in the way
            val from = there + (there.unit() * -0.3 + side).unit() * km
            val f = testCoasting(from, there - from, seconds * 2, sky)
            f.advance(day + seconds * 2, sky)
            assertEquals(Status.Crashed(b), f.status, "${b.key}: ${f.log}")
            val last = f.log.lastOrNull()
            if (last !is Event.Crashed) fail(b.key)
            assertEquals(b, last.body); assertEquals(Transit.topSpeed, last.speed, 1e-6)
            assertEquals(day + seconds, last.t, b.radius / Transit.topSpeed + 0.01)
            assertEquals(b.radius, (f.craft.at - Transit.place(b, f.craft.t, sky)).length, 2.0, "it ends on the surface")
            // by hand too, in ten-second steps
            val g = testCoasting(from, there - from, 1.0, sky)
            while (g.craft.t < day + seconds * 1.5 && !g.crashed) g.catchUp(g.craft.t + 10, sky)
            assertEquals(Status.Crashed(b), g.status, "${b.key} by hand")
            // and a miss by five radii is a miss
            val wide = (there - from).cross(V(0.2, 0.9, 0.1)).unit() * (b.radius * 5)
            val m = testCoasting(from + wide, there - from, seconds * 1.2, sky)
            m.advance(day + seconds * 1.2, sky)
            assertFalse(m.crashed, "${b.key}: ${m.log}")
        }
    }

    @Test fun theSmallestHold() {
        assertEquals(35_786.0, Plan.hold(Body.earth, 35_786.0))
        assertEquals(Plan.hold(Body.orb(Orb.EARTH), 0.0), Plan.hold(Body.earth, 0.0))
        assertEquals(Plan.hold(Body.mars, 10.0), Plan.hold(titan, 10.0), "a large moon is held over as a planet is")
        assertEquals(2 * ceres.radius, Plan.hold(ceres, 10.0), 1e-9)
        assertEquals(100.0, Plan.hold(testBody("deimos"), 10.0))
        assertEquals(5_000.0, Plan.hold(ceres, 5_000.0))
    }

    @Test fun theEarthToCeresToHold() {
        val f = testFlown(listOf(Leg.To(ceres, 1_000.0)))
        val s = f.status
        if (s !is Status.Held) fail("${f.status} ${f.log}")
        assertEquals(ceres, s.body)
        val sky = Ephemeris()
        assertEquals(1_000.0, f.height(ceres, sky), 60.0)
        assertEquals(0.0, f.craft.speed)
        assertEquals(0.0, f.worn)
        val trip = f.trip ?: fail("no trip")
        assertEquals(ceres, trip.to); assertEquals(Body.earth, trip.from)
        println("Transit.Places: the Earth to Ceres in ${(trip.arrived - trip.left) / 3600} h, held ${f.height(ceres, sky)} km up")
        // it keeps pace with Ceres from then on
        val later = f.copy(); later.advance(f.craft.t + 86_400, sky)
        assertEquals(f.height(ceres, sky), later.height(ceres, sky), 1e-3)
    }

    @Test fun theEarthToTitanToHold() {
        val sky = Ephemeris()
        val f = testFlown(listOf(Leg.To(titan, 5_000.0)))
        val s = f.status
        if (s !is Status.Held) fail("${f.status} ${f.log}")
        assertEquals(titan, s.body)
        assertEquals(5_000.0, f.height(titan, sky), 100.0)
        val trip = f.trip ?: fail("no trip")
        println("Transit.Places: the Earth to Titan in ${(trip.arrived - trip.left) / 3600} h, held ${f.height(titan, sky)} km up, rings ${trip.rings}, worn ${f.worn}")
        assertTrue(f.worn < 0.05, "it does not come in along the ring plane")
        // a day on, Titan has gone 480,000 km round Saturn and the craft with it
        val later = f.copy(); later.advance(f.craft.t + 86_400, sky)
        assertEquals(f.height(titan, sky), later.height(titan, sky), 1e-3)
        assertTrue((later.craft.at - sky.place(Orb.SATURN, later.craft.t) - (f.craft.at - sky.place(Orb.SATURN, f.craft.t))).length > 300_000)
    }

    @Test fun theEarthPastIo() {
        val f = testFlown(listOf(Leg.Past(io, 2_000.0)), days = 0.6)
        assertFalse(f.crashed, "${f.status} ${f.log}")
        val passed = f.log.firstNotNullOfOrNull { e -> (e as? Event.Passed)?.takeIf { it.body == io } } ?: fail("${f.log}")
        assertEquals(2_000.0, passed.miss, 400.0, "Io moves 17 km a second, and the pass is still within a few hundred km of the asked")
        assertTrue(passed.miss > 500)
        println("Transit.Places: the Earth past Io in ${(passed.t - day) / 3600} h, ${passed.miss} km over it, then ${f.status}")
        // it went by on the side away from Jupiter, or at least well clear of it
        assertFalse(f.log.any { it is Event.Crashed })
    }

    @Test fun leavingAMoonDoesNotMeetItsPlanet() {
        // from a hold over each close moon, on the side facing its planet, to a place straight through the planet
        val sky = Ephemeris()
        val cases = listOf("io" to Body.sun, "mimas" to Body.earth, "enceladus" to Body.jupiter, "phobos" to Body.jupiter,
            "miranda" to Body.earth, "titan" to Body.earth)
        for ((name, to) in cases) {
            val m = testMoon(name.replaceFirstChar { it.uppercase() }); val b = Body.satellite(m)
            val f = Flight.over(b, 500.0, day, sky)
            // put the hold between the moon and the planet, and the destination beyond the planet
            val inward = (sky.place(m.parent, day) - Transit.place(b, day, sky)).unit()
            val offset = inward * (b.radius + Plan.hold(b, 500.0))
            f.status = Status.Held(b, offset); f.craft.at = Transit.place(b, day, sky) + offset
            // the leg is to the planet's far side, a hold over the planet itself reached round it
            f.file(Plan(listOf(Leg.To(Body.orb(m.parent), 50_000.0), Leg.To(to, 100_000.0))))
            f.advance(day + 3 * 86_400, sky)
            val s = f.status
            if (s !is Status.Held) fail("$name: ${f.status} ${f.log}")
            assertEquals(to, s.body, name)
            assertTrue(f.worn < 1, name)
        }
    }

    @Test fun aMoonBehindItsPlanetIsReachedRoundIt() {
        // a still sky: Saturn on its axis, Titan put straight behind it from the Earth, and then every other way
        val ways = listOf(V(1.0, 0.0, 0.0), V(-1.0, 0.0, 0.0), V(0.0, 1.0, 0.0), V(0.6, 0.0, 0.8), V(0.999, 0.04, 0.0))
        for ((i, away) in ways.withIndex()) {
            val sky = TestStill()
            sky.moons[testMoon("Titan")] = away.unit() * 1_221_870.0
            val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
            f.file(Plan(listOf(Leg.To(titan, 5_000.0))))
            f.advance(3 * 86_400.0, sky)
            val s = f.status
            if (s !is Status.Held) fail("$i: ${f.status} ${f.log.takeLast(3)}")
            assertEquals(titan, s.body, "$i")
            assertEquals(5_000.0, f.height(titan, sky), 100.0, "$i")
            assertTrue(f.worn < 0.1, "$i: round the rings, not along them")
        }
        // and Io behind Jupiter, far closer in: 5.9 radii from a planet 11 times the Earth
        val sky = TestStill()
        sky.moons[testMoon("Io")] = V(421_800.0, 0.0, 0.0)
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        f.file(Plan(listOf(Leg.To(io, 2_000.0))))
        f.advance(2 * 86_400.0, sky)
        val s = f.status
        if (s !is Status.Held) fail("${f.status} ${f.log.takeLast(3)}")
        assertEquals(io, s.body)
    }

    @Test fun catchingUpToAMoonIsTheSameHoweverItIsCut() {
        // one advance over the whole trip, and the same trip in pieces of every length: the same bits
        val sky = Ephemeris()
        for (legs in listOf(listOf<Leg>(Leg.To(titan, 5_000.0)), listOf(Leg.Past(io, 3_000.0), Leg.To(ceres, 1_000.0)))) {
            val whole = Flight.over(Body.earth, 35_786.0, day, sky)
            whole.file(Plan(legs))
            val pieces = whole.copy(); val odd = whole.copy()
            val end = day + 1.2 * 86_400
            val all = whole.advance(end, sky)
            val seen = ArrayList<Event>()
            var t = day
            while (t < end) { t = min(end, t + 613.7); seen += pieces.advance(t, sky) }
            t = day
            var k = 0.0
            while (t < end) { k += 1; t = min(end, t + 1 + (k * 7919) % 3001); odd.advance(t, sky) }
            assertEquals(whole, pieces); assertEquals(whole, odd)
            assertEquals(whole.craft.at.x.toRawBits(), pieces.craft.at.x.toRawBits())
            assertEquals(whole.craft.at.y.toRawBits(), odd.craft.at.y.toRawBits())
            assertEquals(all, seen)
            assertTrue(whole.settled, "${whole.status}")
        }
    }

    @Test fun theOldFlightsFlyAsTheyDid() {
        // an Orb's flight in a sky with no moon or asteroid near is flown as before a place could be a moon
        val f = testFlown(listOf(Leg.To(Body.mars, 10_000.0)))
        val s = f.status
        if (!(s is Status.Held && s.body == Body.mars)) fail("${f.status}")
        // the Earth to Neptune: quick to work out, and within a hundredth of a second of flight of the
        // 20.59085701988803 h the iOS build took
        val sky = Ephemeris()
        val n = Flight.over(Body.earth, 35_786.0, day, sky)
        n.file(Plan(listOf(Leg.To(Body.neptune, 50_000.0))))
        var best = Double.POSITIVE_INFINITY; var fate: List<Event> = emptyList()
        repeat(3) { val began = System.nanoTime(); fate = n.fate(3 * 86_400.0, sky); best = min(best, (System.nanoTime() - began) / 1e9) }
        val last = fate.lastOrNull()
        if (!(last is Event.Reached && last.body == Body.neptune)) fail("$fate")
        println("Transit.Places: the Earth to Neptune in ${(last.t - day) / 3600} h, worked out in $best s")
        assertEquals(20.59085701988803, (last.t - day) / 3600, 0.01 / 3600)
        assertTrue(best < 1.0, "worked out in $best s")
    }

    // The rings

    @Test fun throughTheCassiniDivisionAtFullSpeed() {
        val sky = TestStill(); val rings = Rings.saturn; val p = sky.places[Orb.SATURN]!!
        val side = rings.pole.cross(V(0.0, 0.0, 1.0)).unit()
        for (radius in listOf(119_900.0, 100_000.0, 80_000.0, 130_000.0)) {
            val from = p + side * radius + rings.pole * 3_000_000.0
            val f = testCoasting(from, -rings.pole, 200.0, sky, 0.0)
            val events = f.advance(200.0, sky)
            assertEquals(Status.Flying, f.status, "$radius: ${f.log}")
            val crossings = events.mapNotNull { e -> (e as? Event.Ringed)?.takeIf { it.orb == Orb.SATURN } }
            assertEquals(1, crossings.size, "$radius")
            val x = crossings.firstOrNull() ?: continue
            assertEquals(rings.band(radius)!!.key, x.band); assertEquals(radius, x.radius, 1.0)
            assertEquals(x.swept, f.worn); assertTrue(x.swept > 0); assertTrue(x.swept < 0.02, "$radius: straight through costs a hundredth at most")
            assertTrue(x.strikes >= 0)
            if (radius == 119_900.0) { assertEquals("saturn.cassini", x.band); assertTrue(x.swept < 0.001) }
            // back up through it: the cost adds
            val again = testCoasting(f.craft.at + side * 5_000.0, rings.pole, 200.0, sky, f.craft.t)
            val g = again.copy(); g.worn = f.worn
            g.advance(f.craft.t + 200, sky)
            assertTrue(g.worn > f.worn, "$radius")
            assertEquals(true, g.trip == null)
        }
        // outside the rings, through the plane: nothing
        val out = testCoasting(p + side * 400_000.0 + rings.pole * 3_000_000.0, -rings.pole, 200.0, sky, 0.0)
        assertFalse(out.advance(200.0, sky).any { it is Event.Ringed })
        assertEquals(0.0, out.worn)
    }

    @Test fun skimmingTheBRingEndsInIt() {
        // nearly in the plane: down through the B ring at a third of a degree, which puts more ring in front of the
        // craft than it can take
        val sky = TestStill(); val rings = Rings.saturn; val p = sky.places[Orb.SATURN]!!
        val side = rings.pole.cross(V(0.0, 0.0, 1.0)).unit(); val along = rings.pole.cross(side).unit()
        val slope = tan(0.3 * Math.PI / 180)
        val through = p + side * 105_000.0
        val nose = (along - rings.pole * slope).unit()
        val f = testCoasting(through - nose * 2_000_000.0, nose, 200.0, sky, 0.0)
        val events = f.advance(200.0, sky)
        val s = f.status
        if (s !is Status.Spent) fail("${f.status} ${f.log}")
        assertEquals(Orb.SATURN, s.rings); assertEquals("saturn.b", s.band)
        assertTrue(f.crashed); assertTrue(f.settled)
        assertTrue(f.worn >= 1)
        val last = events.lastOrNull()
        if (!(last is Event.Spent && last.orb == Orb.SATURN && last.band == "saturn.b")) fail("$events")
        assertEquals(Transit.topSpeed, last.speed, 1e-6)
        assertEquals(2_000_000 / Transit.topSpeed, last.t, 0.01)
        assertEquals(0.0, (f.craft.at - through).length, 5.0, "it ends where it met the plane")
        assertTrue(events.any { it is Event.Ringed && it.orb == Orb.SATURN && it.band == "saturn.b" })
        // the same path seen ahead is an end to warn of, and its notices say whose rings
        val before = testCoasting(through - nose * 40_000_000.0, nose, 2_000.0, sky, 0.0)
        if (before.fate(1_200.0, sky).lastOrNull() !is Event.Spent) fail("no end in the rings ahead")
        val notices = Transit.notices(before, Warning.FIVE, 0.0, sky)
        assertTrue(notices.any { val k = it.kind; k is Notice.Kind.RingWarning && k.orb == Orb.SATURN && k.seconds == 300.0 }, "$notices")
        assertTrue(notices.any { val k = it.kind; k is Notice.Kind.Spent && k.orb == Orb.SATURN }, "$notices")
        assertFalse(Transit.notices(before, Warning.OFF, 0.0, sky).any { it.kind is Notice.Kind.RingWarning })
        // at three degrees it lives, a fifth used
        val steep = (along - rings.pole * tan(3 * Math.PI / 180)).unit()
        val g = testCoasting(through - steep * 2_000_000.0, steep, 200.0, sky, 0.0)
        g.advance(200.0, sky)
        assertEquals(Status.Flying, g.status); assertTrue(g.worn > 0.1); assertTrue(g.worn < 0.5)
        // many crossings add up to the end: the ninth shallow pass ends a craft the first eight wore
        var h = g.copy(); var passes = 1
        while (!h.crashed && passes < 40) {
            val back = if (passes % 2 == 1) (along * -1.0 + rings.pole * tan(3 * Math.PI / 180)).unit() else steep
            val next = testCoasting(through - back * 2_000_000.0, back, 200.0, sky, h.craft.t)
            next.worn = h.worn
            next.advance(h.craft.t + 200, sky)
            h = next; passes += 1
        }
        val hs = h.status
        if (!(hs is Status.Spent && hs.rings == Orb.SATURN)) fail("${h.status} after $passes")
        assertTrue(passes > 2); assertTrue(passes < 12)
    }
}
