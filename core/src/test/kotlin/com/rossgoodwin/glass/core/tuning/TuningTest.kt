package com.rossgoodwin.glass.core.tuning

import com.rossgoodwin.glass.core.listen.Hyper
import com.rossgoodwin.glass.core.listen.Sound
import org.json.JSONObject
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The tuning panel's values, and that the figures they replaced still stand where no one has touched them. */
class TuningTest {
    @AfterTest fun back() { Tuning.now = Tuning() }

    /** Untouched, every switch is the figure the code held before the panel: a build that never opens it runs as before. */
    @Test fun theDefaultsAreTheBuildsFigures() {
        Tuning.now = Tuning()
        assertEquals(1.65, Hyper.GO); assertEquals(8.0, Hyper.BACK); assertEquals(8.0, Hyper.HOLD_MAX)
        val t = Tuning()
        assertFalse(t.landscapeSwap); assertTrue(t.trueNorth)
        assertEquals(0.15, t["compass.headingSmooth"]); assertEquals(1.5, t["compass.headingWobble"]); assertEquals(0.15, t["compass.leanSmooth"])
        assertEquals(0.25, t["tent.faceDown"]); assertEquals(0.6, t["tent.still"]); assertEquals(3.0, t["tent.hold"])
        assertEquals(0.5, t["listen.sensitivity"]); assertEquals(1.5, t["listen.weight"]); assertEquals(1.0, t["listen.veil"])
        assertEquals(15.0, t["listen.arrow"]); assertEquals(1.0, t["listen.heading"]); assertEquals(1.0, t["listen.dance"])
        assertEquals(1.0, t["fares.split"]); assertEquals(1.0, t["fares.perDay"])
        assertEquals(1.0, t["fares.testerPass"], "a Beta's testers go past the fares unless it is switched off"); assertEquals(0.0, t["fares.act"], "the truth")
        assertEquals(2.0, t.with("fares.act", 7.0)["fares.act"], "one of three")
        assertTrue(t.changed.isEmpty())
        assertEquals(Tuning.knobs.size, Tuning.knobs.map { it.key }.toSet().size, "every key once")
        for (k in Tuning.knobs) {
            assertEquals(k.initial, Tuning.clamp(k.initial, k), "${k.key}'s default is inside its own range")
            assertTrue(k.label.isNotBlank() && k.hint.isNotBlank() && k.section.isNotBlank(), k.key)
        }
    }

    @Test fun aSwitchHoldsToItsRangeAndForgetsItsDefault() {
        var t = Tuning()
        t = t.with("tent.hold", 99.0); assertEquals(8.0, t["tent.hold"])
        t = t.with("listen.dance", 0.2); assertEquals(0.0, t["listen.dance"])
        t = t.with("compass.landscapeSwap", 0.7); assertTrue(t.landscapeSwap)
        t = t.with("listen.pace", Double.NaN); assertEquals(1.65, t["listen.pace"])
        t = t.with("nothing.at.all", 3.0); assertNull(t.values["nothing.at.all"]); assertEquals(0.0, t["nothing.at.all"])
        assertEquals(listOf("compass.landscapeSwap", "tent.hold", "listen.dance"), t.changed, "the panel's order")
        t = t.with("tent.hold", 3.0)
        assertEquals(listOf("compass.landscapeSwap", "listen.dance"), t.changed, "set back to its default, it's no longer a change")
        // one of a few: held to the choices there are
        val pick = Tuning.Knob("x", "X", "x", "x", Tuning.Kind.Choice(listOf("a", "b", "c")), 0.0)
        assertEquals(2.0, Tuning.clamp(1.7, pick)); assertEquals(2.0, Tuning.clamp(9.0, pick)); assertEquals(0.0, Tuning.clamp(-4.0, pick))
    }

    private class Loud : Sound {
        var on = true
        private val l = floatArrayOf(1f, 1f, 1f, 1f)
        override fun playing() = on
        override fun levels() = l
        override val beats = 0
    }

