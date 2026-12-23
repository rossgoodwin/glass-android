package com.rossgoodwin.glass.core.funnel

import com.rossgoodwin.glass.core.apple.AppleRecord
import com.rossgoodwin.glass.core.goat.Goat
import com.rossgoodwin.glass.core.goat.GoatBank
import com.rossgoodwin.glass.core.goat.GoatChooser
import com.rossgoodwin.glass.core.goat.GoatQuestion
import com.rossgoodwin.glass.core.goat.GoatRecord
import com.rossgoodwin.glass.core.goat.GoatResult
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.layers.Layer
import com.rossgoodwin.glass.core.risk.RiskNotice
import com.rossgoodwin.glass.core.risk.RiskRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/*
 * The funnel's order and its saved place (Funnel.kt), every rule walked: the first open's order, the sheets, the turns,
 * "Ask the Pilot" at every question, the place kept at every step, the skip and the way back, the compass explained,
 * and an old install left alone. Ported from Glass for iOS (FunnelTests). The part that reads the app's funnel
 * screens for anything that could raise one of Android's prompts is the app's FunnelSourcesTest.
 */
class FunnelTest {
    private val bank = GoatBank.draft
    private val perfect: List<Int> get() = bank.map { it.right }
    private val accepted = RiskNotice.accepted(20_000)
    private val met = AppleRecord(20_000, 20_000)

    private val opening = FunnelStep.Opening
    private val checks = FunnelStep.Checks
    private fun q(n: Int): FunnelStep = FunnelStep.Question(n - 1)
    private fun sheet(s: FunnelSheet): FunnelStep = FunnelStep.Sheet(s)
    private fun wrong(n: Int) = (perfect[n] + 1) % 4

    /** A user at the app's door with everything the walk needs to change: the walk itself applies each step's change. */
    private inner class Walker(var o: FirstOpen = FirstOpen(), val bank: List<GoatQuestion> = GoatBank.draft) {
        val steps = ArrayList<FunnelStep>()
        /** The sky the app would keep (GoatBook.keep) at the finish or the skip. */
        var kept: GoatResult? = null

        val f: FunnelRecord get() = Funnel.settled(o.funnel, o.goat, bank)

        /** One step forward, answering a question with `answer(n)`, or asking the Pilot where `pilot(n)` names a sky. */
        fun go(answer: (Int) -> Int, pilot: (Int) -> GoatTier? = { null }): FunnelStep {
            val s = Funnel.step(o, bank)
            steps.add(s)
            when {
                s == FunnelStep.Risk -> o = o.copy(risk = RiskNotice.accepted(20_000))
                s == FunnelStep.Intro -> o = o.copy(funnel = Funnel.readIntro(f))
                s == FunnelStep.Fares -> o = o.copy(boarded = true)
                s is FunnelStep.Question -> {
                    val t = pilot(s.n)
                    o = o.copy(funnel = if (t != null) Funnel.askThePilot(f, t, bank) else Funnel.answer(f, answer(s.n), bank))
                }
                s == checks -> {
                    val end = Funnel.finish(f, bank)!!
                    kept = end.result
                    o = o.copy(funnel = end.record, goat = end.result.record(20_000))
                }
                s == opening || s is FunnelStep.Sheet -> o = o.copy(funnel = Funnel.read(f, bank))
                s == FunnelStep.Apple -> o = o.copy(apple = AppleRecord(20_000, 20_000))
                else -> {}
            }
            return s
        }

        fun walk(answer: (Int) -> Int, pilot: (Int) -> GoatTier? = { null }) {
            repeat(60) { if (go(answer, pilot) == FunnelStep.Glass) return }
            fail("the walk never reached the glass: $steps")
        }
    }

    // ---------------------------------------------------------------- 1, 2, 3: the order, the sheets, the turns

    @Test fun theFirstOpenRunsInItsOrder() {
        val w = Walker()
        w.walk({ perfect[it] })
        assertEquals(listOf(
            FunnelStep.Risk, FunnelStep.Intro, FunnelStep.Fares, opening,
            q(1), sheet(FunnelSheet.place), q(2), sheet(FunnelSheet.weather), q(3), sheet(FunnelSheet.sky), q(4), sheet(FunnelSheet.space),
            q(5), sheet(FunnelSheet.ground), q(6), sheet(FunnelSheet.culture), q(7), q(8), q(9), q(10), checks,
            FunnelStep.Apple, FunnelStep.Glass,
        ), w.steps)
        assertEquals(GoatTier.universe, w.kept?.sky, "a perfect score is the whole sky")
        assertEquals(GoatChooser.score, w.kept?.by)
        assertEquals(GoatTier.universe, Goat.sky(w.o.goat))
    }

