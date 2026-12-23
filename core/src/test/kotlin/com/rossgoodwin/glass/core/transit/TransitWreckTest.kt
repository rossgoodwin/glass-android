package com.rossgoodwin.glass.core.transit

import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The crash report (TransitWreck.kt): each body's table, how far the model takes the craft, and the words.
// From TransitWreckTests.swift.
class TransitWreckTest {
    private val top = Transit.topSpeed
    /** Every table: each Orb's, each moon's and each asteroid's, and the Earth twice, over water and over land. */
    private val tables: List<Wreck.Profile> = Body.all.map { Wreck.profile(it) } + listOf(Wreck.profile(Body.earth, land = true))
    /** The bodies the reports are read for: every Orb, Titan with its air, and an airless moon and asteroid of each size. */
    private val sample: List<Body> = Orb.entries.map { Body.orb(it) } +
        listOf("Titan", "Io", "Phobos", "Ceres", "Vesta").mapNotNull { Body.named(it) }

    private fun assertLess(a: Double, b: Double, m: String = "") = assertTrue(a < b, "$m: $a < $b")
    private fun assertGreater(a: Double, b: Double, m: String = "") = assertTrue(a > b, "$m: $a > $b")

    // the tables

    @Test fun everyTableRunsInwardAndGetsHeavier() {
        val words = Wreck.Words.draft
        for (t in tables) {
            val name = t.body.key
            assertFalse(t.rows.isEmpty(), name)
            assertGreater(t.gravity, 0.0, name)
            var lastPressure = 0.0; val seen = ArrayList<String>()
            var solid = false
            for ((i, r) in t.rows.withIndex()) {
                val bottom = if (i + 1 < t.rows.size) t.rows[i + 1].top else t.body.radius
                assertLess(r.top, bottom, "$name ${r.key}: each row begins above the next")
                assertNotNull(words.layers[r.key], "$name ${r.key} has a name")
                when (val f = r.fill) {
                    is Wreck.Row.Fill.Gas -> {
                        assertFalse(solid, "$name ${r.key}: no gas under rock")
                        assertGreater(f.top, 0.0, "$name ${r.key}")
                        assertGreater(f.bottom, f.top, "$name ${r.key}: pressure rises with depth")
                        assertTrue(f.top >= lastPressure, "$name ${r.key}: and from row to row")
                        lastPressure = f.bottom
                    }
                    is Wreck.Row.Fill.Dense -> {
                        solid = true
                        assertGreater(f.top, 0.0, "$name ${r.key}")
                        assertTrue(f.bottom >= f.top, "$name ${r.key}: density does not fall with depth")
                    }
                }
                // a layer's rows stand together
                if (seen.lastOrNull() != r.key) { assertFalse(r.key in seen, "$name ${r.key} comes twice"); seen.add(r.key) }
            }
            assertEquals(seen, t.layers.map { it.key }, name)
            assertEquals(t.layers[0].top, t.rows[0].top, name)
            // a surface is where the gas stops and the level is
            if (t.hasSurface) {
                val first = t.rows.firstOrNull { it.fill is Wreck.Row.Fill.Dense }
                assertEquals(0.0, first?.top, name)
            }
            assertEquals(!t.hasSurface, t.level == Wreck.Level.BAR || t.level == Wreck.Level.PHOTOSPHERE, name)
        }
        assertEquals(Wreck.Level.SEA, Wreck.profile(Body.earth).level)
        assertEquals(Wreck.Level.SURFACE, Wreck.profile(Body.earth, land = true).level)
        assertEquals(listOf("thermosphere", "mesosphere", "stratosphere", "troposphere", "ocean", "crust", "mantle", "outerCore", "innerCore"),
            Wreck.profile(Body.earth).layers.map { it.key })
        assertEquals(listOf("thermosphere", "stratosphere", "haze", "ammonia", "hydrosulfide", "water", "molecular", "metallic", "core"),
            Wreck.profile(Body.jupiter).layers.map { it.key })
        // Pluto's air is in the table and marked as next to nothing
        assertEquals(true, Wreck.profile(Body.pluto).rows[0].trace)
        assertLess(Wreck.profile(Body.pluto).columnAboveLevel, 2.0)
        assertEquals(0.0, Wreck.profile(Body.moon).columnAboveLevel)
    }

