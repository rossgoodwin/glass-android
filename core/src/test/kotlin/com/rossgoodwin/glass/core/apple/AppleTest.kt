package com.rossgoodwin.glass.core.apple

import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.runes.RuneIntro
import java.time.ZoneId
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppleTest {
    private val la = ZoneId.of("America/Los_Angeles")
    private val utc = ZoneId.of("UTC")

    @Test fun dayNumbers() {
        assertEquals(0, Apple.civil(1970, 1, 1))
        assertEquals(11_017, Apple.civil(2000, 3, 1))
        assertEquals(-1, Apple.civil(1969, 12, 31))
        // 2026-12-03 04:15 UTC is still the evening of 2 December in Los Angeles
        val t = 1_796_271_300_000L
        assertEquals(Apple.civil(2026, 12, 3), Apple.day(t, utc))
        assertEquals(Apple.civil(2026, 12, 2), Apple.day(t, la))
    }

    @Test fun theFirstDayShowsItWhole() {
        val r = Apple.opened(AppleRecord(), 100)
        assertEquals(AppleRecord(100, 100), r)
        assertEquals(AppleStage.Whole, Apple.stage(r))
        assertEquals(AppleStage.Whole, Apple.stage(AppleRecord()))
    }

    /** The apple runs in real time, a bite a calendar day from the day Glass was first opened, however often it is
     *  opened in between. */
    @Test fun aBiteACalendarDaySinceTheFirstOpen() {
        var r = AppleRecord()
        for (d in listOf(100, 100, 100)) r = Apple.opened(r, d)
        assertEquals(0, Apple.taken(r))
        r = Apple.opened(r, 101)
        assertEquals(AppleStage.Bitten(1), Apple.stage(r))
        r = Apple.opened(r, 104)          // three days away took three bites
        assertEquals(AppleStage.Bitten(4), Apple.stage(r))
    }

    @Test fun openedOnceThenEightDaysLaterItIsTheCore() {
        var r = Apple.opened(AppleRecord(), 500)
        r = Apple.opened(r, 508)
        assertEquals(AppleStage.Core, Apple.stage(r))
        assertTrue(Apple.runesOpen(r))
    }

    @Test fun theCoreComesOnTheSeventhDay() {
        var r = AppleRecord()
        for (d in 0 until Apple.bites) {
            r = Apple.opened(r, 40 + d)
            assertEquals(d, Apple.taken(r))
            assertFalse(Apple.runesOpen(r))
        }
        r = Apple.opened(r, 40 + Apple.bites)
        assertEquals(AppleStage.Core, Apple.stage(r))
        r = Apple.opened(r, 400)
        assertEquals(Apple.bites, Apple.taken(r))
    }

    @Test fun aClockSetBackNeverTakesABiteBack() {
        var r = Apple.opened(Apple.opened(AppleRecord(), 100), 102)
        r = Apple.opened(r, 99)
        assertEquals(AppleRecord(100, 102), r)
        assertEquals(2, Apple.taken(r))
    }

    @Test fun theRecordRoundTripsAsTwoNumbersAndNothingElse() {
        val r = AppleRecord(20_787, 20_790)
        val f = r.fields()
        assertEquals(setOf("firstDay", "lastDay"), f.keys)
        assertEquals(r, AppleRecord.of(f[AppleRecord.FIRST], f[AppleRecord.LAST]))
        assertEquals(emptyMap(), AppleRecord().fields())
        assertEquals(AppleRecord(), AppleRecord.of(null, null))
        assertEquals(AppleRecord(), AppleRecord.of(null, 5), "a latest day with no first is a record of nothing")
        assertEquals(AppleRecord(7, 7), AppleRecord.of(7, null))
    }
}

class AppleIntroTest {
    /** The place's card at the apple's own open: never under the introduction; once the apple has landed, when the
     *  sky chosen needs a place to show at all; the compass's waits for the next open, as before. */
    @Test fun thePlacesCardComesAtTheApplesOpenWhenTheSkyNeedsAPlace() {
        for (t in GoatTier.entries) {
            assertFalse(AppleIntro.placeCardMay(thisOpen = true, showing = true, sky = t), "$t: nothing rises under the introduction")
            assertEquals(t > GoatTier.compass, AppleIntro.placeCardMay(thisOpen = true, showing = false, sky = t), "$t, the apple landed")
            assertTrue(AppleIntro.placeCardMay(thisOpen = false, showing = false, sky = t), "$t, any other open")
        }
        // and the rune's card still waits for the next open, whatever the place's does
        val r = RuneIntro(); r.showing(true, 0)
        assertNull(r.left(met = false, firstOpen = true, now = 60_000))
    }

    private fun near(a: Double, b: Double, what: String = "") = assertTrue(abs(a - b) < 1e-9, "$what: $a, not $b")

