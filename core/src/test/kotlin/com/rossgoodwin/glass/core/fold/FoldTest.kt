package com.rossgoodwin.glass.core.fold

import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * The glass on a phone that folds, with made-up postures: a cover screen 466 by 678 and an inner one 951 by 669 with
 * a crease 40 wide down its middle, as a book; and the same inner screen turned, the crease across it.
 */
class FoldTest {
    private val folded = FoldShape(466.0, 678.0, Posture.CLOSED, 0.0)
    private val crease = Region(455.5, 0.0, 40.0, 669.0)
    private fun open(half: Boolean, angle: Double? = null) =
        FoldShape(951.0, 669.0, if (half) Posture.PARTLY_OPEN else Posture.FULLY_OPEN, angle ?: if (half) 133.8 else 180.0, crease, half)
    private val across = Region(0.0, 455.5, 669.0, 40.0)
    private fun turned(half: Boolean) = FoldShape(669.0, 951.0, if (half) Posture.PARTLY_OPEN else Posture.FULLY_OPEN, if (half) 110.0 else 180.0, across, half)

    // ---------------------------------------------------------------- the layout
    @Test fun theGlassIsCentredOnTheWholeScreenInBothShapes() {
        val f = FoldLayout.stage(folded)
        assertEquals(0.466, f.s, 1e-9); assertEquals(233.0, f.cx); assertEquals(339.0, f.cy)
        assertTrue(f.hinged)
        for (half in listOf(false, true)) {
            val o = FoldLayout.stage(open(half))
            assertEquals(0.669, o.s, 1e-9); assertEquals(334.5, o.cy)
            assertEquals(crease.midX, o.glass(500.0, 0.0)[0], 1e-9, "the meridian on the crease")
            assertEquals(951 / 2.0, o.cx, 1e-9)
            assertEquals(1.0, o.scale, 1e-12)
        }
        assertFalse(FoldLayout.stage(FoldShape(400.0, 800.0)).hinged, "a phone with no hinge")
        assertEquals(GlassStage.whole(400.0, 800.0), FoldLayout.stage(FoldShape(400.0, 800.0)))
    }

    @Test fun partOpenTheCreaseIsOneFullyOpenItIsnt() {
        val half = FoldLayout.stage(open(true)); val full = FoldLayout.stage(open(false))
        assertEquals(crease, half.crease); assertEquals(1.0, half.creaseK)
        assertNull(full.crease, "fully open: anything may sit over it"); assertEquals(0.0, full.creaseK)
        assertNull(FoldLayout.crease(folded))
        assertEquals(crease, FoldLayout.crease(open(true, 40.0)), "on its way to closing: still a crease")
    }

    @Test fun theSphereNeverMovesForTheCrease() {
        val stages = listOf(open(true), open(false), open(true, 100.0)).map { FoldLayout.stage(it) }
        for (st in stages) {
            assertEquals(stages[0].s, st.s); assertEquals(stages[0].cx, st.cx); assertEquals(stages[0].cy, st.cy)
            assertEquals(crease.midX, st.glass(500.0, 0.0)[0], 1e-9)
        }
    }

    @Test fun acrossTheScreenTheGlassCentresOnItAndThingsGoUpOrDown() {
        assertTrue(across.across); assertFalse(crease.across)
        val st = FoldLayout.stage(turned(true))
        assertEquals(across.midY, st.cy); assertEquals(669 / 2.0, st.cx)
        assertEquals(across, st.crease)
        assertEquals(455.5 - Clear.PAD - 480, Clear.moved(doubleArrayOf(300.0, 470.0, 360.0, 480.0), listOf(across), 669.0, 951.0)[1], "up")
        assertEquals(495.5 + Clear.PAD - 480, Clear.moved(doubleArrayOf(300.0, 480.0, 360.0, 492.0), listOf(across), 669.0, 951.0)[1], "down")
        assertEquals(0.0, Clear.moved(doubleArrayOf(300.0, 470.0, 360.0, 481.0), listOf(across), 669.0, 951.0)[0], "never sideways")
        assertNull(FoldLayout.stage(turned(false)).crease, "fully open, nothing kept off it")
        assertEquals(Region(0.0, 0.0, 669.0, 455.5), CreaseSide.place(669.0, 951.0, across), "above it")
    }

