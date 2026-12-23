package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.draw.Cap
import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.Pen
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.drawing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// The picture the print becomes (LinesPicture): the second half of the iOS drawing tests. The first half (the path
// reader, its boxes, transforms and dashes) is LinesPathTest.
class LinesPictureTest {
    private class Made(val pr: LinesPrint, val pic: LinesPicture, val frame: (Double) -> Unit)

    private fun made(still: Boolean = false): Made {
        var clock = 0.0
        val pr = LinesPrint(book = LinesTwin.book, still = still, now = { LinesTwin.BASE + clock })
        pr.viewW = 360.0; pr.viewH = 300.0
        pr.start("")
        val pic = LinesPicture(print = pr)
        return Made(pr, pic) { ms -> clock = ms; pr.frame(ms) }
    }
    private fun alphas(g: Pict): List<Double> = g.ops.mapNotNull { (it as? DrawOp.Layer)?.alpha }
    private fun own(it: LinesPrint.Item): Double = if (it.out) 0.42 else if (it.stop) 0.5 else 1.0

    @Test fun drawsThePrint() {
        val m = made(); val pr = m.pr; val pic = m.pic
        pic.draw(ms = 0.0)
        for (f in 1..120) { m.frame(f.toDouble() * 34); pic.draw() }     // drawn every frame, as the app will
        val g = pic.draw()
        assertEquals(pr.W, g.w); assertEquals(pr.H, g.h)
        val flat = g.flat
        assertFalse(flat.isEmpty())
        val strokes = flat.count { it is DrawOp.StrokePath }
        // every picture shows once its fade is over, with a part for each stroked part it has
        assertFalse(pr.items.isEmpty())
        val want = pr.items.filter { it.rune == null && !it.k.startsWith("#") }.sumOf { k -> LinesPrint.partsOf(k.k).count { !it.fill } }
        assertTrue(strokes >= want, "$strokes strokes for $want parts")
        // everything in ink or grey
        for (o in flat) {
            if (o is DrawOp.StrokePath) assertTrue(o.pen.color.r == LinesPicture.INK.r || o.pen.color.r == LinesPicture.GREY.r)
        }
    }

    @Test fun fadesComeInLikeALine() {
        val m = made(); val pr = m.pr; val pic = m.pic
        m.frame(0.0); pic.draw(ms = 0.0)
        m.frame(16.0); m.frame(32.0)                         // the frame after next sets their opacity
        val early = alphas(pic.draw(ms = 32.0)).size
        pic.draw(ms = 100.0)
        val later = pic.draw(ms = 32 + 700 + pr.items.size.toDouble() * 70 + 50)
        // nothing at first but the field; then each at its own
        assertTrue(early < alphas(later).size)
        val wanted = pr.items.map { own(it) }.toSet()
        assertTrue(alphas(later).toSet().containsAll(wanted), "${alphas(later)} $wanted")
    }

    @Test fun reducedMotionDrawsAtOnce() {
        val m = made(still = true); val pr = m.pr; val pic = m.pic
        pic.fades = false
        m.frame(0.0); pic.draw(ms = 0.0)
        m.frame(16.0); m.frame(50.0)
        val g = pic.draw(ms = 50.0)
        val a = alphas(g)
        assertTrue(a.toSet().containsAll(pr.items.map { own(it) }.toSet()), "$a")
    }

    @Test fun linesDrawThemselvesIn() {
        val m = made(); val pr = m.pr; val pic = m.pic
        m.frame(0.0); pic.draw(ms = 0.0)
        m.frame(40.0)
        val up = pr.lineOn.count { it == true }
        if (up <= 0) return       // the walk's start holds no line yet
        fun lineLength(g: Pict): Double =
            g.flat.fold(0.0) { t, o -> if (o is DrawOp.StrokePath && o.pen.w == 1.7) t + LinesPath.length(o.path) else t }
        val a = lineLength(pic.draw(ms = 40.0 + 300)); val b = lineLength(pic.draw(ms = 40.0 + 1600))
        assertTrue(a < b)
    }

    @Test fun runesAndTheVoice() {
        // a picture gone to a rune draws as the engine's rune, with the pictures' round pen
        val g = Pict(100.0, 100.0)
        val pic = made().pic
        pic.rune(g, 12345, 50.0)
        val strokes: List<Pen> = g.flat.mapNotNull { (it as? DrawOp.StrokePath)?.pen }
        assertFalse(strokes.isEmpty())
        assertTrue(strokes.all { it.cap == Cap.ROUND })
        // the page's weight: 1.75 to the 24 box, drawn at size / 74
        val r = LinesPrint.rune(12345).drawing(weight = 1.75 / (50.0 / 74) * (50.0 / 24), ends = RuneEnds.ROUND)
        assertEquals(r.width, strokes.first().w)
    }
}
