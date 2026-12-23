package com.rossgoodwin.glass.core.lines

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

// The dancing fed as Glass feeds it. twins/lines/feed.json is the page's dance, under a stand-in browser, playing the
// app's pieces from the bands files the app carries, one piece following another, with the user's own sound standing
// by or taking the frame. The op plays the same steps into LinesSound (the piece and its place each frame) and
// LinesDance, as the app does:
//   ['p', t, s, name]  the player starts the piece (or the one it had) at s seconds
//   ['t', t, s]        a frame at t, the piece at s: [g, b, m, h] or null
//   ['e', t] ['s', t]  the piece ends (the next follows at the next 'p'), or pauses: nothing plays
//   ['off'] ['on']     the switch
//   ['m', b, m, h, g]  the room answers with these (what LinesRoom hands over); ['m'] not listening
//
// The pieces' figures (<name>.bands.bin, twelve of them) are looked for in the test resources at
// twins/lines/songs/, and failing that in the folder the environment's LINES_SONGS_DIR names. With neither, the tests
// that need them fail and say so.

/** The folder of the pieces' figures, or null when there is none to read. */
internal val LinesTwin.songsDir: File? get() {
    val res = LinesFixtures::class.java.getResource("/twins/lines/songs")
    if (res != null && res.protocol == "file") return File(res.toURI())
    return System.getenv("LINES_SONGS_DIR")?.takeIf { it.isNotEmpty() }?.let { File(it) }?.takeIf { it.isDirectory }
}

internal fun LinesTwin.needSongs(): File =
    songsDir ?: fail("the pieces' bands files are not here: put them in the test resources at twins/lines/songs/, or name their folder in LINES_SONGS_DIR")

internal fun LinesTwin.pieceBands(name: String): LinesDance.Bands? {
    val f = File(needSongs(), "$name.bands.bin")
    return if (f.isFile) LinesDance.Bands(f.readBytes()) else null
}

internal fun LinesTwin.feedRun(a: LJ): LJ {
    val S = LinesSound(bands = { pieceBands(it) })
    var on = true
    var mic: List<Double>? = null
    var name: String? = null
    var playing = false
    S.dance.allowed = { on }
    S.dance.room = { held -> if (held) null else mic?.let { LinesPrint.Song(g = it[3], b = it[0], m = it[1], h = it[2]) } }
    val out = ArrayList<LJ>()
    for (s in a["steps"]!!.array!!) {
        when (str(s[0])) {
            "p" -> {
                (if (s.array!!.size > 3) s[3]?.string else null)?.let { name = it }
                playing = true; S.player(LinesSound.Now(name!!, d(s[2])))
            }
            "e", "s" -> { playing = false; S.player(null) }
            "off" -> on = false
            "on" -> on = true
            "m" -> mic = if (s.array!!.size > 1) s.array!!.drop(1).map { d(it) } else null
            else -> {
                S.player(if (playing) LinesSound.Now(name!!, d(s[2])) else null)
                out.add(songOut(S.now(d(s[1]))))
            }
        }
    }
    return arr(out)
}

internal val LinesTwin.FEED_OPS: Map<String, (LJ) -> LJ> get() = mapOf("dance.feed" to { a -> feedRun(a) })

class LinesSoundTest {
    @Test fun testFeed() {
        LinesTwin.needSongs()
        val r = LinesTwin.run("feed.json", LinesTwin.FEED_OPS)
        if (r.faults.isNotEmpty()) fail("the port and the page disagree:\n  " + r.faults.joinToString("\n  "))
    }

    @Test fun testFeedHasItsCases() {
        val doc = LinesTwin.load("feed.json")
        assertEquals(16, doc["cases"]?.array?.size)
        val frames = doc["cases"]!!.array!!.sumOf { it["out"]!!.array!!.size }
        assertEquals(3380, frames)
        // and the page danced in it: a twin of nothing but nulls would pass with nothing to compare
        val moving = doc["cases"]!!.array!!.sumOf { c -> c["out"]!!.array!!.count { it.array != null } }
        assertTrue(moving > 3000)
    }

    /** The twelve pieces each have their figures, as the page's tool writes them, as long as the piece. */
    @Test fun testEveryPieceHasItsFigures() {
        val frames = mapOf("1186" to 1303, "1261" to 2471, "1366" to 3609, "1370" to 2464, "1540" to 1920, "1541" to 2559,
                           "s2-01" to 9885, "s2-02" to 2054, "s2-03" to 6101, "s2-04" to 4276, "s2-05" to 9213, "s2-06" to 11731)
        for ((name, n) in frames) {
            val B = LinesTwin.pieceBands(name)
            if (B == null) { fail("$name has no bands file") }
            assertTrue(B.ok, name); assertEquals(25, B.fps, name); assertEquals(n, B.n, name)
        }
        val files = LinesTwin.needSongs().list()?.toList() ?: emptyList()
        assertEquals(frames.keys, files.filter { it.endsWith(".bands.bin") }.map { it.dropLast(10) }.toSet())
        // the iOS test also holds the folder's sound files to the same twelve names; no sound file is carried here
    }

    // ---- what the twin can't see

    /** A piece with no figures plays and nothing dances; the next one that has them does. */
    @Test fun testAPieceWithoutFigures() {
        val S = LinesSound { if (it == "none") null else LinesTwin.pieceBands(it) }
        var t = 1000.0
        repeat(200) { S.player(LinesSound.Now("none", (t - 1000) / 1000)); assertNull(S.now(t)); t += 16 }
        S.player(LinesSound.Now("1370", 30.0))
        var last: LinesPrint.Song? = null
        for (k in 0 until 200) { S.player(LinesSound.Now("1370", 30 + k.toDouble() * 0.016)); last = S.now(t); t += 16 }
        assertEquals(1.0, last?.g ?: 0.0, 1e-9)
    }

