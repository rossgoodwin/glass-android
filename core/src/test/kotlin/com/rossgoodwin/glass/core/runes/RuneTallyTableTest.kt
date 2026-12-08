package com.rossgoodwin.glass.core.runes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// The tally table: the page's figures under its kept runes, against the sheet. Replays twins/runetally.json, comparing
// the figures as the page writes them: lines per rune to one decimal, the rest a whole percent, a dash where a sheet
// is empty.
class RuneTallyTableTest {
    private val twin = twin("runetally")

    @Test fun theAnswersAreThere() {
        assertFalse(twin.getString("source").isEmpty())
        assertEquals(400, twin.getJSONArray("cases").length())
    }

    @Test fun theNoiseLineIsThePages() = assertEquals(twin.getInt("noise"), RuneTallyTable.SETTLES)

    @Test fun everyFigureMatchesThePage() {
        for ((i, any) in twin.getJSONArray("cases").objects().withIndex()) {
            val kept = any.getJSONArray("kept").strings().map { rune(it) }
            val sheet = any.getJSONArray("sheet").strings().map { rune(it) }
            val rows = any.getJSONArray("rows")
            val table = RuneTallyTable(kept, sheet)
            assertEquals(RuneTallyTable.Row.entries.size, rows.length())
            for ((k, row) in RuneTallyTable.Row.entries.withIndex()) {
                val want = rows.getJSONArray(k).strings(); val got = table.figures(row)
                assertEquals(want[1], RuneShareText.figure(got.first), "case $i, $row, kept")
                assertEquals(want[2], RuneShareText.figure(got.second), "case $i, $row, sheet")
            }
            assertEquals(any.getBoolean("noisy"), table.noisy, "case $i")
        }
    }

    @Test fun tiesRoundAsThePageDoes() {
        // 9 lines on 4 runes is 2.25 exactly, and the page takes it up; 23 on 20 is 1.15 on paper but a little under
        // in binary, so it goes down. 1 of 8 is 12.5%, up.
        assertEquals(23, RuneTallyTable.tenths(9, 4))
        assertEquals(11, RuneTallyTable.tenths(23, 20))
        assertEquals(30, RuneTallyTable.tenths(3, 1))
        assertEquals(13, RuneTallyTable.percent(1, 8))
        assertEquals(0, RuneTallyTable.percent(0, 8))
        assertEquals(100, RuneTallyTable.percent(5, 5))
    }

    @Test fun nothingToCountShowsNothing() {
        val t = RuneTallyTable(emptyList(), emptyList())
        for (row in RuneTallyTable.Row.entries) assertEquals<Any>(RuneTallyTable.Figure.None to RuneTallyTable.Figure.None, t.figures(row))
        assertTrue(t.noisy)
    }

    @Test fun theKeyboardsOwnSheetCanStandAgainstTheKept() {
        val k = RuneKeysTest.rich(seed = 7, roll = 11)
        for (r in k.sheet(29).take(21)) k.keep(r)
        val table = RuneTallyTable(k.kept.codes.mapNotNull { Rune.decode(it) }, k.sheet(29))
        assertFalse(table.noisy)
        assertEquals(21, table.kept.n)
        assertEquals(29, table.sheet.n)
    }
}
