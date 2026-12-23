package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneAngles
import com.rossgoodwin.glass.core.runes.RuneGrid
import com.rossgoodwin.glass.core.runes.RuneKeyboard
import com.rossgoodwin.glass.core.runes.RuneRandom
import com.rossgoodwin.glass.core.runes.RuneSelf
import com.rossgoodwin.glass.core.runes.RuneSettings
import com.rossgoodwin.glass.core.runes.RuneStroke

/*
 * The flight's door, and when the flight first comes up. Every door is a rune off the rune engine: this one is a rune
 * of the user's kind that grows by the runes they keep, stays near its first form, and is never the user's rune nor
 * Lines' door. The same rune is the mark the flight carries inside (the certificate's seal). From TransitDoor.swift.
 *
 * Two pieces the Swift leans on had no twin in this module's rune engine when this was written, so the least of each
 * is here: `Door.Start` (RuneStart.swift's settings for a tier and the starting rune drawn with them) and `Door.Lines`
 * (LinesDoor.swift's door, which this door must never equal).
 */
object Door {
    private fun fnv(s: String): Long {
        var h = 2_166_136_261L
        for (b in s.toByteArray(Charsets.UTF_8)) h = ((h xor (b.toLong() and 0xff)) * 16_777_619L) and 0xffff_ffffL
        return h
    }

    /** The door's own seed: FNV-1a of "Transit", 32 bits. A constant, whatever the gate is called on the screen. */
    val seed: Long = fnv("Transit")

    /** What a tier's starting rune is drawn with, and the rune a seed gives with it. */
    object Start {
        fun settings(t: GoatTier): RuneSettings = when (t) {
            GoatTier.compass -> RuneSettings(min = 1, max = 2, grid = RuneGrid.A, angles = RuneAngles.FORTY_FIVE, joined = true, curves = 0.0, rings = false, dots = false)
            GoatTier.sunAndMoon -> RuneSettings(min = 2, max = 3, grid = RuneGrid.A, angles = RuneAngles.FORTY_FIVE, joined = true, curves = 0.0, rings = true, dots = false)
            GoatTier.solarSystem -> RuneSettings(min = 2, max = 3, grid = RuneGrid.B, angles = RuneAngles.ANY, joined = true, curves = 0.2, rings = true, dots = false)
            GoatTier.galaxy -> RuneSettings(min = 3, max = 4, grid = RuneGrid.B, angles = RuneAngles.ANY, joined = true, curves = 0.3, rings = true, dots = true)
            GoatTier.localGroup -> RuneSettings(min = 3, max = 5, grid = RuneGrid.C, angles = RuneAngles.ANY, joined = true, curves = 0.35, rings = true, dots = true)
            GoatTier.universe -> RuneSettings(min = 4, max = 5, grid = RuneGrid.C, angles = RuneAngles.ANY, joined = true, curves = 0.4, rings = true, dots = true)
        }

        /** The starting rune a seed gives a tier: always the same rune for the same pair, never empty. */
        fun rune(tier: GoatTier, seed: Long): Rune {
            val set = settings(tier)
            val rand = RuneRandom(seed)
            for (n in 0 until 8) {
                val r = Rune.generate(set, rand)
                if (r.strokes.isNotEmpty()) return r
            }
            return Rune(set.grid, listOf(RuneStroke(0, set.grid.points - 1, 0))).tidied()
        }
    }

    /** The k-th rune with strokes drawn from a seed with a tier's settings, each different from those before it. Candidate 0 is the seed's starting rune. */
    private fun first(k: Int, tier: GoatTier, seed: Long): Rune {
        val zero = Start.rune(tier, seed)
        if (k == 0) return zero
        val rand = RuneRandom(seed); val seen = hashSetOf(zero.code); var got = 0
        for (n in 0 until 10_000) {
            val r = Rune.generate(Start.settings(tier), rand)
            if (r.strokes.isEmpty() || r.code in seen) continue
            seen.add(r.code); got += 1
            if (got == k) return r
        }
        return zero   // never reached for a real tier; never worth a crash
    }