    @Test fun theColumnsOfAir() {
        // the comparisons the surface results rest on: a change to the craft's figure shows here
        val earth = Wreck.profile(Body.earth).columnAboveLevel; val venus = Wreck.profile(Body.venus).columnAboveLevel
        assertEquals(10_332.0, earth, 5.0)
        assertEquals(1_038_000.0, venus, 1_000.0)
        assertEquals(164.0, Wreck.profile(Body.mars).columnAboveLevel, 1.0)
        assertEquals(1e5 / 24.79, Wreck.profile(Body.jupiter).columnAboveLevel, 1.0)
        assertLess(earth, Wreck.craftAreal, "the Earth's whole sky weighs less than the craft: it reaches the surface")
        assertGreater(venus, Wreck.craftAreal, "Venus's does not: the craft ends in the air")
        assertEquals(50_000.0, Wreck.craftAreal)
        assertEquals(1.0, Wreck.sweepFactor)
    }

    // the model

    @Test fun straightDownIntoJupiter() {
        val w = Wreck.of(Body.jupiter, top, 0.0)
        val layers = Wreck.profile(Body.jupiter).layers
        assertEquals(listOf("thermosphere", "stratosphere", "haze", "ammonia", "hydrosulfide", "water", "molecular"), w.entered.map { it.key })
        assertEquals("molecular", w.ended)
        assertEquals(6, w.passed)
        assertEquals(2, w.remained)
        assertEquals(layers.size, w.passed + 1 + w.remained)
        assertEquals(layers.take(7).map { it.top }, w.entered.map { it.began })
        // it ends where the gas above weighs what the craft does: 50,000 kg/m² at 24.79 m/s², 12.4 bar
        assertEquals(Wreck.craftAreal * 24.79, w.pressure!!, 100.0)
        assertGreater(w.depth, 68.0, "below the water clouds")
        assertLess(w.depth, 132.0, "above where the Galileo probe was last heard")
        assertLess(w.depth, 11_200.0 / 50, "and far above the metallic hydrogen")
        assertEquals(w.depth / Orb.JUPITER.radius, w.toCenter, 1e-12)
        // straight down, the slant is the drop from the table's top
        assertEquals(w.depth + 1_000, w.slant, 1e-6)
        assertEquals(w.slant, w.entered.fold(0.0) { a, p -> a + p.slant }, 1e-6)
        assertEquals(w.slant / top, w.seconds, 1e-12)
        assertEquals(680 / top, w.entered[0].seconds, 1e-12)
        assertFalse(w.reachedSurface)
        assertNull(w.rough)
        assertEquals(0.2, w.beta, 1e-12)
        assertEquals(Wreck.Level.BAR, w.level)
    }

    @Test fun aGrazeEndsShallower() {
        for (o in listOf(Body.jupiter, Body.saturn, Body.uranus, Body.neptune, Body.venus, Body.sun)) {
            val down = Wreck.of(o, top, 0.0); val graze = Wreck.of(o, top, 80.0)
            assertLess(graze.depth, down.depth, "$o")
            assertGreater(graze.slant, down.slant, "$o: and travels farther to get there")
            assertTrue(graze.passed <= down.passed, "$o")
            assertNull(graze.rough, "$o")
            // steeper is deeper, all the way round
            var last = down.depth
            var a = 10.0
            while (a <= 80) {
                val d = Wreck.of(o, top, a).depth
                assertLess(d, last, "$o at $a")
                last = d
                a += 10
            }
        }
        // at 60 degrees through thin flat air the slant is twice the drop, so it ends where half the gas lies above
        val j = Wreck.of(Body.jupiter, top, 60.0)
        assertEquals(Wreck.craftAreal * 24.79 / 2, j.pressure!!, Wreck.craftAreal * 24.79 * 0.01)
    }

