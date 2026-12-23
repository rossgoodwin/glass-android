package com.rossgoodwin.glass.core.transit

import kotlin.math.tan
import org.json.JSONArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// What the flight leaves with the phone: which notifications for which flight, their words, their names, the rule
// for taking the old ones back, and the one warning for an approach. From TransitPostingsTests.swift.
class TransitPostingsTest {
    /** The Earth to Mars with the Sun between: the autopilot does not look, so it ends in the Sun in about 41 minutes. */
    private fun intoTheSun(): Pair<Flight, WreckFlightStill> {
        val sky = WreckFlightStill()
        sky.places[Orb.MARS] = V(-1.5, 0.0, 0.0) * Transit.au
        val f = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        f.file(Plan(listOf(Leg.To(Body.mars, 10_000.0))))
        return f to sky
    }

    @Test fun oneWarningThenTheCrashInWords() {
        val (f, sky) = intoTheSun()
        val before = f.copy()
        val r = Postings.plan(f, Warning.FIVE, 0.0, null, sky)
        val p = r.postings
        assertEquals(listOf("transit.warning", "transit.crash"), p.map { it.id })
        assertEquals(listOf(Posting.Tap.WARNING, Posting.Tap.CRASH), p.map { it.tap })
        assertEquals(300.0, p[1].due - p[0].due, 1e-6)
        assertEquals("Crash warning", p[0].title)
        assertEquals("The craft enters the Sun in 5 minutes.", p[0].body)
        assertEquals("The flight is over", p[1].title)
        // the report's own line, from the flight as it ends
        assertTrue(p[1].body.startsWith("The craft entered the Sun and ended in the "), p[1].body)
        assertTrue(p[1].body.endsWith(" passed."), p[1].body)
        assertTrue(p[1].body.length < 110)
        assertEquals(mapOf("kind" to "crash", "body" to "sun"), p[1].info)
        assertEquals(Warned("sun", p[0].due, p[1].due), r.warned)
        // the warning off: the crash alone, and nothing to remember
        val off = Postings.plan(f, Warning.OFF, 0.0, null, sky)
        assertEquals(listOf("transit.crash"), off.postings.map { it.id })
        assertNull(off.warned)
        // the flight handed in is left as it was, and the same question has the same answer
        assertEquals(p, Postings.plan(f, Warning.FIVE, 0.0, null, sky).postings)
        assertEquals(before, f)
    }

    @Test fun anApproachIsWarnedOfOnce() {
        val (f, sky) = intoTheSun()
        // twenty minutes in with thirty chosen: the warning at once, with what is left, in whole minutes
        val first = Postings.plan(f, Warning.THIRTY, 1200.0, null, sky)
        assertEquals(listOf("transit.warning", "transit.crash"), first.postings.map { it.id })
        assertEquals(1200 + Postings.soonest, first.postings[0].due)
        val crash = first.postings[1].due
        val minutes = roundAway((crash - 1200) / 60).toInt()
        assertEquals("The craft enters the Sun in $minutes minutes.", first.postings[0].body)
        val mark = first.warned ?: throw AssertionError("nothing remembered")
        assertEquals(crash, mark.crash)
        // asked again before the system could have delivered it: the warning is left again, in the old one's place
        val soon = Postings.plan(f, Warning.THIRTY, 1200.5, mark, sky)
        assertEquals(listOf("transit.warning", "transit.crash"), soon.postings.map { it.id })
        // asked again once it has been given (the app left a second time): the crash alone, the mark kept
        val again = Postings.plan(f, Warning.THIRTY, 1500.0, mark, sky)
        assertEquals(listOf("transit.crash"), again.postings.map { it.id })
        assertEquals(mark, again.warned)
        // a warning remembered for another body, or for a crash time that has passed, is another approach
        val other = Warned("moon", 100.0, 5000.0)
        assertEquals(2, Postings.plan(f, Warning.THIRTY, 1500.0, other, sky).postings.size)
        val past = Warned("sun", 100.0, 1400.0)
        val fresh = Postings.plan(f, Warning.THIRTY, 1500.0, past, sky)
        assertEquals(2, fresh.postings.size)
        assertEquals(crash, fresh.warned?.crash)
        // a warning left for later and not yet due is not a warning given
        val ahead = Postings.plan(f, Warning.FIVE, 0.0, null, sky)
        assertEquals(2, Postings.plan(f, Warning.FIVE, 60.0, ahead.warned, sky).postings.size)
        // under a minute left: no warning, the crash only; after it, nothing, and nothing remembered
        assertEquals(listOf("transit.crash"), Postings.plan(f, Warning.FIVE, crash - 30, null, sky).postings.map { it.id })
        val after = Postings.plan(f, Warning.FIVE, crash + 5, mark, sky)
        assertTrue(after.postings.isEmpty())
        assertNull(after.warned)
    }

