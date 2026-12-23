package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.DrawOp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The certificate beside the flight's picture: when its card comes up, the card's figures, the file's name.
// From TransitCertificateDeskTests.swift.
class TransitCertificateDeskTest {
    private val C = Certificate
    private val day = CertTrips.day
    private val sky = CertTrips.sky

    /** A craft over the Earth with a plan to Mars filed, not yet flown. */
    private fun filed(): Flight {
        val f = Flight.over(Body.earth, 35_786.0, day, sky)
        f.file(Plan(listOf(Leg.To(Body.mars, 10_000.0))))
        return f
    }

    @Test fun theCardComesUpForATripCompletedWhileAway() {
        val kept = filed()
        val now = kept.copy()
        now.advance(day + 3 * 86_400, sky)
        val trip = C.completed(kept, now)
        assertNotNull(trip, "kept in flight, found holding at the plan's end")
        assertEquals(now.trip, trip)
        // the same flight kept as it stands now and opened again later: shown already
        val later = now.copy()
        later.advance(day + 4 * 86_400, sky)
        assertNotNull(later.trip, "the trip stays within reach while the craft holds")
        assertEquals(now.trip, later.trip, "and it is the same trip, to the last figure")
        assertNull(C.completed(now, later))
        // still flying: none
        val midway = kept.copy()
        midway.advance(day + 60, sky)
        assertNull(C.completed(kept, midway))
        // a craft with no plan has no trip, kept or not
        val idle = Flight.over(Body.earth, 35_786.0, day, sky)
        assertNull(C.completed(null, idle))
        assertNull(C.completed(idle, idle))
        // nothing kept to compare with: the trip found is shown
        assertEquals(now.trip, C.completed(null, now))
    }

    @Test fun onlyThePlansLastArrivalIsATrip() {
        val f = Flight.over(Body.earth, 35_786.0, day, sky)
        f.file(Plan(listOf(Leg.To(Body.moon, 5_000.0), Leg.To(Body.mars, 10_000.0))))
        var sawMoon = false
        // stepped a minute at a time, as an open app would see it: no trip while a leg is still to fly
        var t = day
        while (t < day + 2 * 86_400 && f.trip == null) {
            t += 60
            val events = f.advance(t, sky)
            for (e in events) {
                if (e is Event.Reached && e.body == Body.moon) { sawMoon = true; assertNull(C.completed(null, f)?.takeIf { it.to == Body.moon }) }
            }
        }
        assertTrue(sawMoon)
        assertEquals(Body.mars, f.trip?.to)
        assertEquals(Body.earth, f.trip?.from)
    }

    @Test fun aNewPlanOrANewCraftPutsTheTripOutOfReach() {
        val f = filed()
        f.advance(day + 3 * 86_400, sky)
        assertNotNull(f.trip)
        val again = f.copy()
        again.file(Plan(listOf(Leg.To(Body.earth, 35_786.0))))
        assertNull(again.trip, "a new plan filed: the old trip is gone")
        val cleared = f.copy()
        cleared.file(Plan(emptyList()))
        assertNull(cleared.trip, "the plan cleared: gone too")
    }

    @Test fun theCardsFiguresAreTheSheets() {
        val trip = CertTrips.mars; val words = Certificate.Words.draft
        val facts = C.facts(trip, sky)
        val f = Certificate.Figures.of(trip, sky)
        assertEquals(listOf(words.from, words.to, words.flown, words.elapsed, words.lag), facts.map { it.label })
        assertEquals(listOf(f.from, f.to, f.km, f.elapsed, f.lag), facts.map { it.value })
        assertEquals("Earth", facts[0].value); assertEquals("Mars", facts[1].value)
        assertTrue(facts[2].value.endsWith(" km")); assertTrue(facts[4].value.endsWith(" s"))
        // every one of them stands on the sheet itself
        val texts: List<String> = C.picture(trip, sky).ops.mapNotNull { (it as? DrawOp.Text)?.words?.text }
        for (fact in facts.drop(2)) assertTrue(texts.any { it.contains(fact.value) }, fact.value)
    }

    @Test fun theFilesName() {
        val trip = CertTrips.mars.copy(serial = 0x00AB_12CDL)
        assertEquals("Trip certificate 00AB12CD.pdf", C.fileName("Trip certificate {serial}.pdf", trip))
        assertEquals("..ab00AB12CD.pdf", C.fileName("../a/b:{serial}\n.pdf", trip), "never a path")
    }
}