    @Test fun theSideAScreenKeepsTo() {
        assertEquals(Region(0.0, 0.0, 951.0, 669.0), CreaseSide.place(951.0, 669.0, null), "no crease: the whole screen")
        assertEquals(Region(0.0, 0.0, 455.5, 669.0), CreaseSide.place(951.0, 669.0, crease), "the left on a tie")
        assertEquals(Region(340.0, 0.0, 611.0, 669.0), CreaseSide.place(951.0, 669.0, Region(300.0, 0.0, 40.0, 669.0)), "the roomier side")
    }

    @Test fun aMovedThingGoesTheWayItsMiddleLies() {
        val band = listOf(crease)
        assertEquals(495.5 + Clear.PAD - 470, Clear.moved(doubleArrayOf(470.0, 10.0, 490.0, 20.0), band, 951.0, 669.0)[0], "a tie goes right")
        assertEquals(455.5 - Clear.PAD - 474, Clear.moved(doubleArrayOf(460.0, 10.0, 474.0, 20.0), band, 951.0, 669.0)[0])
        assertContentEquals(doubleArrayOf(0.0, 0.0), Clear.moved(doubleArrayOf(100.0, 10.0, 120.0, 20.0), band, 951.0, 669.0))
        // off a strip in a corner, the shortest way that stays on the screen: down, not off the right edge
        val d = Clear.moved(doubleArrayOf(440.0, 100.0, 460.0, 110.0), listOf(Region(382.0, 0.0, 84.0, 174.0)), 466.0, 678.0)
        assertEquals(0.0, d[0]); assertEquals(174 + Clear.PAD - 100, d[1])
        // a wider pad, as the app's pixels ask
        assertEquals(455.5 - 18 - 474, Clear.moved(doubleArrayOf(460.0, 10.0, 474.0, 20.0), band, 951.0, 669.0, pad = 18.0)[0])
    }

    @Test fun nothingSitsOverTheCreasePartOpenAndAnythingMayFullyOpen() {
        // a card 300 wide wherever it starts: part open it ends clear of the crease, fully open it stays put
        var x = 0.0
        while (x <= 651) {
            val b = doubleArrayOf(x, 200.0, x + 300, 400.0)
            val half = FoldLayout.stage(open(true)); val full = FoldLayout.stage(open(false))
            val m = Clear.off(b, half.crease, half.creaseK, 951.0, 669.0)
            assertTrue(crease.gap(m) >= Clear.PAD - 1e-9, "a card from $x stands clear")
            assertEquals(300.0, m[2] - m[0], 1e-9, "and keeps its size")
            assertContentEquals(b, Clear.off(b, full.crease, full.creaseK, 951.0, 669.0), "fully open it stays where it was")
            x += 31
        }
    }

    // ---------------------------------------------------------------- moving calmly
    @Test fun thingsMoveOffTheCreaseCalmly() {
        val e = CreaseEase(); val b = doubleArrayOf(400.0, 100.0, 520.0, 160.0)
        e.update(null, 951.0, 669.0, 0)
        assertEquals(0.0, e.k(0)); assertFalse(e.moving(1000))
        e.update(crease, 951.0, 669.0, 1000)
        assertEquals(0.0, e.k(1000), "it starts from where it stood")
        var last = b[0]; var biggest = 0.0
        for (t in 1000L..1450L step 8) {
            val st = e.apply(FoldLayout.stage(open(true)), t)
            val m = Clear.off(b, st.crease, st.creaseK, 951.0, 669.0)
            assertTrue(m[0] <= last + 1e-9, "one way only")
            biggest = max(biggest, last - m[0]); last = m[0]
        }
        assertTrue(biggest < 6, "no step over 6 of the 70.5 it moves: $biggest")
        assertEquals(1.0, e.k(1450)); assertFalse(e.moving(1450)); assertTrue(e.moving(1200))
        // fully open again: back, the region kept while it eases out
        e.update(null, 951.0, 669.0, 2000)
        val mid = e.apply(FoldLayout.stage(open(false)), 2225)
        assertEquals(crease, mid.crease); assertEquals(0.5, mid.creaseK, 1e-9)
        assertNull(e.apply(FoldLayout.stage(open(false)), 2450).crease)
        // turned again midway: from where it stands
        e.update(crease, 951.0, 669.0, 3000); val k = e.k(3100); e.update(null, 951.0, 669.0, 3100)
        assertEquals(k, e.k(3100), 1e-12)
        // with animations removed, at once
        e.update(crease, 951.0, 669.0, 4000); assertEquals(1.0, e.k(4000, calm = true))
    }

