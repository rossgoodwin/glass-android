package com.rossgoodwin.glass.core.transit

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** The flight's space, craft, clock and autopilot, tested on their own rules. From TransitTests.swift. */
class TransitTest {
    private val day = testDay

    // The space

    @Test fun theLimitMakesNeptuneAboutTwentyHours() {
        assertEquals(59_958.4916, Transit.topSpeed, 1e-4)
        val sky = Ephemeris()
        val km = (sky.place(Orb.NEPTUNE, day) - sky.place(Orb.EARTH, day)).length
        val hours = Transit.crossing(km) / 3600
        assertTrue(hours in 19.0..22.5, "Earth to Neptune at the limit: $hours h")
        assertEquals(6.41, Transit.crossing(384_400.0), 0.01, "the Moon, six seconds")
    }

    @Test fun theRealSkyIsWhereItShouldBe() {
        val sky = Ephemeris()
        val e = sky.place(Orb.EARTH, day)
        assertTrue(e.length / Transit.au in 0.98..1.02)
        assertTrue(abs(e.z) / Transit.au < 1e-3, "the Earth is in the ecliptic, the craft's horizon")
        // mid-December: the Sun is in Sagittarius, so the Earth is near longitude 82
        assertEquals(82.0, e.lonLat.lon, 2.0)
        val m = (sky.place(Orb.MOON, day) - e).length
        assertTrue(m in 356_000.0..407_000.0)
        assertEquals(V.zero, sky.place(Orb.SUN, day))
        assertTrue(sky.place(Orb.NEPTUNE, day).length / Transit.au in 29.0..31.0)
        // the Earth's own speed, and the line between the knots joining up
        assertEquals(29.8, sky.drift(Orb.EARTH, day).length, 0.6)
        val a = sky.place(Orb.MERCURY, day + 299.999); val b = sky.place(Orb.MERCURY, day + 300.001)
        assertTrue((a - b).length < 1)
    }

    // The clock

    @Test fun theClockAtAFifthOfLight() {
        assertEquals(sqrt(0.96), Transit.ownRate(Transit.topSpeed), 1e-12)
        assertEquals(1.0, Transit.ownRate(0.0))
        // a star abeam shows 78.46 degrees off the nose
        assertEquals(78.463, Transit.aberrated(Math.PI / 2, Transit.topSpeed) * 180 / Math.PI, 0.001)
        assertEquals(0.0, Transit.aberrated(0.0, Transit.topSpeed), 1e-9)
        assertEquals(sqrt(1.5), Transit.doppler(0.0, Transit.topSpeed), 1e-12)
        assertEquals(sqrt(2.0 / 3), Transit.doppler(Math.PI, Transit.topSpeed), 1e-12)
        assertEquals(499.005, Transit.lightTime(Transit.au), 0.001)
        val s = Transit.seen(Body.sun, V(Transit.au, 0.0, 0.0), 0.0, TestStill())
        assertEquals(499.005, s.age, 0.001)
    }

    // By hand

    @Test fun byHandItStaysInsideTheEnvelope() {
        val c = Craft(0.0, V.zero)
        repeat(120 * 100) { c.fly(Controls(throttle = 1.0), 0.01) }
        assertEquals(Transit.topSpeed, c.speed, 1e-6, "never past the limit")
        assertEquals(120.0, c.t, 1e-6)
        assertTrue(c.own < c.t)
        // thirty seconds of spool at a mean of half the limit, then ninety at it
        assertEquals(Transit.topSpeed * (15 + 90), c.flown, 1.0)
        assertEquals(c.flown, c.at.x, 1e-3)

        // a full pull at the limit: three degrees a second, nose toward the roof
        repeat(1000) { c.fly(Controls(pitch = 1.0, throttle = 1.0), 0.01) }
        assertEquals(30.0, c.attitude.pitch, 0.01)
        assertEquals(0.0, c.nose.dot(c.up), 1e-9)
        assertEquals(1.0, c.nose.length, 1e-9)

        // slower turns tighter, up to thirty degrees a second
        assertEquals(2 * Envelope.rateAtTop, Envelope.rate(Transit.topSpeed / 2), 1e-12)
        assertEquals(Envelope.rateMost, Envelope.rate(10.0))

        // a roll to the right reads as a bank to the right
        val r = Craft(0.0, V.zero)
        repeat(50) { r.fly(Controls(roll = 1.0), 0.01) }
        assertEquals(30.0, r.attitude.bank, 0.01)
        assertEquals(0.0, r.attitude.heading, 1e-9)
    }

