package com.rossgoodwin.glass.core.funnel

import com.rossgoodwin.glass.core.apple.AppleIntro
import com.rossgoodwin.glass.core.apple.AppleRecord
import com.rossgoodwin.glass.core.goat.Goat
import com.rossgoodwin.glass.core.goat.GoatBank
import com.rossgoodwin.glass.core.goat.GoatChooser
import com.rossgoodwin.glass.core.goat.GoatQuestion
import com.rossgoodwin.glass.core.goat.GoatRecord
import com.rossgoodwin.glass.core.goat.GoatResult
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.instruments.Json
import com.rossgoodwin.glass.core.risk.RiskNotice
import com.rossgoodwin.glass.core.risk.RiskRecord

/*
 * The funnel: the first open, in order, as one rule. Ported from Glass for iOS (GlassCore's Funnel). Logic only, and
 * no words: the app's screens stand on `Funnel.step`, and the tests walk every way through it.
 *
 * The order: the risk screen, first and before anything is for sale; a general introduction; the fares; one opening
 * page that explains the arrangement; then the sky test's questions and the paperwork's sheets by turns; the apple's
 * introduction; the glass.
 *
 *   - The sheets come from a ten-sheet form: 01 Place and units, 02 Weather, 03 Sky, 04 Space weather, 05 Ground,
 *     07 Culture, 10 Checks. 06, 08 and 09 are not sheets here.
 *   - By turns: a question, then a sheet, and so on. The bank has more questions than there are sheets before Checks,
 *     so the questions left run back to back, and Checks closes it.
 *   - "Ask the Pilot" ends the test at any question; the sheets not yet read still show, in order, then Checks.
 *   - The place is saved: the record below is rewritten at every step, answers so far included, and a phone that
 *     closes Glass partway opens on the step it left. The answers go when the funnel ends.
 *   - Skipping is allowed from the opening page on. A skipper gets the compass alone and keeps their place, and
 *     comes back in from Settings.
 *   - An install that finished the sky test before the funnel existed (a sky record and no funnel record) has
 *     finished it: an update never throws anyone back in.
 *   - With the funnel finished and the sky's record deleted (the declaration), the test comes back on the next open,
 *     as its row says: the questions alone, back to back, then Checks. The sheets aren't read twice.
 *
 * Nothing in the funnel asks Android for anything (the app's part; the app's FunnelSourcesTest reads its sources).
 *
 * What gets kept on the phone, for the declaration (the funnel's row): which of the introduction and the opening page
 * have been read, how many sheets, the answers so far and the Pilot's sky if he was asked (both gone once the funnel
 * ends), and whether it was skipped or finished.
 */

/** The paperwork's sheets, by the number each carries on the form. */
enum class FunnelSheet(val number: Int) {
    place(1), weather(2), sky(3), space(4), ground(5), culture(7), checks(10);

    /** Where the sheet stands among the funnel's own, counted from 1 (the form's numbers skip). */
    val position: Int get() = ordinal + 1

    companion object {
        /** The sheets a question comes before, in order: every one but Checks, which closes the funnel. */
        val between: List<FunnelSheet> = entries.filter { it != checks }
        fun numbered(n: Int): FunnelSheet? = entries.firstOrNull { it.number == n }
    }
}

/** One step of the first open. */
sealed interface FunnelStep {
    data object Risk : FunnelStep
    data object Intro : FunnelStep
    data object Fares : FunnelStep
    data object Opening : FunnelStep
    /** The sky test's question, counted from 0. */
    data class Question(val n: Int) : FunnelStep
    data class Sheet(val sheet: FunnelSheet) : FunnelStep
    data object Apple : FunnelStep
    data object Glass : FunnelStep

    /** Inside the funnel proper: the steps the record's place covers and a skip passes over. */
    val inFunnel: Boolean get() = this is Opening || this is Question || this is Sheet

    companion object {
        val Checks: FunnelStep = Sheet(FunnelSheet.checks)
    }
}

