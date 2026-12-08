package com.rossgoodwin.glass.core.runes

import org.json.JSONObject
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The rune morph: one rune becoming another, a kept rune going over its own lines, and one frame of either, as the
// page draws its runes dancing. Replays twins/runedance.json: the moves exactly in structure, every frame's SVG
// character for character, which holds the numbers to the page's own hundredths. A trace's faint copy of the whole
// rune is kept once in the file ("ghost") and left off its frames; here it goes back on.
class RuneMorphTest {
    private val twin = twin("runedance")
    private fun cases(name: String) = twin.getJSONArray(name).objects()

    private fun check(m: RuneMorph, want: JSONObject, label: String) {
        assertTrue(abs(m.layout.step - want.getDouble("step")) < 1e-9, label)
        assertTrue(abs(m.layout.width - want.getDouble("w")) < 1e-9, label)
        assertEquals(want.getBoolean("trace"), m.isTrace, label)
        val lines = want.getJSONArray("lines")
        assertEquals(lines.length(), m.lines.size, label)
        for ((k, got) in m.lines.withIndex()) {
            val l = lines.getJSONArray(k)
            val g = listOf(got.a0.x, got.a0.y, got.b0.x, got.b0.y, got.c0, got.p0, got.a1.x, got.a1.y, got.b1.x, got.b1.y, got.c1, got.p1)
            for (i in g.indices) assertTrue(abs(g[i] - l.getDouble(i)) < 1e-9, "$label, line $k")
        }
        for ((name, got) in listOf("ring" to m.ring, "dot" to m.dot)) {
            if (want.isNull(name)) { assertNull(got, "$label, $name"); continue }
            val w = want.getJSONObject(name)
            assertNotNull(got, "$label, no $name")
            assertEquals(RunePoint(w.getJSONArray("a").getDouble(0), w.getJSONArray("a").getDouble(1)), got.a, "$label, $name")
            assertEquals(RunePoint(w.getJSONArray("b").getDouble(0), w.getJSONArray("b").getDouble(1)), got.b, "$label, $name")
            assertEquals(w.getDouble("k0"), got.k0, "$label, $name")
            assertEquals(w.getDouble("k1"), got.k1, "$label, $name")
        }
    }

    @Test fun theAnswersAreThere() {
        assertFalse(twin.getString("source").isEmpty())
        assertEquals(330, cases("morph").size)
        assertEquals(120, cases("trace").size)
        assertEquals(81, twin.getJSONArray("glide").length())
        assertEquals(81, twin.getJSONArray("smooth").length())
        assertEquals(setOf("mutate", "unrelated", "marks", "grow", "shrink", "same"), cases("morph").map { it.getString("kind") }.toSet())
    }

    @Test fun theFiguresAreThePages() {
        val d = twin.getJSONObject("dance"); val F = RuneMorph.Figures
        assertEquals(d.getDouble("rise"), F.RISE)
        assertEquals(listOf(d.getJSONArray("speed").getDouble(0), d.getJSONArray("speed").getDouble(1)), listOf(F.SPEED_QUIET, F.SPEED_LOUD))
        assertEquals(listOf(d.getJSONArray("fade").getDouble(0), d.getJSONArray("fade").getDouble(1)), listOf(F.FADE_QUIET, F.FADE_LOUD))
        assertEquals(d.getDouble("least"), F.LEAST)
        assertEquals(listOf(d.getJSONArray("pace").getDouble(0), d.getJSONArray("pace").getDouble(1)), listOf(F.PACE_QUIET, F.PACE_LOUD))
        assertEquals(d.getDouble("lift"), F.LIFT)
        assertEquals(d.getDouble("turn"), F.TURN)
        assertEquals(7, d.length())
    }

    @Test fun theEasings() {
        for ((name, f) in listOf<Pair<String, (Double) -> Double>>("glide" to RuneMorph::glide, "smooth" to RuneMorph::smooth)) {
            val pairs = twin.getJSONArray(name)
            for (i in 0 until pairs.length()) {
                val t = pairs.getJSONArray(i).getDouble(0)
                assertTrue(abs(f(t) - pairs.getJSONArray(i).getDouble(1)) < 1e-12, "$name($t)")
            }
        }
    }

    @Test fun everyMorphMatchesThePage() {
        for ((i, c) in cases("morph").withIndex()) {
            val label = "morph $i (${c.getString("kind")}) ${c.getString("from")} to ${c.getString("to")}, ${c.get("weight")} ${c.getString("ends")}"
            val m = RuneMorph.between(rune(c.getString("from")), rune(c.getString("to")), c.getDouble("weight"), RuneEnds.of(c.getString("ends"))!!)
            check(m, c.getJSONObject("move"), label)
            for (f in c.getJSONArray("frames").objects()) {
                val t = f.getDouble("t")
                assertEquals(f.getString("svg"), m.svg(t), "$label, t $t")
            }
        }
    }

    @Test fun everyTraceMatchesThePage() {
        for ((i, c) in cases("trace").withIndex()) {
            val label = "trace $i ${c.getString("code")}, ${c.get("weight")} ${c.getString("ends")}"
            val m = RuneMorph.tracing(rune(c.getString("code")), c.getDouble("weight"), RuneEnds.of(c.getString("ends"))!!)
            check(m, c.getJSONObject("move"), label)
            val ghost = c.getString("ghost")
            assertEquals(ghost, m.frame(0.5).ghost?.svg, label)
            for (f in c.getJSONArray("frames").objects()) {
                val t = f.getDouble("t")
                assertEquals("<g opacity=\"0.22\">$ghost</g>" + f.getString("svg"), m.svg(t), "$label, t $t")
            }
        }
    }

    @Test fun aMorphEndsAsTheNewRuneAndStartsAsTheOld() {
        val a = rune("a010142"); val b = rune("a011452RzD8")
        val m = RuneMorph.between(a, b)
        val start = m.frame(0.0); val end = m.frame(1.0)
        assertEquals(a.strokes.size, start.strokes.size)
        assertEquals(b.strokes.size, end.strokes.size)
        assertNull(start.ring)
        assertNotNull(end.ring)
        assertNotNull(end.mark)
        assertNull(start.ghost)
        // at rest, the ends land on the new rune's points
        val d = b.drawing(ends = RuneEnds.ROUND)
        assertEquals(d.segments.map { "${it.start}${it.end}" }.toSet(), end.strokes.map { "${it.start}${it.end}" }.toSet())
    }
}