    @Test fun theRiskScreenComesBeforeEverythingAndTheIntroductionBeforeAnythingIsForSale() {
        // whatever else is kept, an unaccepted risk screen shows first
        for (f in listOf(null, FunnelRecord.finished, FunnelRecord(intro = true, opening = true, sheets = 3, answers = listOf(1, 2, 0)))) {
            for (boarded in listOf(false, true)) {
                assertEquals(FunnelStep.Risk, Funnel.step(FirstOpen(funnel = f, boarded = boarded, goat = GoatRecord(GoatTier.galaxy))))
            }
        }
        // the fares never show before the introduction has been read, a pass held or not
        assertEquals(FunnelStep.Intro, Funnel.step(FirstOpen(risk = accepted)))
        assertEquals(FunnelStep.Intro, Funnel.step(FirstOpen(risk = accepted, boarded = true)))
        assertEquals(FunnelStep.Fares, Funnel.step(FirstOpen(risk = accepted, funnel = FunnelRecord(intro = true))))
        assertFalse(RiskNotice.storeOpen(RiskRecord()), "and the store stays shut behind the risk screen")
    }

    @Test fun theSheetsAreTheSevenOfTheTen() {
        assertEquals(listOf(1, 2, 3, 4, 5, 7, 10), FunnelSheet.entries.map { it.number }, "06, 08 and 09 are not sheets")
        assertEquals(listOf(FunnelSheet.place, FunnelSheet.weather, FunnelSheet.sky, FunnelSheet.space, FunnelSheet.ground, FunnelSheet.culture), FunnelSheet.between)
        assertEquals(FunnelSheet.checks, FunnelSheet.entries.last(), "Checks closes it")
        assertEquals((1..7).toList(), FunnelSheet.entries.map { it.position })
        assertEquals(FunnelSheet.culture, FunnelSheet.numbered(7)); assertNull(FunnelSheet.numbered(6))
    }

    @Test fun theOrderForAnyBank() {
        val o = Funnel.order()
        assertEquals(opening, o.first())
        assertEquals(checks, o.last())
        assertEquals(bank.size, o.count { it is FunnelStep.Question }, "every question asked")
        assertEquals(FunnelSheet.entries.size, o.count { it is FunnelStep.Sheet }, "every sheet shown")
        assertEquals(18, o.size)
        // each sheet before Checks stands right after a question, in the form's order
        for ((i, s) in FunnelSheet.between.withIndex()) {
            val at = o.indexOf(sheet(s))
            assertEquals(FunnelStep.Question(i), o[at - 1], "a question, then sheet ${s.number}")
        }
        // a bank shorter than the sheets: the sheets left run on after the last question
        val short = bank.take(2)
        assertEquals(listOf(opening, FunnelStep.Question(0), sheet(FunnelSheet.place), FunnelStep.Question(1), sheet(FunnelSheet.weather),
            sheet(FunnelSheet.sky), sheet(FunnelSheet.space), sheet(FunnelSheet.ground), sheet(FunnelSheet.culture), checks), Funnel.order(short))
        // a steps-in-all figure the bar can stand on
        assertEquals(o.size, Funnel.progress(FunnelRecord()).of)
        assertEquals(1 + 0 + 6 + 1, Funnel.progress(FunnelRecord.finished).at)
    }

    @Test fun theBarOnlyMovesForward() {
        val w = Walker(FirstOpen(risk = accepted, boarded = true, funnel = FunnelRecord(intro = true)))
        var last = -1
        while (Funnel.step(w.o).inFunnel) {
            val p = Funnel.progress(w.f)
            assertTrue(p.at > last); assertEquals(18, p.of)
            last = p.at
            w.go({ perfect[it] })
        }
        assertEquals(17, last)
    }

    // ---------------------------------------------------------------- the scores

    @Test fun everyScoreLandsOnItsSky() {
        // right up to tier t, wrong from there: the ladder's sky, kept at the finish
        for ((i, want) in GoatTier.entries.withIndex()) {
            val w = Walker()
            w.walk({ n -> if (n < i * 2) perfect[n] else wrong(n) })
            assertEquals(want, w.kept?.sky)
            assertEquals(GoatChooser.score, w.kept?.by)
            assertEquals(FunnelRecord.finished, w.o.funnel, "the answers go when the funnel ends")
        }
    }

