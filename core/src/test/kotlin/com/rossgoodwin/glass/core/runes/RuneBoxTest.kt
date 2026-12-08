package com.rossgoodwin.glass.core.runes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The rune box, holding the runes kept on the keyboard. Replays twins/runebox.json: at the page's own shape, the cells
// after every n through 1,200 runes and scattered far past, and what a cell keeps of its first rune at each level.
// Then Glass's shape, against a plain replay of the same rules.
class RuneBoxTest {
    private val twin = twin("runebox")

    /** A rune for place i: any rune will do for the cells' bookkeeping, so long as each is different. */
    private fun rune(i: Int): Rune = Rune.generate(
        RuneSettings(min = 1, max = 6, grid = RuneGrid.C, angles = RuneAngles.ANY, joined = false, curves = 0.5, rings = true, dots = true, mirror = false),
        RuneRandom((i * -1640531535).toLong() and 0xffffffffL))

    private fun cellNames(b: RuneBox) = b.cells.map { "${it.k}:${it.at}:${it.of}" }

    @Test fun theShapeIsThePages() {
        assertFalse(twin.getString("source").isEmpty())
        val s = RuneBox.Shape.small
        assertEquals(List(twin.getInt("levels")) { twin.getInt("per") }, s.caps)
        assertEquals((0 until twin.getJSONArray("keep").length()).map { twin.getJSONArray("keep").getInt(it) }, s.keep)
        assertEquals(twin.getInt("slots"), s.slots)
    }

    @Test fun theCellsMatchThePagesAfterEveryCount() {
        var box = RuneBox(RuneBox.Shape.small); var i = 0
        for (any in twin.getJSONArray("boxes").objects()) {
            val n = any.getInt("n")
            while (i < n) { box = box.push(rune(i)); i++ }
            assertEquals(n, box.n)
            assertEquals(any.getJSONArray("cells").strings(), cellNames(box), "n $n")
            assertEquals(any.getInt("gone"), box.gone, "n $n")
            assertEquals(any.getInt("whole"), box.whole.size, "n $n")
        }
    }

    @Test fun whatACellKeepsIsThePages() {
        val keep = RuneBox.Shape.small.keep
        for (any in twin.getJSONArray("kept").objects()) {
            val r = rune(any.getString("rune"))
            for ((k, want) in any.getJSONArray("levels").strings().withIndex())
                assertEquals(want, RuneBox.remnant(r, k, keep).code, "${r.code} at $k")
        }
    }

    @Test fun aRemnantSqueezedAgainKeepsWhatTheFirstRuneWould() {
        // The box keeps only what a cell shows, so squeezing a remnant has to give what squeezing the rune would.
        val keep = RuneBox.Shape.glass.keep
        for (i in 0 until 300) {
            val r = rune(i)
            for (j in 1 until 12) for (k in j until 12)
                assertEquals(RuneBox.remnant(r, k, keep), RuneBox.remnant(RuneBox.remnant(r, j, keep), k, keep))
        }
    }

    @Test fun everyRemnantReadsBackFromItsCode() {
        val keep = RuneBox.Shape.glass.keep
        for (i in 0 until 300) for (k in 0 until 12) {
            val m = if (k == 0) rune(i) else RuneBox.remnant(rune(i), k, keep)
            assertEquals(m, RuneBox.read(m.code), m.code)
        }
        assertNull(RuneBox.read("cD"))
        assertNull(RuneBox.read("cDz"))
        assertNull(RuneBox.read("aD9"))
        assertNull(RuneBox.read("<svg>"))
    }

