package com.rossgoodwin.glass.core.transit

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The flight held against the iOS app's own answers. The Swift files this package was ported from were compiled
 * alone and asked for the tables' places, the figures as words, and a dozen flights under skies that need no
 * ephemeris (one standing still, one turning by plain arithmetic); every answer is in the resource
 * transit/twin_flights.txt, each number as the sixteen hexadecimal digits of its bits. This test asks the same of
 * the Kotlin, line for line. Words and whole numbers must be the same; a figure may differ by what two math
 * libraries' last bits come to over a flight, and the test says how far apart the two ended.
 */
class TransitTwinTest {
    private val day = testDay
    private val lines = ArrayList<String>()

    /** A sky that moves by plain arithmetic: each planet on a circle in the ecliptic, the Moon round the Earth. */
    private class Turning : TransitSky {
        private val radii = listOf(0.0, 0.4, 0.7, 1.0, 1.0, 1.5, 5.2, 9.5, 19.0, 30.0, 39.0)
        override fun place(o: Orb, t: Double): V {
            if (o == Orb.SUN) return V.zero
            val r = radii[o.ordinal] * Transit.au
            val w = 2 * Math.PI / (365.25 * 86_400) / (r / Transit.au * sqrt(r / Transit.au))
            val a = o.ordinal.toDouble() * 0.7 + w * (t - testDay)
            val p = V(cos(a), sin(a), 0.0) * r
            if (o == Orb.MOON) { val b = 2 * Math.PI * (t - testDay) / (27.3 * 86_400); return p + V(cos(b), sin(b), 0.05) * 384_400.0 }
            return p
        }
    }

    private fun d(x: Double): String = "d:" + x.toRawBits().toULong().toString(16)
    private fun v(p: V): String = d(p.x) + "|" + d(p.y) + "|" + d(p.z)
    private fun s(x: String): String = "s:$x"
    private fun out(label: String, toks: List<String>) { lines.add((listOf(label) + toks).joinToString("|")) }

    private fun ev(e: Event): List<String> = when (e) {
        is Event.Left -> listOf(s("left"), s(e.body.key), d(e.t))
        is Event.Reached -> listOf(s("reached"), s(e.body.key), d(e.t))
        is Event.Passed -> listOf(s("passed"), s(e.body.key), d(e.t), d(e.miss))
        is Event.Turned -> listOf(s("turned"), d(e.t))
        is Event.PlanDone -> listOf(s("planDone"), d(e.t))
        is Event.Crashed -> listOf(s("crashed"), s(e.body.key), d(e.t), d(e.speed))
        is Event.Ringed -> listOf(s("ringed"), s(e.orb.key), s(e.band), d(e.t), d(e.radius), d(e.strikes), d(e.swept))
        is Event.Spent -> listOf(s("spent"), s(e.orb.key), s(e.band), d(e.t), d(e.speed))
    }

    private fun state(label: String, f: Flight) {
        val st = when (val x = f.status) {
            Status.Flying -> "flying"
            is Status.Held -> "held " + x.body.key
            is Status.Crashed -> "crashed " + x.body.key
            is Status.Spent -> "spent ${x.rings.key} " + x.band
        }
        out(label, listOf(s(st), s("${f.leg}"), d(f.craft.t), d(f.craft.own), v(f.craft.at), v(f.craft.nose), v(f.craft.up), d(f.craft.speed),
            d(f.craft.flown), d(f.worn), d(f.nearest)))
    }

    private fun fly(name: String, f0: Flight, sky: TransitSky, every: Double, until: Double) {
        val f = f0.copy()
        var t = f.craft.t
        while (t < until) {
            t = min(until, t + every)
            for (e in f.advance(t, sky)) out("$name.event", ev(e))
            state("$name.at", f)
            if (f.settled) break
        }
        val trip = f.trip ?: return
        out("$name.trip", listOf(s(trip.from?.key ?: "none"), s(trip.to.key), d(trip.left), d(trip.arrived), d(trip.own), d(trip.flown),
            s(trip.passed.joinToString(",") { it.key }), s(trip.rings.joinToString(",")), s("${trip.serial}"), d(trip.lag), d(trip.mean)))
        val g = Certificate.Figures.of(trip, sky)
        out("$name.figures", listOf(g.serial, g.from, g.to, g.departed, g.arrived, g.elapsed, g.own, g.lag, g.seconds, g.km, g.au, g.mean, g.passed,
            g.light, g.fromName, g.toName, g.passedNames).map { s(it) })
        out("$name.statement", listOf(s(Certificate.statement(trip, sky))))
    }