    @Test fun theMarkStandsOnlyForItsOwnApproach() {
        val w = Warned("sun", 100.0, 400.0)
        assertTrue(w.stands("sun", 100.0)); assertTrue(w.stands("sun", 399.0))
        assertFalse(w.stands("sun", 99.0), "not yet due")
        assertFalse(w.stands("sun", 400.0), "its crash time has passed")
        assertFalse(w.stands("moon", 200.0))
        // and it keeps: the same record the iOS app writes
        assertEquals(w, Warned.fromJson(w.toJson()))
        assertEquals(w, Warned.fromJson("{\"body\":\"sun\",\"due\":100,\"crash\":400}"))
    }

    @Test fun everyStopIsToldAndTheLastCarriesTheCertificate() {
        val sky = WreckFlightStill()
        sky.places[Orb.MARS] = V(1.5, 0.5, 0.0) * Transit.au
        val f = Flight.over(Body.earth, 35_786.0, 1000.0, sky)
        f.file(Plan(listOf(Leg.To(Body.venus, 400.0), Leg.Past(Body.mercury, 5_000.0), Leg.To(Body.mars, 10_000.0))))
        val r = Postings.plan(f, Warning.FIFTEEN, 1000.0, null, sky)
        assertEquals(listOf("transit.arrival.0", "transit.arrival.1"), r.postings.map { it.id })
        assertEquals(listOf(Posting.Tap.ARRIVAL, Posting.Tap.ARRIVAL), r.postings.map { it.tap })
        assertEquals("Holding over Venus.", r.postings[0].body)
        assertEquals("Holding over Mars. A certificate of trip completion is waiting in Trip.", r.postings[1].body)
        assertEquals(mapOf("kind" to "arrival", "body" to "mars"), r.postings[1].info)
        assertNull(r.warned)
        // the certificate's clause can be dropped
        val words = PostingWords().copy(certificate = "")
        val plain = Postings.plan(f, Warning.OFF, 1000.0, null, sky, words = words)
        assertEquals("Holding over Mars.", plain.postings[1].body)
        // with Venus reached, only Mars is left, under the first name
        val later = Postings.plan(f, Warning.OFF, r.postings[0].due + 1, null, sky)
        assertEquals(listOf("transit.arrival.0"), later.postings.map { it.id })
        assertTrue(later.postings[0].body.startsWith("Holding over Mars."))
        assertEquals(listOf("transit.arrival.1"), Postings.stale(listOf("transit.arrival.0", "transit.arrival.1"), later.postings))
        // a craft holding with no plan has nothing to tell
        val idle = Flight.over(Body.earth, 35_786.0, 0.0, sky)
        assertTrue(Postings.plan(idle, Warning.THIRTY, 50.0, null, sky).postings.isEmpty())
    }

    @Test fun anEndInTheRingsIsACrash() {
        val sky = WreckFlightStill(); val rings = Rings.saturn; val p = sky.places[Orb.SATURN]!!
        val side = rings.pole.cross(V(0.0, 0.0, 1.0)).unit(); val along = rings.pole.cross(side).unit()
        val nose = (along - rings.pole * tan(0.3 * Math.PI / 180)).unit()
        val f = wreckCoasting(p + side * 105_000.0 - nose * 40_000_000.0, nose, 2_000.0, sky, 0.0)
        val r = Postings.plan(f, Warning.FIVE, 0.0, null, sky)
        assertEquals(listOf("transit.warning", "transit.crash"), r.postings.map { it.id })
        assertEquals("The craft ends in the rings of Saturn in 5 minutes.", r.postings[0].body)
        assertEquals("The craft ended in the B ring of the rings of Saturn.", r.postings[1].body)
        assertEquals("The flight is over", r.postings[1].title)
        assertEquals("saturn", r.warned?.body)
    }