    @Test fun dueOnlyBeforeTheGlassFirstShows() {
        assertTrue(AppleIntro.due(AppleRecord()))
        assertFalse(AppleIntro.due(Apple.opened(AppleRecord(), 100)))
    }

    @Test fun theWeekRunsOnceAndComesBackWhole() {
        assertEquals(0, AppleIntro.taken(0))
        assertEquals(0, AppleIntro.taken(AppleIntro.WEEK - 1))
        // a bite a step, in order, to the core
        val seen = ArrayList<Int>()
        var t = AppleIntro.WEEK
        while (t < AppleIntro.TODAY) { val n = AppleIntro.taken(t); if (seen.lastOrNull() != n) seen.add(n); t += 10 }
        assertEquals((1..Apple.bites).toList(), seen)
        assertEquals(Apple.bites, AppleIntro.taken(AppleIntro.CORE))
        assertEquals(0, AppleIntro.taken(AppleIntro.TODAY), "today: whole again")
        assertEquals(0, AppleIntro.taken(AppleIntro.TODAY + 60_000))
    }

    @Test fun theDaysReadOneToSeven() {
        assertNull(AppleIntro.day(0))
        assertEquals(1, AppleIntro.day(AppleIntro.WEEK - AppleIntro.STEP))
        assertEquals(2, AppleIntro.day(AppleIntro.WEEK))
        assertEquals(Apple.bites + 1, AppleIntro.day(AppleIntro.CORE))
        assertNull(AppleIntro.day(AppleIntro.TODAY))
    }

    @Test fun linesAndContinueInOrder() {
        assertEquals(0, AppleIntro.lines(0))
        assertEquals(1, AppleIntro.lines(AppleIntro.LINE1))
        assertEquals(2, AppleIntro.lines(AppleIntro.CORE))
        assertEquals(3, AppleIntro.lines(AppleIntro.TODAY))
        assertFalse(AppleIntro.ready(AppleIntro.TODAY))
        assertTrue(AppleIntro.ready(AppleIntro.TODAY + AppleIntro.FADE))
        assertTrue(AppleIntro.TODAY + AppleIntro.FADE < 12_000, "Continue inside twelve seconds")
    }

    @Test fun strength() {
        near(AppleIntro.strength(0), 0.0)
        near(AppleIntro.strength(AppleIntro.IN), 1.0)
        near(AppleIntro.strength(AppleIntro.TODAY), 0.25)
        near(AppleIntro.strength(AppleIntro.TODAY + AppleIntro.FADE), 1.0)
    }

    @Test fun itLandsWhereTheGlassDrawsIt() {
        // a phone upright, 402 by 874: the middle, at a full-grown rune's size (30 units of a 1000-unit glass)
        val l = AppleIntro.landing(402.0, 874.0)
        near(l.x, 201.0); near(l.y, 437.0); near(l.size, 30 * 402.0 / 1000)
        // open wide, not the phone's layout: 19 units
        near(AppleIntro.landing(800.0, 700.0).size, 19 * 0.7)
        val f0 = AppleIntro.flight(0.0, 402.0, 874.0); val f1 = AppleIntro.flight(1.0, 402.0, 874.0)
        val a = AppleIntro.large(402.0, 874.0)
        near(f0.size, a.size); near(f0.y, a.y); near(f0.apple, 1.0); near(f0.ground, 1.0)
        near(f1.size, l.size); near(f1.x, l.x); near(f1.y, l.y); near(f1.apple, 0.0); near(f1.ground, 0.0)
        near(AppleIntro.flight(0.7, 402.0, 874.0).ground, 0.0, "the glass is there before it lands")
    }

    @Test fun theFlightOnlyShrinks() {
        var last = Double.POSITIVE_INFINITY
        for (i in 0..100) { val s = AppleIntro.flight(i / 100.0, 402.0, 874.0).size; assertTrue(s <= last + 1e-9); last = s }
    }

    @Test fun theLargeAppleKeepsClearOfTheWords() {
        // a folded phone, about 466 by 678, the words from 360 down: the fruit (1.1 of size tall) ends above them
        val a = AppleIntro.large(466.0, 678.0, 24.0, 360.0)
        assertTrue(a.y + a.size * 0.55 <= 360)
        assertTrue(a.y - a.size * 0.55 >= 24)
        near(a.x, 233.0)
        // large type pushing the words up: smaller, still clear
        val b = AppleIntro.large(466.0, 678.0, 24.0, 200.0)
        assertTrue(b.size < a.size)
        assertTrue(b.y + b.size * 0.55 <= 200)
        // never wider than 62% of the screen
        assertTrue(AppleIntro.large(300.0, 2000.0, 0.0, 1800.0).size <= 300 * 0.62 + 1e-9)
    }

    @Test fun theGlassIsBuiltWhileTheCoreHoldsStill() {
        assertTrue(AppleIntro.WARM > AppleIntro.CORE + 500, "after the core's line has faded in")
        assertTrue(AppleIntro.TODAY - AppleIntro.WARM >= 1000, "a second of stillness for the build")
        assertEquals(Apple.bites, AppleIntro.taken(AppleIntro.WARM))
    }

