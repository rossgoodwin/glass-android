package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Lines' tree on a widget: the covered rule (no copy until Lines has come up, and no picture without a copy), what
// the copy holds (the ways walked and the walk in progress, nothing else of the record), and the picture, which is
// the tree Lines draws, held still and scaled to the widget.
class LinesWidgetTest {
    private val story = LinesTwin.story
    private val tree: LinesTree get() = story.tree
    private val ink = RGBA(1.0, 1.0, 1.0)

    @Test fun noCopyUntilLinesHasComeUp() {
        val walked = LinesRecord(paths = listOf("abab", "ba"), cur = "ab", n = 3.0, t0 = 1_796_000_000_000.0).json
        assertNull(WidgetLines.from(met = false, raw = null, tree = tree))
        assertNull(WidgetLines.from(met = false, raw = walked, tree = tree), "walks kept, Lines not come up: still covered")
        assertNotNull(WidgetLines.from(met = true, raw = walked, tree = tree))
    }

    @Test fun coveredDrawsNothing() {
        assertNull(LinesWidgetTree.draw(null, tree = tree, tags = story.tags, w = 170.0, h = 170.0, ink = ink))
        assertNotNull(LinesWidgetTree.draw(WidgetLines(), tree = tree, tags = story.tags, w = 170.0, h = 170.0, ink = ink))
        assertNull(LinesWidgetTree.draw(WidgetLines(), tree = tree, tags = story.tags, w = 0.0, h = 170.0, ink = ink))
    }

    @Test fun theCopyHoldsTheWaysAndTheWalkAndNothingElse() {
        val r = LinesRecord(paths = listOf("ab", "abab", "ba"), cur = "abb", n = 7.0, t0 = 1_796_000_000_000.0)
        val c = assertNotNull(WidgetLines.from(met = true, raw = r.json, tree = tree))
        r.tidy()
        assertEquals(r.paths, c.paths, "tidied as the record keeps them")
        assertEquals("abb", c.cur)
        assertEquals(r.drawn, c.record(tree).drawn, "the widget draws every way Lines draws")
        val json = c.json
        for (k in listOf("\"n\"", "t0", "1796")) assertFalse(json.contains(k), "$k: the count of walks and the tree's beginning stay with the app")
        assertEquals(c, WidgetLines.read(json))
        // come up, never walked (or the record gone): an empty copy, the trunk alone
        assertEquals(WidgetLines(), WidgetLines.from(met = true, raw = null, tree = tree))
        assertEquals(WidgetLines(), WidgetLines.from(met = true, raw = "not a record", tree = tree))
    }

    /** Not in the Swift, whose encoder is the system's: the copy's text is the text that encoder writes. */
    @Test fun theCopysTextIsWhatTheIOSAppWrites() {
        assertEquals("{\"paths\":[\"abab\",\"ba\"],\"cur\":\"abb\"}", WidgetLines(paths = listOf("abab", "ba"), cur = "abb").json)
        assertEquals("{\"paths\":[],\"cur\":\"\"}", WidgetLines().json)
        assertEquals(WidgetLines(paths = emptyList(), cur = "a"), WidgetLines.read("{\"paths\":[],\"cur\":\"a\",\"x\":1}"))
        for (bad in listOf("{\"cur\":\"a\"}", "{\"paths\":[1],\"cur\":\"a\"}", "{\"paths\":null,\"cur\":\"a\"}", "[]", "", "nothing"))
            assertNull(WidgetLines.read(bad), bad)
        assertNull(WidgetLines.read(null))
        val odd = WidgetLines(paths = listOf("a\"b\\c\n"), cur = "\t")
        assertEquals(odd, WidgetLines.read(odd.json))
    }

    @Test fun aCopyAnotherHandWroteIsReadClean() {
        val c = WidgetLines(paths = listOf("ab", "abc", "", "a".repeat(tree.DEPTH + 1)), cur = "x")
        val r = c.record(tree)
        assertEquals(listOf("ab"), r.paths); assertEquals("", r.cur)
    }