    @Test fun theEarthAndVenus() {
        val sea = Wreck.of(Body.earth, top, 0.0)
        assertTrue(sea.reachedSurface)
        assertEquals("ocean", sea.ended)
        assertEquals(4, sea.passed, "the whole sky")
        assertEquals(4, sea.remained)
        assertNull(sea.pressure)
        // what the sky did not spend, spent in water
        assertEquals((Wreck.craftAreal - 10_332) / 1_025, sea.depth * 1000, 0.1)
        assertEquals(Wreck.Level.SEA, sea.level)
        assertEquals(sea, Wreck.of(Body.earth, top, 0.0, land = false))

        val land = Wreck.of(Body.earth, top, 0.0, land = true)
        assertTrue(land.reachedSurface)
        assertEquals("crust", land.ended)
        assertEquals((Wreck.craftAreal - 10_332) / 2_700, land.depth * 1000, 0.1)
        assertEquals(Wreck.Level.SURFACE, land.level)
        // tens of meters into rock, and no crater claimed
        assertTrue(land.depth * 1000 in 5.0..50.0)

        // shallow enough, and even the Earth's air is too much
        val skim = Wreck.of(Body.earth, top, 85.0)
        assertFalse(skim.reachedSurface)
        assertLess(skim.depth, 0.0)
        assertEquals("troposphere", skim.ended)

        val venus = Wreck.of(Body.venus, top, 0.0)
        assertFalse(venus.reachedSurface)
        assertLess(venus.depth, 0.0, "it ends above the ground")
        assertGreater(venus.depth, -48.0, "and below the cloud decks")
        assertEquals("lowerHaze", venus.ended)
        assertTrue("acid" in venus.entered.map { it.key })
        assertEquals(Wreck.craftAreal * 8.87, venus.pressure!!, 100.0)
        assertEquals(0.0, venus.toCenter)
    }

    @Test fun theAirlessAndTheNearlyAirless() {
        val moon = Wreck.of(Body.moon, top, 0.0)
        assertTrue(moon.reachedSurface)
        val air = Wreck.profile(Body.moon).rows.filter { it.fill is Wreck.Row.Fill.Gas }
        assertTrue(air.isEmpty(), "no layer of air")
        assertEquals("regolith", moon.entered[0].key)
        assertEquals(0.0, moon.entered[0].began)
        assertEquals("crust", moon.ended)
        assertTrue(moon.depth * 1000 in 10.0..40.0, "${moon.depth}")
        assertEquals("crust", Wreck.of(Body.mercury, top, 0.0).ended)

        val mars = Wreck.of(Body.mars, top, 0.0)
        assertTrue(mars.reachedSurface)
        assertEquals(3, mars.passed)
        assertEquals("crust", mars.ended)
        val pluto = Wreck.of(Body.pluto, top, 0.0)
        assertTrue(pluto.reachedSurface)
        assertEquals(listOf("nitrogen", "ice"), pluto.entered.map { it.key })
        assertEquals((Wreck.craftAreal - 1.6) / 920, pluto.depth * 1000, 0.5)

        // flat along the Moon's ground there is nothing to sweep: said, not dressed up
        val flat = Wreck.of(Body.moon, top, 90.0)
        assertEquals(Wreck.Rough.GRAZING, flat.rough)
        assertEquals(0.0, flat.depth, 1e-9)
        assertEquals(0, flat.passed)
        assertTrue(flat.lines().last().contains("grazed the Moon"))
    }

