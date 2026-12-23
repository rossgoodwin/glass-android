package com.rossgoodwin.glass.core.runes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rune keyboard: its settings, its sheet, keeping and taking back, the user's rune, the keys' places and the
 *  finger's key. */
class RuneKeysTest {
    companion object {
        const val SEED = 77L
        /** A wide builder, so a test can type thousands of different runes. */
        val RICH = RuneSettings(min = 4, max = 5, grid = RuneGrid.C, angles = RuneAngles.ANY, joined = true, curves = 0.4, rings = true, dots = true)
        fun rich(seed: Long = SEED, roll: Long) = RuneKeyboard(RuneKeysSettings(builder = RuneKeysSettings.Builder(RICH)), seed = seed, roll = roll)

        /** A keyboard with n runes typed. */
        fun typed(n: Int, seed: Long = 4, roll: Long = 8): RuneKeyboard {
            val k = rich(seed, roll)
            while (k.kept.box.n < n) {
                for (r in k.sheet(35)) if (k.kept.box.n < n) k.keep(r)
                k.shuffle()
            }
            return k
        }
    }

    // ---------------------------------------------------------------- the settings

    @Test fun theSettingsStartAngledWithTheStartingRunesOwnAndThePagesWeight() {
        val s = RuneKeysSettings()
        assertEquals(RuneEnds.ANGLED, s.ends)
        assertNull(s.builder)
        assertEquals(6.0, s.lineWeight)
        assertEquals(RuneSelf.baseSettings, s.draws)
        assertTrue(s.dance); assertFalse(s.danceSeen)
    }

    @Test fun theBuilderHoldsTheEngineInsideItsLimits() {
        var b = RuneKeysSettings.Builder(RuneSettings()).copy(min = 5, max = 2, curves = 3.0)
        assertEquals(5, b.settings.min); assertEquals(5, b.settings.max); assertEquals(1.0, b.settings.curves)
        b = b.copy(min = -2, max = 40, curves = Double.NaN)
        assertEquals(1, b.settings.min); assertEquals(Rune.MAX_LINES, b.settings.max); assertEquals(0.0, b.settings.curves)
        assertEquals(10.0, RuneKeysSettings(weight = 40.0).lineWeight)
        assertEquals(6.0, RuneKeysSettings(weight = Double.NaN).lineWeight)
        assertTrue(RuneKeysSettings(builder = b.copy(mirror = true)).draws.mirror, "the builder wins over the starting rune's own")
    }

    // ---------------------------------------------------------------- keeping

    @Test fun nothingKeptLeavesTheStartingRune() {
        val k = RuneKeyboard(seed = SEED, roll = 1)
        assertEquals(k.starting, k.user)
        assertEquals(RuneSelf.base(SEED), k.starting)
    }

    /** A press keeps its rune at once, at KEPT_WEIGHT, and the user's rune is RuneSelf's, against the starting rune. */
    @Test fun aPressKeepsItsRuneAndMovesTheUsersRune() {
        val k = RuneKeyboard(seed = SEED, roll = 9)
        val sheet = k.sheet(20)
        for (r in sheet.take(5)) assertTrue(k.keep(r))
        assertEquals(5, k.kept.codes.size)
        assertTrue(k.kept.entries.all { it.weight == RuneSelf.KEPT_WEIGHT })
        assertEquals(RuneSelf.make(k.kept.entries, SEED), k.user)
        assertFalse(k.keep(sheet[0]), "the same rune kept twice counts once")
    }

    /** Enough of one kind pull the user's rune to them: twelve presses outweigh the base. */
    @Test fun manyKeptPullTheUsersRuneAway() {
        val k = RuneKeyboard(seed = 3, roll = 4)
        val start = k.user
        val set = RuneSettings(min = 3, max = 3, grid = RuneGrid.C, angles = RuneAngles.ANY, joined = true, curves = 0.5, rings = true, dots = true)
        for (r in Rune.sheet(set, 50, 12)) k.keep(r)
        assertNotEquals(start, k.user)
        assertEquals(RuneGrid.C, k.user.grid)
    }

