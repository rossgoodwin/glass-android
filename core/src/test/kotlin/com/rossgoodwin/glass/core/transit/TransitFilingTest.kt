package com.rossgoodwin.glass.core.transit

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Filing a plan: the heights the plan screen offers, the plan it files, and what the autopilot expects of it leg by
// leg, and what the flight recorder reads back when a flight is over. From TransitFilingTests.swift.
class TransitFilingTest {
    private val HOLD = Filing.Kind.HOLD
    private val PAST = Filing.Kind.PAST

    @Test fun everyPlaceHasAHeightToStartFrom() {
        for (b in Body.all) {
            for (kind in Filing.Kind.entries) {
                val steps = Filing.steps(b, kind); val start = Filing.standard(b, kind)
                assertFalse(steps.isEmpty(), b.key)
                assertTrue(start in steps, "${b.key} $kind: $start")
                assertTrue(start >= Filing.least(b, kind), b.key)
            }
            // a hold is never offered lower than the flight would keep it
            val hold = Filing.Choice(b, HOLD)
            assertEquals(hold.km, Plan.hold(b, hold.km), b.key)
            assertEquals(Filing.least(b, HOLD), Filing.Choice(b, HOLD, 1.0).km, b.key)
        }
        assertEquals(1_000_000.0, Filing.standard(Body.sun, HOLD))
        assertEquals(100_000.0, Filing.standard(Body.saturn, HOLD), "outside the A ring")
        assertTrue(Orb.SATURN.radius + 100_000 > 136_775)
        assertEquals(10_000.0, Filing.standard(Body.mars, HOLD))
        assertEquals(5_000.0, Filing.standard(Body.moon, PAST))
        val ceres = Body.named("ceres")!!
        assertEquals(1_000.0, Filing.standard(ceres, HOLD))
        assertEquals(1_000.0, Filing.steps(ceres, HOLD).first(), "two radii up at the least")
        assertEquals(100.0, Filing.steps(ceres, PAST).first())
    }

    @Test fun stepsUpAndDown() {
        val mars = Body.mars
        assertEquals(50_000.0, Filing.stepped(10_000.0, up = true, mars, HOLD))
        assertEquals(5_000.0, Filing.stepped(10_000.0, up = false, mars, HOLD))
        assertEquals(100.0, Filing.stepped(100.0, up = false, mars, HOLD), "the lowest stays")
        assertEquals(1_000_000.0, Filing.stepped(1_000_000.0, up = true, mars, HOLD), "the highest stays")
        // a height off the steps (a plan filed elsewhere) finds the nearest step either way
        assertEquals(50_000.0, Filing.stepped(35_786.0, up = true, mars, HOLD))
        assertEquals(10_000.0, Filing.stepped(35_786.0, up = false, mars, HOLD))
        // turning a low passage into a hold over a small body lifts it to the least
        val ceres = Body.named("ceres")!!
        val low = Filing.Choice(ceres, PAST, 100.0)
        assertEquals(100.0, low.km)
        assertEquals(Filing.least(ceres, HOLD), low.turned(HOLD).km)
    }

    @Test fun choicesMakeThePlanAndComeBackFromIt() {
        val titan = Body.named("titan")!!
        val choices = listOf(Filing.Choice(Body.jupiter, PAST), Filing.Choice(titan, HOLD, 5_000.0))
        val plan = Filing.plan(choices)
        assertEquals(listOf(Leg.Past(Body.jupiter, 100_000.0), Leg.To(titan, 5_000.0)), plan.legs)
        val sky = WreckFlightStill()
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        assertTrue(Filing.choices(f).isEmpty())
        f.file(Plan(listOf(Leg.Past(Body.jupiter, 100_000.0), Leg.Steer(0.0, 0.0, 5.0), Leg.To(titan, 5_000.0))))
        assertEquals(choices, Filing.choices(f), "a heading held has no row")
        // only what is still to fly
        f.leg = 2
        assertEquals(listOf(choices[1]), Filing.choices(f))
        f.leg = 3
        assertTrue(Filing.choices(f).isEmpty())
    }