    // The autopilot

    @Test fun itFliesToMarsAndHolds() {
        val sky = Ephemeris()
        val f = Flight.over(Body.earth, 35_786.0, day, sky)
        assertEquals(35_786.0, f.height(Body.earth, sky), 1e-3)
        f.file(Plan(listOf(Leg.To(Body.mars, 10_000.0))))
        val km = (sky.place(Orb.MARS, day) - sky.place(Orb.EARTH, day)).length
        val events = f.advance(day + 2 * 86_400, sky)
        if (events.size != 2) fail("$events")
        val e0 = events[0]; val e1 = events[1]
        if (!(e0 is Event.Left && e0.body == Body.earth && e1 is Event.Reached && e1.body == Body.mars)) fail("$events")
        val t0 = e0.t; val t1 = e1.t
        assertEquals(day, t0)
        // the crossing, plus the spool at each end and little else
        val took = t1 - t0; val straight = Transit.crossing(km)
        assertTrue(took > straight)
        assertTrue(took < straight + 240, "took $took, the straight crossing $straight")
        assertEquals(10_000.0, f.height(Body.mars, sky), 1e-3)
        assertTrue(f.settled)
        assertTrue(f.craft.own < f.craft.t - day, "the craft's clock is behind")
        assertEquals(straight * (1 - sqrt(0.96)), (f.craft.t - day) - f.craft.own, 3.0)
        // and it keeps Mars's pace
        f.advance(day + 3 * 86_400, sky)
        assertEquals(10_000.0, f.height(Body.mars, sky), 1e-3)
    }

    @Test fun theSameAnswerHoweverOftenItIsAsked() {
        val sky = Ephemeris()
        val whole = Flight.over(Body.earth, 35_786.0, day, sky)
        whole.file(Plan(listOf(Leg.Past(Body.venus, 20_000.0), Leg.To(Body.mercury, 5_000.0))))
        val pieces = whole.copy()
        whole.advance(day + 86_400, sky)
        var t = day
        while (t < day + 86_400) { t = min(day + 86_400, t + Random.nextDouble(0.01, 900.0)); pieces.advance(t, sky) }
        assertEquals(whole, pieces)
        assertEquals(whole.fate(3600.0, sky), pieces.fate(3600.0, sky))
        // and it survives being kept
        val kept = Flight.fromJson(whole.toJson())
        assertEquals(whole, kept)
    }

    @Test fun theSunIsInTheWay() {
        // the Earth on one side, a Mars moved to the far side, and the autopilot doesn't look
        val sky = TestStill()
        sky.places[Orb.MARS] = V(-1.5, 0.0, 0.0) * Transit.au
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        f.file(Plan(listOf(Leg.To(Body.mars, 10_000.0))))
        val fate = f.fate(86_400.0, sky)
        val last = fate.lastOrNull()
        if (!(last is Event.Crashed && last.body == Body.sun)) fail("$fate")
        val t = last.t
        assertEquals(Transit.topSpeed, last.speed, 1.0)
        assertEquals(Transit.crossing(Transit.au - Orb.SUN.radius), t, 60.0)
        assertFalse(f.crashed, "asking leaves the flight as it is")
        f.advance(86_400.0, sky)
        assertEquals(Status.Crashed(Body.sun), f.status)
        assertEquals(Orb.SUN.radius, f.craft.at.length, 1.0, "it stops where it went in")
        assertEquals(t, f.craft.t)
        // over: no plan is taken, nothing more happens
        f.file(Plan(listOf(Leg.To(Body.earth, 400.0))))
        assertTrue(f.advance(10 * 86_400.0, sky).isEmpty())
        assertEquals(t, f.craft.t)
    }

