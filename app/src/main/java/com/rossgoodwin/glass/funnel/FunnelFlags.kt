package com.rossgoodwin.glass.funnel

import android.content.Intent
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.funnel.Funnel
import com.rossgoodwin.glass.core.funnel.FunnelRecord
import com.rossgoodwin.glass.core.funnel.FunnelSheet
import com.rossgoodwin.glass.core.funnel.FunnelStep
import com.rossgoodwin.glass.core.goat.Goat
import com.rossgoodwin.glass.core.goat.GoatBank
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.goat.GoatBook
import com.rossgoodwin.glass.risk.RiskBook

/*
 * Launch flags for the funnel, for a Debug build only (the caller passes BuildConfig.DEBUG; anything else does
 * nothing). They stand the first open at any step, so a page can be looked at without walking to it:
 *
 *   adb shell am start -n com.rossgoodwin.glass/.MainActivity --es funnel.at NAME
 *
 *   NAME: intro, fares, opening, q1 to q10, p1 p2 p3 p4 p5 p7 p10 (a sheet by its number), skipped, done.
 *   --es funnel.answers wrong|pilot   how the test went on the way there (all wrong; the Pilot asked at the fourth
 *                                     question for the galaxy). Otherwise every answer is right.
 *
 * The risk screen is accepted, the sky's record is cleared and rewritten as the step needs. A pass is the fares' own
 * flag (`--ei fare.minutes N`).
 */
object FunnelFlags {
    const val AT = "funnel.at"
    const val ANSWERS = "funnel.answers"

    /** The record that stands at a step, walked there as a user would walk it. Null for a name nobody knows. */
    fun record(at: String, answers: String? = null): FunnelRecord? {
        val bank = GoatBank.draft
        val want: FunnelStep = when {
            at == "intro" -> return FunnelRecord()
            at == "fares" || at == "opening" || at == "skipped" -> FunnelStep.Opening
            at == "done" -> return FunnelRecord.finished
            at.startsWith("q") -> at.drop(1).toIntOrNull()?.takeIf { it in 1..bank.size }?.let { FunnelStep.Question(it - 1) } ?: return null
            at.startsWith("p") -> at.drop(1).toIntOrNull()?.let { FunnelSheet.numbered(it) }?.let { FunnelStep.Sheet(it) } ?: return null
            else -> return null
        }
        var f = FunnelRecord(intro = true)
        repeat(40) {
            val s = Funnel.inside(f) ?: return f
            if (s == want) return f
            f = if (s is FunnelStep.Question) {
                if (answers == "pilot" && s.n == 3) Funnel.askThePilot(f, GoatTier.galaxy)
                else Funnel.answer(f, if (answers == "wrong") (bank[s.n].right + 1) % bank[s.n].options else bank[s.n].right)
            } else Funnel.read(f)
        }
        return f
    }

    /** Stands the phone's records at the step the intent names. True if it changed anything. */
    fun apply(intent: Intent?, book: Book, debug: Boolean): Boolean {
        if (!debug) return false
        val at = intent?.getStringExtra(AT) ?: return false
        val f = record(at, intent.getStringExtra(ANSWERS)) ?: return false
        RiskBook(book).let { if (it.mustShow()) it.accept() }
        GoatBook.forget(book)
        when (at) {
            "intro" -> FunnelBook.forget(book)
            "skipped" -> Funnel.skip(f)?.let { FunnelBook.finish(book, it) }
            "done" -> { GoatBook.keep(book, Goat.score(GoatBank.draft, GoatBank.draft.map { it.right })); FunnelBook.keep(book, f) }
            else -> FunnelBook.keep(book, f)
        }
        return true
    }
}