    @Test fun thePlacesOffered() {
        assertEquals(10, Filing.planets.size)
        assertEquals(Body.sun, Filing.planets.first())
        assertFalse(Body.moon in Filing.planets)
        assertEquals(Orb.EARTH, Filing.moons.firstOrNull()?.planet)
        assertEquals(listOf(Body.moon), Filing.moons.firstOrNull()?.moons)
        var count = 0
        for (group in Filing.moons) count += group.moons.size
        assertEquals(Moons.all.size + 1, count)
        val big = Filing.largest(20)
        assertEquals(20, big.size)
        assertEquals("Ceres", big.firstOrNull()?.name)
        for (i in 1 until big.size) assertTrue(big[i - 1].radius >= big[i].radius)
        assertTrue(Filing.found("  ").isEmpty())
        val tit = Filing.found("tit").mapNotNull { it.name }
        assertTrue("Titan" in tit && "Titania" in tit, "$tit")
        assertEquals(listOf(Body.earth), Filing.found("EARTH"))
        assertEquals(listOf(Body.moon), Filing.found("moon"))
        assertTrue(Filing.found("zzzz").isEmpty())
    }

    @Test fun theOutlookOfAPlainPlan() {
        val sky = WreckFlightStill()
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        val choices = listOf(Filing.Choice(Body.jupiter, PAST), Filing.Choice(Body.pluto, HOLD))
        val o = Filing.outlook(f, choices, sky)
        assertEquals(2, o.legs.size, "$o")
        val t1 = (o.legs[0] as? Filing.Outcome.Passes ?: throw AssertionError("$o")).t
        val t2 = (o.legs[1] as? Filing.Outcome.Arrives ?: throw AssertionError("$o")).t
        assertFalse(o.ends)
        assertNull(o.after)
        assertTrue(t1 > 0)
        assertTrue(t2 > t1)
        // the same answer the flight itself gives
        val g = f.copy()
        g.file(Filing.plan(choices))
        val fate = g.fate(Transit.lookAhead, sky)
        val passed = fate.mapNotNull { (it as? Event.Passed)?.t }
        val reached = fate.mapNotNull { (it as? Event.Reached)?.t }
        assertEquals(listOf(t1), passed)
        assertEquals(listOf(t2), reached)
        // asking leaves the flight as it is
        assertEquals(Flight.over(Body.earth, 35_786.0, 0.0, sky), f)
        // no legs, holding: nothing to expect
        val none = Filing.outlook(f, emptyList(), sky)
        assertTrue(none.legs.isEmpty())
        assertFalse(none.ends)
    }

    @Test fun theOutlookSaysWhereAPlanEnds() {
        // the Earth on one side, Mars moved to the far side: the Sun is in the way, and the legs after are never flown
        val sky = WreckFlightStill()
        sky.places[Orb.MARS] = V(-1.5, 0.0, 0.0) * Transit.au
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        val o = Filing.outlook(f, listOf(Filing.Choice(Body.mars, HOLD), Filing.Choice(Body.jupiter, HOLD)), sky)
        assertEquals(2, o.legs.size, "$o")
        val first = o.legs[0] as? Filing.Outcome.Crashes ?: throw AssertionError("$o")
        assertEquals(Body.sun, first.body)
        assertEquals(Transit.crossing(Transit.au - Orb.SUN.radius), first.t, 60.0)
        assertEquals(Filing.Outcome.Unreached, o.legs[1])
        assertTrue(o.ends)
        // a flight that is over takes no plan
        val over = f.copy()
        over.file(Filing.plan(listOf(Filing.Choice(Body.mars, HOLD))))
        over.advance(86_400.0, sky)
        assertTrue(over.crashed)
        val dead = Filing.outlook(over, listOf(Filing.Choice(Body.earth, HOLD)), sky)
        assertEquals(listOf<Filing.Outcome>(Filing.Outcome.Unreached), dead.legs)
    }