    /** The keyboard types forever: past 300 the oldest squeeze into the box's remnants and the newest 300 stay whole. */
    @Test fun theKeyboardTypesForeverIntoTheBox() {
        val k = rich(roll = 2)
        val typed = ArrayList<String>()
        while (k.kept.box.n < 1000) {
            for (r in k.sheet(35)) if (k.keep(r)) typed.add(r.tidied().code)
            k.shuffle()
        }
        // the box squeezes two at a time, so level 0 holds the newest 299 or 300 whole
        assertTrue(k.kept.codes.size in 299..300)
        assertEquals(typed.takeLast(k.kept.codes.size), k.kept.codes)
        assertEquals(typed.size, k.kept.box.n)
        assertFalse(k.kept.box.remnants.isEmpty())
        assertEquals(0, k.kept.box.gone)
        assertEquals(0, k.kept.box.cells.first().at)
        // what the glass reads: every cell that still has a line, oldest first, the whole ones last
        assertEquals(k.kept.codes, k.kept.lines.takeLast(k.kept.codes.size))
        assertTrue(k.kept.lines.size <= k.kept.box.cells.size)
        assertTrue(k.kept.lines.all { rune(it).strokes.isNotEmpty() })
    }

    /** A record from before the box (a list of codes) reads into one, oldest first. */
    @Test fun aListOfCodesReadsIntoTheBox() {
        val k = RuneKeyboard(seed = SEED, roll = 3)
        val codes = k.sheet(12).map { it.tidied().code }
        val kept = RuneKept.of(codes + "nonsense")
        assertEquals(codes, kept.codes)
        assertEquals(12, kept.box.n)
        k.kept = kept
        assertEquals(RuneKeyboard(kept = RuneKept.of(codes), seed = SEED, roll = 3).user, k.user)
    }

    // ---------------------------------------------------------------- the sheet

    @Test fun theSheetIsFullDistinctFreshOfWhatsKeptAndTheSameForTheSameState() {
        val k = rich(roll = 12)
        for (r in k.sheet(8)) k.keep(r)
        for (like in listOf(false, true)) {
            if (like) k.moreLike() else k.shuffle()
            for (n in listOf(20, 35)) {
                val s = k.sheet(n)
                assertEquals(n, s.size)
                assertEquals(n, s.map { it.tidied().code }.toSet().size)
                assertTrue(s.none { it.tidied().code in k.kept.codes })
                assertEquals(s, k.sheet(n))
            }
        }
    }

    /** Until a control changes, the sheet draws with what the starting rune was drawn with: the small grid, straight. */
    @Test fun theSheetDrawsWithTheStartingRunesOwnUntilAControlChanges() {
        val k = RuneKeyboard(seed = 8, roll = 3)
        val first = k.sheet(35)
        assertEquals(35, first.size, "the small grid still fills the widest sheet")
        for (r in first) { assertEquals(RuneGrid.A, r.grid); assertTrue(r.strokes.all { it.bend == 0 }); assertEquals(-1, r.dot) }
        k.builder(RuneKeysSettings.Builder(RuneSelf.baseSettings).copy(grid = RuneGrid.C, min = 3, max = 4))
        for (r in k.sheet(20)) assertEquals(RuneGrid.C, r.grid)
    }

    @Test fun shuffleAndMoreLikeTheseGiveNewSheets() {
        val k = rich(roll = 21)
        val first = k.sheet(20)
        k.shuffle()
        assertNotEquals(first, k.sheet(20))
        assertTrue(k.like.isEmpty())
        k.moreLike()
        assertEquals(listOf(k.user), k.like, "before anything is kept, more like the user's own rune")
        for (r in first.take(9)) k.keep(r)
        k.moreLike()
        assertEquals(k.kept.codes.takeLast(6), k.like.map { it.code })
        k.shuffle()
        assertTrue(k.like.isEmpty())
    }

