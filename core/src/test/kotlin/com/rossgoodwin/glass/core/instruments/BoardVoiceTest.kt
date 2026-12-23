package com.rossgoodwin.glass.core.instruments

import kotlin.test.Test
import kotlin.test.assertEquals

/*
 * A screen reader's values: the ring's own figures, the tone's sign in words, and "No reading" whenever the ring draws
 * nothing, a reading past AGE_GONE included.
 */
class BoardVoiceTest {
    private fun held(kp: Double? = null, tone: Double? = null, hush: Double? = null) = Readings().also { it.kp = kp; it.tone = tone; it.hush = hush }

    @Test fun kpIsTheRingsFigure() {
        assertEquals(BoardVoice.Said.Kp("1.7"), BoardVoice.said("kp", held(kp = 1.67), true))
        assertEquals(BoardVoice.Said.Kp("4.0"), BoardVoice.said("kp", held(kp = 4.0), true))
        assertEquals(BoardVoice.Said.Kp("0.3"), BoardVoice.said("kp", held(kp = 0.25), true), "a tie rounds away from zero")
    }

    @Test fun theTonesSignIsAWord() {
        assertEquals(BoardVoice.Said.ToneUp("2.3"), BoardVoice.said("tone", held(tone = 2.34), true))
        assertEquals(BoardVoice.Said.ToneDown("1.2"), BoardVoice.said("tone", held(tone = -1.24), true))
        assertEquals(BoardVoice.Said.ToneDown("0.3"), BoardVoice.said("tone", held(tone = -0.25), true))
        // the ring draws "+0.0" or "-0.0" here; the screen reader says no sign
        for (z in listOf(0.0, 0.02, -0.04, 0.049)) assertEquals(BoardVoice.Said.ToneEven, BoardVoice.said("tone", held(tone = z), true), "$z")
    }

    @Test fun chatterIsWholeAsTheRingDrawsIt() {
        assertEquals(BoardVoice.Said.Chatter(112), BoardVoice.said("hush", held(hush = 112.2), true))
        assertEquals(BoardVoice.Said.Chatter(113), BoardVoice.said("hush", held(hush = 112.5), true))
        assertEquals(BoardVoice.Said.Chatter(0), BoardVoice.said("hush", held(hush = 0.0), true))
    }

    @Test fun nothingDrawnSaysNoReading() {
        for (id in BoardVoice.GAUGES) {
            assertEquals(BoardVoice.Said.Empty, BoardVoice.said(id, null, true))
            assertEquals(BoardVoice.Said.Empty, BoardVoice.said(id, held(), true))
            assertEquals(BoardVoice.Said.Empty, BoardVoice.said(id, held(3.0, 1.0, 9.0), false), "the ring has let it go")
        }
    }

    /** Fresh, dotted and still drawn, then gone past AGE_GONE, when the screen reader says "No reading". */
    @Test fun ageingFollowsTheRing() {
        val r = held(3.33, -0.6, 40.0); val t = 1_796_274_000_000
        r.got["spc"] = t; r.got["tone"] = t; r.got["hush"] = t
        fun now(at: Long) = BoardVoice.all(r) { r.have(it, at) }
        assertEquals(mapOf("kp" to BoardVoice.Said.Kp("3.3"), "tone" to BoardVoice.Said.ToneDown("0.6"), "hush" to BoardVoice.Said.Chatter(40)), now(t + 60000))
        assertEquals(BoardVoice.Said.Kp("3.3"), now(t + Readings.AGE_DOT + 60000)["kp"], "dotted, still drawn, still said")
        assertEquals(mapOf<String, BoardVoice.Said>("kp" to BoardVoice.Said.Empty, "tone" to BoardVoice.Said.Empty, "hush" to BoardVoice.Said.Empty), now(t + Readings.AGE_GONE + 60000))
    }

    @Test fun theLabelKeys() {
        assertEquals(listOf("board.kp", "board.tone", "board.hush"), BoardVoice.GAUGES.map { BoardVoice.labelKey(it) })
        assertEquals(listOf("pressure.card.title", "weather.wind", "weather.temp", "sea.card.title", "board.kp", "board.tone", "board.hush", "weather.cloud"),
            Readings.GAUGES.map { InstrumentVoice.labelKey(it) })
    }

    @Test fun allEightSayTheirFigureOrNoReading() {
        val r = held(1.67, -1.24, 37.8)
        val empty = InstrumentVoice.all(r) { false }
        assertEquals(Readings.GAUGES, empty.map { it.first }, "the ring's order")
        assertEquals(List(8) { InstrumentVoice.Said.Empty }, empty.map { it.second })
        r.wx = Readings.Wx(baro = 1017.0, trend = "falling", windDir = 250.0, windKt = 12.0, tempC = -2.4, cloud = 88.0)
        r.sea = Readings.Sea(List(25) { 0.1 }, 12, "rising")
        val said = InstrumentVoice.all(r) { true }.toMap()
        assertEquals(InstrumentVoice.Said.Pressure(1017, "falling"), said["baro"])
        assertEquals(InstrumentVoice.Said.Wind(250, 12), said["wind"])
        assertEquals(InstrumentVoice.Said.Air(-2, -2.4), said["temp"])
        assertEquals(InstrumentVoice.Said.Cloud(88), said["cloud"])
        assertEquals(InstrumentVoice.Said.Sea(true), said["tide"])
        assertEquals(InstrumentVoice.Said.Board(BoardVoice.Said.Kp("1.7")), said["kp"])
        assertEquals(InstrumentVoice.Said.Board(BoardVoice.Said.ToneDown("1.2")), said["tone"])
        assertEquals(InstrumentVoice.Said.Board(BoardVoice.Said.Chatter(38)), said["hush"])
        // a figure missing says No reading, even while its neighbors read
        r.wx = Readings.Wx(baro = 1017.0, windDir = 250.0)
        val part = InstrumentVoice.all(r) { true }.toMap()
        assertEquals(InstrumentVoice.Said.Pressure(1017, null), part["baro"], "no trend until three hours are read")
        assertEquals(InstrumentVoice.Said.Empty, part["wind"], "a direction with no speed")
        assertEquals(InstrumentVoice.Said.Empty, part["temp"])
        r.sea = Readings.Sea(List(25) { 0.1 }, 12, "falling")
        assertEquals(InstrumentVoice.Said.Sea(false), InstrumentVoice.said("tide", r, true))
    }
}