    @Test fun theResultWaitsForTheTestsEnd() {
        var f = FunnelRecord(intro = true, opening = true)
        for (n in bank.indices) {
            assertNull(Funnel.result(f), "no result at question ${n + 1}")
            assertNull(Funnel.finish(f))
            f = Funnel.answer(f, perfect[n])
            while (true) { val s = Funnel.inside(f); if (s is FunnelStep.Sheet && s != checks) f = Funnel.read(f) else break }
        }
        assertEquals(checks, Funnel.inside(f))
        assertEquals(GoatTier.universe, Funnel.result(f)?.sky)
        assertEquals(Goat.score(bank, perfect), Funnel.result(f), "the sky test's own score")
    }

    // ---------------------------------------------------------------- 4: Ask the Pilot

    @Test fun askThePilotAtAnyQuestionEndsTheTestAndTheSheetsStillShow() {
        for (at in bank.indices) {
            for (tier in listOf(GoatTier.compass, GoatTier.galaxy, GoatTier.universe)) {
                val w = Walker()
                w.walk({ perfect[it] }, { if (it == at) tier else null })
                val inFunnel = w.steps.filter { it.inFunnel }
                // the questions stop at the one he was asked on
                assertEquals((0..at).toList(), inFunnel.filterIsInstance<FunnelStep.Question>().map { it.n })
                // every sheet still shows, in order, Checks last
                assertEquals(FunnelSheet.entries.toList(), inFunnel.filterIsInstance<FunnelStep.Sheet>().map { it.sheet })
                assertEquals(checks, inFunnel.last())
                // after his question: nothing but sheets
                val asked = inFunnel.indexOf(FunnelStep.Question(at))
                assertTrue(inFunnel.drop(asked + 1).all { it is FunnelStep.Sheet })
                assertEquals(tier, w.kept?.sky); assertEquals(GoatChooser.pilot, w.kept?.by)
                assertEquals(listOf(FunnelStep.Apple, FunnelStep.Glass), w.steps.takeLast(2))
            }
        }
    }

    @Test fun thePilotIsOnlyAskedOnAQuestion() {
        val onSheet = FunnelRecord(intro = true, opening = true, answers = listOf(1))
        assertEquals(sheet(FunnelSheet.place), Funnel.inside(onSheet))
        assertEquals(onSheet, Funnel.askThePilot(onSheet, GoatTier.universe))
        assertEquals(FunnelRecord(intro = true), Funnel.askThePilot(FunnelRecord(intro = true), GoatTier.universe), "nor on the opening page")
    }

    // ---------------------------------------------------------------- 6: the place is saved

    @Test fun theFunnelReopensOnTheStepLeft() {
        // at every step of every kind of walk, the record written to the phone and read back stands on the same step
        val walks: List<Triple<String, (Int) -> Int, (Int) -> GoatTier?>> = listOf(
            Triple("perfect", { n: Int -> perfect[n] }, { _: Int -> null }),
            Triple("all wrong", { n: Int -> wrong(n) }, { _: Int -> null }),
            Triple("the Pilot at the fourth", { n: Int -> perfect[n] }, { n: Int -> if (n == 3) GoatTier.galaxy else null }),
        )
        for ((name, answer, pilot) in walks) {
            val w = Walker()
            for (i in 0 until 60) {
                val here = Funnel.step(w.o)
                // closed and opened again: what's kept goes through its stored form
                val again = w.o.copy(funnel = w.o.funnel?.let { FunnelRecord.read(it.json()) })
                assertEquals(w.o.funnel, again.funnel, name)
                assertEquals(here, Funnel.step(again), "$name: reopened on the step left")
                if (w.go(answer, pilot) == FunnelStep.Glass) break
            }
            assertEquals(FunnelStep.Glass, w.steps.last())
        }
    }