    /** A pause and a start again where it was: the hand-back and a fresh take-over. */
    @Test fun testPausedAndBack() {
        val S = LinesSound(bands = { LinesTwin.pieceBands(it) })
        var t = 1000.0
        var s = 40.0
        repeat(150) { S.player(LinesSound.Now("1540", s)); S.now(t); t += 16; s += 0.016 }
        assertEquals(1.0, S.now(t + 1)?.g ?: 0.0, 1e-9)
        repeat(80) { S.player(null); S.now(t); t += 16 }
        assertNull(S.now(t)); assertNull(S.piece)
        S.player(LinesSound.Now("1540", s)); t += 16
        val back = S.now(t)!!
        assertTrue(back.g < 0.01)   // the take-over starts again from nothing
    }

    // ---- the room (the page's microphone reader, its now())

    @Test fun testRoomThree() {
        assertEquals(listOf(0.1, 0.3, 0.4), LinesRoom.three(listOf(0.1, 0.3, 0.2, 0.4)))
        assertEquals(listOf(0.1, 0.5, 0.4), LinesRoom.three(listOf(0.1, 0.2, 0.5, 0.4)))
        assertEquals(listOf(0.0, 0.0, 0.0), LinesRoom.three(emptyList()))
    }

    /** Nothing while the microphone isn't heard; a sound that counts takes the frame over across RISE and holds it. */
    @Test fun testRoomTakesOver() {
        var heard: LinesRoom.Reading? = null
        val R = LinesRoom { heard }
        assertNull(R.now(1000.0, held = false))
        heard = LinesRoom.Reading(listOf(0.5, 0.4, 0.2, 0.6), 1.0)
        var t = 1000.0
        val g = ArrayList<Double>()
        repeat(80) { t += 16; g.add(R.now(t, held = false)?.g ?: 0.0) }
        assertTrue(g[5] > 0); assertTrue(g[5] < 0.1)
        for (k in 1 until g.size) assertTrue(g[k] >= g[k - 1])            // calm: never back on the way up
        assertEquals(1.0, g.last(), 1e-9)                                  // 0.8 s at 60 a second is 50 frames
        val s = R.now(t + 16, held = false)!!
        assertEquals(0.5, s.b, 1e-9); assertEquals(0.4, s.m, 1e-9); assertEquals(0.6, s.h, 1e-9)
    }

    /** Silence holds the frame HOLD seconds, then hands it back across FALL. */
    @Test fun testRoomHoldsThenHandsBack() {
        var gate = 1.0
        val R = LinesRoom { LinesRoom.Reading(listOf(0.5, 0.5, 0.5, 0.5), gate) }
        var t = 1000.0
        repeat(100) { t += 16; R.now(t, held = false) }
        gate = 0.0
        val quietFrom = t
        while (t - quietFrom < 1900) { t += 16; assertEquals(1.0, R.now(t, held = false)?.g ?: 0.0, 1e-9) }
        var gone = false
        while (t - quietFrom < 2000 + 1100) { t += 16; if (R.now(t, held = false) == null) { gone = true; break } }
        assertTrue(gone)
        assertTrue(t - quietFrom < 2000 + 1000)
    }

    /** While a song has the frame the room gives nothing and starts over once it lets go. */
    @Test fun testRoomStandsBy() {
        val R = LinesRoom { LinesRoom.Reading(listOf(0.5, 0.5, 0.5, 0.5), 1.0) }
        var t = 1000.0
        repeat(100) { t += 16; R.now(t, held = false) }
        t += 16; assertNull(R.now(t, held = true))
        t += 16; assertTrue(R.now(t, held = false)!!.g < 0.01)
    }

    /** The beat arrives over ATTACK; the way down is at once. */
    @Test fun testRoomAttack() {
        var f = listOf(0.0, 0.0, 0.0, 0.0)
        val R = LinesRoom { LinesRoom.Reading(f, 1.0) }
        var t = 1000.0
        repeat(100) { t += 16; R.now(t, held = false) }
        f = listOf(1.0, 1.0, 1.0, 1.0)
        t += 40; val up = R.now(t, held = false)!!
        assertEquals(40.0 / 60, up.b, 1e-9)    // k = 0.04 / 0.06
        f = listOf(0.0, 0.0, 0.0, 0.0)
        t += 40; assertEquals(0.0, R.now(t, held = false)!!.b)
    }

    /** Through LinesDance: the room moves the frame with no song, a piece takes it, and the room comes back after. */
    @Test fun testRoomThroughTheDance() {
        val S = LinesSound(bands = { LinesTwin.pieceBands(it) })
        val R = LinesRoom { LinesRoom.Reading(listOf(0.3, 0.3, 0.3, 0.3), 1.0) }
        var clock = 0.0
        S.dance.room = { held -> R.now(clock, held = held) }
        var t = 1000.0
        fun tick(): LinesPrint.Song? { clock = t; return S.now(t) }
        repeat(100) { t += 16; tick() }
        assertEquals(0.3, tick()?.b ?: 0.0, 1e-9)
        var s = 10.0
        repeat(150) { t += 16; s += 0.016; S.player(LinesSound.Now("1366", s)); tick() }
        assertEquals(1.0, tick()?.g ?: 0.0, 1e-9)
        repeat(200) { t += 16; S.player(null); tick() }
        assertEquals(0.3, tick()?.b ?: 0.0, 1e-9)
    }
}