    @Test fun aShareEasedOnOneScreenShowsNothingOnAnother() {
        val e = CreaseEase(); e.update(crease, 951.0, 669.0, 0)
        assertNull(e.apply(FoldLayout.stage(folded), 500).crease, "the cover, after closing")
        e.update(across, 669.0, 951.0, 600)
        assertEquals(0.0, e.k(600), "a new screen starts from nothing")
    }

    // ---------------------------------------------------------------- the unfold
    @Test fun theSkyWidensFromTheCoverViewEasedBetweenReadings() {
        val u = Unfold(); var t = 1_000_000L
        u.shape(folded, t)
        assertNull(u.stage(t), "folded, the cover draws its own stage")
        var angle = 70.0   // the inner screen takes over at 70 degrees; a reading every 7 degrees, every 40 ms
        u.shape(open(true, angle), t)
        val first = assertNotNull(u.stage(t))
        assertEquals(0.466, first.s, 0.002, "it starts at the cover's size")
        assertEquals(466.0, first.window!!.w, 1.0)
        var prev = first.s; var frames = 0; var biggest = 0.0
        while (frames < 400) {
            t += 8; frames++
            if (t % 40 == 0L && angle < 180) { angle = minOf(180.0, angle + 7); u.reading(angle, t) }
            val st = assertNotNull(u.stage(t))
            assertTrue(st.s >= prev - 1e-9, "opening, it only widens")
            biggest = max(biggest, st.s - prev); prev = st.s
            assertEquals(crease.midX, st.glass(500.0, 500.0)[0], 1e-9, "the glass's middle stays on the crease")
            if (st.window == null) break
        }
        assertEquals(0.669, prev, 1e-9, "it lands on the inner screen")
        assertTrue(biggest < 0.012, "no frame jumps")
        assertTrue(frames > (Unfold.MIN_S * 1000 / 8).toInt() - 1, "never quicker than MIN_S")
        assertTrue(frames < 120, "done within a second of the hinge")
    }

    @Test fun oneReadingStillWidensOverTime() {
        val u = Unfold(); var t = 5000L
        u.shape(folded, t); u.shape(open(true), t)
        val ss = ArrayList<Double>()
        while (true) { val st = u.stage(t) ?: break; if (st.window == null) break; ss.add(st.s); t += 8; if (ss.size > 200) break }
        assertTrue(ss.size > 50, "about half a second of widening"); assertTrue(ss.size < 100)
        assertEquals(0.669, u.stage(t)!!.s, 1e-9)
    }

    @Test fun withNoAngleAtAllItStillWidens() {
        // a phone whose hinge gives no angle: the folding feature alone
        val u = Unfold(); var t = 0L
        u.shape(FoldShape(466.0, 678.0, Posture.CLOSED), t)
        u.shape(FoldShape(951.0, 669.0, Posture.PARTLY_OPEN, null, crease, true), t)
        assertTrue(u.widening); assertEquals(0.466, u.stage(t)!!.s, 0.002)
        var n = 0; while (u.stage(t)!!.window != null && n < 200) { t += 8; n++ }
        assertTrue(n in 51..99, "about half a second: $n frames")
        assertFalse(u.widening); assertEquals(1.0, u.drawn)
        // calm: at once
        val c = Unfold(); c.shape(FoldShape(466.0, 678.0, Posture.CLOSED), 0); c.shape(FoldShape(951.0, 669.0, Posture.FULLY_OPEN, null, crease, false), 0)
        assertNull(c.stage(0, calm = true)!!.window)
    }