    @Test fun theSunAndTheOtherGiants() {
        val sun = Wreck.of(Body.sun, top, 0.0)
        assertEquals("convection", sun.ended)
        assertEquals(4, sun.passed)
        assertEquals(2, sun.remained)
        assertTrue(sun.depth in 1_000.0..10_000.0, "${sun.depth}")
        assertLess(sun.toCenter, 0.02)
        assertEquals(Wreck.craftAreal * 274, sun.pressure!!, 1e4)

        val saturn = Wreck.of(Body.saturn, top, 0.0)
        assertEquals(4, saturn.passed)
        assertEquals("hydrosulfide", saturn.ended)
        val uranus = Wreck.of(Body.uranus, top, 0.0)
        assertEquals(4, uranus.passed)
        assertEquals("sulfide", uranus.ended)
        val neptune = Wreck.of(Body.neptune, top, 0.0)
        assertEquals(4, neptune.passed)
        assertEquals("sulfide", neptune.ended)

        // a heavier craft gets deeper, and the factor is the same thing the other way up
        val heavy = Wreck.of(Body.saturn, top, 0.0, areal = 200_000.0)
        assertGreater(heavy.depth, saturn.depth)
        assertEquals(saturn.depth, Wreck.of(Body.saturn, top, 0.0, areal = 200_000.0, factor = 4.0).depth, 1e-6)
    }

    @Test fun energyAtAFifthOfLight() {
        val c = Transit.c * 1000; val gamma = 1 / sqrt(1 - 0.04)
        val e = Wreck.kinetic(top)
        assertEquals(1.0, e / ((gamma - 1) * c * c), 1e-12)
        assertEquals(1.8533e15, e, 1e11)
        val w = Wreck.of(Body.jupiter, top, 0.0)
        assertEquals(e, w.energy)
        assertEquals(0.443, w.megatons, 0.0005)
        // slow, it is the schoolbook half m v squared
        assertEquals(1.0, Wreck.kinetic(5.0) / (0.5 * 5_000 * 5_000), 1e-9)
        assertEquals(0.0, Wreck.kinetic(0.0))
    }