    @Test fun theAnswersSoFarAreKeptMidTestAndGoAtTheEnd() {
        var f = FunnelRecord(intro = true, opening = true)
        f = Funnel.answer(f, 1); f = Funnel.read(f); f = Funnel.answer(f, 2); f = Funnel.read(f); f = Funnel.answer(f, 0)
        assertEquals(listOf(1, 2, 0), f.answers, "mid-test, the answers so far")
        assertEquals(2, f.sheets)
        assertEquals(sheet(FunnelSheet.sky), Funnel.inside(f))
        val w = Walker(); w.walk({ perfect[it] })
        assertEquals(emptyList(), w.o.funnel?.answers); assertNull(w.o.funnel?.pilot)
    }

    @Test fun aRecordFromAnotherBuildStillReads() {
        assertEquals(FunnelRecord(intro = true), FunnelRecord.read("""{"intro":true,"later":7}"""))
        // a place saved under a bank that has changed since: the test starts over, the sheets read stay read
        val strange = FunnelRecord(intro = true, opening = true, sheets = 2, answers = listOf(1, 9, 0))
        val s = Funnel.settled(strange, GoatRecord())
        assertEquals(emptyList(), s.answers); assertEquals(2, s.sheets)
        assertEquals(6, Funnel.settled(FunnelRecord(sheets = 99), GoatRecord()).sheets)
        assertEquals(emptyList(), Funnel.settled(FunnelRecord(intro = true, opening = true, answers = List(11) { 0 }), GoatRecord()).answers)
    }

    @Test fun theStoredFormIsTheOneGlassForIOSWrites() {
        val f = FunnelRecord(intro = true, opening = true, sheets = 3, answers = listOf(1, 2, 0), pilot = GoatTier.galaxy, skipped = true)
        assertEquals("""{"intro":true,"opening":true,"sheets":3,"answers":[1,2,0],"pilot":"galaxy","skipped":true,"done":false}""", f.json())
        assertEquals(f, FunnelRecord.read(f.json()))
        assertEquals("""{"intro":false,"opening":false,"sheets":0,"answers":[],"skipped":false,"done":false}""", FunnelRecord().json())
        // a pilot nobody knows reads as none; anything unreadable counts as nothing kept
        assertNull(FunnelRecord.read("""{"intro":true,"pilot":"everything"}""")!!.pilot)
        for (bad in listOf(null, "", "not json", "[1]", """{"intro":"yes"}""", """{"sheets":1.5}""", """{"answers":[1,"b"]}""", """{"answers":3}"""))
            assertNull(FunnelRecord.read(bad), "$bad")
        assertEquals(FunnelRecord(), FunnelRecord.read("{}"))
    }

    @Test fun aStepOnlyTakesItsOwnChange() {
        val onQuestion = FunnelRecord(intro = true, opening = true)
        assertEquals(onQuestion, Funnel.read(onQuestion), "a question isn't read past")
        assertEquals(onQuestion, Funnel.answer(onQuestion, 4), "no fifth option")
        assertEquals(onQuestion, Funnel.answer(onQuestion, -1))
        val onOpening = FunnelRecord(intro = true)
        assertEquals(onOpening, Funnel.answer(onOpening, 1), "the opening page takes no answer")
        val onChecks = FunnelRecord(intro = true, opening = true, sheets = 6, answers = perfect)
        assertEquals(onChecks, Funnel.read(onChecks), "Checks ends through finish")
        assertEquals(FunnelRecord.finished, Funnel.answer(FunnelRecord.finished, 1))
        assertNull(Funnel.finish(FunnelRecord.finished))
        assertFalse(Funnel.takes(0.2)); assertTrue(Funnel.takes(0.5))
    }

    // ---------------------------------------------------------------- 8: the skip and the way back

    @Test fun skippingAnywhereGivesTheCompassAndKeepsThePlace() {
        val w = Walker(FirstOpen(risk = accepted))
        assertFalse(Funnel.canSkip(w.f) && Funnel.step(w.o).inFunnel, "no skip before the fares")
        w.o = w.o.copy(funnel = FunnelRecord(intro = true), boarded = true)
        var places = 0
        while (Funnel.step(w.o).inFunnel) {
            val here = Funnel.step(w.o); val f = w.f
            assertTrue(Funnel.canSkip(f), "$here")
            val s = Funnel.skip(f)!!
            assertEquals(GoatTier.compass, s.result.sky, "the compass alone, whatever the answers so far")
            assertEquals(f.answers, s.record.answers); assertEquals(f.sheets, s.record.sheets)
            var o = w.o.copy(funnel = s.record, goat = s.result.record(20_000))
            assertEquals(FunnelStep.Apple, Funnel.step(o), "past the funnel: the apple's introduction, then the glass")
            o = o.copy(apple = met)
            assertEquals(FunnelStep.Glass, Funnel.step(o))
            assertEquals(GoatTier.compass, Goat.sky(o.goat))
            assertEquals(CompassWhy.skipped, Funnel.compassWhy(o.funnel, o.goat))
            // the way back in, from Settings, at the place left
            assertTrue(Funnel.canResume(s.record))
            assertEquals(here, Funnel.inside(Funnel.resume(s.record)))
            // and out again: skipped still, the place kept
            assertEquals(s.record, Funnel.leave(Funnel.resume(s.record)))
            places += 1
            w.go({ perfect[it] })
        }
        assertEquals(18, places, "every step of the funnel")
        assertNull(Funnel.skip(FunnelRecord.finished)); assertFalse(Funnel.canResume(FunnelRecord.finished))
    }