    @Test fun itClimbsAwayBeforeTurningBack() {
        // held on the far side of the Earth from the Sun, sent to Venus: straight there is straight through the Earth
        val sky = TestStill()
        val f = Flight.over(Body.earth, 400.0, 0.0, sky)
        f.file(Plan(listOf(Leg.To(Body.venus, 400.0))))
        val events = f.advance(86_400.0, sky)
        assertEquals(2, events.size, "$events")
        val last = events.lastOrNull()
        if (!(last is Event.Reached && last.body == Body.venus)) fail("$events")
        assertEquals(400.0, f.height(Body.venus, sky), 1e-3)
    }

    @Test fun pastJupiterAndOn() {
        val sky = TestStill()
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        f.file(Plan(listOf(Leg.Past(Body.jupiter, 100_000.0), Leg.Steer(0.0, 45.0, 600.0))))
        val events = f.advance(6 * 3600.0, sky)
        if (events.size != 4) fail("$events")
        val e1 = events[1]; val e2 = events[2]
        if (!(e1 is Event.Passed && e1.body == Body.jupiter && e2 is Event.Turned && events[3] is Event.PlanDone)) fail("$events")
        assertEquals(100_000.0, e1.miss, 15_000.0)
        assertEquals(600.0, e2.t - events[1].t, 2.1)
        // nobody steering: it carries on as it was, level 45 up at the limit
        assertEquals(Status.Flying, f.status)
        assertEquals(Transit.topSpeed, f.craft.speed, 1e-6)
        assertEquals(45.0, f.craft.attitude.pitch, 0.01)
        assertFalse(f.settled)
    }

    @Test fun aHeldCraftCanStillBeHit() {
        // holding over the Earth exactly as high as the Moon is far, in a sky whose Moon comes round
        val sky = TestRound()
        val f = Flight.over(Body.earth, 384_400 - Orb.EARTH.radius, 0.0, sky)
        val events = f.advance(86_400.0, sky)
        if (events.size != 1) fail("$events")
        val e = events[0]
        if (!(e is Event.Crashed && e.body == Body.moon)) fail("$events")
        assertEquals(12 * 3600.0, e.t, 600.0)
    }

    /** The Earth to Neptune on the autopilot, worked out ahead in well under a second. */
    @Test fun neptuneFlownAndWorkedOutQuickly() {
        val sky = Ephemeris()
        val f = Flight.over(Body.earth, 35_786.0, day, sky)
        f.file(Plan(listOf(Leg.To(Body.neptune, 50_000.0))))
        val began = System.nanoTime()
        val fate = f.fate(3 * 86_400.0, sky)
        val cost = (System.nanoTime() - began) / 1e9
        val last = fate.lastOrNull()
        if (!(last is Event.Reached && last.body == Body.neptune)) fail("$fate")
        val hours = (last.t - day) / 3600
        println("Transit: the Earth to Neptune in $hours h, worked out in $cost s")
        assertTrue(hours in 19.0..22.5)
        assertTrue(cost < 5)
    }

    // What is left with the phone, and what a trip comes to

    @Test fun oneWarningThenTheCrash() {
        val sky = TestStill()
        sky.places[Orb.MARS] = V(-1.5, 0.0, 0.0) * Transit.au
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        f.file(Plan(listOf(Leg.To(Body.mars, 10_000.0))))
        val crash = Transit.crossing(Transit.au - Orb.SUN.radius)   // about 41 minutes
        assertEquals(listOf(0, 5, 15, 30), Warning.entries.map { it.minutes })

        val off = Transit.notices(f, Warning.OFF, 0.0, sky)
        assertEquals(listOf<Notice.Kind>(Notice.Kind.Crashed(Body.sun)), off.map { it.kind })
        assertEquals(crash, off[0].t, 60.0)

        for (w in listOf(Warning.FIVE, Warning.FIFTEEN, Warning.THIRTY)) {
            val n = Transit.notices(f, w, 0.0, sky)
            assertEquals(listOf(Notice.Kind.Warning(Body.sun, w.seconds), Notice.Kind.Crashed(Body.sun)), n.map { it.kind }, "one warning, then the crash")
            assertEquals(w.seconds, n[1].t - n[0].t, 1e-6)
        }
        // twenty minutes in, thirty can't be given: the warning comes at once, with what is left
        val late = Transit.notices(f, Warning.THIRTY, 1200.0, sky)
        if (late.size != 2) fail("$late")
        val k = late[0].kind
        if (!(k is Notice.Kind.Warning && k.body == Body.sun)) fail("$late")
        assertEquals(1200.0, late[0].t)
        assertEquals(late[1].t - 1200, k.seconds, 1e-6)
        // under a minute left: the crash only
        assertEquals(listOf<Notice.Kind>(Notice.Kind.Crashed(Body.sun)), Transit.notices(f, Warning.FIVE, late[1].t - 30, sky).map { it.kind })
        // after it: nothing
        assertTrue(Transit.notices(f, Warning.FIVE, late[1].t + 1, sky).isEmpty())
    }

