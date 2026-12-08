package com.rossgoodwin.glass.core.instruments

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * The board as it sends it (the fixture is the board's own answer, held to it by the board's tests), decoded into the
 * holder: the three shared readings take the board's time as when their source last answered, so they age together
 * while it answers and apart when one stops.
 */
class BoardTest {
    companion object {
        fun fixture(name: String): ByteArray = BoardTest::class.java.getResourceAsStream("/instruments/$name")!!.readBytes()
        val board: String get() = String(fixture("board.json"))
        const val MIN = 60000L
    }

    @Test fun theBoardsAnswerDecodes() {
        val b = Board.decode(board)
        assertEquals(4.67, b.kp?.v); assertEquals(2.34, b.tone?.z); assertEquals("search", b.tone?.source); assertEquals(20.0, b.hush?.v)
        assertEquals(1_796_274_000_000, Board.ms(b.kp!!.fetched))
        assertEquals(1_796_274_000_000, Board.ms("2026-12-03T05:00:00Z"), "without milliseconds too")
        assertNull(Board.ms("yesterday"))
        assertFailsWith<Json.Bad> { Board.decode("<html>") }
        assertFailsWith<Json.Bad> { Board.decode("[]") }
    }

    @Test fun theBoardLandsInTheHolder() {
        val b = Board.decode(board); val r = Readings()
        b.apply(r)
        val t = Board.ms(b.kp!!.fetched)!!
        assertEquals(mapOf("spc" to t, "tone" to t, "hush" to t), r.got as Map<String, Long>, "one time for all three: they age as a set")
        assertEquals(4.67, r.kp); assertEquals(2.34, r.tone); assertEquals(20.0, r.hush)
        val now = t + 45 * MIN
        assertEquals(listOf("kp", "tone", "hush"), Readings.GAUGES.filter { r.have(it, now) }, "with nothing local yet, only the board's three")
        assertEquals(r.age("kp", now), r.age("tone", now)); assertEquals(r.age("tone", now), r.age("hush", now))
        assertTrue(r.age("kp", now) > Readings.AGE_DOT)
    }

    @Test fun aNullOrOlderReadingLeavesTheLastOneAgeing() {
        val r = Readings()
        Board.decode(board).apply(r)
        val t = r.got["spc"]!!
        val later = """{"kp":null,"tone":{"z":-1.5,"fetched":"2026-12-03T05:30:00.000Z","source":"files"},"hush":{"v":9,"fetched":"2026-12-03T04:00:00.000Z"}}"""
        Board.decode(later).apply(r)
        assertEquals(4.67, r.kp); assertEquals(t, r.got["spc"], "Kp held, still ageing from its own time")
        assertEquals(-1.5, r.tone); assertEquals(t + 30 * MIN, r.got["tone"])
        assertEquals(20.0, r.hush, "an answer older than the one held never replaces it")
    }

    @Test fun nothingIsAskedOffScreen() {
        val a = Board.Asking()
        assertNull(a.due(false, 0))
        assertEquals(5, a.due(true, 5), "on showing, with nothing in memory: at once")
        a.asked()
        assertNull(a.due(true, 6), "never a second ask while one is out")
    }

    /** No more often than the board changes: a minute after the board's next look is due, once each EVERY. */
    @Test fun askedNoMoreOftenThanTheBoardChanges() {
        val b = Board.decode(board); val t = b.newest!!       // all three fetched at 05:00
        var a = Board.Asking()
        a.asked(); a.answered(b, t + 14 * MIN)                 // the glass came up at 05:14
        assertEquals(t + 16 * MIN, a.due(true, t + 14 * MIN), "the 05:15 look, a minute on")
        a.asked(); a.answered(b, t + 3 * MIN)                  // answered at 05:03 with the 05:00 board
        assertEquals(t + 16 * MIN, a.due(true, t + 3 * MIN))
        a.asked(); a.answered(b, t + 15 * MIN + 30000)         // the 05:15 look hadn't landed yet: GAP holds
        assertEquals(t + 30 * MIN + 30000, a.due(true, t + 16 * MIN), "a board that stopped changing: once each EVERY")
        // over an hour on screen with the board changing every quarter hour: four asks at most, five with the first
        var asks = 0; var now = t + 14 * MIN
        a = Board.Asking()
        while (now < t + 74 * MIN) {
            val d = a.due(true, now)
            if (d != null && d <= now) {
                asks += 1; a.asked()
                val newest = (now - t) / (15 * MIN) * (15 * MIN) + t
                a.answered(Board.decode("""{"kp":{"v":3,"fetched":"${Instant.ofEpochMilli(newest)}"},"tone":null,"hush":null}"""), now)
            }
            now += 10000
        }
        assertEquals(5, asks)
    }

    @Test fun aFailureWaitsBeforeAskingAgain() {
        val a = Board.Asking()
        a.asked(); a.failed(1000)
        assertEquals(1000 + Board.RETRY, a.due(true, 2000))
        assertNull(a.due(false, 2000))
        a.asked(); a.answered(null, 9000)
        assertEquals(9000 + Board.EVERY, a.due(true, 9000), "an answer that couldn't be read: once each EVERY")
    }

    @Test fun theNewestReadingsTime() {
        val later = """{"kp":{"v":3,"fetched":"2026-12-03T05:15:00.000Z"},"tone":{"z":1,"fetched":"2026-12-03T05:00:00.000Z","source":"search"},"hush":null}"""
        assertEquals(Board.ms("2026-12-03T05:15:00.000Z"), Board.decode(later).newest)
        assertNull(Board.decode("""{"kp":null,"tone":null,"hush":null}""").newest)
    }

    /** The request says nothing about the phone: the same three headers from every Glass. */
    @Test fun theRequestCarriesNothing() {
        assertEquals(setOf("User-Agent", "Accept", "Accept-Language"), Board.headers.keys)
        assertEquals("Glass", Board.headers["User-Agent"])
        assertTrue('?' !in Board.URL && '?' !in Sea.URL, "no query")
    }
}
