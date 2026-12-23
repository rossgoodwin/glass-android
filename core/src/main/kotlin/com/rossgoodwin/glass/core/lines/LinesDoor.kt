package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneKept
import com.rossgoodwin.glass.core.runes.RuneKeyboard
import com.rossgoodwin.glass.core.runes.RuneRandom
import com.rossgoodwin.glass.core.runes.RuneSelf
import com.rossgoodwin.glass.core.runes.RuneSettings

// Lines' door and when Lines first opens. Glass's own rules, with no page behind them, ported from the iOS app's
// GlassCore and tested on their own terms (LinesDoorTest).

/**
 * Lines' own rune, the door of its gate on the glass: a rune that changes at the same moment as the user's rune, is
 * never the same as it, and always resembles its own first form.
 *
 *   - Its first form is drawn from Lines' own fixed seed (a constant, never a user's roll) with the settings the
 *     user's starting rune was drawn with (`start`), so the two are runes of one kind, on one grid.
 *   - It grows by the user's kept runes through RuneSelf.make, the rule the user's rune grows by.
 *   - It stays near its first form: the kept runes together weigh at most `hold`, as much as its first form.
 *   - If it ever comes out the same as the user's rune, it takes its seed's next candidate first form and grows that
 *     one instead, and so on until the two differ.
 *
 * On Android the user's starting rune is drawn with RuneSelf.baseSettings (the iOS app draws it with settings that
 * follow the sky test's tier), so `rune(kb)` uses those; every function takes the settings, so a caller whose
 * starting rune is drawn another way passes its own.
 */
object LinesDoor {
    /** Lines' own seed: FNV-1a of "Lines". */
    val seed: Long = run {
        var h = 2_166_136_261L
        for (b in "Lines".toByteArray(Charsets.UTF_8)) h = ((h xor (b.toLong() and 0xff)) * 16_777_619L) and 0xffffffffL
        h
    }

    /** The most the kept runes together weigh against the door's first form (which weighs 1). */
    const val hold = 1.0

    /** The rune a seed gives with these settings: the first with a stroke, never empty (the iOS starting rune's rule). */
    fun drawn(start: RuneSettings, seed: Long): Rune {
        val rand = RuneRandom(seed)
        repeat(8) {
            val r = Rune.generate(start, rand)
            if (r.strokes.isNotEmpty()) return r
        }
        return Rune(start.grid, listOf(com.rossgoodwin.glass.core.runes.RuneStroke(0, start.grid.points - 1, 0))).tidied()
    }

    /**
     * The k-th candidate first form: the k-th rune with strokes drawn from Lines' seed with `start`, each different
     * from those before it. Candidate 0 is `drawn(start, seed)`.
     */
    fun first(k: Int, start: RuneSettings): Rune {
        val zero = drawn(start, seed)
        if (k == 0) return zero
        val rand = RuneRandom(seed); val seen = hashSetOf(zero.code); var got = 0
        repeat(10_000) {
            val r = Rune.generate(start, rand)
            if (r.strokes.isEmpty() || !seen.add(r.code)) return@repeat
            got += 1
            if (got == k) return r
        }
        return zero   // never reached for real settings; never worth a crash
    }

    /**
     * The kept runes as the door weighs them: each scaled so that together they weigh no more than `hold`.
     *
     * No more, even by rounding: RuneSelf.make takes the grid that weighs most, ties going to the first form, so kept
     * runes all on another grid that summed to a hair over `hold` would take the grid from the first form and make
     * every candidate the same rune. The scale steps down until the sum, added as `make` adds it, is at most `hold`.
     */
    fun weighed(kept: List<RuneSelf.Entry>): List<RuneSelf.Entry> {
        var total = 0.0
        for (e in kept) total += e.weight
        if (!(total > hold)) return kept
        var k = hold / total
        fun scaled(k: Double) = kept.map { RuneSelf.Entry(it.rune, it.weight * k, it.from) }
        fun sum(l: List<RuneSelf.Entry>): Double { var s = 0.0; for (e in l) s += e.weight; return s }
        var out = scaled(k)
        while (sum(out) > hold) { k = Math.nextDown(k); out = scaled(k) }
        return out
    }

    /** The door grown from candidate k by the kept runes. */
    fun grown(kept: List<RuneSelf.Entry>, start: RuneSettings, candidate: Int = 0): Rune =
        RuneSelf.make(weighed(kept), seed, first(candidate, start))

    /** The door now: grown by `kept`, the very entries the user's rune `user` is made from; never the same as `user`. */
    fun rune(kept: List<RuneSelf.Entry>, user: Rune, start: RuneSettings): Rune =
        grown(kept, start, candidate(kept, user, start))

    /** The same, from the rune keyboard's own state. */
    fun rune(kb: RuneKeyboard): Rune = rune(kb.kept.entries, kb.user, RuneSelf.baseSettings)

    /**
     * Which candidate the door stands on now (0 unless it has had to step). Should sixty-four ever all come out as
     * the user's rune, the door stands on its first form: a flaw, never worth a crash (it runs as Glass opens).
     */
    fun candidate(kept: List<RuneSelf.Entry>, user: Rune, start: RuneSettings): Int {
        for (k in 0 until 64) if (grown(kept, start, k).code != user.code) return k
        return 0
    }
}

/**
 * When Lines first comes up: at the open after the first one in which the user typed on the rune keyboard, never in
 * the same sitting, and nothing else comes between.
 *
 * A pure rule over what the app already keeps: the kept runes' box as it was read when this open began. A rune typed
 * during this open changes the box but not what this open began with, so it can only bring Lines up at the next open.
 * A rune typed and taken back leaves the box as it was, so it doesn't count; runes kept from a shared file land in
 * the same box and do count.
 */
object LinesOpening {
    /** Whether Lines comes up at this open. keptWhenOpened: the kept box as this open read it; met: whether Lines has come up before. */
    fun comesUp(keptWhenOpened: RuneKept, met: Boolean): Boolean = !met && keptWhenOpened.box.cells.isNotEmpty()

    /** Whether the other first-time cards wait for Lines, now: from the first rune kept until Lines has come up. */
    fun holds(keptNow: RuneKept, met: Boolean): Boolean = !met && keptNow.box.cells.isNotEmpty()
}
