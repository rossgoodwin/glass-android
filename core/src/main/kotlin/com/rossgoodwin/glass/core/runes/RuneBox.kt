package com.rossgoodwin.glass.core.runes

/*
 * The rune box: where the runes a user keeps on the keyboard go, so they can type forever with no cap. Ported from
 * GlassCore's RuneBox.swift, its rules unchanged; twinned by RuneBoxTest against the page's own answers
 * (twins/runebox.json).
 *
 * The rules: a new rune goes in whole, at level 0. When a level holds more cells than its cap, its two oldest are
 * squeezed into one cell of the next level, which stands for twice as many runes and keeps less of them: of its first
 * rune, 3 lines at level 1, then 2, 1, 1, and from level 5 a dot where the first line began. The last level has
 * nowhere to squeeze into: when the box holds more cells than it has slots, the last level's oldest cell falls out and
 * is gone.
 *
 * Glass's shape: level 0 holds the 300 newest runes whole, verbatim, and each of the 23 levels above holds four. So
 * the box keeps 392 cells at most, and its last level's cells each stand for 2^23 runes: nothing falls out before
 * about 67 million runes, and the oldest cell still begins at the first rune the user kept.
 *
 * The box keeps only what a cell shows, so the record itself wears down. Since each level keeps a prefix of what the
 * one below kept, squeezing a remnant gives what squeezing the whole rune would. A dot alone has a code ("cD0") the
 * engine won't read as a rune; RuneBox.read does.
 *
 * A box never changes: push gives a new one, so the keyboard can hold the box as it was before the last rune typed.
 */
class RuneBox private constructor(
    val shape: Shape,
    /** Runes kept, ever. */
    val n: Int,
    /** Runes that have fallen out of the box. */
    val gone: Int,
    /** Each level's cells, oldest first. */
    private val levels: List<List<Cell>>,
) {
    data class Shape(
        /** The most cells each level holds before it squeezes, level 0 first. */
        val caps: List<Int>,
        /** Lines a cell keeps of its first rune, by level; 0 a dot. Past the end, the last figure. */
        val keep: List<Int>,
    ) {
        val slots: Int get() = caps.sum()
        /** Runes the box can take before any falls out, at least: every level full. */
        val reach: Long get() = caps.withIndex().sumOf { (k, c) -> c.toLong() shl k }

        companion object {
            /** The page's own: seven levels of four, keeping 4, 3, 2, 1, 1 lines, then a dot. */
            val small = Shape(List(7) { 4 }, listOf(4, 3, 2, 1, 1, 0, 0))
            /** Glass's: 300 whole, then 23 levels of four. */
            val glass = Shape(listOf(300) + List(23) { 4 }, listOf(4, 3, 2, 1, 1, 0, 0))
        }
    }

    data class Cell(
        /** The level: 0 whole. */
        val k: Int,
        /** The place of its first rune among every rune ever kept, from 0. */
        val at: Int,
        /** What it keeps: the rune whole at level 0, its remnant above. */
        val rune: Rune,
    ) {
        /** How many runes it stands for. */
        val of: Int get() = 1 shl k
    }

    /** One cell of the record: [level, place, code]. */
    data class Row(val k: Int, val at: Int, val code: String)

    constructor(shape: Shape = Shape.glass) : this(shape, 0, 0, List(shape.caps.size) { emptyList() })

    /** Every cell, oldest first: the last level's, down to the whole runes. */
    val cells: List<Cell> get() = levels.asReversed().flatten()
    /** The runes the box holds whole, oldest first. */
    val whole: List<Rune> get() = levels[0].map { it.rune }
    /** The cells that keep only part of their runes. */
    val remnants: List<Cell> get() = levels.drop(1).asReversed().flatten()

    /** The box with a rune kept. */
    fun push(r: Rune): RuneBox {
        val lv = levels.map { it.toMutableList() }
        lv[0].add(Cell(0, n, r.tidied()))
        for (k in 0 until lv.size - 1) {
            if (lv[k].size <= shape.caps[k]) break
            val a = lv[k].removeAt(0)
            lv[k].removeAt(0)
            lv[k + 1].add(Cell(k + 1, a.at, remnant(a.rune, k + 1, shape.keep)))
        }
        val top = lv.size - 1
        var g = gone
        while (lv.sumOf { it.size } > shape.slots && lv[top].isNotEmpty()) g += lv[top].removeAt(0).of
        return RuneBox(shape, n + 1, g, lv)
    }

    /** The record: every cell, oldest first. With n and gone, all there is to keep. */
    fun rows(): List<Row> = cells.map { Row(it.k, it.at, it.rune.code) }

    override fun equals(other: Any?) = other is RuneBox && shape == other.shape && n == other.n && gone == other.gone && levels == other.levels
    override fun hashCode() = 31 * (31 * n + gone) + levels.hashCode()

    companion object {
        /** What a cell at level keeps of a rune. Its first keep lines with no ring or dot, or, where it keeps none, a
         *  dot where its first line began (a dot already there stays). */
        fun remnant(r: Rune, level: Int, keep: List<Int>): Rune {
            val n = keep[minOf(level, keep.size - 1)]
            if (n > 0) return Rune(r.grid, r.strokes.take(n))
            val d = r.strokes.firstOrNull()?.from ?: (if (r.dot >= 0) r.dot else 4)
            return Rune(r.grid, emptyList(), dot = d)
        }

        /** A kept code read back: a rune, or a dot alone ("cD0"). */
        fun read(code: String): Rune? {
            Rune.decode(code)?.let { return it }
            if (code.length != 3 || code[1] != 'D') return null
            val g = RuneGrid.of(code[0]) ?: return null
            val p = when (val c = code[2]) { in '0'..'9' -> c - '0'; in 'a'..'f' -> c - 'a' + 10; in 'A'..'F' -> c - 'A' + 10; else -> return null }
            return if (p < g.points) Rune(g, emptyList(), dot = p) else null
        }

        /** A record read back into Glass's shape. A cell whose code won't read is left out, and the count stays. */
        fun of(n: Int, gone: Int, rows: List<Row>): RuneBox {
            val shape = Shape.glass
            val count = maxOf(0, n)
            val lv = List(shape.caps.size) { ArrayList<Cell>() }
            for (row in rows) {
                if (row.k < 0 || row.k >= lv.size || row.at < 0 || row.at >= count) continue
                val r = read(row.code) ?: continue
                lv[row.k].add(Cell(row.k, row.at, r))
            }
            return RuneBox(shape, count, maxOf(0, gone), lv)
        }
    }
}

/** The figures under the ledger's tally: how many are kept verbatim, and that more are kept partly, back to the first
 *  rune typed. */
class RuneLedgerFigures(box: RuneBox) {
    /** Runes kept ever. */
    val typed = box.n
    /** Kept whole, verbatim: what the tally counts. */
    val whole = box.whole.size
    /** Cells keeping part of older runes, and how many runes they stand for. */
    val partial = box.remnants.size
    val partialOf = box.remnants.sumOf { it.of }
    /** Runes gone from the box altogether (none before about 67 million). */
    val gone = box.gone
    /** Whether the box still reaches back to the first rune kept. */
    val backToTheFirst = box.n == 0 || box.cells.firstOrNull()?.at == 0
}