    @Test fun glasssShapeFollowsTheSameRules() {
        // The plain replay: a new rune whole at level 0; a level over its cap squeezes its two oldest into one cell of
        // the next; over the slots, the last level's oldest goes.
        val shape = RuneBox.Shape.glass
        var box = RuneBox(shape)
        val levels = List(shape.caps.size) { ArrayList<IntArray>() }; var gone = 0
        for (n in 1..6000) {
            levels[0].add(intArrayOf(n - 1, 1))
            for (k in 0 until shape.caps.size - 1) {
                if (levels[k].size <= shape.caps[k]) break
                val a = levels[k].removeAt(0); val b = levels[k].removeAt(0)
                assertEquals(b[0], a[0] + a[1])
                levels[k + 1].add(intArrayOf(a[0], a[1] + b[1]))
            }
            while (levels.sumOf { it.size } > shape.slots) gone += levels[shape.caps.size - 1].removeAt(0)[1]
            box = box.push(rune(n - 1))
            if (n % 97 == 0 || n < 400) {
                val want = ArrayList<String>()
                for (k in shape.caps.size - 1 downTo 0) for (c in levels[k]) want.add("$k:${c[0]}:${c[1]}")
                assertEquals(want, cellNames(box), "n $n")
            }
            assertEquals(gone, box.gone)
        }
    }

    @Test fun glassKeepsThreeHundredWholeAndATailThatReachesBackToTheStart() {
        val shape = RuneBox.Shape.glass
        assertEquals(300, shape.caps[0])
        assertEquals(300 + 4 * (shape.caps.size - 1), shape.slots)
        var box = RuneBox(shape)
        for (i in 0 until 300) box = box.push(rune(i))
        assertEquals(300, box.whole.size)
        assertEquals(300, box.cells.size)
        for (i in 300 until 20_000) box = box.push(rune(i))
        assertEquals(300, box.whole.size)
        assertTrue(box.cells.size <= shape.slots)
        // nothing has fallen out yet: the oldest cell still starts at the first rune ever kept
        assertEquals(0, box.gone)
        assertEquals(0, box.cells.first().at)
        assertEquals(box.n, box.cells.sumOf { it.of })
        // the newest 300 are whole, verbatim, in order
        assertEquals((19_700 until 20_000).map { rune(it).tidied().code }, box.whole.map { it.code })
        // and the box only loses anything past its reach, which nobody types
        assertTrue(shape.reach > 50_000_000)
    }

    @Test fun theBoxKeepsItsCellsAcrossASave() {
        var box = RuneBox(RuneBox.Shape.glass)
        for (i in 0 until 1234) box = box.push(rune(i))
        val rows = box.rows()
        val back = RuneBox.of(box.n, box.gone, rows)
        assertEquals(box, back)
        var a = box; var b = back
        for (i in 1234 until 1500) { a = a.push(rune(i)); b = b.push(rune(i)) }
        assertEquals(a, b)
        // the record stays small: about 300 whole codes and a tail of remnants
        assertTrue(rows.sumOf { it.code.length + 12 } < 9000)
    }

    @Test fun aBrokenSaveLosesOnlyWhatIsBroken() {
        // A cell whose code won't read is left out, and the count stays where it was.
        val b = RuneBox.of(5, 0, listOf(RuneBox.Row(1, 0, "a01"), RuneBox.Row(0, 2, "a010"), RuneBox.Row(0, 3, "zzz"), RuneBox.Row(0, 4, "a020"), RuneBox.Row(40, 1, "a010"), RuneBox.Row(0, 9, "a010")))
        assertEquals(5, b.n)
        assertEquals(listOf(2, 4), b.cells.map { it.at })
    }

    @Test fun aBoxNeverChangesUnderAPush() {
        val a = RuneBox().push(rune(1))
        val b = a.push(rune(2))
        assertEquals(1, a.n); assertEquals(1, a.whole.size)
        assertEquals(2, b.n)
    }

    @Test fun theLedgersFigures() {
        assertEquals(0, RuneLedgerFigures(RuneBox()).typed)
        assertTrue(RuneLedgerFigures(RuneBox()).backToTheFirst)
        var box = RuneBox()
        for (i in 0 until 2000) box = box.push(rune(i))
        val f = RuneLedgerFigures(box)
        assertEquals(2000, f.typed)
        assertTrue(f.whole in 299..300)
        assertEquals(f.typed, f.whole + f.partialOf + f.gone)
        assertTrue(f.partial > 0)
        assertEquals(0, f.gone)
        assertTrue(f.backToTheFirst)
    }
}