    private fun answers() {
        // the tables and the plain arithmetic
        for (m in Moons.all) for (t in listOf(day, day + 1.234e7)) out("moon." + m.name, listOf(d(t), v(Moons.offset(m, t))))
        for (m in Belt.minors.take(12)) for (t in listOf(day, day - 3.3e7)) {
            out("minor.${m.number}", listOf(d(t), v(Belt.place(m, t)), v(Belt.quick(m, t)), v(Belt.drift(m, t))))
        }
        out("dust.sum", listOf(v(Belt.dustPlaces(day).fold(V.zero) { a, b -> a + b })))
        for (r in Rings.all) out("pole.${r.planet.key}", listOf(v(r.pole)))
        out("berth", Rings.berth.map { d(it) })
        for ((m, e) in listOf(0.3 to 0.1, -17.2 to 0.6, 3.1 to 0.95, 100.5 to 0.23)) out("kepler", listOf(d(Belt.kepler(m, e))))
        run {
            val a = V(0.3, -0.4, 0.86).unit(); val b = V(-0.5, 0.2, 0.1).unit()
            out("v", listOf(v(a.turned(b, 0.7)), v(a.turnedToward(b, 0.2)), d(a.angle(b)), d(a.lonLat.lon), d(a.lonLat.lat), v(V.heading(123.4, -56.7)),
                d(Transit.aberrated(1.1, 40_000.0)), d(Transit.doppler(0.4, 50_000.0)), d(Transit.ownRate(33_333.0))))
        }
        // the figures as words
        val l = Legends.draft
        for (x in listOf(0.0, 0.4, 9_999.4, 9_999.5, 35_786.0, 99_949.9, 99_950.0, 999_499.0, 999_500.0, 9_995_000.0, 14_959_787.07, 1.4e8, 1.495e9, 1e12,
            -5.0, 0.05, 2.5, 3.5, 12_345.5)) {
            out("figures", listOf(d(x), s(Figures.rangeLine(x, l)), s(Figures.span(x, l)), s(Figures.partOfLight(x)), s(Figures.clock(x)), s(Figures.elapsed(x, l)),
                s(Figures.heading(x)), s(Certificate.fixed(x, 3)), s(Certificate.fixed(x / 7, 0)), s(Certificate.span(x, millis = true)), s(Certificate.span(x)),
                s(Certificate.utc(x * 1000)), d(Figures.toGo(x, 59_958.0, true))))
        }
        // the flights
        run {
            val sky = TestStill()
            val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
            f.file(Plan(listOf(Leg.Past(Body.jupiter, 100_000.0), Leg.Steer(0.0, 45.0, 600.0), Leg.To(Body.mars, 10_000.0))))
            fly("multi", f, sky, 1000.0, 50_000.0)
            val g = Flight.over(Body.earth, 35_786.0, 0.0, sky)
            g.file(Plan(listOf(Leg.To(testBody("titan"), 5_000.0), Leg.Past(testBody("io"), 2_000.0), Leg.To(testBody("ceres"), 1_000.0))))
            fly("moons", g, sky, 2000.0, 3 * 86_400.0)
            val h = Flight.over(testBody("mimas"), 500.0, 0.0, sky)
            h.file(Plan(listOf(Leg.To(Body.earth, 400.0), Leg.To(testBody("vesta"), 10.0)), cruise = 0.5))
            fly("mimas", h, sky, 3000.0, 3 * 86_400.0)
            val c = Flight.over(Body.earth, 35_786.0, 0.0, sky)
            val far = TestStill(); far.places[Orb.MARS] = V(-1.5, 0.0, 0.0) * Transit.au
            c.file(Plan(listOf(Leg.To(Body.mars, 10_000.0))))
            fly("sun", c, far, 500.0, 5000.0)
            for (w in Warning.entries) {
                for (n in Transit.notices(c, w, 1200.0, far)) {
                    val k = when (val x = n.kind) {
                        is Notice.Kind.Warning -> listOf(s("warning"), s(x.body.key), d(x.seconds))
                        is Notice.Kind.Crashed -> listOf(s("crashed"), s(x.body.key))
                        is Notice.Kind.Arrived -> listOf(s("arrived"), s(x.body.key), s("${x.last}"))
                        is Notice.Kind.RingWarning -> listOf(s("ringWarning"), s(x.orb.key), d(x.seconds))
                        is Notice.Kind.Spent -> listOf(s("spent"), s(x.orb.key))
                    }
                    out("sun.notice.${w.minutes}", k + listOf(d(n.t)))
                }
            }
            // the rings
            val rings = Rings.saturn; val p = sky.places[Orb.SATURN]!!
            val side = rings.pole.cross(V(0.0, 0.0, 1.0)).unit(); val along = rings.pole.cross(side).unit()
            for (radius in listOf(119_900.0, 100_000.0, 80_000.0, 130_000.0, 139_820.0)) {
                fly("rings.${radius.toInt()}", testCoasting(p + side * radius + rings.pole * 3_000_000.0, -rings.pole, 200.0, sky, 0.0), sky, 20.0, 200.0)
            }
            val through = p + side * 105_000.0
            for (deg in listOf(0.3, 3.0, 20.0)) {
                val nose = (along - rings.pole * tan(deg * Math.PI / 180)).unit()
                fly("skim.$deg", testCoasting(through - nose * 2_000_000.0, nose, 200.0, sky, 0.0), sky, 20.0, 200.0)
            }
            // by hand
            val b = Flight.over(Body.earth, 400.0, 0.0, sky)
            for (k in 0 until 4000) {
                val hand = Controls(pitch = if (k % 700 < 200) 0.6 else 0.0, roll = if (k % 900 < 100) -1.0 else 0.0, yaw = if (k % 500 < 50) 0.5 else 0.0,
                    throttle = if (k < 300) 0.0 else if (k < 2500) 0.3 else 0.0)
                b.fly(hand, 0.02, sky)
                if (k % 400 == 399) state("hand.at", b)
            }
            for (e in b.log) out("hand.event", ev(e))
        }
        run {
            // a sky that moves
            val sky = Turning()
            val f = Flight.over(Body.earth, 35_786.0, day, sky)
            f.file(Plan(listOf(Leg.To(Body.moon, 100.0), Leg.Past(Body.venus, 20_000.0), Leg.To(testBody("titan"), 5_000.0), Leg.Steer(200.0, -10.0, 900.0),
                Leg.To(testBody("io"), 3_000.0), Leg.To(testBody("ceres"), 1_000.0))))
            fly("turning", f, sky, 2500.0, day + 4 * 86_400)
        }
    }

