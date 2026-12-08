package com.rossgoodwin.glass.core.runes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Runes shared as words: the text the share sheet carries, and the rule for when the user meets their rune.
class RuneShareTextTest {
    private val words = RuneShareText.Words(
        head = "HEAD", rune = { "RUNE $it" }, tally = "TALLY", row = { it.name.lowercase() }, noisy = { "NOISY $it" }, codes = "CODES", foot = "FOOT")

    @Test fun itCarriesTheWholeRunesOnly() {
        val k = RuneKeysTest.typed(900)
        val s = RuneShare(k.user, k.kept)
        assertEquals(k.kept.box.whole.size, s.runes.size)
        assertTrue(s.runes.size <= RuneShare.MAXRUNES)
        assertEquals(k.kept.codes, s.runes.map { it.code })
    }

    @Test fun everyRuneIsInTheTextByItsCodeInOrder() {
        val k = RuneKeysTest.typed(900)
        val s = RuneShare(k.user, k.kept)
        val text = RuneShareText.write(s, words)
        val lines = text.split("\n")
        val from = lines.indexOf("CODES") + 1
        assertTrue(from > 0)
        val block = lines.drop(from).takeWhile { it.isNotEmpty() }
        assertEquals(s.runes.map { it.code }, block.flatMap { it.split(" ") })
        assertTrue(s.runes.size in 299..300)
        assertTrue(block.all { it.split(" ").size <= RuneShareText.PER_LINE })
        assertTrue(text.contains("RUNE ${k.user.code}"))
        assertEquals("HEAD", lines.first())
        assertEquals("FOOT", lines.last())
    }

    @Test fun theTallyIsTheLedgersKeptColumn() {
        val k = RuneKeysTest.typed(40)
        val s = RuneShare(k.user, k.kept)
        val t = RuneTallyTable(s.runes, emptyList())
        val text = RuneShareText.write(s, words)
        for (row in RuneTallyTable.Row.entries)
            assertTrue(text.contains("\n${row.name.lowercase()} ${RuneShareText.figure(t.figures(row).first)}\n"), "$row")
        assertFalse(text.contains("NOISY"), "forty kept settle the figures")
        val few = RuneShare(k.user, RuneKeysTest.typed(5).kept)
        assertTrue(RuneShareText.write(few, words).contains("\nNOISY 5\n"))
    }

    @Test fun figuresReadAsTheLedgerShowsThem() {
        assertEquals("4.5", RuneShareText.figure(RuneTallyTable.Figure.Tenths(45)))
        assertEquals("3.0", RuneShareText.figure(RuneTallyTable.Figure.Tenths(30)))
        assertEquals("100%", RuneShareText.figure(RuneTallyTable.Figure.Percent(100)))
        assertEquals("0%", RuneShareText.figure(RuneTallyTable.Figure.Percent(0)))
    }

    @Test fun onlyTheRuneWithNoneKeptAndNoFootWhereTheAppHasNone() {
        val k = RuneKeysTest.typed(0)
        assertEquals("HEAD\n\nRUNE ${k.user.code}\n\nFOOT", RuneShareText.write(RuneShare(k.user, k.kept), words))
        val bare = RuneShareText.Words("HEAD", { "RUNE $it" }, "TALLY", { it.name }, { "NOISY $it" }, "CODES")
        assertEquals("HEAD\n\nRUNE ${k.user.code}", RuneShareText.write(RuneShare(k.user, k.kept), bare))
    }

    /** Nothing about the phone, the day or the user goes into the words: only the runes and their tally. */
    @Test fun theTextCarriesNothingButTheRunes() {
        val k = RuneKeysTest.typed(40)
        val s = RuneShare(k.user, k.kept)
        var rest = RuneShareText.write(s, words)
        for (r in s.runes) rest = rest.replace(r.code, "")
        rest = rest.replace(k.user.code, "")
        val allowed = "HEADRUNETALLYCODESFOOTNISlinesdiagonaljoinedringdotcurve0123456789.%– \n".toSet()
        assertTrue(rest.all { it in allowed }, rest)
    }

    // ---------------------------------------------------------------- meeting the rune

    @Test fun theRuneArrivesEightSecondsIntoTheGlassAtTheSecondOpen() {
        val t = RuneIntro()
        assertEquals(null, t.left(met = false, firstOpen = false, now = 0), "nothing counts until the glass shows")
        t.showing(true, 1000)
        t.showing(true, 4000)   // still showing: the count goes on from 1000
        assertEquals(4000, t.left(met = false, firstOpen = false, now = 5000))
        assertFalse(t.due(met = false, firstOpen = false, now = 8999))
        assertTrue(t.due(met = false, firstOpen = false, now = 9000))
        assertFalse(t.due(met = false, firstOpen = true, now = 100_000), "never at the first open")
    }

    @Test fun leavingEarlyCarriesItToTheNextVisit() {
        val t = RuneIntro()
        t.showing(true, 0)
        t.showing(false, 7000)
        assertEquals(null, t.left(met = false, firstOpen = false, now = 9000))
        t.showing(true, 60_000)
        assertFalse(t.due(met = false, firstOpen = false, now = 67_999))
        assertTrue(t.due(met = false, firstOpen = false, now = 68_000), "8 seconds into the next visit")
    }

    @Test fun onceOnly() {
        val t = RuneIntro()
        t.showing(true, 0)
        assertEquals(null, t.left(met = true, firstOpen = false, now = 100_000), "met already")
    }
}