/** The funnel's row on the declaration: the user's place. */
data class FunnelRecord(
    /** The general introduction, read. */
    val intro: Boolean = false,
    /** The opening page, read. */
    val opening: Boolean = false,
    /** How many of the sheets before Checks have been read, in order. */
    val sheets: Int = 0,
    /** The answers so far, in the bank's order. Gone once the funnel ends. */
    val answers: List<Int> = emptyList(),
    /** The sky the Pilot signed off on, if he was asked. Gone once the funnel ends. */
    val pilot: GoatTier? = null,
    /** Skipped: the glass shows with the compass alone, and the place above waits for Settings. */
    val skipped: Boolean = false,
    /** Finished: Checks read. */
    val done: Boolean = false,
) {
    /** The record as the store keeps it: one small piece of JSON, the names Glass for iOS writes. */
    fun json(): String = buildString {
        append("{\"intro\":").append(intro).append(",\"opening\":").append(opening).append(",\"sheets\":").append(sheets)
        append(",\"answers\":[").append(answers.joinToString(",")).append("]")
        if (pilot != null) append(",\"pilot\":\"").append(pilot.name).append("\"")
        append(",\"skipped\":").append(skipped).append(",\"done\":").append(done).append("}")
    }

    companion object {
        /** The funnel finished, as an install from before it reads. */
        val finished = FunnelRecord(intro = true, opening = true, sheets = FunnelSheet.between.size, done = true)

        /** A record from what the store holds, or null if nothing readable is kept. A record from an older or a newer
         *  build reads as far as it can: a field it lacks takes its default, and one it doesn't know is passed over. */
        fun read(text: String?): FunnelRecord? {
            if (text == null) return null
            class Unreadable : Exception()
            return try {
                val o = Json.obj(Json.parse(text)) ?: return null
                fun flag(k: String): Boolean = when (val v = o[k]) { null -> false; is Boolean -> v; else -> throw Unreadable() }
                val sheets = o["sheets"]?.let { whole(it) ?: throw Unreadable() } ?: 0
                val answers = o["answers"]?.let { v -> (Json.list(v) ?: throw Unreadable()).map { whole(it) ?: throw Unreadable() } } ?: emptyList()
                FunnelRecord(flag("intro"), flag("opening"), sheets, answers, GoatTier.named(o["pilot"] as? String), flag("skipped"), flag("done"))
            } catch (e: Json.Bad) { null } catch (e: Unreadable) { null }
        }

        private fun whole(v: Any?): Int? = Json.num(v)?.takeIf { it == Math.rint(it) && it >= Int.MIN_VALUE && it <= Int.MAX_VALUE }?.toInt()
    }
}

/** Everything the first open's order depends on. */
data class FirstOpen(
    val risk: RiskRecord = RiskRecord(),
    /** The funnel's record; null if nothing is kept. */
    val funnel: FunnelRecord? = null,
    /** A pass is held (FareGate.boarded). */
    val boarded: Boolean = false,
    val goat: GoatRecord = GoatRecord(),
    val apple: AppleRecord = AppleRecord(),
)

/** Why a user's sky holds only the compass, for the words that tell them (and how to retake it). */
enum class CompassWhy {
    /** The funnel was skipped, so the test was never finished. */
    skipped,
    /** The test's answers, or the Pilot at the user's asking, chose it. */
    test,
}

/** The funnel's end, or a skip: the record to keep and the sky to keep with it. */
data class FunnelEnd(val record: FunnelRecord, val result: GoatResult)

/** How far along the funnel a record stands: steps behind it, and steps in all. */
data class FunnelProgress(val at: Int, val of: Int)

object Funnel {
    /** How long a step stands before it takes a touch, in seconds: a step takes the last one's place with its button
     *  near where the old one stood, so a second touch as it arrives would answer what nobody has read. */
    const val SETTLE = 0.5
    fun takes(afterSeconds: Double): Boolean = afterSeconds >= SETTLE

    // ---------------------------------------------------------------- the record, read