    @Test fun aSkipperWhoComesBackAndFinishesGetsTheSkyTheyEarn() {
        var f = FunnelRecord(intro = true, opening = true, sheets = 1, answers = listOf(perfect[0]))
        f = Funnel.skip(f)!!.record
        f = Funnel.resume(f)
        assertEquals(FunnelStep.Question(1), Funnel.inside(f))
        while (true) {
            val s = Funnel.inside(f) ?: break
            if (s == checks) break
            f = if (s is FunnelStep.Question) Funnel.answer(f, perfect[s.n]) else Funnel.read(f)
            // the stored copy stays skipped until the end, so the glass underneath stays where it is
            assertNull(Funnel.inside(Funnel.leave(f)))
        }
        val end = Funnel.finish(f)!!
        val goat = end.result.record(20_001)
        assertEquals(GoatTier.universe, goat.sky)
        assertTrue(end.record.done); assertFalse(end.record.skipped)
        assertFalse(Funnel.canResume(end.record))
        assertNull(Funnel.compassWhy(end.record, goat))
        assertEquals(FunnelStep.Glass, Funnel.step(FirstOpen(accepted, end.record, true, goat, met)))
    }

    // ---------------------------------------------------------------- 9: the compass, explained

    @Test fun aCompassIsAlwaysExplained() {
        // failed: the first tier's questions missed
        val w = Walker(); w.walk({ wrong(it) })
        assertEquals(GoatTier.compass, Goat.sky(w.o.goat))
        assertEquals(CompassWhy.test, Funnel.compassWhy(w.o.funnel, w.o.goat))
        // the Pilot, asked for it
        val p = Walker(); p.walk({ perfect[it] }, { if (it == 0) GoatTier.compass else null })
        assertEquals(CompassWhy.test, Funnel.compassWhy(p.o.funnel, p.o.goat))
        // an old install at the compass, with no funnel record
        assertEquals(CompassWhy.test, Funnel.compassWhy(null, GoatRecord(GoatTier.compass, GoatChooser.score, 1)))
        // more than a compass, or nothing chosen yet: nothing to explain
        assertNull(Funnel.compassWhy(FunnelRecord.finished, GoatRecord(GoatTier.sunAndMoon)))
        assertNull(Funnel.compassWhy(null, GoatRecord()))
    }

    @Test fun checksOffersTheTestAgain() {
        var f = FunnelRecord(intro = true, opening = true, sheets = 6, answers = perfect.indices.map { wrong(it) })
        assertEquals(GoatTier.compass, Funnel.result(f)?.sky)
        f = Funnel.retake(f)
        // the questions alone, back to back, then Checks
        val seen = ArrayList<FunnelStep>()
        while (true) {
            val s = Funnel.inside(f) ?: break
            if (s == checks) break
            seen.add(s)
            if (s !is FunnelStep.Question) fail("a sheet read twice: $s")
            f = Funnel.answer(f, perfect[s.n])
        }
        assertEquals<List<FunnelStep>>((0 until 10).map { FunnelStep.Question(it) }, seen)
        assertEquals(GoatTier.universe, Funnel.finish(f)?.result?.sky)
        val mid = FunnelRecord(intro = true, opening = true, answers = listOf(1))
        assertEquals(mid, Funnel.retake(mid), "only from Checks")
    }

    // ---------------------------------------------------------------- 10: one introduction an open, after it