    /** The settings sheet's preview row is the keyboard's first keys: a short sheet is the start of a long one. */
    @Test fun aShortSheetIsTheStartOfALongOne() {
        val k = rich(roll = 40)
        for (like in listOf(false, true)) {
            if (like) { for (r in k.sheet(5)) k.keep(r); k.moreLike() }
            for (w in listOf(466.0, 951.0)) assertEquals(k.sheet(6), k.sheet(RuneKeyLayout(w).runes).take(6), "$like $w")
        }
    }

    /** Nothing moves under a finger: keeping leaves the sheet as it was; a new sheet leaves out everything kept by then. */
    @Test fun theSheetHoldsStillWhileTheUserTypes() {
        val k = rich(roll = 61)
        val sheet = k.sheet(35)
        for (r in sheet.take(7)) k.keep(r)
        assertEquals(sheet, k.sheet(35))
        assertFalse(k.keep(sheet[0]), "a kept key keeps nothing more")
        k.shuffle()
        assertTrue(k.sheet(35).none { it.tidied().code in k.kept.codes })
    }

    // ---------------------------------------------------------------- delete, the last rune only

    /** Delete takes back the last rune typed and nothing more: a second press does nothing, and the user's rune stands
     *  as it did before that rune. */
    @Test fun deleteTakesBackTheLastRuneTypedOnly() {
        val k = rich(roll = 2)
        assertFalse(k.canTakeBack)
        assertFalse(k.takeBack(), "nothing typed, nothing to take back")
        val s = k.sheet(3)
        k.keep(s[0])
        val before = k.copy()
        k.keep(s[1])
        assertTrue(k.canTakeBack)
        assertTrue(k.takeBack())
        assertEquals(before.kept, k.kept)
        assertEquals(listOf(s[0].tidied().code), k.kept.codes)
        assertEquals(before.user, k.user)
        assertFalse(k.canTakeBack)
        assertFalse(k.takeBack(), "only the last rune typed comes back out, never the one before")
        assertEquals(listOf(s[0].tidied().code), k.kept.codes)
    }

    /** The rune that squeezes two old ones together still comes back out: the box goes back to just as it was before
     *  it, the two old runes whole again. Nothing worn before then comes back. */
    @Test fun deleteUndoesTheSqueezeTheLastRuneMade() {
        val k = rich(roll = 4)
        while (k.kept.codes.size < 300) {
            for (r in k.sheet(35)) if (k.kept.codes.size < 300) k.keep(r)
            k.shuffle()
        }
        // a second round past the first squeeze, so something is already worn before the rune that squeezes
        while (k.kept.box.remnants.isEmpty() || k.kept.codes.size != 300) {
            for (r in k.sheet(35)) if (!(k.kept.codes.size == 300 && k.kept.box.remnants.isNotEmpty())) k.keep(r)
            k.shuffle()
        }
        val worn = k.kept.box.remnants
        k.shuffle()
        val before = k.kept
        val r = k.sheet(1)[0]
        assertTrue(k.keep(r))
        assertNotEquals(worn.size, k.kept.box.remnants.size, "this rune squeezed two old ones")
        assertTrue(k.takeBack())
        assertEquals(before, k.kept)
        assertEquals(worn, k.kept.box.remnants, "nothing worn before the last rune changes")
        assertFalse(k.takeBack())
        // the box carries on as if the rune had never been typed
        val again = k.copy()
        again.keep(r)
        val straight = RuneKeyboard(kept = before, seed = SEED, roll = 4)
        straight.keep(r)
        assertEquals(straight.kept, again.kept)
    }

    /** Delete does nothing once the rune can't be the last typed: the record read again, or Glass opened afresh (the
     *  keyboard made again from the kept record: nothing about delete is kept). */
    @Test fun deleteDoesNothingOnceTheLastRuneIsNoLongerTheLastTyped() {
        val k = rich(roll = 5)
        val s = k.sheet(6)
        k.keep(s[0]); k.keep(s[1])
        val read = k.copy()
        read.kept = RuneKept.of(read.kept.codes)
        assertFalse(read.takeBack(), "a kept record read again forgets what delete could take back")
        val reopened = RuneKeyboard(kept = RuneKept(RuneBox.of(k.kept.box.n, k.kept.box.gone, k.kept.box.rows())), seed = SEED, roll = 5)
        assertFalse(reopened.canTakeBack)
        assertEquals(k.kept, reopened.kept)
    }

