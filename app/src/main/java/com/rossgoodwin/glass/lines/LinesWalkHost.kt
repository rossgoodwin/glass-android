package com.rossgoodwin.glass.lines

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.lines.LinesHand
import com.rossgoodwin.glass.core.lines.LinesPicture
import com.rossgoodwin.glass.core.lines.LinesPrint
import com.rossgoodwin.glass.core.lines.LinesRecord
import com.rossgoodwin.glass.core.lines.LinesShutter
import com.rossgoodwin.glass.core.lines.LinesStory
import com.rossgoodwin.glass.core.lines.LinesWalk
import com.rossgoodwin.glass.listen.Listen
import kotlin.math.ceil
import kotlin.math.max

/*
 * One walk on the old road, as Lines' screen holds it: core's LinesWalk (the page's choose, again, over and clear,
 * and its record, kept through LinesBook), the print (LinesPrint) and its picture (LinesPicture), the tree's clock
 * and the hand on it (LinesHand). The print runs on the page's clock: its frame is stepped by LinesPrintView each
 * frame, and its words are read from here by the screen.
 */
class LinesWalkHost private constructor(private val app: Context, private val book: Book, val story: LinesStory, pages: LinesPrint.Book, val still: Boolean) {
    val walk: LinesWalk
    val picture: LinesPicture
    val print: LinesPrint get() = walk.print
    /** The hand on the tree, and the tree's own clock (seconds). */
    val hand = LinesHand()
    var tTree = System.currentTimeMillis() / 1000.0
    /** The shutter's picture, made the moment the shutter fires, for "Keep the picture". */
    var shot by mutableStateOf<LinesShot?>(null); private set
    /** The flash, each time the shutter fires. */
    var flashes by mutableIntStateOf(0); private set
    /** What the last answer led to beyond the print (the note: the screen scrolls there). */
    var then by mutableStateOf(LinesPrint.Then.NONE); private set
    /** Bumped at every answer, so the screen reads the print's words again. */
    var turns by mutableIntStateOf(0); private set
    /** What the frame and the tree dance to: Listen's sound, once the screen is up. */
    var ears: LinesListen? = null; private set

    init {
        val pr = LinesPrint(pages, still) { System.currentTimeMillis().toDouble() }
        walk = LinesWalk(pr) { LinesBook.put(book, it); LinesWidgetBook.sync(app, book) }
        picture = LinesPicture(pr)
        picture.fades = !still
        walk.open(LinesBook.raw(book))
    }

    /** Listen feeds the print from now on (once). */
    fun listen(l: Listen) {
        if (ears != null) return
        ears = LinesListen(l, still) { LinesListen.bands(app, it) }.also { it.feed(print) }
    }

    val tags: String get() = story.tags
    val record: LinesRecord get() = walk.record
    val walking: Boolean get() = print.phase == LinesPrint.Phase.WALK && print.cur.length < print.DEPTH

    /** An answer: 'a' or 'b'. */
    fun choose(c: Char) {
        val t = walk.choose(c)
        then = t
        if (t == LinesPrint.Then.SHUTTER) { flashes += 1; take() }
        if (t == LinesPrint.Then.AGAIN) shot = null
        turns += 1
    }
    fun over() { walk.over(); shot = null; then = LinesPrint.Then.NONE; turns += 1 }
    fun clear() { walk.clear(); shot = null; then = LinesPrint.Then.NONE; turns += 1 }
    /** The declaration deleted the record: a fresh one, as if cut down. */
    fun forgot() { walk.open(null); shot = null; then = LinesPrint.Then.NONE; turns += 1 }

    /** The shutter: the frame as it stands, on its ground, about 1,600 pixels across (the page's take()). */
    fun take(ground: RGBA = picture.ground ?: LinesPicture.GROUND) {
        val P = print
        if (P.W <= 0) return
        val scale = max(2.0, ceil(1600 / P.W))
        val frame = picture.draw()
        val pict = LinesShutter.draw(frame, P.W, P.H, scale, P.cur, ground, picture.ink)
        shot = LinesShot.make(pict, LinesShutter.name(P.cur))
    }

    companion object {
        /** Null only when the story is missing or broken. */
        fun make(c: Context, book: Book = Book.of(c), still: Boolean): LinesWalkHost? {
            val story = LinesBook.story(c) ?: return null
            val pages = LinesBook.book(c) ?: return null
            return LinesWalkHost(c.applicationContext, book, story, pages, still)
        }
    }
}
