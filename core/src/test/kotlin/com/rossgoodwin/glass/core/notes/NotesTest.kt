package com.rossgoodwin.glass.core.notes

import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.place.Where
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Pilot's notes: the facts inside the sky chosen, and the check that holds a note to them. The glass's own sky is
 *  in the app, so a made-up one stands in here; the app's NoteSkyTest runs the same rules over the real one. */
class NotesTest {
    private val names = listOf("Sun", "Moon", "Mercury", "Venus", "Mars", "Jupiter", "Saturn", "Uranus", "Neptune", "Pluto")
    private val here = 51.5074 to -0.1278
    private val day = 1_774_094_400_000L   // 2026-03-21

    /** A sky that turns: each body goes round once a day, a tenth of a turn behind the one before it. */
    private fun altAz(name: String, ms: Long): DoubleArray {
        val i = names.indexOf(name); val turn = ms / 86_400_000.0 * 360 + i * 36
        return doubleArrayOf(turn % 360, 50 * sin(Math.toRadians(turn + 20 * i)))
    }
    private val sky = Notes.NoteSky(names, { n, ms, _, _ -> altAz(n, ms) }, { ms -> (ms / 3_600_000.0 * 7) % 360 }, { 0.37 })

    @Test fun thePlanByTier() {
        assertEquals(Notes.Plan.NONE, Notes.plan(null), "no sky chosen, no note")
        assertEquals(Notes.Plan.COMPASS, Notes.plan(GoatTier.compass), "the compass sky gets its line, never the model")
        for (t in GoatTier.entries) if (t != GoatTier.compass) assertEquals(Notes.Plan.WRITE, Notes.plan(t))
    }

    @Test fun theFactsStayInsideTheTierWithOneSubject() {
        for (h in 0 until 24) {
            val t = day + h * 3_600_000L
            val sm = Notes.facts(GoatTier.sunAndMoon, here, t, sky, pressure = 1013.0, trend = "steady")
            assertTrue(sm.bodies.size <= 1, "one subject")
            for (b in sm.bodies) assertTrue(b.name in listOf("Sun", "Moon"), "no planets in the Sun and Moon's sky")
            assertTrue(sm.moon != null || sm.pressure != null, "the phase or the pressure beside it")
            val all = Notes.facts(GoatTier.universe, here, t, sky)
            assertNotNull(all.moon, "no pressure: the phase every hour")
            assertEquals(37, all.moon!!.lit)
            // the same arithmetic as "where is Mars"
            for (b in all.bodies) {
                assertTrue(b.up || b.name == "Sun", "${b.name}: up, or the Sun when nothing else is")
                when (val w = Where.locate(altAz(b.name, t))) {
                    is Where.Answer.Up -> assertEquals(listOf(w.point, w.height), listOf(b.point, b.height))
                    is Where.Answer.Down -> assertEquals(listOf(w.point, -w.depth), listOf(b.point, b.height))
                    else -> throw AssertionError("no answer for ${b.name}")
                }
            }
            val c = Notes.facts(GoatTier.compass, here, t, sky)
            assertNull(c.moon, "nothing in a compass's sky"); assertTrue(c.bodies.isEmpty())
        }
        // a faint planet is a subject only when nothing the eye finds is up
        for (h in 0 until 24) {
            val t = day + h * 3_600_000L
            val b = Notes.facts(GoatTier.universe, here, t, sky).bodies.firstOrNull() ?: continue
            if (b.name !in Notes.faint) continue
            for (p in listOf("Moon", "Mercury", "Venus", "Mars", "Jupiter", "Saturn")) assertTrue(altAz(p, t)[1] < 0, "${b.name} chosen with $p up")
        }
        val subjects = (0 until 24).mapNotNull { Notes.facts(GoatTier.universe, here, day + it * 3_600_000L, sky).bodies.firstOrNull()?.name }.toSet()
        assertTrue(subjects.size > 1, "the subject turns with the hour")
        val none = Notes.facts(GoatTier.universe, null, day, sky)
        assertTrue(none.bodies.isEmpty()); assertNotNull(none.moon)
        assertFalse(Notes.prompt(Notes.facts(GoatTier.universe, here, day, sky)).contains("51."), "no coordinates in the prompt")
    }

