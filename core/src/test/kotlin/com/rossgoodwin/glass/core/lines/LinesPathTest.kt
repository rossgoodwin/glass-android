package com.rossgoodwin.glass.core.lines

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.PathEl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

// The SVG path reader (LinesPath): the half of the iOS drawing tests that needs only the pictures, the reader and the
// motions. The other half (the picture the print becomes) waits for LinesPrint and LinesPicture.
class LinesPathTest {
    private val P = LinesPath
    private fun move(x: Number, y: Number): PathEl = PathEl.Move(x.toDouble(), y.toDouble())
    private fun line(x: Number, y: Number): PathEl = PathEl.Line(x.toDouble(), y.toDouble())
    private fun curve(ax: Number, ay: Number, bx: Number, by: Number, x: Number, y: Number): PathEl =
        PathEl.Curve(ax.toDouble(), ay.toDouble(), bx.toDouble(), by.toDouble(), x.toDouble(), y.toDouble())
    private val close: PathEl = PathEl.Close

    @Test fun readsEveryCommand() {
        assertEquals(listOf(move(2, 3), line(6, 3), line(6, 8), line(1, 8), close), P.read("M2 3h4v5H1z").els)
        // relative forms, the implicit L after M, numbers run together as SVG's grammar allows
        assertEquals(listOf(move(1, 1), line(3, 3), line(1.5, 3.5)), P.read("m1 1 2 2l-1.5.5").els)
        assertEquals(listOf(move(0, 0), line(10, -2)), P.read("M0,0L1e1-2").els)
        // a quadratic raised to a cubic, and T reflecting its control
        assertEquals(listOf(move(0, 0), curve(2, 2, 4, 2, 6, 0), curve(8, -2, 10, -2, 12, 0)), P.read("M0 0Q3 3 6 0T12 0").els)
        // S reflecting the last cubic's second control, and with none, starting at the point
        assertEquals(listOf(move(0, 0), curve(0, 1, 2, 1, 2, 0), curve(2, -1, 4, -1, 4, 0)), P.read("M0 0C0 1 2 1 2 0S4 -1 4 0").els)
        assertEquals(listOf(move(0, 0), curve(0, 0, 1, 1, 2, 0)), P.read("M0 0S1 1 2 0").els)
        // after Z the point is the subpath's start
        assertEquals(listOf(move(1, 1), line(3, 1), close, line(2, 1)), P.read("M1 1h2zl1 0").els)
        // like a browser, what was read up to an error is drawn
        assertEquals(listOf(move(0, 0), line(1, 1)), P.read("M0 0L1 1L2").els)
        assertEquals(listOf(move(0, 0), line(1, 1)), P.read("M0 0L1 1X3 3").els)
        assertEquals(listOf(move(0, 0)), P.read("M0 0").els)
    }

    @Test fun arcs() {
        // a quarter of a circle of 10: four cubics, the last ending on the point
        val q = P.read("M10 0A10 10 0 0 1 0 10")
        assertEquals(5, q.els.size)
        val last = q.els[4] as? PathEl.Curve ?: fail("not a curve")
        assertEquals(0.0, last.x); assertEquals(10.0, last.y)
        // every piece's middle on the circle, to well inside a float's step
        var at = Pair(10.0, 0.0)
        for (e in q.els.drop(1)) {
            val c = e as? PathEl.Curve ?: fail("not a curve")
            val mid = P.cubic(at.first, at.second, c.c1x, c.c1y, c.c2x, c.c2y, c.x, c.y, 0.5)
            assertEquals(10.0, hypot(mid.first, mid.second), 1e-6)
            at = Pair(c.x, c.y)
        }
        // the large arc the other way round: three quarters, twelve cubics
        assertEquals(13, P.read("M10 0A10 10 0 1 0 0 10").els.size)
        // radii too small are scaled up until they reach
        val b = P.bounds(P.read("M0 0A1 1 0 0 1 10 0"))!!
        assertEquals(0.0, b.x0, 1e-9); assertEquals(10.0, b.x1, 1e-9); assertEquals(-5.0, b.y0, 1e-9)
        // a zero radius is a straight line; an arc to its own point is nothing
        assertEquals(listOf(move(0, 0), line(4, 4)), P.read("M0 0A0 5 0 0 1 4 4").els)
        assertEquals(listOf(move(1, 1)), P.read("M1 1A5 5 0 0 1 1 1").els)
        // flags written together, as the pictures do
        assertEquals(17, P.read("M12 2.6a2 2 0 1 0 .01 0").els.size)
    }

    @Test fun tightBounds() {
        val b = P.bounds(P.read("M0 0C0 10 10 10 10 0"))!!
        assertEquals(7.5, b.y1, 1e-12)      // the curve's top, not its controls' 10
        assertNull(P.bounds(GPath()))
    }