    /**
     * The record as it stands against the sky test's: what `step` and every change below work from.
     *   - Nothing kept and the test finished: an install from before the funnel, finished (an update never throws a
     *     user back in).
     *   - Finished or skipped, and the test's record gone (the declaration's delete): the test comes back. Finished,
     *     the questions alone; skipped, at the place left.
     *   - Answers the bank can't hold (a bank that changed under a saved place) go, and the test starts over.
     */
    fun settled(r: FunnelRecord?, goat: GoatRecord, bank: List<GoatQuestion> = GoatBank.draft): FunnelRecord {
        var f = r ?: return if (goat.sky == null) FunnelRecord() else FunnelRecord.finished
        f = f.copy(sheets = f.sheets.coerceIn(0, FunnelSheet.between.size))
        if (f.answers.size > bank.size || f.answers.withIndex().any { (i, a) -> a < 0 || a >= bank[i].options }) {
            f = f.copy(answers = emptyList(), pilot = null)
        }
        if (goat.sky == null && (f.done || f.skipped)) {
            if (f.done) f = f.copy(answers = emptyList(), pilot = null)
            f = f.copy(done = false, skipped = false)
        }
        return f
    }

    /** The test has ended: the last question answered, or the Pilot asked. */
    fun ended(f: FunnelRecord, bank: List<GoatQuestion> = GoatBank.draft): Boolean = f.pilot != null || f.answers.size >= bank.size

    /** The step inside the funnel a settled record stands at; null once it is finished or skipped. */
    fun inside(f: FunnelRecord, bank: List<GoatQuestion> = GoatBank.draft): FunnelStep? {
        if (f.done || f.skipped) return null
        if (!f.opening) return FunnelStep.Opening
        val over = ended(f, bank)
        if (f.sheets < FunnelSheet.between.size) {
            // by turns: a question, then a sheet; with the test over, the sheets left, in order
            if (!over && f.answers.size <= f.sheets) return FunnelStep.Question(f.answers.size)
            return FunnelStep.Sheet(FunnelSheet.between[f.sheets])
        }
        return if (over) FunnelStep.Checks else FunnelStep.Question(f.answers.size)
    }

    /** The first open's step. The risk screen before everything; the introduction before anything is for sale; the
     *  fares until a pass is held (and again whenever one runs out, wherever the funnel stands); the funnel; the
     *  apple's introduction if it is due; the glass. */
    fun step(o: FirstOpen, bank: List<GoatQuestion> = GoatBank.draft): FunnelStep {
        if (RiskNotice.mustShow(o.risk)) return FunnelStep.Risk
        val f = settled(o.funnel, o.goat, bank)
        if (!f.intro) return FunnelStep.Intro
        if (!o.boarded) return FunnelStep.Fares
        inside(f, bank)?.let { return it }
        return if (AppleIntro.due(o.apple)) FunnelStep.Apple else FunnelStep.Glass
    }

    /** Every step of a whole funnel, in order, for a bank: the opening page, the questions and sheets by turns, the
     *  questions left, Checks. */
    fun order(bank: List<GoatQuestion> = GoatBank.draft): List<FunnelStep> {
        val out = ArrayList<FunnelStep>(); out.add(FunnelStep.Opening)
        var f = FunnelRecord(intro = true, opening = true)
        while (true) {
            val s = inside(f, bank) ?: break
            out.add(s)
            f = when {
                s is FunnelStep.Question -> f.copy(answers = f.answers + 0)
                s == FunnelStep.Checks -> f.copy(done = true)
                else -> f.copy(sheets = f.sheets + 1)
            }
        }
        return out
    }

    /** How far along the funnel a record stands, for its bar: steps behind it, and steps in all (for this record: a
     *  test the Pilot ended has fewer left). */
    fun progress(f: FunnelRecord, bank: List<GoatQuestion> = GoatBank.draft): FunnelProgress {
        val asked = if (ended(f, bank)) f.answers.size else bank.size
        val at = (if (f.opening) 1 else 0) + f.answers.size + f.sheets + (if (f.done) 1 else 0)
        return FunnelProgress(at, 1 + asked + FunnelSheet.between.size + 1)
    }

    // ---------------------------------------------------------------- the record, changed

    /** The general introduction read. */
    fun readIntro(f: FunnelRecord): FunnelRecord = f.copy(intro = true)