    @Test fun arrivalsAndTheTrip() {
        val sky = TestStill()
        sky.places[Orb.MARS] = V(1.5, 0.5, 0.0) * Transit.au   // the Sun is between Mercury and the row's Mars
        val f = Flight.over(Body.earth, 35_786.0, 1000.0, sky)
        assertNull(f.trip, "nowhere yet")
        f.file(Plan(listOf(Leg.To(Body.venus, 400.0), Leg.Past(Body.mercury, 5_000.0), Leg.To(Body.mars, 10_000.0))))
        val n = Transit.notices(f, Warning.FIFTEEN, 1000.0, sky)
        assertEquals(listOf<Notice.Kind>(Notice.Kind.Arrived(Body.venus, false), Notice.Kind.Arrived(Body.mars, true)), n.map { it.kind })
        f.advance(n[0].t + 1, sky)
        assertNull(f.trip, "Venus is a stop, not the end")
        f.advance(86_400.0, sky)
        val trip = f.trip ?: fail("${f.status} ${f.log}")
        assertEquals(Body.earth, trip.from); assertEquals(Body.mars, trip.to); assertEquals(listOf(Body.mercury), trip.passed)
        assertEquals(1000.0, trip.left); assertEquals(n[1].t, trip.arrived)
        assertTrue(trip.lag > 20, "the craft's clock fell behind by the better part of a minute")
        assertTrue(trip.lag < 0.0203 * (trip.arrived - trip.left))
        assertTrue(trip.mean in 0.15..0.2, "${trip.mean}")
        assertTrue(trip.flown > 2 * Transit.au)
        // the same trip, the same number, however long it has been holding since
        val serial = trip.serial
        f.advance(10 * 86_400.0, sky)
        assertEquals(trip, f.trip); assertEquals(serial, f.trip?.serial)
        assertTrue(Transit.notices(f, Warning.FIFTEEN, 10 * 86_400.0, sky).isEmpty())
    }

    // By hand, with the flight's books kept

    @Test fun byHandFromAHoldAndBackToOne() {
        val sky = TestStill()
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        // looking around while holding: the nose turns, the craft stays
        repeat(100) { f.fly(Controls(pitch = 1.0), 0.01, sky) }
        assertEquals(30.0, f.craft.attitude.pitch, 0.01)
        assertEquals(35_786.0, f.height(Body.earth, sky), 1e-6)
        assertTrue(f.log.isEmpty())
        // throttle up: it leaves; throttle off: it stops, still near the Earth, and holds again
        repeat(200) { f.fly(Controls(throttle = 0.05), 0.01, sky) }
        assertEquals(Status.Flying, f.status)
        repeat(400) { f.fly(Controls(), 0.01, sky) }
        val s = f.status
        if (!(s is Status.Held && s.body == Body.earth)) fail("${f.status}")
        assertEquals(2, f.log.size)
        assertNull(f.trip, "a stop by hand with no plan is no trip")
        // and straight down, by hand, is a crash like any other
        val g = Flight.over(Body.earth, 400.0, 0.0, sky)
        repeat(600) { g.fly(Controls(yaw = 1.0), 0.01, sky) }   // slow yaw at rest: 60 degrees
        repeat(1200) { g.fly(Controls(pitch = 0.0, yaw = 1.0), 0.01, sky) }
        assertEquals(1.0, g.craft.nose.dot(V(-1.0, 0.0, 0.0)), 1e-6, "turned to face the Earth")
        repeat(300) { if (!g.crashed) g.fly(Controls(throttle = 1.0), 0.01, sky) }
        assertEquals(Status.Crashed(Body.earth), g.status)
        assertEquals(0.0, g.height(Body.earth, sky), 1.0)
    }
}