    private fun number(tok: String): Double = Double.fromBits(tok.substring(2).toULong(16).toLong())

    @Test fun theSameAnswersAsTheSwift() {
        answers()
        val want = testFixture("twin_flights.txt").trimEnd('\n').split("\n")
        assertEquals(want.map { it.substringBefore('|') }, lines.map { it.substringBefore('|') }, "the same answers in the same order")
        var figures = 0; var same = 0; var worst = 0.0; var where = ""
        for ((a, b) in want.zip(lines)) {
            val x = a.split("|"); val y = b.split("|")
            assertEquals(x.size, y.size, a)
            val label = x[0]
            for (i in 1 until x.size) {
                if (!x[i].startsWith("d:")) { assertEquals(x[i], y[i], "$label, part $i"); continue }
                figures += 1
                if (x[i] == y[i]) { same += 1; continue }
                val p = number(x[i]); val q = number(y[i]); val off = abs(p - q)
                val part = off / max(max(abs(p), abs(q)), 1e-300)
                if (off > worst) { worst = off; where = "$label, part $i: $p and $q" }
                assertTrue(part < PART || off < OUTRIGHT, "$label, part $i: the Swift has $p, this has $q")
            }
        }
        println("Transit twin: $same of $figures figures the same to the last bit; the rest differ by $worst at most ($where)")
    }

    private companion object {
        /** A figure may be off by this part of itself (a place ten astronomical units out by a millimeter), or by this much outright (km, seconds). */
        const val PART = 1e-12
        const val OUTRIGHT = 1e-6
    }
}