    @Test fun setOnThePanelTheGlassReadsIt() {
        Tuning.now = Tuning().with("listen.pace", 2.0).with("listen.back", 4.0).with("listen.holdMax", 5.0)
        assertEquals(2.0, Hyper.GO); assertEquals(4.0, Hyper.BACK); assertEquals(5.0, Hyper.HOLD_MAX)
        // the rune's dance off: the graph still draws, and the rune rests
        val h = Hyper(Loud()); var now = 1000L
        repeat(120) { now += 16; h.step(now, false) }
        assertTrue(h.a > 0.9); assertEquals(Hyper.HEAVY, h.runeHeavy(), 1e-9)
        Tuning.now = Tuning().with("listen.dance", 0.0)
        assertEquals(-1.0, h.runeTrace()); assertEquals(1.0, h.runeSwell()); assertEquals(1.0, h.runeHeavy())
        // depth from the heading off: turning where you stand moves no corner
        h.place(0.0, 0.0, 30.0, 0.0, 250.0); val d0 = h.D.copyOf()
        h.place(0.0, 0.0, 30.0, 90.0, 250.0); assertFalse(d0.contentEquals(h.D), "the heading turns the cube")
        Tuning.now = Tuning().with("listen.heading", 0.0)
        h.place(0.0, 0.0, 30.0, 0.0, 250.0); val d1 = h.D.copyOf()
        h.place(0.0, 0.0, 30.0, 90.0, 250.0); assertTrue(d1.contentEquals(h.D))
    }

    @Test fun theFileGoesAndComesBack() {
        val t = Tuning().with("compass.trueNorth", 0.0).with("listen.veil", 0.5).with("listen.pace", 2.35)
        val about = mapOf("model" to "Google Pixel 9", "android" to "16", "build" to "1.0-beta (1)", "screen" to "1080x2424")
        val d = t.file(about, whenMs = 1_796_000_000_000L)
        val j = JSONObject(d)
        assertEquals(1, j.getInt("glassTuning"))
        assertEquals("2026-11-30T00:53:20Z", j.getString("when"))
        assertEquals(about, j.getJSONObject("about").let { a -> a.keySet().associateWith { a.getString(it) } })
        assertEquals(listOf("compass.trueNorth", "listen.pace", "listen.veil"), j.getJSONArray("changed").map { it as String })
        assertEquals(Tuning.knobs.size, j.getJSONObject("values").length(), "every value, changed or not")
        assertEquals(2.35, j.getJSONObject("values").getDouble("listen.pace"))
        assertEquals(t, Tuning.read(d))
        assertEquals(Tuning(), Tuning.read(Tuning().file(emptyMap(), 0L)), "nothing changed, nothing about the phone: still a file")
        // a file written by hand: only what it sets, unknown keys dropped, out of range held in
        val hand = """{"glassTuning":1,"when":"","about":{},"changed":[],"values":{"listen.back":99,"no.such":1}}"""
        assertEquals(listOf("listen.back"), Tuning.read(hand)?.changed)
        assertEquals(16.0, Tuning.read(hand)?.get("listen.back"))
        assertNull(Tuning.read("not a file"))
        assertNull(Tuning.read("""{"glassTuning":2,"when":"","about":{},"changed":[],"values":{}}"""))
        assertNull(Tuning.read("""{"values":{"listen.back":2}}"""))
        // the short form: the phone and only what changed
        assertEquals("glass-tuning 1|model=Google Pixel 9|compass.trueNorth=0;listen.pace=2.35;listen.veil=0.5", t.short(mapOf("model" to "Google Pixel 9")))
        assertEquals(t, Tuning.unkept(t.kept))
        assertEquals("{}", Tuning().kept); assertEquals(Tuning(), Tuning.unkept("{}")); assertEquals(Tuning(), Tuning.unkept("junk"))
    }

    @Test fun aFigureIsWrittenPlainly() {
        assertEquals("8", Tuning.number(8.0)); assertEquals("0.15", Tuning.number(0.15)); assertEquals("1.65", Tuning.number(1.65))
        assertEquals("0.3", Tuning.number(0.1 + 0.2)); assertEquals("-2", Tuning.number(-2.0))
    }
}