    /** The key typed again after delete: the sheet held still the whole time, and the rune taken back can be typed
     *  again (it's no longer kept). */
    @Test fun theSheetHoldsStillThroughDeleteAndTheRuneTypesAgain() {
        val k = rich(roll = 61)
        val sheet = k.sheet(35)
        for (r in sheet.take(4)) k.keep(r)
        assertTrue(k.takeBack())
        assertEquals(sheet, k.sheet(35))
        assertTrue(k.keep(sheet[3]))
        assertEquals(sheet[3].tidied().code, k.kept.codes.last())
        assertTrue(k.canTakeBack)
    }

    // ---------------------------------------------------------------- the keys' places

    private val functions = listOf(RuneKeyLayout.Key.Delete, RuneKeyLayout.Key.Settings, RuneKeyLayout.Key.Shuffle, RuneKeyLayout.Key.Like, RuneKeyLayout.Key.Done)

    /** Narrow phones, wide ones and a tablet: every key big enough for a finger, inside the keyboard, none
     *  overlapping; three rows of runes, the last ending in delete, then the bottom row; the sheet's count matching. */
    @Test fun theKeysFitEveryScreen() {
        for (w in listOf(466.0, 951.0, 402.0, 320.0, 360.0, 412.0, 1366.0)) {
            val l = RuneKeyLayout(w)
            assertTrue(l.cols in RuneKeyLayout.MINCOLS..RuneKeyLayout.MAXCOLS, "$w")
            val runes = l.places.filter { it.key is RuneKeyLayout.Key.Rune }
            assertEquals(l.runes, runes.size, "$w")
            assertEquals(3 * l.cols - 1, l.runes)
            for (k in functions) assertNotNull(l.frame(k), "$w $k")
            val lastRow = l.places.filter { it.key is RuneKeyLayout.Key.Rune || it.key == RuneKeyLayout.Key.Delete }.maxOf { it.frame.y }
            assertEquals(lastRow, l.frame(RuneKeyLayout.Key.Delete)!!.y, "$w: delete ends the third row")
            for ((i, p) in l.places.withIndex()) {
                assertTrue(p.frame.w >= (if (w < 400) 40 else 44), "$w ${p.key}")
                assertTrue(p.frame.h >= 44)
                assertTrue(p.frame.x >= 0); assertTrue(p.frame.maxX <= w + 1e-9)
                assertTrue(p.frame.maxY <= l.h)
                for (q in l.places.drop(i + 1)) {
                    val apart = p.frame.maxX <= q.frame.x + 1e-9 || q.frame.maxX <= p.frame.x + 1e-9 || p.frame.maxY <= q.frame.y + 1e-9 || q.frame.maxY <= p.frame.y + 1e-9
                    assertTrue(apart, "$w: ${p.key} and ${q.key}")
                }
            }
        }
        assertEquals(7, RuneKeyLayout(466.0).cols)
        assertEquals(12, RuneKeyLayout(951.0).cols)
    }

    /** Every point of the keyboard lands on a key (the gaps go to the nearest); a key's own middle lands on it. */
    @Test fun aFingerAlwaysLandsOnAKey() {
        for (w in listOf(466.0, 951.0)) {
            val l = RuneKeyLayout(w)
            for (p in l.places) assertEquals(p.key, l.key(p.frame.midX, p.frame.midY))
            var y = 0.0
            while (y <= l.h) { var x = 0.0; while (x <= w) { assertNotNull(l.key(x, y)); x += 3 }; y += 3 }
            // a touch in the gap between two runes goes to the nearer
            val a = l.frame(RuneKeyLayout.Key.Rune(0))!!; val b = l.frame(RuneKeyLayout.Key.Rune(1))!!
            assertEquals<RuneKeyLayout.Key?>(RuneKeyLayout.Key.Rune(0), l.key(a.maxX + 1, a.midY))
            assertEquals<RuneKeyLayout.Key?>(RuneKeyLayout.Key.Rune(1), l.key(b.x - 1, b.midY))
            assertNull(l.key(-1.0, 10.0)); assertNull(l.key(10.0, l.h + 1))
        }
    }