    @Test fun slowIsFlagged() {
        val slow = Wreck.of(Body.jupiter, 2.0, 0.0)
        assertEquals(Wreck.Rough.SLOW, slow.rough)
        assertEquals(Wreck.of(Body.jupiter, top, 0.0).depth, slow.depth, "the depth does not go by speed")
        val lines = slow.lines()
        assertTrue(lines.last().startsWith("Below 3 km/s"))
        assertFalse(lines.any { it.contains("took") }, "no time is claimed for it")
        assertNull(Wreck.of(Body.jupiter, 3.0, 0.0).rough)
        // stopped, backward, or not a number: still an answer, still flagged
        for (v in listOf(0.0, -5.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val w = Wreck.of(Body.earth, v, Double.NaN)
            assertEquals(Wreck.Rough.SLOW, w.rough)
            assertEquals(0.0, w.seconds)
            assertEquals(0.0, w.angle)
            assertTrue(w.depth.isFinite())
            for (l in w.lines()) assertFalse(l.contains("nan") || l.contains("inf") || l.contains("{") || l.contains("NaN") || l.contains("Inf"), l)
        }
        assertEquals(90.0, Wreck.of(Body.earth, 20.0, 120.0).angle)
    }

    // from a flight

    @Test fun aFlightIntoJupiter() {
        // a Mars put far beyond Jupiter, and Jupiter moved to half its radius off the craft's line there: the line
        // meets a ball half a radius off its middle at thirty degrees from straight down
        val sky = WreckStill()
        sky.places[Orb.MARS] = V(-1.0, 10.4, 0.0) * Transit.au
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        val from = f.craft.at
        val along = (sky.places[Orb.MARS]!! - from).unit(); val side = along.cross(Transit.north).unit()
        sky.places[Orb.JUPITER] = from + along * (5.3 * Transit.au) + side * (Orb.JUPITER.radius * 0.5)
        assertNull(Wreck.of(f, sky), "nothing to report yet")
        f.file(Plan(listOf(Leg.To(Body.mars, 10_000.0))))
        f.advance(2 * 86_400.0, sky)
        assertEquals(Status.Crashed(Body.jupiter), f.status)
        val w = Wreck.of(f, sky) ?: throw AssertionError("no report")
        assertEquals(Body.jupiter, w.body)
        assertEquals(Transit.topSpeed, w.speed, 1.0)
        // the angle by another road: how far the craft's line passes from Jupiter's middle, over its radius
        val r = f.craft.at - sky.places[Orb.JUPITER]!!
        assertEquals(Orb.JUPITER.radius, r.length, 1.0)
        val miss = r.cross(f.craft.nose).length
        assertEquals(miss / Orb.JUPITER.radius, sin(w.angle * Math.PI / 180), 1e-6)
        assertLess(r.dot(f.craft.nose), 0.0, "going in")
        // and it is the thirty degrees the sky was set up for
        assertEquals(30.0, w.angle, 1.0)
        assertEquals(Wreck.of(Body.jupiter, w.speed, w.angle), w)
        assertEquals("molecular", w.ended)
        assertTrue(w.lines()[0].startsWith("The craft entered Jupiter at 59,958 km/s, "))

        // straight at the Sun
        val sun = WreckStill()
        sun.places[Orb.MARS] = V(-1.5, 0.0, 0.0) * Transit.au
        val g = Flight.over(Body.earth, 35_786.0, 0.0, sun)
        g.file(Plan(listOf(Leg.To(Body.mars, 10_000.0))))
        g.advance(86_400.0, sun)
        val s = Wreck.of(g, sun)
        assertEquals(Body.sun, s?.body)
        assertEquals("convection", s?.ended)
        assertLess(s?.angle ?: 90.0, 10.0)
    }

    // the words

    @Test fun theReadBack() {
        val w = Wreck.of(Body.jupiter, top, 12.0)
        val lines = w.lines()
        assertEquals("The craft entered Jupiter at 59,958 km/s, 12 degrees from vertical.", lines[0])
        assertEquals("It passed through the thermosphere, the stratosphere, the haze, the ammonia clouds, the ammonium hydrosulfide clouds, and the water clouds.", lines[1])
        assertEquals("It ended ${Wreck.length(w.depth)} below the one-bar level, in the molecular hydrogen.", lines[2])
        assertTrue(lines[3].startsWith("The pressure there was 12."), lines[3])
        assertTrue(lines[4].endsWith("percent of the way to the center."), lines[4])
        assertEquals("Entry to end took ${Wreck.time(w.seconds)} seconds.", lines[5])
        assertEquals("Six layers passed. Two remained.", lines[6])
        assertEquals("Each kilogram of the craft arrived with 1,853,000,000,000,000 joules, the energy of 440 kilotons of TNT.", lines[7])
        assertEquals("This is a model: the craft is taken to end once it has swept up its own mass.", lines[8])
        assertEquals(9, lines.size)
        assertEquals("The craft entered Jupiter and ended in the molecular hydrogen. Six layers passed.", w.notice())

        val venus = Wreck.of(Body.venus, top, 0.0).lines()
        assertTrue(venus[2].startsWith("It ended 3") && venus[2].endsWith(" km above the surface, in the lower haze."), venus[2])
        val sea = Wreck.of(Body.earth, top, 0.0).lines()
        assertEquals("It ended 39 m below sea level, in the ocean.", sea[2])
        val moon = Wreck.of(Body.moon, top, 0.0)
        assertEquals("It passed through the regolith.", moon.lines()[1])
        assertTrue("One layer passed. Two remained." in moon.lines())
        assertEquals("The craft entered Mercury and ended in the regolith. No layers passed.", Wreck.of(Body.mercury, top, 90.0).notice())

        // the caller's words go in whole
        val d = Wreck.Words.draft
        val words = d.copy(entry = "{body}: {speed}", layers = d.layers + ("molecular" to "the soup"))
        assertEquals("Jupiter: 59,958", w.lines(words)[0])
        assertTrue(w.lines(words)[2].endsWith("in the soup."))
    }

    @Test fun theDraftsKeepTheVoice() {
        val words = Wreck.Words.draft
        val templates = listOf(words.entry, words.through, words.end, words.endAbove, words.endAt, words.pressure, words.fraction,
            words.took, words.passedNone, words.passedOne, words.passedMany, words.leftNone, words.leftOne,
            words.leftMany, words.energy, words.model, words.slow, words.grazing, words.notice)
        val all = templates + words.layers.values + words.bodies.values + words.levels.values + words.numbers
        for (s in all) {
            assertFalse(s.contains("—") || s.contains("–") || s.contains("--"), s)
            assertFalse(s.contains("AI"), s)
            assertFalse(s.isEmpty())
        }
        for (l in Wreck.Level.entries) assertNotNull(words.levels[l])
        for (o in Orb.entries) assertNotNull(words.bodies[o])
        // every sentence of every report is filled, ends with a period, and the notice fits
        var longest = 0
        for (o in sample) {
            for (land in listOf(false, true)) {
                if (!(land == false || o == Body.earth)) continue
                for (a in listOf(0.0, 30.0, 60.0, 80.0, 85.0, 89.0, 90.0)) {
                    for (v in listOf(top, 30.0, 1.0)) {
                        val w = Wreck.of(o, v, a, land = land)
                        assertEquals(Wreck.profile(o, land = land).layers.size, w.passed + 1 + w.remained)
                        assertEquals(w.passed + 1, w.entered.size)
                        assertTrue(w.slant >= 0 && w.depth.isFinite())
                        for (l in w.lines()) {
                            assertFalse(l.contains("{") || l.contains("}"), l)
                            assertTrue(l.endsWith("."), l)
                            assertFalse(l.contains("  "), l)
                        }
                        val n = w.notice()
                        assertFalse(n.contains("{"), n)
                        longest = maxOf(longest, n.length)
                        assertTrue(n.length < 110, n)
                    }
                }
            }
        }
        assertTrue(longest > 60)
    }

    @Test fun figuresAsText() {
        assertEquals("60,000", Wreck.significant(59_958.49, 3))
        assertEquals("0.0023", Wreck.significant(0.00231, 2))
        assertEquals("12.4", Wreck.significant(12.41, 3))
        assertEquals("137", Wreck.significant(137.2, 3))
        assertEquals("1,853,000,000,000,000", Wreck.significant(1.8533e15, 4))
        assertEquals("0", Wreck.significant(0.0, 3))
        assertEquals("0", Wreck.significant(-4.0, 3))
        assertEquals("132 km", Wreck.length(132.4))
        assertEquals("38 km", Wreck.length(-37.6))
        assertEquals("3,849 km", Wreck.length(3_849.0))
        assertEquals("3.7 km", Wreck.length(3.72))
        assertEquals("39 m", Wreck.length(0.0387))
        assertEquals("4.2 m", Wreck.length(0.0042))
        assertEquals("0.0023", Wreck.time(0.00231))
        assertEquals("1.68", Wreck.time(1.6789))
        assertEquals("59,958", Wreck.kmPerSecond(59_958.4916))
        assertEquals("7.8", Wreck.kmPerSecond(7.84))
        assertEquals("440 kilotons", Wreck.tnt(1.8533e15))
        assertEquals("1.0 megatons", Wreck.tnt(4.184e15))
        assertEquals("110 tons", Wreck.tnt(4.5e8 * 1000))
        assertEquals("3.0 kilograms", Wreck.tnt(1.25e7))
        val words = Wreck.Words.draft
        assertEquals("No layers passed. None remained.", words.passed(0) + " " + words.left(0))
        assertEquals("One layer passed. One remained.", words.passed(1) + " " + words.left(1))
        assertEquals("Twelve layers passed. 13 remained.", words.passed(12) + " " + words.left(13))
    }

    @Test fun theSameCrashReadsTheSame() {
        val a = Wreck.of(Body.neptune, 41_234.5, 37.25); val b = Wreck.of(Body.neptune, 41_234.5, 37.25)
        assertEquals(a, b)
        assertEquals(a.lines(), b.lines())
        // and it survives being kept
        val kept = Wreck.fromJson(a.toJson())
        assertEquals(a.lines(), kept.lines())
        assertEquals(a.entered, kept.entered)
    }

    /** The record is the one the iOS app writes: a report its coder wrote reads here, and comes back the same. */
    @Test fun aReportKeptByTheSwiftReadsHere() {
        val text = TransitWreckTest::class.java.getResourceAsStream("/transit/wreck_kept.json")!!.use { String(it.readBytes(), Charsets.UTF_8) }
        val a = Wreck.of(Body.neptune, 41_234.5, 37.25)
        val kept = Wreck.fromJson(text)
        assertEquals(a.lines(), kept.lines())
        assertEquals(a.entered.map { it.key }, kept.entered.map { it.key })
        assertEquals(a.level, kept.level); assertEquals(a.rough, kept.rough); assertEquals(a.body, kept.body)
        assertEquals(a.depth, kept.depth, 1e-9 * kotlin.math.abs(a.depth))
        assertEquals(a.pressure!!, kept.pressure!!, 1e-9 * kept.pressure!!)
        assertEquals(Kept.obj(Kept.read(text)).keys, Kept.obj(Kept.read(a.toJson())).keys, "the same fields")
        val ring = TransitWreckTest::class.java.getResourceAsStream("/transit/wreck_ringed_kept.json")!!.use { String(it.readBytes(), Charsets.UTF_8) }
        val r = Wreck.Ringed.fromJson(ring)
        assertEquals(Orb.SATURN, r.planet); assertEquals("saturn.b", r.band); assertEquals(1, r.crossings)
        assertEquals(Kept.obj(Kept.read(ring)).keys, Kept.obj(Kept.read(r.toJson())).keys, "the same fields")
        assertEquals(r, Wreck.Ringed.fromJson(r.toJson()))
    }

    /** Not a test of anything: prints each body's report for a session to read. */
    @Test fun printEveryReport() {
        for (o in sample) {
            val w = Wreck.of(o, top, 0.0)
            println("WRECK ${o.key}: passed ${w.passed} ended ${w.ended} depth ${w.depth} p ${w.pressure ?: -1.0} s ${w.seconds}")
            for (l in w.lines()) println("WRECK   $l")
            println("WRECK   [" + w.notice() + "]")
        }
    }


    /**
     * The same reports the Swift makes: answers written by the Swift itself (twin_wreck_reports.json) for every Orb,
     * Titan, and an airless moon and asteroid of each size, straight down to flat, fast and slow, fresh and worn by
     * the rings. Every sentence word for word; the depth, the slant and the pressure to a part in a thousand million.
     */
    @Test fun theSwiftsReports() {
        val twin = JSONArray(resource("twin_wreck_reports.json"))
        var worst = 0.0
        for (k in 0 until twin.length()) {
            val t = twin.getJSONObject(k)
            val body = Body.all.first { it.key == t.getString("body") }
            val w = Wreck.of(body, t.getDouble("speed"), t.getDouble("angle"), land = t.getBoolean("land"), worn = t.getDouble("worn"))
            val what = "${body.key} at ${t.getDouble("angle")} degrees, ${t.getDouble("speed")} km/s"
            assertEquals((0 until t.getJSONArray("lines").length()).map { t.getJSONArray("lines").getString(it) }, w.lines(), what)
            assertEquals(t.getString("notice"), w.notice(), what)
            for ((name, mine) in listOf("depth" to w.depth, "slant" to w.slant, "pressure" to (w.pressure ?: -1.0))) {
                val theirs = t.getDouble(name)
                val off = abs(mine - theirs) / max(1e-6, abs(theirs))
                worst = max(worst, off)
                assertTrue(off < 1e-9, "$what: $name $mine against $theirs")
            }
        }
        println("The crash report against the Swift's: ${twin.length()} reports, the widest difference in a figure $worst of it")
        assertTrue(twin.length() > 300)
        val ring = JSONObject(resource("twin_wreck_ringed.json"))
        val r = Wreck.Ringed.fromJson(resource("wreck_ringed_kept.json"))
        assertEquals((0 until ring.getJSONArray("lines").length()).map { ring.getJSONArray("lines").getString(it) }, r.lines())
        assertEquals(ring.getString("notice"), r.notice())
    }

    private fun resource(name: String): String =
        TransitWreckTest::class.java.getResourceAsStream("/transit/$name")!!.use { String(it.readBytes(), Charsets.UTF_8) }
}