    /** The step on screen done with: the opening page or a sheet read. Anything else changes nothing (Checks ends
     *  through `finish`, a question through `answer`). */
    fun read(f: FunnelRecord, bank: List<GoatQuestion> = GoatBank.draft): FunnelRecord {
        val s = inside(f, bank)
        return when {
            s == FunnelStep.Opening -> f.copy(opening = true)
            s is FunnelStep.Sheet && s.sheet != FunnelSheet.checks -> f.copy(sheets = f.sheets + 1)
            else -> f
        }
    }

    /** The question on screen answered with option `i`. */
    fun answer(f: FunnelRecord, i: Int, bank: List<GoatQuestion> = GoatBank.draft): FunnelRecord {
        val s = inside(f, bank) as? FunnelStep.Question ?: return f
        if (s.n != f.answers.size || i < 0 || i >= bank[s.n].options) return f
        return f.copy(answers = f.answers + i)
    }

    /** "Ask the Pilot" on the question on screen: the test ends with the sky picked; the sheets left still show. */
    fun askThePilot(f: FunnelRecord, tier: GoatTier, bank: List<GoatQuestion> = GoatBank.draft): FunnelRecord =
        if (inside(f, bank) is FunnelStep.Question) f.copy(pilot = tier) else f

    /** How the test came out, once it has ended: the Pilot's sky, or the answers' score. */
    fun result(f: FunnelRecord, bank: List<GoatQuestion> = GoatBank.draft): GoatResult? {
        if (!ended(f, bank)) return null
        val s = Goat.score(bank, f.answers)
        val p = f.pilot ?: return s
        return GoatResult(p, GoatChooser.pilot, s.right, s.asked)
    }

    /** From Checks: the test again, the questions alone, back to back, then Checks. */
    fun retake(f: FunnelRecord, bank: List<GoatQuestion> = GoatBank.draft): FunnelRecord =
        if (inside(f, bank) == FunnelStep.Checks) f.copy(answers = emptyList(), pilot = null) else f

    /** Checks read: the funnel ends with the sky the test chose, and the answers go. Null unless Checks is on screen. */
    fun finish(f: FunnelRecord, bank: List<GoatQuestion> = GoatBank.draft): FunnelEnd? {
        if (inside(f, bank) != FunnelStep.Checks) return null
        val r = result(f, bank) ?: return null
        return FunnelEnd(f.copy(done = true, skipped = false, answers = emptyList(), pilot = null), r)
    }

    /** Whether a skip may be offered: inside the funnel, from the opening page on. */
    fun canSkip(f: FunnelRecord, bank: List<GoatQuestion> = GoatBank.draft): Boolean = inside(f, bank) != null

    /** Skipped: the place is kept as it stands, and the sky is the compass alone, whatever the answers so far. */
    fun skip(f: FunnelRecord, bank: List<GoatQuestion> = GoatBank.draft): FunnelEnd? {
        if (!canSkip(f, bank)) return null
        val s = Goat.score(bank, f.answers)
        return FunnelEnd(f.copy(skipped = true), GoatResult(GoatTier.compass, GoatChooser.score, s.right, s.asked))
    }

    /** Whether Settings offers the way back in: skipped, and not finished since. */
    fun canResume(f: FunnelRecord): Boolean = f.skipped && !f.done

    /** Back in from Settings, at the place left. */
    fun resume(f: FunnelRecord): FunnelRecord = if (canResume(f)) f.copy(skipped = false) else f

    /** Left again from Settings before the end: skipped still, the place kept, the sky untouched. */
    fun leave(f: FunnelRecord): FunnelRecord = if (f.done) f else f.copy(skipped = true)

    // ---------------------------------------------------------------- the compass, explained

    /** Why the sky holds only the compass, or null if it holds more (or nothing has been chosen yet). */
    fun compassWhy(r: FunnelRecord?, goat: GoatRecord): CompassWhy? {
        if (goat.sky != GoatTier.compass) return null
        return if (settled(r, goat).skipped) CompassWhy.skipped else CompassWhy.test
    }
}
