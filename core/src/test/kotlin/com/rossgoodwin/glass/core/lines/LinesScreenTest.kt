package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// Lines' screens, the parts worked out in core: the note and its figures, the table beside the tree, the hand, the
// tree's picture and the shutter's. Held to the page where it has an answer, and to the app's own rules where not.
class LinesScreenTest {
    private val story = LinesTwin.story

    @Test fun theNotesFiguresComeOutAsThePageShowsThem() {
        val p2 = LinesNote.text(story.note[2])
        assertEquals(listOf("forks7", "ways7", "forks", "ways", "short", "edge", "walks", "years", "lives", "left", "more", "moreyears", "morelives"),
                     LinesNote.figures(p2))
        assertTrue(p2.startsWith("I wrote the first seven answers by hand: {forks7} forks, and {ways7} ways"))
        val f = LinesNote.figure("forks7", story)!!
        assertEquals("127", f.shown)
        assertEquals(listOf("1 + 2 + 4 + 8 + 16 + 32 + 64", "= 2⁷ − 1", "= 127"), f.rows)
        assertEquals("One fork, then two, then four, doubling at each of seven answers.", f.say)
        assertEquals(".", LinesNote.figure("years", story)?.after)
        assertEquals(listOf("scanned: 10,800 ÷ 30 = 360", "this tree: 1.04", "÷ 360 = 0.29%"),
                     LinesNote.figure("real", story, live = mapOf("st-run" to "1.04", "st-pct" to "0.29%"))?.rows)
        // every figure the note names is in the story
        for (p in story.note) for (n in LinesNote.figures(LinesNote.text(p))) assertNotNull(LinesNote.figure(n, story), n)
        // braces that aren't a figure stay words
        assertEquals(listOf<LinesNote.Piece>(LinesNote.Piece.Text("a {b c} d")), LinesNote.pieces("a {b c} d"))
        assertEquals(listOf(LinesNote.Piece.Fig("x"), LinesNote.Piece.Text(".")), LinesNote.pieces("{x}."))
    }

    /**
     * The paragraphs the app shows in its own words are the ones that say something untrue on a phone. If a refresh
     * of story.json moves or mends them, this fails, and the replacements are looked at again.
     */
    @Test fun theParagraphsTheAppRewritesStillSayWhatTheyDid() {
        val says = mapOf(1 to "Nothing on this page is advice", 2 to "since a browser can", 3 to "The page works out the same proportion",
                         6 to "The page won", 7 to "the same program as ", 10 to "moving the pointer or scrolling", 11 to "kept in this browser")
        for ((i, s) in says) assertTrue(LinesNote.text(story.note[i]).contains(s), "note paragraph $i no longer says $s")
        assertTrue(story.how.joinToString("") { it.text }.contains("The page keeps your place"))
        // three of the Swift's six words are names this repo doesn't write: put together here so they aren't written
        val names = listOf("Fli" + "ght Cl" + "ub", "Mani" + "fest", "Pil" + "ot Air" + "lines")
        for (i in (0 until story.note.size).toSet() - says.keys) {
            val t = LinesNote.text(story.note[i])
            for (bad in listOf("this page", "browser", names[0], names[1], "pointer", names[2])) {
                assertFalse(t.contains(bad), "note paragraph $i, shown as story.json has it, says $bad")
            }
        }
    }

    @Test fun theTallyAsThePageWritesIt() {
        val tree = story.tree
        val r = LinesRecord(paths = listOf("a".repeat(52)), cur = "ab", n = 1.0, t0 = 0.0)
        var t = LinesTally(r, tree, story.tags)
        assertEquals("3 of 52", t.fork)
        assertEquals("1", t.walks)
        assertEquals("1 of", t.found)
        assertEquals("4,503,599,627,370,496", t.all)
        assertTrue(t.pct.endsWith("%"))
        r.cur = "b".repeat(52)
        t = LinesTally(r, tree, story.tags)
        assertEquals("52 of 52", t.fork)
        assertEquals("1,234,567", linesGrouped(1234567.0))
        assertEquals("999", linesGrouped(999.0))
        assertEquals("0", linesGrouped(0.0))
    }

    @Test fun theHandTurnsTheForksByItsSpeedThenSettles() {
        fun allZero(h: LinesHand): Boolean = h.push.size == 4 && h.push.all { it == 0.0 }
        val h = LinesHand()
        for (i in 0 until 30) h.step(1.0 / 60)
        assertTrue(allZero(h), "a still hand turns nothing")
        for (i in 0 until 20) { h.x = 0.5 + i.toDouble() * 0.02; h.step(1.0 / 60) }
        assertTrue(h.push[1] > 0.05, "a finger moving right turns the first forks")
        assertTrue(h.push[0] == 0.0, "the trunk answers nothing")
        for (i in 0 until 600) h.step(1.0 / 60)
        for (k in 1 until 4) assertTrue(abs(h.push[k]) < 1e-3, "level $k settles once the finger stops")
        val s = LinesHand()
        s.step(1.0 / 60)
        for (i in 0 until 10) { s.scrolled = i.toDouble() * 30; s.step(1.0 / 60) }
        assertTrue(s.push[1] > 0, "the scroll turns them too")
        // a song's full hold takes the hand away
        val g = LinesHand()
        for (i in 0 until 20) { g.x = 0.5 + i.toDouble() * 0.02; g.step(1.0 / 60, g = 1.0) }
        assertTrue(allZero(g))
    }

    @Test fun theTreesPictureDrawsItsWoodAndTheRingOnlyWhileWalking() {
        val r = LinesRecord(paths = listOf("abab"), cur = "ab", n = 0.0, t0 = 0.0)
        val zero = listOf(0.0, 0.0, 0.0, 0.0)
        val walking = LinesTreePicture.draw(record = r, tree = story.tree, tags = story.tags, t = 1.0, push = zero, walking = true, ms = 0.0,
                                            still = false, ink = RGBA.rgb(0, 0, 0))
        val ended = LinesTreePicture.draw(record = r, tree = story.tree, tags = story.tags, t = 1.0, push = zero, walking = false, ms = 0.0,
                                          still = false, ink = RGBA.rgb(0, 0, 0))
        assertEquals(ended.ops.size + 1, walking.ops.size, "the ring at the fork")
        assertTrue(ended.ops.size > 1)
        assertEquals(240.0, walking.w); assertEquals(244.0, walking.h)
    }

    @Test fun theShutter() {
        val frame = Pict(300.0, 300.0)
        frame.fill(GPath.rect(0.0, 0.0, 10.0, 10.0), RGBA.rgb(1, 2, 3))
        val p = LinesShutter.draw(frame, w = 300.0, h = 300.0, scale = 6.0, path = "ab", ground = RGBA.rgb(0, 0, 0), ink = RGBA.rgb(255, 255, 255))
        assertEquals(1800.0, p.w)
        val words = p.ops.mapNotNull { (it as? DrawOp.Text)?.words?.text }
        assertEquals(listOf("LINES", "MILESTONE " + linesGrouped(LinesTree.index("ab").toDouble())), words)
        assertEquals("lines-${LinesTree.index("ab")}.png", LinesShutter.name("ab"))
    }

    /**
     * The Swift holds the story the iOS app carries to be the fixture, byte for byte (here that is the app's
     * LinesAppTest). The second half is held here: the story names no airline of the author's.
     */
    @Test fun theStoryNamesNoAirline() {
        val text = LinesFixtures.text("story.json")
        assertFalse(text.contains("Pil" + "ot Air" + "lines"))
    }
}