    /** Part open, the keyboard splits around the crease: the same runes on the sheet, half the columns each side, every
     *  key at least 44 units, none on the crease, and no touch landing there. */
    @Test fun partOpenTheKeysSplitAroundTheCrease() {
        val crease = Region(455.5, 0.0, 40.0, 669.0)
        val whole = RuneKeyLayout(951.0); val l = RuneKeyLayout(951.0, crease)
        assertEquals(crease, l.crease)
        assertEquals(whole.cols, l.cols, "the same columns"); assertEquals(whole.runes, l.runes, "the sheet keeps its runes")
        assertEquals(whole.h, l.h, "the same height: nothing above it moves")
        for (p in l.places) {
            assertTrue(p.frame.w >= 44, "${p.key}")
            assertTrue(p.frame.maxX < crease.x || p.frame.x > crease.maxX, "${p.key} on the crease")
            assertTrue(p.frame.x >= 0); assertTrue(p.frame.maxX <= 951 + 1e-9)
            assertEquals(p.key, l.key(p.frame.midX, p.frame.midY))
        }
        for (row in 0 until 3) {
            val y = l.frame(RuneKeyLayout.Key.Rune(row * l.cols))!!.y
            assertEquals(l.cols / 2, l.places.count { it.frame.y == y && it.frame.maxX <= crease.x }, "row $row: half on the left")
        }
        var y = 0.0
        while (y <= l.h) { assertNull(l.key(crease.midX, y)); y += 3 }
        assertNotNull(l.key(crease.x - 1, 20.0), "beside it, the nearest key")
        assertTrue(l.frame(RuneKeyLayout.Key.Like)!!.maxX <= crease.x); assertTrue(l.frame(RuneKeyLayout.Key.Done)!!.x >= crease.maxX)
        // a crease across the screen, or none, leaves it whole
        assertEquals(RuneKeyLayout(669.0), RuneKeyLayout(669.0, Region(0.0, 455.5, 669.0, 40.0)))
        assertNull(RuneKeyLayout(951.0).crease)
    }
}

/** The keys on a tablet's width: taller once they're wide, never on a phone or an open foldable. */
class RuneKeysTabletTest {
    @Test fun aPhonesAndAnOpenFoldablesKeysKeepTheirHeight() {
        for (w in listOf(320.0, 375.0, 393.0, 440.0, 834.0, 951.0)) assertEquals(RuneKeyLayout.KEYH, RuneKeyLayout(w).keyH, "$w wide")
    }

    @Test fun aWideTabletsKeysGrowTallerUpToTheirCap() {
        val eleven = RuneKeyLayout(1210.0); val thirteen = RuneKeyLayout(1376.0)
        assertEquals(RuneKeyLayout.MAXCOLS, eleven.cols)
        assertTrue(eleven.keyH > RuneKeyLayout.KEYH)
        assertTrue(thirteen.keyH >= eleven.keyH)
        assertTrue(RuneKeyLayout(3000.0).keyH <= RuneKeyLayout.MAXKEYH)
        for (l in listOf(eleven, thirteen)) {
            for (p in l.places) { assertEquals(l.keyH, p.frame.h); assertTrue(p.frame.maxY <= l.h) }
            assertTrue(l.keyH <= l.keyW, "never taller than wide")
        }
    }

    /** Split around a crease, the keys keep the whole keyboard's height, so nothing above them moves. */
    @Test fun aSplitKeyboardKeepsTheWholeOnesHeight() {
        val w = 1376.0; val crease = Region(668.0, 0.0, 40.0, 900.0)
        val whole = RuneKeyLayout(w); val split = RuneKeyLayout(w, crease)
        assertEquals(crease, split.crease)
        assertEquals(whole.keyH, split.keyH); assertEquals(whole.h, split.h)
    }
}