    @Test fun aPassageThenNobodySteering() {
        // past the Earth's side toward a Mars placed so the line beyond it runs into the Sun
        val sky = WreckFlightStill()
        sky.places[Orb.MARS] = V(0.5, 0.0, 0.0) * Transit.au
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        val o = Filing.outlook(f, listOf(Filing.Choice(Body.mars, PAST, 1_000.0)), sky)
        assertEquals(1, o.legs.size, "$o")
        val t1 = (o.legs[0] as? Filing.Outcome.Passes ?: throw AssertionError("$o")).t
        val after = o.after as? Filing.Outcome.Crashes ?: throw AssertionError("$o")
        assertEquals(Body.sun, after.body)
        assertTrue(after.t > t1)
        assertTrue(o.ends)
        // looked at for a day past the last leg and no longer
        val far = WreckFlightStill()
        far.places[Orb.MARS] = V(0.0, -1.5, 0.0) * Transit.au
        val on = Filing.outlook(f, listOf(Filing.Choice(Body.mars, PAST)), far)
        assertNull(on.after)
        assertFalse(on.ends)
    }

    // ---- the recorder

    @Test fun theGroundUnderACraft() {
        val pole = V(0.0, 0.0, 1.0); val prime = V(1.0, 0.0, 0.0); val c = V(10.0, 20.0, 30.0)
        val a = Transit.ground(c + V(0.0, 5.0, 0.0), c, pole, prime)
        assertEquals(0.0, a.lat, 1e-9); assertEquals(90.0, a.lon, 1e-9)
        val b = Transit.ground(c + V(-1.0, 0.0, 1.0), c, pole, prime)
        assertEquals(45.0, b.lat, 1e-9); assertEquals(180.0, abs(b.lon), 1e-9)
        // a prime that leans on the pole is squared to it first, as the picture's globe does
        val d = Transit.ground(c + V(0.0, -3.0, 0.0), c, pole, V(1.0, 0.0, 0.5))
        assertEquals(-90.0, d.lon, 1e-9)
    }

    /** A craft that went into the Earth at a place in the picture's own frame. */
    private fun wreck(lat: Double, lon: Double, sky: TransitSky): Flight {
        val pole = Transit.pole(Body.earth)
        var x = V(1.0, 0.0, 0.0) - pole * pole.x
        x = x.unit()
        val east = pole.cross(x)
        val b = lat * Math.PI / 180; val l = lon * Math.PI / 180
        val n = x * (cos(b) * cos(l)) + east * (cos(b) * sin(l)) + pole * sin(b)
        val f = Flight.over(Body.earth, 400.0, 1000.0, sky)
        f.craft.at = sky.place(Orb.EARTH, 1000.0) + n * Orb.EARTH.radius
        f.craft.nose = -n
        f.status = Status.Crashed(Body.earth)
        f.log.add(Event.Crashed(Body.earth, 990.0, Transit.topSpeed))
        return f
    }

    @Test fun landOrSeaUnderTheEarthsWreck() {
        val sky = WreckFlightStill()
        val congo = wreck(0.0, 20.0, sky); val pacific = wreck(0.0, -150.0, sky)
        val g = Transit.earthGround(congo.craft, sky)
        assertEquals(0.0, g.lat, 1e-6); assertEquals(20.0, g.lon, 1e-6)
        assertEquals(true, Transit.land(congo, sky))
        assertEquals(false, Transit.land(pacific, sky))
        assertEquals(true, Transit.land(wreck(-85.0, 0.0, sky), sky), "the ice counts")
        // nothing to say of a flight that did not end in the Earth
        assertNull(Transit.land(Flight.over(Body.earth, 400.0, 0.0, sky), sky))
        // and the read-back follows: the ocean only where there is one
        val dry = Recorder.of(congo, sky)!!; val wet = Recorder.of(pacific, sky)!!
        assertEquals("Earth", dry.title)
        assertEquals(Body.earth, dry.body)
        assertEquals(990.0, dry.t, "the log's moment")
        assertEquals(Wreck.of(congo, sky, land = true)!!.lines(), dry.lines)
        assertEquals(Wreck.of(pacific, sky, land = false)!!.lines(), wet.lines)
        assertNotEquals(dry.lines, wet.lines)
        assertFalse(dry.lines.joinToString("").contains("ocean"))
        assertTrue(wet.lines.joinToString("").contains("ocean"))
    }