    /** Lines' door, as far as this door needs it: a rune grown the same way from Lines' own seed, never the user's rune. */
    object Lines {
        /** Lines' own seed: FNV-1a of "Lines". */
        val seed: Long = fnv("Lines")
        /** The most the kept runes together weigh against the door's first form (which weighs 1). */
        const val hold = 1.0

        fun first(k: Int, tier: GoatTier): Rune = first(k, tier, seed)

        /**
         * The kept runes as a door weighs them: each scaled so that together they weigh no more than `hold`. No more,
         * even by rounding: the scale steps down until the sum, added as RuneSelf.make adds it, is at most `hold`.
         * (A hair over once took the grid from the first form and made every candidate the same rune.)
         */
        fun weighed(kept: List<RuneSelf.Entry>): List<RuneSelf.Entry> {
            var total = 0.0
            for (e in kept) total += e.weight
            if (!(total > hold)) return kept
            var k = hold / total
            fun scaled(k: Double): List<RuneSelf.Entry> = kept.map { RuneSelf.Entry(it.rune, it.weight * k, it.from) }
            fun sum(l: List<RuneSelf.Entry>): Double { var s = 0.0; for (e in l) s += e.weight; return s }
            var out = scaled(k)
            while (sum(out) > hold) { k = Math.nextDown(k); out = scaled(k) }
            return out
        }

        fun grown(kept: List<RuneSelf.Entry>, tier: GoatTier, candidate: Int = 0): Rune =
            RuneSelf.make(weighed(kept), seed, first(candidate, tier))

        /** Which candidate Lines' door stands on (0 unless it has had to step): the first that is not the user's rune. */
        fun candidate(kept: List<RuneSelf.Entry>, user: Rune, tier: GoatTier): Int {
            for (k in 0 until 64) if (grown(kept, tier, k).code != user.code) return k
            return 0
        }

        fun rune(kept: List<RuneSelf.Entry>, user: Rune, tier: GoatTier): Rune = grown(kept, tier, candidate(kept, user, tier))
        fun rune(kb: RuneKeyboard, tier: GoatTier): Rune = rune(kb.kept.entries, kb.user, tier)
    }

    /**
     * The k-th candidate first form for a user whose starting rune is of `tier`: the k-th rune with strokes drawn
     * from the door's seed with that tier's settings, each different from those before it.
     */
    fun first(k: Int, tier: GoatTier): Rune = first(k, tier, seed)

    /** The door grown from candidate k by the kept runes, weighed as Lines' door weighs them. */
    fun grown(kept: List<RuneSelf.Entry>, tier: GoatTier, candidate: Int = 0): Rune =
        RuneSelf.make(Lines.weighed(kept), seed, first(candidate, tier))

    /**
     * Which candidate the door stands on now: the first that is neither the user's rune nor Lines' door. Should
     * sixty-four all fail, it stands on its first form: a flaw, never worth a crash.
     */
    fun candidate(kept: List<RuneSelf.Entry>, user: Rune, tier: GoatTier): Int {
        val lines = Lines.rune(kept, user, tier).code
        for (k in 0 until 64) {
            val c = grown(kept, tier, k).code
            if (c != user.code && c != lines) return k
        }
        return 0
    }

    /** The door now. */
    fun rune(kept: List<RuneSelf.Entry>, user: Rune, tier: GoatTier): Rune = grown(kept, tier, candidate(kept, user, tier))

    /**
     * The same, from the rune keyboard's own state. This module's keyboard keeps no tier (the Swift's seed carries
     * one), so the caller says which tier the user's sky is.
     */
    fun rune(kb: RuneKeyboard, tier: GoatTier): Rune = rune(kb.kept.entries, kb.user, tier)
}

/**
 * When the flight first comes up: at the first open that began with Lines already met, so never in the sitting Lines
 * came up in, one introduction an open. `linesMetWhenOpened` is Lines' record as this open read it.
 */
object Opening {
    fun comesUp(linesMetWhenOpened: Boolean, met: Boolean): Boolean = !met && linesMetWhenOpened
}