    @Test fun onlyTheFlightsOwnAreTakenBack() {
        val keep = listOf(Posting("transit.crash", Posting.Tap.CRASH, 10.0, "", "", "sun"))
        val pending = listOf("siren-first-1", "transit.warning", "transit.crash", "transit.arrival.0", "other", "transitory")
        assertEquals(listOf("transit.warning", "transit.arrival.0"), Postings.stale(pending, keep))
        assertEquals(listOf("transit.warning", "transit.crash", "transit.arrival.0"), Postings.stale(pending, emptyList()))
        // the songs' notifications are never the flight's (their names are written out here: this module has no twin of the Swift's Siren)
        assertFalse(Postings.own("siren-first-1"), "the songs' notifications are never the flight's")
        assertEquals("transit", Postings.thread); assertNotEquals("siren", Postings.thread)
        // never sooner than the system can deliver
        assertEquals(6.0, Postings.delay(keep[0], 4.0))
        assertEquals(1.0, Postings.delay(keep[0], 9.8))
        assertEquals(1.0, Postings.delay(keep[0], 50.0))
    }

    @Test fun theTimeToGoInWholeMinutes() {
        val w = PostingWords.draft
        assertEquals("5 minutes", w.span(300.0)); assertEquals("30 minutes", w.span(1800.0))
        assertEquals("1 minute", w.span(60.0)); assertEquals("1 minute", w.span(89.0)); assertEquals("2 minutes", w.span(91.0))
        assertEquals("3 minutes", w.span(204.0))
    }

    @Test fun noWordBreaksTheVoice() {
        val w = PostingWords.draft
        for (s in listOf(w.warningTitle, w.warning, w.ringWarning, w.minute, w.minutes, w.crashTitle, w.crash, w.arrivalTitle, w.arrived, w.certificate)) {
            assertFalse(s.contains("—")); assertFalse(s.contains("!")); assertFalse(s.contains("AI")); assertFalse(s.contains("crew"))
        }
    }

    /** The caller's answer for land or sea reaches the crash's own line. */
    @Test fun landOrSeaIsTheCallers() {
        // a craft about to go straight down into the Earth: over water the report ends in the ocean, over land in the crust
        val sky = WreckFlightStill()
        val earth = sky.places[Orb.EARTH]!!
        val out = V(0.0, 0.0, 1.0)
        val f = wreckCoasting(earth + out * (Orb.EARTH.radius + 3_000_000.0), -out, 2_000.0, sky, 0.0)
        val wet = Postings.plan(f, Warning.OFF, 0.0, null, sky, land = { _, _ -> false }).postings.single()
        val dry = Postings.plan(f, Warning.OFF, 0.0, null, sky, land = { g, _ -> if (g.status == Status.Crashed(Body.earth)) true else null }).postings.single()
        assertEquals("The craft entered the Earth and ended in the ocean. Four layers passed.", wet.body)
        assertEquals("The craft entered the Earth and ended in the crust. Four layers passed.", dry.body)
    }


    /** The same postings the Swift makes for the same flights: names, times, titles and words (twin_postings.json). */
    @Test fun theSwiftsPostings() {
        val twin = JSONArray(TransitPostingsTest::class.java.getResourceAsStream("/transit/twin_postings.json")!!.use { String(it.readBytes(), Charsets.UTF_8) })
        val (sun, sunSky) = intoTheSun()
        val sky = WreckFlightStill()
        sky.places[Orb.MARS] = V(1.5, 0.5, 0.0) * Transit.au
        val stops = Flight.over(Body.earth, 35_786.0, 1000.0, sky)
        stops.file(Plan(listOf(Leg.To(Body.venus, 400.0), Leg.Past(Body.mercury, 5_000.0), Leg.To(Body.mars, 10_000.0))))
        assertEquals(5, twin.length())
        for (k in 0 until twin.length()) {
            val t = twin.getJSONObject(k)
            val warning = Warning.of(t.getInt("warning"))!!
            val r = if (k < 4) Postings.plan(sun, warning, t.getDouble("now"), null, sunSky) else Postings.plan(stops, warning, t.getDouble("now"), null, sky)
            fun strings(name: String) = (0 until t.getJSONArray(name).length()).map { t.getJSONArray(name).getString(it) }
            assertEquals(strings("ids"), r.postings.map { it.id }, "$k")
            assertEquals(strings("bodies"), r.postings.map { it.body }, "$k")
            assertEquals(strings("titles"), r.postings.map { it.title }, "$k")
            val dues = t.getJSONArray("dues")
            for (i in 0 until dues.length()) assertEquals(dues.getDouble(i), r.postings[i].due, 1e-6, "$k: due $i")
            val warned = strings("warned")
            if (warned.isEmpty()) assertNull(r.warned, "$k") else {
                assertEquals(warned[0], r.warned?.body, "$k")
                assertEquals(warned[1].toDouble(), r.warned!!.due, 1e-6, "$k")
                assertEquals(warned[2].toDouble(), r.warned?.crash ?: Double.NaN, 1e-6, "$k")
            }
        }
    }
}
