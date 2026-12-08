package com.rossgoodwin.glass.core.listen

import kotlin.math.exp
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The app's own songs: the order, where a start begins, and a song through the ear with the songs' ceilings. */
class SongsTest {
    @Test fun twelvePiecesInTheAlbumsOrderRoundAgainAfterTheLast() {
        assertEquals(listOf("1370", "1540", "1366", "1186", "1261", "1541", "s2-04", "s2-06", "s2-05", "s2-01", "s2-03", "s2-02"), Songs.ORDER)
        assertEquals(12, Songs.ORDER.toSet().size)
        assertEquals("N. Hell", Songs.BY)
        var i = 7; val seen = ArrayList<Int>()
        repeat(12) { seen.add(i); i = Songs.after(i, 12) }
        assertEquals(listOf(7, 8, 9, 10, 11, 0, 1, 2, 3, 4, 5, 6), seen); assertEquals(7, i)
        assertEquals(0, Songs.after(0, 1)); assertEquals(0, Songs.after(3, 0))
    }

    @Test fun aStartBeginsAtAPiecePickedAtRandomOrTheOneAskedFor() {
        assertEquals(5, Songs.first(12, null) { 5 })
        assertEquals(3, Songs.first(12, 3) { error("not picked when one is asked for") })
        assertEquals(1, Songs.first(12, 13) { 0 }); assertEquals(11, Songs.first(12, -1) { 0 })
        assertEquals(0, Songs.first(0, null) { error("nothing to pick from") })
        val picks = HashSet<Int>(); val r = java.util.Random(1)
        repeat(400) { picks.add(Songs.first(12, null) { n -> r.nextInt(n) }) }
        assertEquals(12, picks.size, "any piece may come first")
    }

    @Test fun bothChannelsToOne() {
        val to = FloatArray(4)
        assertEquals(3, Songs.mono(shortArrayOf(16384, 16384, -32768, 0, 100, -100, 7), 7, 2, to))
        assertEquals(0.5f, to[0]); assertEquals(-0.5f, to[1]); assertEquals(0f, to[2])
        assertEquals(2, Songs.mono(shortArrayOf(32767, -32768), 2, 1, to))
        assertEquals(32767 / 32768f, to[0]); assertEquals(-1f, to[1])
        assertEquals(4, Songs.mono(ShortArray(20), 20, 2, to), "never past the room it was given")
    }

    /** A song at a song's level, read from the file as it plays: a kick on each half second in the lows, a bass and a
     *  chord under it that drift, hats in the highs. Through the songs' ceilings it moves the graph without pinning
     *  it, and the kicks count as beats; through the microphone's it would sit near the top. */
    @Test fun aSongMovesTheGraphWithoutPinningIt() {
        fun song(t: Double): DoubleArray {
            val kb = t % 0.5; val drift = sin(2 * Math.PI * t / 7)
            return doubleArrayOf(-30 + 16 * exp(-kb / 0.09) + 2 * drift, -26 + 3 * drift + 4 * exp(-kb / 0.15),
                -29 + 2 * sin(2 * Math.PI * t / 3), -36 + 6 * exp(-(t % 0.25) / 0.03))
        }
        val h = Hear(); h.song(true)
        var beats = 0; var moving = 0; var pinned = 0; var mean = 0.0; val n = 1200
        for (i in 0 until n) {
            val o = h.step(song(i * 0.05), 0.05)
            if (h.beat) beats++
            if (o.max() > 0.05) moving++
            if (o.all { it > 0.95 }) pinned++
            mean += o.sum() / 4
        }
        assertTrue(moving > n / 2, "the graph moves most of the song: $moving of $n")
        assertTrue(pinned < n / 50, "and never sits pinned: $pinned")
        assertTrue(mean / n > 0.1 && mean / n < 0.75, "mean ${mean / n}")
        assertTrue(beats > 60, "the kicks count as beats: $beats of 120")
        assertEquals(1.0, h.gate, 1e-9, "a song's gate stands open")
    }
}