    @Test fun thePictureIsLinesTreeHeldStillAndScaled() {
        val c = WidgetLines(paths = listOf("abab", "ba"), cur = "ab")
        val p = assertNotNull(LinesWidgetTree.draw(c, tree = tree, tags = story.tags, w = 170.0, h = 170.0, ink = ink))
        assertEquals(170.0, p.w); assertEquals(170.0, p.h)
        // the same ops as the tree in Lines with its clock at 0, inside a save, a transform and a restore
        val app = LinesTreePicture.draw(record = c.record(tree), tree = tree, tags = story.tags, t = 0.0, push = listOf(0.0, 0.0, 0.0, 0.0),
                                        walking = true, ms = 0.0, still = true, ink = ink)
        assertEquals(app.ops.size + 3, p.ops.size)
        assertEquals(app.ops.toList(), p.ops.drop(2).dropLast(1), "drawn by the tree's own picture")
        // still: the same picture whenever it is drawn
        val again = assertNotNull(LinesWidgetTree.draw(c, tree = tree, tags = story.tags, w = 170.0, h = 170.0, ink = ink))
        assertEquals(p.ops.toList(), again.ops.toList())
        // it grows with the walks
        val more = assertNotNull(LinesWidgetTree.draw(WidgetLines(paths = listOf("abab", "ba", "bbab"), cur = "ab"), tree = tree,
                                                      tags = story.tags, w = 170.0, h = 170.0, ink = ink))
        assertNotEquals(p.ops.toList(), more.ops.toList())
    }

    @Test fun theBoxFitsEverySize() {
        for ((w, h) in listOf(170.0 to 170.0, 158.0 to 158.0, 364.0 to 382.0, 329.0 to 345.0, 300.0 to 120.0)) {
            val k = LinesWidgetTree.scale(w, h)
            assertTrue(LinesTreePicture.W * k <= w + 1e-9); assertTrue(LinesTreePicture.H * k <= h + 1e-9)
            assertTrue(abs(LinesTreePicture.W * k - w) < 1e-9 || abs(LinesTreePicture.H * k - h) < 1e-9, "as large as fits")
        }
    }

    @Test fun theRingShowsWhileAWalkHasForksLeft() {
        val full = "a".repeat(tree.DEPTH)
        assertTrue(LinesWidgetTree.walking(LinesRecord(cur = "", t0 = 0.0), depth = tree.DEPTH))
        assertTrue(LinesWidgetTree.walking(LinesRecord(cur = "ab", t0 = 0.0), depth = tree.DEPTH))
        assertFalse(LinesWidgetTree.walking(LinesRecord(cur = full, t0 = 0.0), depth = tree.DEPTH))
        val at = LinesWidgetTree.draw(WidgetLines(paths = emptyList(), cur = "ab"), tree = tree, tags = story.tags, w = 170.0, h = 170.0, ink = ink)!!
        val done = LinesWidgetTree.draw(WidgetLines(paths = emptyList(), cur = full), tree = tree, tags = story.tags, w = 170.0, h = 170.0, ink = ink)!!
        // the ring is the one circle in the picture (the Swift looks for "circle" in the op as written out; here "Circle")
        fun rings(p: Pict): Int = p.ops.count { it.toString().contains("Circle") }
        assertEquals(1, rings(at)); assertEquals(0, rings(done))
    }

    @Test fun theTapCarriesNothingButThatItWasTapped() {
        assertTrue(LinesWidgetTree.taps(LinesWidgetTree.url))
        assertFalse(LinesWidgetTree.taps("glass-widget://glass"))
        assertFalse(LinesWidgetTree.url.contains("?"), "no query: nothing rides on the tap")
        // the glass's own widget's kind on iOS (this core has no type for that widget yet)
        assertNotEquals("glass", LinesWidgetTree.kind)
    }
}