    @Test fun theApplesIntroductionFollowsTheFunnelAndNothingElseIsNew() {
        // the funnel's last step hands over to the apple's introduction, which is the one introduction of that open:
        // the funnel adds none of its own
        val w = Walker(); w.walk({ perfect[it] })
        assertEquals(listOf(FunnelStep.Apple, FunnelStep.Glass), w.steps.dropWhile { it != checks }.drop(1))
        // a user past the funnel whose apple is met goes straight to the glass at every later open
        assertEquals(FunnelStep.Glass, Funnel.step(w.o))
        // the funnel's steps and the introductions' cards are different things: no card of the glass is a funnel step
        assertTrue(Layer.PLACE_CARD.isCard && Layer.RUNE_CARD.isCard)
    }

    // ---------------------------------------------------------------- 11: an old install is left alone

    @Test fun anInstallFromBeforeTheFunnelHasFinishedIt() {
        // the stored records of a build before the funnel: the risk screen accepted, the sky's three values, nothing of the funnel's
        for (sky in GoatTier.entries) {
            for (by in listOf(GoatChooser.score, GoatChooser.pilot)) {
                val o = FirstOpen(accepted, null, true, GoatRecord(sky, by, 19_990), met)
                assertEquals(FunnelStep.Glass, Funnel.step(o), "$sky by $by")
                assertEquals(FunnelRecord.finished, Funnel.settled(null, o.goat))
                assertFalse(Funnel.canResume(Funnel.settled(null, o.goat)))
            }
        }
        // the sky alone (a record with no chooser or day) counts too
        assertEquals(FunnelStep.Glass, Funnel.step(FirstOpen(risk = accepted, boarded = true, goat = GoatRecord(GoatTier.galaxy), apple = met)))
        // its pass run out: the fares, and behind them the glass, never the funnel
        assertEquals(FunnelStep.Fares, Funnel.step(FirstOpen(risk = accepted, boarded = false, goat = GoatRecord(GoatTier.galaxy), apple = met)))
        // an old install that never met the apple still gets the apple's introduction, as before
        assertEquals(FunnelStep.Apple, Funnel.step(FirstOpen(risk = accepted, boarded = true, goat = GoatRecord(GoatTier.galaxy))))
        // one that accepted the risk screen and never finished the test starts the funnel at its first page
        assertEquals(FunnelStep.Intro, Funnel.step(FirstOpen(risk = accepted, boarded = true)))
    }

    @Test fun theDeclarationsDeletesBringBackWhatTheirRowsSay() {
        // the sky's row deleted after a finished funnel: the test comes back, the questions alone
        var o = FirstOpen(accepted, FunnelRecord.finished, true, GoatRecord(), met)
        assertEquals(FunnelStep.Question(0), Funnel.step(o))
        var f = Funnel.settled(o.funnel, o.goat)
        for (n in 0 until 10) { assertEquals(FunnelStep.Question(n), Funnel.inside(f)); f = Funnel.answer(f, perfect[n]) }
        assertEquals(checks, Funnel.inside(f))
        // the funnel's row deleted with a sky kept: finished still
        o = FirstOpen(accepted, null, true, GoatRecord(GoatTier.universe), met)
        assertEquals(FunnelStep.Glass, Funnel.step(o))
        // the funnel's row deleted partway: it starts again from its first page
        assertEquals(FunnelStep.Intro, Funnel.step(FirstOpen(risk = accepted, funnel = null, boarded = true)))
        // a skipper's sky row deleted: back in at the place left
        val skipped = Funnel.skip(FunnelRecord(intro = true, opening = true, sheets = 2, answers = listOf(1, 2)))!!.record
        assertEquals(FunnelStep.Question(2), Funnel.step(FirstOpen(risk = accepted, funnel = skipped, boarded = true, apple = met)))
        // the risk screen's row deleted: the risk screen, then where they were
        assertEquals(FunnelStep.Risk, Funnel.step(FirstOpen(funnel = FunnelRecord.finished, boarded = true, goat = GoatRecord(GoatTier.universe), apple = met)))
    }

    @Test fun aPassRunningOutMidFunnelBringsTheFaresAndThenThePlaceLeft() {
        val f = FunnelRecord(intro = true, opening = true, sheets = 3, answers = listOf(1, 2, 0))
        assertEquals(FunnelStep.Fares, Funnel.step(FirstOpen(risk = accepted, funnel = f, boarded = false)))
        assertEquals(FunnelStep.Question(3), Funnel.step(FirstOpen(risk = accepted, funnel = f, boarded = true)))
    }
}
