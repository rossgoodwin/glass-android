package com.rossgoodwin.glass.core.runes

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.floor

/*
 * The tally table: what the user's kept runes share, against the sheet in front of them. Ported from GlassCore's
 * RuneTallyTable.swift, figure for figure; twinned by RuneTallyTableTest against twins/runetally.json. The counting
 * itself is Rune.tally.
 *
 * Only figures live here; the row names and the noise line are the app's words. It keeps nothing: worked out from the
 * runes kept and the keys on screen, each time.
 */
class RuneTallyTable(kept: List<Rune>, sheet: List<Rune>) {
    /** The page's rows, in its order. */
    enum class Row { LINES, DIAGONAL, JOINED, RING, DOT, CURVE }

    /** A figure as the page shows it: lines per rune in tenths (34 is 3.4), the rest a whole percent, or nothing to count. */
    sealed class Figure {
        data class Tenths(val n: Int) : Figure()
        data class Percent(val p: Int) : Figure()
        object None : Figure()
    }

    val kept: RuneTally = Rune.tally(kept)
    val sheet: RuneTally = Rune.tally(sheet)

    /** Too few kept for the figures to say anything yet. */
    val noisy: Boolean get() = kept.n < SETTLES

    /** The kept column's figure and the sheet's. */
    fun figures(row: Row): Pair<Figure, Figure> = figure(row, kept) to figure(row, sheet)

    companion object {
        /** Below this many kept, the page calls its figures noise; they start to mean something here. */
        const val SETTLES = 20

        fun figure(row: Row, t: RuneTally): Figure {
            if (t.n <= 0) return Figure.None
            return when (row) {
                Row.LINES -> Figure.Tenths(tenths(t.lines, t.n))
                Row.DIAGONAL -> Figure.Percent(percent(t.diagonal, t.n))
                Row.JOINED -> Figure.Percent(percent(t.joined, t.n))
                Row.RING -> Figure.Percent(percent(t.ring, t.n))
                Row.DOT -> Figure.Percent(percent(t.dot, t.n))
                Row.CURVE -> Figure.Percent(percent(t.curve, t.n))
            }
        }

        /** a / n to one decimal, in tenths, as JavaScript's toFixed(1) writes it: the double's exact value rounded, a
         *  tie up. (23 on 20 is 1.15 on paper, a hair under in binary, so 1.1.) */
        fun tenths(a: Int, n: Int): Int =
            BigDecimal(a.toDouble() / n.toDouble()).setScale(1, RoundingMode.HALF_UP).movePointRight(1).intValueExact()

        /** 100 * a / n rounded as JavaScript's Math.round does: to the nearest whole number, a half up. */
        fun percent(a: Int, n: Int): Int {
            val x = 100 * a.toDouble() / n.toDouble(); val r = floor(x)
            return r.toInt() + (if (x - r >= 0.5) 1 else 0)
        }
    }
}