    @Test fun itIsNearlyThereWhenItIsNearlyGone() {
        // by the time the apple starts handing over (the last fifth), it stands within a tenth of the way, and keeps closing
        val a = AppleIntro.large(466.0, 678.0, 24.0, 360.0); val l = AppleIntro.landing(466.0, 678.0)
        val f = AppleIntro.flight(0.8, 466.0, 678.0, a)
        assertTrue(abs(f.y - l.y) < abs(a.y - l.y) * 0.1)
        var last = Double.POSITIVE_INFINITY
        for (i in 0..100) { val d = abs(AppleIntro.flight(i / 100.0, 466.0, 678.0, a).y - l.y); assertTrue(d <= last + 1e-9); last = d }
    }
}

/*
 * The apple's shapes (AppleShape): each stage lies inside the one before and is smaller, the core smallest; the bites
 * eat the left side first, from the lower left; a bite shows flesh between its rims; the core is never bitten.
 */
class AppleShapeTest {
    private val steps = generateSequence(1.0) { it + 2 }.takeWhile { it < 200 }.toList()

    /** Every point of the box, every 2 units, and what it shows at stage n. */
    private fun grid(n: Int): List<AppleShape.Shows> = steps.flatMap { y -> steps.map { x -> AppleShape.shows(n, x, y) } }

    @Test fun sixBitesAsTheRecordCountsThem() { assertEquals(Apple.bites, AppleShape.bites.size) }

    @Test fun eachStageInsideTheOneBeforeAndSmallerTheCoreSmallest() {
        val stages = (0..Apple.bites).map { grid(it) }
        val area = stages.map { s -> s.count { it != AppleShape.Shows.NONE } }
        for (n in 1..Apple.bites) {
            val outside = stages[n].indices.count { stages[n][it] != AppleShape.Shows.NONE && stages[n - 1][it] == AppleShape.Shows.NONE }
            assertEquals(0, outside, "stage $n shows nothing the stage before didn't")
            assertTrue(area[n] < area[n - 1], "stage $n smaller than stage ${n - 1}")
        }
        assertEquals(area.min(), area[Apple.bites], "the core the smallest")
        assertTrue(area[Apple.bites] < area[0] * 0.4)
    }

    @Test fun theBitesEatTheLeftFirstFromTheLowerLeft() {
        val whole = grid(0)
        fun gone(n: Int, keep: (Double, Double) -> Boolean): Int {
            var c = 0; var i = 0
            for (y in steps) for (x in steps) {
                if (keep(x, y) && whole[i] != AppleShape.Shows.NONE && AppleShape.shows(n, x, y) == AppleShape.Shows.NONE) c += 1
                i += 1
            }
            return c
        }
        assertTrue(gone(1) { x, y -> x < 100 && y > 120 } > 0, "the first bite from the lower left")
        assertEquals(0, gone(1) { x, _ -> x > 100 })
        assertEquals(0, gone(2) { x, _ -> x > 100 }, "the left side before the right")
        assertTrue(gone(3) { x, _ -> x > 100 } > 0)
        assertEquals(listOf(-1.0, -1.0), AppleShape.bites.take(2).map { it.out })
    }

    @Test fun aBiteShowsFleshBetweenItsRims() {
        for (n in 1 until Apple.bites) assertTrue(AppleShape.Shows.FLESH in grid(n), "stage $n shows flesh in its bites")
        assertFalse(AppleShape.Shows.FLESH in grid(0), "the whole fruit is all skin")
        val core = grid(Apple.bites)
        assertTrue(AppleShape.Shows.FLESH in core && AppleShape.Shows.SKIN in core, "the core: skin at its ends, flesh between")
    }

    @Test fun theCoreIsNeverBitten() {
        for (n in 1 until Apple.bites) {
            var y = 61.0
            while (y < 158) {
                var x = 70.0
                while (x < 128) {
                    if (AppleShape.inside(AppleShape.core, x, y)) assertTrue(AppleShape.shows(n, x, y) != AppleShape.Shows.NONE, "stage $n at $x, $y")
                    x += 3
                }
                y += 3
            }
        }
    }

    @Test fun theRuneShowsThroughALittleMoreEachBite() {
        assertEquals(AppleShape.FIRST, AppleShape.through(0))
        assertTrue(abs(AppleShape.through(Apple.bites - 1) - AppleShape.LAST) < 1e-12)
        for (n in 1 until Apple.bites) assertTrue(AppleShape.through(n) > AppleShape.through(n - 1))
    }

    @Test fun itStandsUprightUnlessTurned() {
        assertEquals(0.0, AppleShape.turn(0.0, -1.0))
        assertEquals(90.0, AppleShape.turn(1.0, 0.0))
    }
}
