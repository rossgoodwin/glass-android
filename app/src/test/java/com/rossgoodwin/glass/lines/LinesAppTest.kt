package com.rossgoodwin.glass.lines

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.lines.LinesIcons
import com.rossgoodwin.glass.core.lines.LinesNote
import com.rossgoodwin.glass.core.lines.LinesPicture
import com.rossgoodwin.glass.core.lines.LinesPrint
import com.rossgoodwin.glass.core.lines.LinesRecord
import com.rossgoodwin.glass.core.lines.LinesShutter
import com.rossgoodwin.glass.core.lines.LinesStory
import com.rossgoodwin.glass.core.lines.LinesWidgetTree
import com.rossgoodwin.glass.core.lines.WidgetLines
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneKept
import com.rossgoodwin.glass.core.runes.RuneRandom
import com.rossgoodwin.glass.core.runes.RuneSelf
import com.rossgoodwin.glass.listen.SongPlayer
import com.rossgoodwin.glass.widget.LinesTreeWidget
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/*
 * Lines on the phone: the story the app carries, its records in the app's book, when it first comes up, the copy its
 * widget draws from, the pieces' figures it dances to, and the shutter's picture as the share sheet gets it. Pictures
 * are drawn by Android's own graphics code on the build machine.
 *
 * The story is kept outside this repository (see LinesBook). Where the author's files are in the checkout's private/
 * folder, the app under test carries it and everything here runs. Where they aren't, the tests that need the story
 * are skipped (`story()`), and the ones that hold a build without Lines to showing none of it run either way.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LinesAppTest {
    private val c: Context get() = RuntimeEnvironment.getApplication()
    private val book: Book get() = Book.of(c)
    private val keys: Set<String> get() = book.prefs.all.keys.filter { it.startsWith("lines.") || it == LinesBook.WIDGET }.toSet()

    @Before fun fresh() { book.prefs.edit().clear().commit() }

    private fun walked(paths: List<String>, cur: String): LinesRecord {
        val r = LinesRecord(paths, cur, 2.0, 1_796_000_000_000.0)
        LinesBook.put(book, r.store())
        return r
    }
    /** The story this build carries; the test is skipped where it carries none. */
    private fun story(): LinesStory {
        val s = LinesBook.story(c)
        assumeTrue("skipped: this checkout has no private/assets/lines (the author's files, kept outside the repository), so the app carries no story", s != null)
        return s!!
    }
    private fun aRune(): RuneKept = RuneKept().push(Rune.generate(RuneSelf.baseSettings, RuneRandom(7)))

    // ---------------------------------------------------------------- the story

    @Test fun theStoryInTheAppIsTheOneTheTwinsHold() {
        val story = story()
        for (name in listOf("story.json", "words.json")) {
            val asset = File("../private/assets/lines/$name"); val twin = File("../private/test-resources/twins/lines/$name")
            assertTrue(name, asset.exists() && twin.exists())
            assertArrayEquals("the app carries the same $name, byte for byte", twin.readBytes(), asset.readBytes())
        }
        assertTrue(story.fable.isNotEmpty())
        assertNotNull(LinesBook.book(c))
        assertTrue("the word rules read", LinesIcons.WORDS.isNotEmpty())
        assertTrue(LinesGate(c, book).here)
    }

    /** The story never comes into the repository: the app's own assets hold the pieces' figures for Lines and no more. */
    @Test fun theRepositorysOwnAssetsHoldNoStory() {
        assertEquals(listOf("bands"), File("src/main/assets/lines").list()!!.toList())
        assertFalse(File("../core/src/test/resources/twins/lines/story.json").exists())
    }

    /** A build without the story has no Lines: no card, no door, no screen, and no other card kept waiting for it. */
    @Test fun withoutTheStoryThereIsNoLines() {
        var kept = RuneKept()
        val gate = LinesGate(c, book, here = false) { kept }
        gate.opened()
        kept = aRune(); gate.kept()
        assertFalse("nothing waits for a gate that isn't here", gate.holding)
        gate.opened(); gate.rise()
        assertFalse(gate.due); assertFalse(gate.card); assertFalse(gate.holding)
        gate.close(open = true); gate.show()
        assertFalse(gate.open); assertFalse(gate.met); assertFalse(LinesBook.met(book))
        LinesBook.meet(book)                                 // a record a build with Lines left behind
        val later = LinesGate(c, book, here = false) { kept }
        later.opened(); later.tapped()
        assertFalse("no door", later.met); assertFalse(later.open); assertNull(later.walk(still = true))
    }

    @Test fun everyNoteTheAppTellsItselfHasItsWordsAndItsFigures() {
        val story = story()
        for (i in story.note.indices) {
            val id = LinesScreenRules.ownNote(i)
            assertEquals("paragraph $i", i in LinesScreenRules.ownNotes, id != null)
            if (id == null) continue
            val words = c.getString(id)
            assertTrue(words.isNotEmpty())
            for (f in LinesNote.figures(words)) assertNotNull("lines_note_p$i names the figure {$f}, which the story doesn't have", LinesNote.figure(f, story))
        }
        assertTrue(LinesScreenRules.ownNotes.all { it < story.note.size })
    }

    @Test fun nothingInLinesOpensAWebPage() {
        val dir = File("src/main/java/com/rossgoodwin/glass/lines")
        val files = dir.listFiles()!!.filter { it.extension == "kt" }
        assertTrue(files.size >= 6)
        for (f in files) {
            val text = f.readText()
            for (word in listOf("ACTION_VIEW", "Uri.parse", "openUri", "LocalUriHandler", "WebView", "http:", "https:"))
                assertFalse("${f.name} names $word", text.contains(word))
        }
    }

    // ---------------------------------------------------------------- the records

    @Test fun theRecordsKeepUnderTheirOwnKeys() {
        assertFalse(LinesBook.met(book)); assertNull(LinesBook.raw(book))
        LinesBook.meet(book)
        val json = LinesRecord(cur = "ab", t0 = 1_796_000_000_000.0).json
        LinesBook.put(book, json)
        assertTrue(LinesBook.met(book)); assertEquals(json, LinesBook.raw(book))
        assertEquals(setOf(LinesBook.MET, LinesBook.RECORD), book.prefs.all.keys)
    }

    // ---------------------------------------------------------------- the opening

    @Test fun linesComesUpAtTheOpenAfterTheFirstRuneAndNeverInTheSameSitting() {
        var kept = RuneKept()
        story()
        val gate = LinesGate(c, book) { kept }
        gate.opened()
        assertFalse(gate.due); assertFalse(gate.holding); assertFalse(gate.met)
        kept = aRune(); gate.kept()                      // the first rune typed, this sitting
        assertFalse("never in the same sitting", gate.due)
        assertTrue("the other first-time cards wait from now", gate.holding)
        gate.rise(); assertFalse(gate.card)
        gate.opened()                                    // the next open
        assertTrue(gate.due); assertTrue(gate.thisOpen); assertTrue(gate.holding)
        gate.rise(); assertTrue(gate.card)
        gate.close(open = false)
        assertTrue(gate.met); assertFalse(gate.card); assertFalse(gate.due); assertFalse(gate.open)
        assertTrue("the open belongs to Lines", gate.holding)
        assertTrue(LinesBook.met(book))
        gate.opened()                                    // and the open after that is anyone's
        assertFalse(gate.holding); assertFalse(gate.due)
    }

    @Test fun theCardsOpenButtonBringsTheScreenAndTheScreenKeepsOneWalk() {
        story()
        val gate = LinesGate(c, book) { aRune() }
        gate.opened(); gate.rise(); gate.close(open = true)
        assertTrue(gate.open)
        val w = gate.walk(still = true)
        assertNotNull(w); assertTrue(w === gate.walk(still = true))
        w!!.print.resize(360.0, 360.0)
        w.choose('a')
        assertEquals("a", w.record.cur)
        assertTrue("the answer is kept at once", LinesBook.raw(book)!!.contains("\"cur\":\"a\""))
        gate.shut()
        assertFalse(gate.open)
        assertEquals("the walk is read again from the record", "a", gate.walk(still = true)!!.record.cur)
    }

    @Test fun theWidgetsTapOpensLinesOnlyOnceItHasComeUp() {
        story()
        val gate = LinesGate(c, book) { RuneKept() }
        gate.opened(); gate.tapped()
        assertFalse(gate.open)
        LinesBook.meet(book); gate.tapped()
        assertTrue(gate.open)
        assertTrue(LinesWidgetTree.taps(LinesWidgetTree.url))
    }

    @Test fun theDeclarationsDeletesStartLinesOver() {
        story()
        val gate = LinesGate(c, book) { aRune() }
        gate.opened(); gate.rise(); gate.close(open = false)
        walked(listOf("abab"), "")
        LinesWidgetBook.sync(c, book, reload = false)
        book.prefs.edit().remove(LinesBook.MET).remove(LinesBook.WIDGET).commit(); gate.forgot(setOf("linesMet"))
        assertFalse(gate.met); assertTrue("a rune is kept, so Lines waits to come up again", gate.holding)
        assertNull("covered again: no copy", LinesWidgetBook.copy(book))
        gate.opened()
        assertTrue(gate.due)
    }

    // ---------------------------------------------------------------- the widget's copy

    @Test fun nothingForTheWidgetUntilLinesHasComeUp() {
        story()
        LinesWidgetBook.sync(c, book, reload = false)
        assertEquals(emptySet<String>(), keys)
        walked(listOf("abab"), "ab")                     // walks kept, Lines not met (a restored record, say)
        LinesWidgetBook.sync(c, book, reload = false)
        assertEquals("covered: no copy before Lines has come up", setOf(LinesBook.RECORD), keys)
        assertNull(LinesWidgetBook.copy(book))
    }

    @Test fun theWidgetGetsTheSameWalksBack() {
        val story = story()
        LinesBook.meet(book)
        LinesWidgetBook.sync(c, book, reload = false)
        assertEquals("come up, nothing walked: the trunk alone", WidgetLines(), LinesWidgetBook.copy(book))
        val r = walked(listOf("abab", "ba", "ab"), "abb")
        var told = 0
        val was = LinesWidgetBook.onChanged
        LinesWidgetBook.onChanged = { told++ }
        try {
            LinesWidgetBook.sync(c, book)
            LinesWidgetBook.sync(c, book)
        } finally { LinesWidgetBook.onChanged = was }
        assertEquals("the widget is told once, when the copy changed", 1, told)
        val copy = LinesWidgetBook.copy(book)!!
        assertEquals("every way the app's tree draws", r.drawn, copy.record(story.tree).drawn)
        assertEquals(r.paths, copy.paths); assertEquals(r.cur, copy.cur)
        assertEquals(setOf(LinesBook.MET, LinesBook.RECORD, LinesBook.WIDGET), keys)
        // the copy's own delete, and the walks themselves stay
        LinesWidgetBook.forget(c, book, reload = false)
        assertNull(LinesWidgetBook.copy(book)); assertNotNull(LinesBook.raw(book))
        LinesWidgetBook.sync(c, book, reload = false)    // the glass opens again
        assertEquals(r.paths, LinesWidgetBook.copy(book)!!.paths)
        // the tree cut down: the trunk alone
        book.prefs.edit().remove(LinesBook.RECORD).commit()
        LinesWidgetBook.sync(c, book, reload = false)
        assertEquals(WidgetLines(), LinesWidgetBook.copy(book))
    }

    @Test fun theWidgetsPictureIsClearWhileCoveredAndATreeAfter() {
        val story = story()
        assertNull("covered: nothing drawn", LinesTreeWidget.bitmap(null, story, 300, 300, Color.WHITE))
        fun lit(copy: WidgetLines, w: Int, h: Int): Double {
            val b = LinesTreeWidget.bitmap(copy, story, w, h, Color.WHITE)!!
            assertEquals(w, b.width); assertEquals(h, b.height)
            assertEquals("the corner clear", 0, Color.alpha(b.getPixel(0, 0)))
            var n = 0
            for (y in 0 until h) for (x in 0 until w) if (Color.alpha(b.getPixel(x, y)) > 0) n++
            return n.toDouble() / (w * h)
        }
        val sample = WidgetLines(listOf("abababababab", "babbabaabbab", "aabbaabb", "bbbaaabab"), "abba")
        val trunk = lit(WidgetLines(), 300, 300)
        val grown = lit(sample, 300, 300)
        assertTrue("the trunk drawn: $trunk", trunk > 0.002)
        assertTrue("the walks' branches drawn: $grown against $trunk", grown > trunk * 2)
        assertTrue("a tall widget", lit(sample, 220, 400) > 0.005)
        assertEquals(300 to 300, LinesTreeWidget.sides(110, 110, 2.75f).let { it.first.coerceAtMost(300) to it.second.coerceAtMost(300) })
        val (w, h) = LinesTreeWidget.sides(400, 200, 3f)
        assertEquals("never more than the launcher can be handed", LinesTreeWidget.MAX_PX, w); assertEquals(200, h)
    }

    // ---------------------------------------------------------------- the music's figures

    @Test fun everyPieceInTheAppHasItsFigures() {
        val pieces = SongPlayer.pieces(c)
        assertEquals("N. Hell's twelve pieces", 12, pieces.size)
        for (p in pieces) {
            val b = LinesListen.bands(c, p)
            assertNotNull("lines/bands/$p.bands.bin", b)
            assertTrue(b!!.ok && b.n > 100)
        }
        assertNull("a piece with no figures plays, and nothing dances", LinesListen.bands(c, "no-such-piece"))
        assertEquals("figures for the pieces in the app and no others", pieces.map { "$it.bands.bin" }.toSet(), c.assets.list(LinesListen.FOLDER)!!.toSet())
    }

    // ---------------------------------------------------------------- the shutter

    @Test fun theShutterHandsAPNGOfTheFrame() {
        story()
        val print = LinesPrint(LinesBook.book(c)!!, true) { 0.0 }
        print.start("")
        print.resize(360.0, 360.0)
        val picture = LinesPicture(print)
        val frame = picture.draw(0.0)
        val pict = LinesShutter.draw(frame, 360.0, 360.0, 2.0, "", RGBA.rgb(0x0D, 0x0C, 0x0B), picture.ink)
        val shot = LinesShot.make(pict, LinesShutter.name(""))!!
        assertArrayEquals("a PNG", byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47), shot.png.copyOfRange(0, 4))
        val img = BitmapFactory.decodeByteArray(shot.png, 0, shot.png.size)
        assertEquals(720, img.width)
        assertEquals("on its ground", Color.rgb(0x0D, 0x0C, 0x0B), img.getPixel(3, 3))
        assertTrue(shot.name.endsWith(".png"))
        // the share sheet is handed the picture to read, and nothing else
        val i = LinesShot.intent(c, shot)
        assertEquals(Intent.ACTION_SEND, i.action); assertEquals("image/png", i.type)
        assertTrue(i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val dir = File(c.cacheDir, LinesShot.DIR)
        assertEquals(listOf(shot.name), dir.list()!!.toList())
        assertArrayEquals(shot.png, File(dir, shot.name).readBytes())
        LinesShot.intent(c, LinesShot(shot.png, "lines-2.png"))
        assertEquals("one picture in the folder at a time", listOf("lines-2.png"), dir.list()!!.toList())
    }
}
