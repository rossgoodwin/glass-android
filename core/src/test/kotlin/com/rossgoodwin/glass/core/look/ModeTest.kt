package com.rossgoodwin.glass.core.look

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/*
 * The two looks: Darkly the default, the fade between them, and the palette. Darkly's figures are the night look's
 * exactly, so the night picture never changes; Brightly is paper and ink, with nothing left in Darkly's colors.
 */
class ModeTest {
    @Test fun darklyIsTheDefault() {
        assertEquals(Mode.DARKLY, Mode.START)
        assertEquals(Mode.BRIGHTLY, Mode.DARKLY.other)
        assertEquals(Mode.DARKLY, Mode.BRIGHTLY.other)
        assertEquals(Mode.DARKLY, Mode.read(null))
        assertEquals(Mode.DARKLY, Mode.read("noon"))
        assertEquals(Mode.BRIGHTLY, Mode.read("brightly"))
        assertEquals("darkly", Mode.DARKLY.key)
    }

    @Test fun theFadeEasesBothWaysAndTurnsFromWhereItStands() {
        val f = ModeFade(Mode.DARKLY)
        assertEquals(0.0, f.bright(0))
        f.go(Mode.BRIGHTLY, 1000)
        assertEquals(0.0, f.bright(1000))
        assertEquals(0.5, f.bright(1500), 1e-9)
        assertEquals(1.0, f.bright(2000))
        assertTrue(f.done(2000))
        f.go(Mode.BRIGHTLY, 1000)   // restarted mid-way: no jump
        f.go(Mode.DARKLY, 1250)
        assertEquals(ModeFade(Mode.DARKLY).bright(0) + ease(0.25), f.bright(1250), 1e-9)
        assertEquals(0.0, f.bright(2250))
        f.go(Mode.BRIGHTLY, 3000, calm = true)
        assertEquals(1.0, f.bright(3000), "animations removed: at once")
    }

    @Test fun darklyIsTheNightLookExactly() {
        val p = Palette()
        assertEquals(0xFF0D0C0B.toInt(), p.ground)
        assertEquals(0xFFD9CDB8.toInt(), p.cur)
        assertEquals(0xFFD9A066.toInt(), p.acc)
        assertEquals(0.46f, p.lineA); assertEquals(0.16f, p.faintA); assertEquals(0.72f, p.textA)
        assertEquals(0.1f, p.limbA); assertEquals(1f, p.skg)
        assertEquals(1.0, p.glow); assertEquals(0.0, p.shade)
        assertEquals(Palette.BLUE, Palette(dark = Palette.BLUE).ground)
        assertEquals(Palette.NIGHT, Palette(brightly = -3.0).ground, "never past Darkly")
    }

    @Test fun brightlyIsPaperAndInk() {
        val p = Palette(brightly = 1.0)
        assertEquals(0xFFFBFBF8.toInt(), p.ground)
        assertEquals(0xFF15171F.toInt(), p.cur)
        assertEquals(0xFF15171F.toInt(), p.acc, "the accent is ink too: the bodies and their halos")
        assertEquals(0.5f, p.lineA); assertEquals(0.14f, p.faintA); assertEquals(0.7f, p.textA); assertEquals(0.07f, p.limbA)
        assertEquals(0.0, p.glow, "no glow by day"); assertEquals(1.0, p.shade, "a shade away from the Sun")
        assertEquals(Palette.PAPER, Palette(dark = Palette.BLUE, brightly = 1.0).ground)
    }

    @Test fun theMirrorKeepsTheNightLookByDay() {
        val p = Palette(mirror = true, brightly = 1.0)
        assertEquals(Palette.NIGHT, p.ground); assertEquals(Palette.CUR, p.cur)
        assertEquals(0.78f, p.textA); assertEquals(0.55f, p.skg)
    }

    @Test fun halfWayEveryColorIsHalfWay() {
        val p = Palette(brightly = 0.5)
        fun ch(c: Int, s: Int) = (c ushr s) and 0xFF
        for (s in listOf(16, 8, 0)) {
            assertEquals((ch(Palette.NIGHT, s) + ch(Palette.PAPER, s)) / 2.0, ch(p.ground, s).toDouble(), 0.5)
            assertEquals((ch(Palette.CUR, s) + ch(Palette.INK, s)) / 2.0, ch(p.cur, s).toDouble(), 0.5)
            assertEquals((ch(Palette.ACC, s) + ch(Palette.INK, s)) / 2.0, ch(p.acc, s).toDouble(), 0.5)
        }
        assertEquals(0xFF, ch(p.ground, 24), "the ground stays solid all the way")
        assertEquals(0.48f, p.lineA, 1e-6f)
    }

    @Test fun theFadeNeverJumps() {
        val f = ModeFade(Mode.DARKLY); f.go(Mode.BRIGHTLY, 0)
        var last = Palette(brightly = 0.0).ground and 0xFF
        for (t in 0..1000 step 16) {
            val b = Palette(brightly = f.bright(t.toLong())).ground and 0xFF
            assertTrue(b >= last && b - last < 8, "the ground's blue at $t ms")
            last = b
        }
    }
}