    @Test fun theRecorderOfAFlownCrashAndOfNone() {
        val sky = WreckFlightStill()
        sky.places[Orb.MARS] = V(-1.5, 0.0, 0.0) * Transit.au
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        assertNull(Recorder.of(f, sky))
        f.file(Plan(listOf(Leg.To(Body.mars, 10_000.0))))
        f.advance(60.0, sky)
        assertNull(Recorder.of(f, sky), "still flying")
        f.advance(86_400.0, sky)
        val r = Recorder.of(f, sky) ?: throw AssertionError("no read-back")
        assertEquals("Sun", r.title)
        assertEquals(f.craft.t, r.t)
        assertEquals(Wreck.of(f, sky)!!.lines(), r.lines)
        assertTrue(r.lines[0].startsWith("The craft entered the Sun at 59,958 km/s"), r.lines[0])
        // the same flight reads the same after being kept
        val kept = Flight.fromJson(f.toJson())
        assertEquals(r, Recorder.of(kept, sky))
    }

    @Test fun theRecorderOfAnEndInTheRings() {
        val sky = WreckFlightStill()
        val f = Flight.over(Body.saturn, 500_000.0, 0.0, sky)
        f.status = Status.Spent(Orb.SATURN, "saturn.b")
        f.worn = 1.2
        f.log.add(Event.Ringed(Orb.SATURN, "saturn.b", 41.0, 100_000.0, 5_000.0, 1.2))
        f.log.add(Event.Spent(Orb.SATURN, "saturn.b", 41.0, 30_000.0))
        val r = Recorder.of(f, sky) ?: throw AssertionError("no read-back")
        assertEquals("Saturn", r.title)
        assertEquals(Body.saturn, r.body)
        assertEquals(41.0, r.t)
        assertEquals(Wreck.Ringed.of(f)!!.lines(), r.lines)
        assertTrue(r.lines[0].contains("the B ring of the rings of Saturn"), r.lines[0])
    }

    /**
     * The same answers the Swift gives (twin_filing.json): every place's starting heights and its least, the twenty
     * largest asteroids, and the two outlooks' times.
     */
    @Test fun theSwiftsFiling() {
        val twin = JSONObject(TransitFilingTest::class.java.getResourceAsStream("/transit/twin_filing.json")!!.use { String(it.readBytes(), Charsets.UTF_8) })
        fun strings(name: String) = (0 until twin.getJSONArray(name).length()).map { twin.getJSONArray(name).getString(it) }
        assertEquals(strings("standard"), Body.all.map { "${it.key} ${Filing.standard(it, HOLD)} ${Filing.standard(it, PAST)} ${Filing.least(it, HOLD)}" })
        assertEquals(strings("largest"), Filing.largest(20).map { it.key })
        val sky = WreckFlightStill()
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        val o = Filing.outlook(f, listOf(Filing.Choice(Body.jupiter, PAST), Filing.Choice(Body.pluto, HOLD)), sky)
        fun figure(s: String): Double = Regex("([0-9.]+)\\)$").find(s)!!.groupValues[1].toDouble()
        val plain = strings("plain")
        assertTrue(plain[0].startsWith("passes(") && plain[1].startsWith("arrives("))
        assertEquals(figure(plain[0]), (o.legs[0] as Filing.Outcome.Passes).t, 1e-6)
        assertEquals(figure(plain[1]), (o.legs[1] as Filing.Outcome.Arrives).t, 1e-6)
        val away = WreckFlightStill()
        away.places[Orb.MARS] = V(-1.5, 0.0, 0.0) * Transit.au
        val o2 = Filing.outlook(f, listOf(Filing.Choice(Body.mars, HOLD), Filing.Choice(Body.jupiter, HOLD)), away)
        assertEquals(figure(strings("sun")[0]), (o2.legs[0] as Filing.Outcome.Crashes).t, 1e-6)
        assertEquals("unreached", strings("sun")[1])
    }
}
