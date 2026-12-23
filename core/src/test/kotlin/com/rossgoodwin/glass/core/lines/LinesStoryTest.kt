package com.rossgoodwin.glass.core.lines

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// LinesStory reads the story file (twins/lines/story.json, a test fixture here).
class LinesStoryTest {
    private val story = LinesTwin.story

    @Test fun itReadsEveryPart() {
        assertEquals(9, story.fable.size)
        assertEquals(1, story.fable.count { it is LinesStory.Fable.Q })
        assertFalse(story.howTitle.isEmpty())
        assertFalse(story.how.isEmpty())
        assertEquals(127, story.nodes.size)            // the written forks, "" first
        assertNotNull(story.nodes[""])
        assertEquals(128, story.ends.size)             // the endings of the first night
        assertEquals(254, story.tags.length)           // a mark for every branch of the written part
        assertEquals(254, story.tags.codePointCount(0, story.tags.length))
        assertNotNull(story.after["readings"])
        assertEquals(12, story.note.size)
        assertEquals(setOf("clear", "fork", "found", "over", "real", "sofar", "tree", "walks"), story.ui.keys)
        assertEquals(setOf("gauge", "leaf", "halt", "halt-2"), story.songs.keys)
        assertEquals(200, story.songs["gauge"]?.seconds)
    }

    @Test fun theRoadAndTreeComeFromIt() {
        assertEquals(7, story.road.WRITTEN)
        assertEquals(52, story.road.DEPTH)
        assertEquals(36, story.road.KINDS.size)
        assertTrue(story.road.KINDS.all { it.xm == 'f' || it.xm == 'r' })
        assertNull(story.road.fork("abab"))             // a written fork
        assertNotNull(story.road.fork("abababa"))       // the first fork of the road
        assertNull(story.road.fork("a".repeat(52)))     // past the far end
        // the road's words reach a fork with their blanks filled
        val f = story.road.fork("abababab")!!
        for (s in listOf(f.t, f.a, f.b)) assertFalse(s.contains("{n}") || s.contains("{m}") || s.contains("{side}"))
    }

    @Test fun everyWrittenForkHasItsAnswers() {
        for ((name, f) in story.nodes) {
            assertTrue(name.length < 7, name)
            assertFalse(f.a.isEmpty() || f.b.isEmpty(), name)
        }
    }

    @Test fun runsOfEveryKind() {
        val kinds = (story.note.flatten() + story.how).map { it.kind }.toSet()
        assertTrue(setOf("t", "link", "em", "fig", "sup", "live").containsAll(kinds))
        assertTrue(kinds.contains("link"))
        assertTrue(kinds.contains("fig"))
        assertFails { LinesStory.runs(LinesJSON.Arr(listOf(LinesJSON.Obj(listOf("nope" to LinesJSON.Str("x")))))) }
    }

    @Test fun anUnfinishedFileIsRefused() {
        assertFails { LinesStory.fromText("{\"fable\": []}") }
        assertFails { LinesStory.fromText("not json") }
    }

    // The Swift file's last case, the JSON reader keeping numbers exact, is the same as LinesJsTest's
    // theJSONReaderKeepsNumbersExact (which checks one thing more), so it is not written again here.
}