    /**
     * Every part of every picture, its box against Chrome's getBBox (twins/lines/pathbox.json): the box CSS turns and
     * scales the moving parts about. Chrome gives the box in single precision, so they meet within a float's step:
     * 2e-6 of the largest figure. Two parts can only meet within 1.2e-3 of the 24 grid: rain[0] and storm[0], the one
     * cloud, whose first arc (radius 3.3 across a chord of 6.61) is too small to reach, so its radii are scaled up.
     * Chrome's half circle there is not the exact one (its box is 1.1e-3 inside it on the left, 5e-5 on the bottom);
     * this reader draws the exact one, as SVG 1.1's F.6.6 says. The cloud's motion (drift, translateX alone) takes
     * no origin from the box, so the gap never moves a drawn point.
     */
    @Test fun boxesAreChromes() {
        val raw = LinesFixtures.json("pathbox.json")
        var n = 0
        var worst = 0.0
        val bad = ArrayList<String>()
        fun shown(l: List<Double>) = l.joinToString(", ", "[", "]") { LinesJs.string(it) }
        for (row in raw["boxes"]!!.array!!) {
            val a = row.array!!
            val name = a[0].string!!
            val i = a[1].double!!.toInt()
            val part = LinesIcons.parts(name)!![i]
            val p = P.read(part.d)
            val b = P.bounds(p)!!
            val want = (2..5).map { a[it].double!! }
            val got = listOf(b.x0, b.y0, b.x1, b.y1)
            val gap = got.zip(want).maxOf { abs(it.first - it.second) }
            if (!((name == "rain" || name == "storm") && i == 0)) worst = max(worst, gap)
            val cloud = (name == "rain" || name == "storm") && i == 0
            if (cloud) { assertNull(LinesMotion.anim(part.m)?.origin); assertEquals("li-drift", LinesMotion.anim(part.m)?.name) }
            if (gap > (if (cloud) 1.2e-3 else 2e-6 * max(1.0, want.maxOf { abs(it) }))) bad.add("$name[$i] ${part.d}: ${shown(got)} vs ${shown(want)}")
            n++
        }
        // (the Swift writes the gap with its own number writing; here it is JavaScript's, the port's one way to write a double)
        println("BOXES: ${n - bad.size} of $n parts' boxes are Chrome's (173 within ${LinesJs.string(worst)}, the cloud's 2 within 1.2e-3)")
        assertEquals(175, n)
        assertTrue(bad.isEmpty(), bad.take(25).joinToString("\n"))
    }

    @Test fun everyPartReadsWhole() {
        for (name in LinesIcons.names) {
            for (q in LinesIcons.parts(name)!!) {
                // the reader stops at an error; a whole read ends where the d does, so its last point is the d's
                val p = P.read(q.d)
                assertFalse(p.isEmpty, "$name: ${q.d}")
                val s = LinesPath.Scan(q.d)
                var cmds = 0
                while (!s.done) { if (s.command() != null) cmds++ else if (s.number() == null && s.flag() == null) break }
                assertTrue(s.done, "$name: ${q.d} has something the reader doesn't know")
            }
        }
    }

    @Test fun transforms() {
        val m = P.transform("translate(3 4) rotate(90 1 1)")
        val p = m.apply(2.0, 1.0)                  // (2,1) turned about (1,1) is (1,2), then moved
        assertEquals(4.0, p[0], 1e-12); assertEquals(6.0, p[1], 1e-12)
        val s = P.transform("translate(-5 -5) scale(0.5)").apply(10.0, 2.0)
        assertEquals(listOf(0.0, -4.0), s.toList())
        assertEquals(listOf(2.0, 0.0), P.transform("translate(2)").apply(0.0, 0.0).toList())
        assertEquals(Affine.identity, P.transform(""))
    }

    @Test fun dashes() {
        fun runs(p: GPath): List<List<Double>> {
            val out = ArrayList<List<Double>>()
            var cur = ArrayList<Double>()
            for (e in p.els) {
                when (e) {
                    is PathEl.Move -> { if (cur.isNotEmpty()) out.add(cur); cur = arrayListOf(e.x) }
                    is PathEl.Line -> cur.add(e.x)
                    else -> {}
                }
            }
            if (cur.isNotEmpty()) out.add(cur)
            // Swift's rounded(): halves away from zero (none arise here; every figure is at or above zero)
            fun r9(v: Double) = (if (v < 0) -Math.floor(-v * 1e9 + 0.5) else Math.floor(v * 1e9 + 0.5)) / 1e9
            return out.map { listOf(r9(it.first()), r9(it.last())) }
        }
        val line = GPath.line(0.0, 0.0, 10.0, 0.0)
        assertEquals(listOf(listOf(0.0, 2.0), listOf(5.0, 7.0)), runs(P.dashed(line, pattern = listOf(2.0, 3.0), offset = 0.0)))
        assertEquals(listOf(listOf(0.0, 1.0), listOf(4.0, 6.0), listOf(9.0, 10.0)), runs(P.dashed(line, pattern = listOf(2.0, 3.0), offset = 1.0)))
        assertEquals(listOf(listOf(1.0, 3.0), listOf(6.0, 8.0)), runs(P.dashed(line, pattern = listOf(2.0, 3.0), offset = -1.0)))
        // an odd list goes round twice, as SVG's does: 2 on, 2 off
        assertEquals(listOf(listOf(0.0, 2.0), listOf(4.0, 6.0), listOf(8.0, 10.0)), runs(P.dashed(line, pattern = listOf(2.0), offset = 0.0)))
        // the page's lines: pathLength 1, a dash of 1 slid back by the offset, so the line draws itself in
        assertEquals(listOf(listOf(0.0, 7.5)), runs(P.dashed(line, pattern = listOf(1.0), offset = 0.25, scale = 10.0)))
        assertEquals(listOf(), runs(P.dashed(line, pattern = listOf(1.0), offset = 1.0, scale = 10.0)))
        assertEquals(10.0, P.length(line))
    }
}
