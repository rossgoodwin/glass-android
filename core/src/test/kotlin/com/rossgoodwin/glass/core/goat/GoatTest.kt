package com.rossgoodwin.glass.core.goat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoatTests {
    private val bank = GoatBank.draft
    private val perfect: List<Int> get() = bank.map { it.right }
    private fun wrong(q: GoatQuestion) = (q.right + 1) % q.options
    private val names = listOf("Sun", "Moon", "Mercury", "Venus", "Mars", "Jupiter", "Saturn", "Uranus", "Neptune", "Pluto")

    private fun take(picks: List<Int>): GoatTest { var t = GoatTest(bank); for (p in picks) t = t.answer(p); return t }

    // ---------------------------------------------------------------- the tiers

    @Test fun tiersClimbFromTheCompassToTheUniverse() {
        assertEquals(GoatTier.compass, GoatTier.entries.first())
        assertEquals(GoatTier.universe, GoatTier.entries.last())
        assertEquals(setOf(SkyLayer.card), GoatTier.compass.shows)
        assertEquals(SkyLayer.entries.toSet() - SkyLayer.zodiac, GoatTier.universe.shows, "everything but the zodiac, which goes by its own switch")
        for ((a, b) in GoatTier.entries.zipWithNext()) {
            assertTrue(b.shows.containsAll(a.shows) && b.shows.size > a.shows.size, "$b shows everything $a does, and more")
        }
    }

    @Test fun everyLayerBelongsToExactlyOneTier() {
        for (l in SkyLayer.entries) if (l != SkyLayer.zodiac) assertEquals(1, GoatTier.entries.count { l in it.adds }, "$l")
        // the zodiac belongs to no tier: its own switch decides it at every one (AstrologyTest)
        assertFalse(SkyLayer.zodiac in GoatTier.universe.shows)
    }

    @Test fun theSolarSystemIsWhereThePlanetsArrive() {
        assertEquals(List(names.size) { false }, GoatTier.compass.bodies(names))
        val sm = GoatTier.sunAndMoon.bodies(names)
        assertEquals(listOf("Sun", "Moon"), names.filterIndexed { i, _ -> sm[i] })
        assertEquals(List(names.size) { true }, GoatTier.solarSystem.bodies(names))
        assertFalse(SkyLayer.milkyWay in GoatTier.solarSystem.shows)
    }

    /** The glass's Scene.tier is a tier's place in the list: the numbers its drawing checks. */
    @Test fun theGlassCountsTheTiersFromNoughtToFive() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5), GoatTier.entries.map { it.ordinal })
        assertEquals(listOf("compass", "sunAndMoon", "solarSystem", "galaxy", "localGroup", "universe"), GoatTier.entries.map { it.name })
    }

    // ---------------------------------------------------------------- the bank

    @Test fun theDraftBankAsksAboutEveryTier() {
        assertEquals(emptyList(), GoatBank.check(bank))
        assertEquals(10, bank.size)
        assertEquals("goat.q.sun.seasons.a", bank[0].optionKey(0))
        assertEquals("goat.q.sun.seasons.d", bank[0].optionKey(3))
        assertTrue(bank.all { it.key.startsWith("goat.q.") }, "keys only, never words")
    }

    @Test fun checkCatchesABadBank() {
        val one = GoatQuestion("k", GoatTier.galaxy, 2, 0)
        val found = GoatBank.check(listOf(one, one, GoatQuestion("c", GoatTier.compass, 2, 1)))
        assertTrue("no question opens sunAndMoon" in found)
        assertTrue("no question opens universe" in found)
        assertTrue("a question on the compass" in found)
        assertTrue("a key used twice" in found)
    }

    // ---------------------------------------------------------------- scoring

    /** The author is the metric: every right answer has to see everything. */
    @Test fun aPerfectScoreSeesTheWholeUniverse() {
        val t = take(perfect)
        assertTrue(t.done)
        assertNull(t.current)
        assertEquals(GoatTier.universe, t.result?.sky)
        assertEquals(GoatChooser.score, t.result?.by)
        for (tier in GoatTier.entries) if (tier > GoatTier.compass) assertEquals(2, t.result?.right?.get(tier))
    }

    @Test fun nothingRightLeavesTheCompass() {
        assertEquals(GoatTier.compass, take(bank.map { wrong(it) }).result?.sky)
    }

    @Test fun theLadderStopsBelowTheFirstTierThatFails() {
        for (fail in GoatTier.entries) {
            if (fail == GoatTier.compass) continue
            val picks = bank.map { if (it.tier == fail) wrong(it) else it.right }
            val below = GoatTier.entries[fail.ordinal - 1]
            assertEquals(below, take(picks).result?.sky, "missing $fail stops at $below")
        }
    }

    @Test fun passingIsTwoThirdsRoundedUp() {
        assertEquals(listOf(1, 2, 2, 3, 4, 4), listOf(1, 2, 3, 4, 5, 6).map { Goat.passing(it) })
        // three questions a tier: one miss each still sees everything
        val qs = ArrayList<GoatQuestion>()
        for (t in GoatTier.entries) if (t > GoatTier.compass) for (i in 0 until 3) qs.add(GoatQuestion("$t.$i", t, 3, 0))
        val oneMissEach = qs.indices.map { if (it % 3 == 2) 1 else 0 }
        assertEquals(GoatTier.universe, Goat.score(qs, oneMissEach).sky)
        val twoMissesInGalaxy = qs.map { if (it.tier == GoatTier.galaxy && !it.key.endsWith(".0")) 1 else 0 }
        assertEquals(GoatTier.solarSystem, Goat.score(qs, twoMissesInGalaxy).sky)
    }

    @Test fun theTestWalksQuestionByQuestion() {
        var t = GoatTest(bank)
        assertEquals(0, t.at)
        assertEquals("goat.q.sun.seasons", t.current?.key)
        t = t.answer(bank[0].right)
        assertEquals(1, t.at)
        assertFalse(t.done)
        for (q in bank.drop(1)) t = t.answer(q.right)
        assertTrue(t.done)
        val before = t
        t = t.answer(0).askThePilot(GoatTier.compass)                           // nothing moves after the end
        assertEquals(before, t)
    }

    // ---------------------------------------------------------------- Ask the Pilot

    @Test fun thePilotSignsOffOnAnySkyFromAnyQuestion() {
        for (at in bank.indices) for (tier in GoatTier.entries) {
            var t = take(perfect.take(at))
            assertEquals(at, t.at)
            t = t.askThePilot(tier)
            assertTrue(t.done)
            assertEquals(tier, t.result?.sky)
            assertEquals(GoatChooser.pilot, t.result?.by)
        }
    }

    @Test fun thePilotCanGiveLessThanTheScore() {
        val t = take(perfect.dropLast(1)).askThePilot(GoatTier.sunAndMoon)
        assertEquals(GoatTier.sunAndMoon, t.result?.sky)
        assertEquals(2, t.result?.right?.get(GoatTier.localGroup), "the score so far rides along, kept by nothing")
        assertEquals(1, t.result?.asked?.get(GoatTier.universe))
    }

    // ---------------------------------------------------------------- what the phone keeps, and retaking

    @Test fun theTestShowsUntilFinishedOnce() {
        val none = GoatRecord()
        assertTrue(Goat.mustTake(none))
        assertEquals(GoatTier.compass, Goat.sky(none))
        val r = take(perfect).result!!.record(20_790)
        assertEquals(GoatRecord(GoatTier.universe, GoatChooser.score, 20_790), r)
        assertFalse(Goat.mustTake(r))
        assertEquals(GoatTier.universe, Goat.sky(r))
    }

    @Test fun aRetakeReplacesTheRecordEvenWithASmallerSky() {
        val first = take(perfect).result!!.record(100)
        val second = GoatTest(bank).askThePilot(GoatTier.solarSystem).result!!.record(101)
        assertEquals(GoatRecord(GoatTier.solarSystem, GoatChooser.pilot, 101), second)
        assertNotEquals(first, second)
        assertEquals(GoatTier.solarSystem, Goat.sky(second))
    }

    @Test fun theRecordKeepsNoAnswers() {
        val r = take(perfect).result!!.record(5)
        val f = r.fields()
        assertEquals(setOf("sky", "by", "day"), f.keys)
        assertEquals(r, GoatRecord.read(f["sky"] as String, f["by"] as String, f["day"] as Int))
    }

    @Test fun anUnreadableRecordCountsAsNeverTaken() {
        assertEquals(GoatRecord(), GoatRecord.read("everything", "score", 3))
        assertEquals(GoatRecord(GoatTier.galaxy), GoatRecord.read("galaxy", null, null))
    }
}