    @Test fun betweenReadingsTheAngleRunsOnNoFurtherThanAStep() {
        val u = Unfold()
        u.reading(100.0, 0); u.reading(107.0, 40)
        assertEquals(110.5, u.angle(60)!!, 1e-9)
        assertEquals(114.0, u.angle(200)!!, 1e-9, "never past the next reading's step")
        assertEquals(107.0, u.angle(400)!!, "a stale reading stands")
    }

    @Test fun foldingNarrowsItAndStartingOpenDrawsAtOnce() {
        val u = Unfold(); var t = 0L
        u.shape(open(false), t)
        assertNull(u.stage(t)!!.window, "started open: the whole screen at once")
        u.shape(folded, t); u.shape(open(true, 100.0), t)
        repeat(200) { t += 8; u.stage(t) }
        assertNull(u.stage(t)!!.window)
        u.shape(folded, t)
        assertNull(u.stage(t))
        u.shape(FoldShape(400.0, 800.0), t); assertNull(u.stage(t), "no hinge: nothing to widen")
    }

    // ---------------------------------------------------------------- Android's report
    @Test fun androidsReportAsAShape() {
        val hinge = Region(475.5, 0.0, 0.0, 669.0)   // most phones give the fold no thickness
        val half = FoldRead.shape(951.0, 669.0, FoldRead.Hinge.HALF_OPENED, hinge, band = 40.0)
        assertEquals(Posture.PARTLY_OPEN, half.posture); assertTrue(half.divisionActive)
        assertEquals(crease, half.division, "widened to the band about its middle")
        val flat = FoldRead.shape(951.0, 669.0, FoldRead.Hinge.FLAT, hinge, band = 40.0)
        assertEquals(Posture.FULLY_OPEN, flat.posture); assertFalse(flat.divisionActive)
        assertNull(FoldLayout.crease(flat)); assertEquals(crease.midX, FoldLayout.stage(flat).cx, "the meridian on it all the same")
        // two screens with a gap: a crease fully open too, at its own width
        val gap = FoldRead.shape(951.0, 669.0, FoldRead.Hinge.FLAT, Region(440.0, 0.0, 71.0, 669.0), occluding = true, band = 40.0)
        assertEquals(Region(440.0, 0.0, 71.0, 669.0), FoldLayout.crease(gap))
        // across the screen (a flip phone half open, or a book turned)
        val flip = FoldRead.shape(669.0, 951.0, FoldRead.Hinge.HALF_OPENED, Region(0.0, 475.5, 669.0, 0.0), band = 40.0)
        assertEquals(across, flip.division); assertTrue(flip.division!!.across)
        // no feature: the cover screen where the phone has a hinge, else a plain phone
        assertEquals(Posture.CLOSED, FoldRead.shape(466.0, 678.0, null, null, folds = true).posture)
        assertEquals(Posture.FLAT, FoldRead.shape(412.0, 915.0, null, null).posture)
        assertEquals(133.8, FoldRead.shape(951.0, 669.0, FoldRead.Hinge.HALF_OPENED, hinge, angle = 133.8).angle)
        assertEquals(0.0, FoldRead.shape(951.0, 669.0, FoldRead.Hinge.HALF_OPENED, hinge).division!!.w, "no band asked, none added")
    }

    @Test fun aRegionsGapAndLerp() {
        assertEquals(0.0, crease.gap(doubleArrayOf(400.0, 0.0, 460.0, 10.0)))
        assertEquals(5.0, crease.gap(doubleArrayOf(400.0, 0.0, 450.5, 10.0)), 1e-9)
        assertEquals(Region(5.0, 0.0, 15.0, 10.0), Region(0.0, 0.0, 10.0, 10.0).lerp(Region(10.0, 0.0, 20.0, 10.0), 0.5))
    }
}