    @Test fun thePhaseOrThePressureByTheHour() {
        val even = day - day % 7_200_000L
        // a sky with nothing up but the Sun: the subject is never the Moon
        val bare = Notes.NoteSky(names, { n, _, _, _ -> doubleArrayOf(180.0, if (n == "Sun") 30.0 else -30.0) }, { 100.0 }, { 0.5 })
        val a = Notes.facts(GoatTier.universe, here, even, bare, pressure = 1016.4, trend = "falling")
        assertEquals(Notes.Moon(2, 50), a.moon); assertNull(a.pressure); assertNull(a.trend)
        val b = Notes.facts(GoatTier.universe, here, even + 3_600_000L, bare, pressure = 1016.4, trend = "falling")
        assertNull(b.moon); assertEquals(1016, b.pressure); assertEquals("falling", b.trend)
        // the Moon as the subject brings its phase every hour, and the pressure with it
        val moonUp = Notes.NoteSky(names, { n, _, _, _ -> doubleArrayOf(90.0, if (n == "Moon") 30.0 else -30.0) }, { 100.0 }, { 0.5 })
        val c = Notes.facts(GoatTier.universe, here, even + 3_600_000L, moonUp, pressure = 1016.4)
        assertEquals("Moon", c.bodies.single().name); assertNotNull(c.moon); assertEquals(1016, c.pressure)
        // a sky that can't be worked out says nothing of it
        val blind = Notes.NoteSky(names, { _, _, _, _ -> null }, { null }, { null })
        assertTrue(Notes.facts(GoatTier.universe, here, even, blind).isEmpty)
        assertEquals(Notes.Body("Mars", 7, -13), Notes.facts(GoatTier.solarSystem, here, even,
            Notes.NoteSky(listOf("Sun", "Mars"), { n, _, _, _ -> if (n == "Sun") doubleArrayOf(-45.2, -12.5) else null }, { null }, { null }))
            .bodies.single().copy(name = "Mars"), "a depth rounds as where-is rounds it")
    }

    @Test fun thePhases() {
        assertEquals(0, Notes.phase(0.0)); assertEquals(0, Notes.phase(359.0))
        assertEquals(2, Notes.phase(90.0)); assertEquals(4, Notes.phase(180.0))
        assertEquals(6, Notes.phase(270.0)); assertEquals(7, Notes.phase(300.0))
    }

    private val f = Notes.Facts(
        bodies = listOf(Notes.Body("Mars", 7, 17), Notes.Body("Sun", 3, -24), Notes.Body("Moon", 2, -12)),
        moon = Notes.Moon(7, 9), pressure = 1016, trend = "falling")

    @Test fun aNoteTrueToTheFactsPasses() {
        for (n in listOf(
            "Mars is up in the northwest, about 17° above the horizon. The Moon is a thin waning crescent (9% lit) and hasn't risen yet.",
            "The pressure has been falling for three hours, now 1016 hPa. Mars sits low in the northwest.",
            "I can see Mars in the northwest, seventeen degrees up.",
        )) assertNull(Notes.fault(n, f), n)
    }

    @Test fun aNoteThatStraysFails() {
        val bad = mapOf(
            "Jupiter is up in the south." to "a body not in the facts",
            "Mars is up in the southwest, 17 degrees high." to "the wrong point",
            "Mars is up in the northwest, 25 degrees above the horizon." to "the wrong height",
            "The Moon is full tonight." to "the wrong phase",
            "The Moon is a waxing crescent." to "waxing",
            "The pressure is rising." to "the wrong trend",
            "Mars is below the horizon." to "down when it's up",
            "Mars is up in the northwest — 17 degrees." to "an em dash",
            "As an AI, I see Mars." to "AI",
            "Sirius is bright in the northwest." to "a star not in the facts",
            "This is no legal advice." to "a legal word",
            "" to "empty",
            "I see the Sun is 24 degrees down (just barely there)." to "seen below the horizon",
            "The Moon is low down at 12 degrees." to "a body below the horizon called low",
            "Mars is climbing at 17 degrees." to "where it's going",
            "Mars is high up at 17 degrees." to "high at 17",
            "The Moon is getting brighter." to "how it looks",
            "Mars stands 17 degrees up. (It's getting brighter.)" to "an aside on its own",
            "Mercury is 15 degrees high and the Sun is high." to "high at 15",
            "Mars stands 17 degrees up. (It stays there quietly.)" to "an empty aside",
            "Mars is 17 degrees up. Nothing else is known." to "the fact list's last line echoed",
            "Mars is 17 degrees up, says your Android." to "the platform named",
        )
        for ((n, why) in bad) assertNotNull(Notes.fault(n, f), "should fail ($why): $n")
    }

    @Test fun theAppsOwnWordsAreHeldOutToo() {
        val n = "Mars is up in the northwest, a marmalade 17 degrees."
        assertNull(Notes.fault(n, f))
        assertEquals("banned: marmalade", Notes.fault(n, f, more = listOf("marmalade")))
        assertFalse(Notes.check(n, f, listOf("marmalade")))
    }

    @Test fun theKeyFollowsTheSky() {
        val k = Notes.key(f, 3_600_000L * 10)
        assertEquals(k, Notes.key(f, 3_600_000L * 10 + 59 * 60_000), "the same hour and sky keep the note")
        assertNotEquals(k, Notes.key(f, 3_600_000L * 11), "a new hour writes again")
        val g = f.copy(bodies = listOf(f.bodies[0].copy(height = -1)) + f.bodies.drop(1))
        assertNotEquals(k, Notes.key(g, 3_600_000L * 10), "a body setting writes again")
    }

    @Test fun thePromptCarriesEveryFact() {
        val p = Notes.prompt(f)
        for (s in listOf("Mars stands low in the northwest, 17 degrees above the horizon", "Sun is 24 degrees below the horizon, toward the southeast",
            "waning crescent, 9% lit", "1016 hPa", "falling")) assertTrue(p.contains(s), s)
        assertFalse(p.contains('—'))
    }
}
