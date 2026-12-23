package com.rossgoodwin.glass.lines

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.BuildConfig
import com.rossgoodwin.glass.core.lines.LinesIcons
import com.rossgoodwin.glass.core.lines.LinesOpening
import com.rossgoodwin.glass.core.lines.LinesPrint
import com.rossgoodwin.glass.core.lines.LinesStory
import com.rossgoodwin.glass.core.lines.WidgetLines
import com.rossgoodwin.glass.core.runes.RuneKept
import com.rossgoodwin.glass.runes.RuneKeys

/*
 * Lines on the phone: its records, the story it carries, and when it first comes up.
 *
 *   lines.met      whether Lines has come up (LinesOpening's `met`): the declaration's `linesMet` row
 *   lines.record   the walks, in the page's own shape (LinesRecord's JSON): the `lines` row
 *   widget.lines   the copy of the walks the Tree widget draws from (WidgetLines' JSON): the `linesWidget` row
 *
 * All three live in the app's one book of preferences.
 *
 * The story is kept outside this repository. A build made with the author's files carries it in its assets
 * (lines/story.json, and beside it lines/words.json, the words that pick the frame's pictures), read once. A build made
 * without them has no Lines: `story` answers null, and the gate below never comes up, shows no door and opens nothing.
 *
 * The opening: Lines comes up at the open after the first one in which the user typed on the rune keyboard, never in
 * the same sitting, and at that open it comes first: every other first-time card waits (`holding`). The kept box is
 * read as the open begins, before anything is typed.
 */
object LinesBook {
    const val MET = Book.LINES_MET
    const val RECORD = Book.LINES_RECORD
    const val WIDGET = Book.WIDGET_LINES
    const val STORY_ASSET = "lines/story.json"
    const val WORDS_ASSET = "lines/words.json"

    fun met(book: Book): Boolean = try { book.prefs.getBoolean(MET, false) } catch (e: ClassCastException) { false }
    fun meet(book: Book) { book.prefs.edit().putBoolean(MET, true).apply() }

    fun raw(book: Book): String? = try { book.prefs.getString(RECORD, null) } catch (e: ClassCastException) { null }
    fun put(book: Book, json: String) { book.prefs.edit().putString(RECORD, json).apply() }

    @Volatile private var read = false
    private var kept: LinesStory? = null
    private var keptBook: LinesPrint.Book? = null

    /** The story, from the app's assets: null if it or its word rules are missing or broken, when Lines doesn't come at all. */
    fun story(c: Context): LinesStory? {
        if (!read) synchronized(this) {
            if (!read) {
                val assets = c.applicationContext.assets
                kept = try {
                    LinesIcons.words(assets.open(WORDS_ASSET).use { it.readBytes().toString(Charsets.UTF_8) })
                    LinesStory.fromText(assets.open(STORY_ASSET).use { it.readBytes().toString(Charsets.UTF_8) })
                } catch (e: Exception) { null }
                keptBook = kept?.let { LinesPrint.Book(it) }
                read = true
            }
        }
        return kept
    }
    fun book(c: Context): LinesPrint.Book? { story(c); return keptBook }
    /** Whether this build carries Lines at all. */
    fun here(c: Context): Boolean = story(c) != null
}

/*
 * The copy of the walks the Tree widget draws from: the ways walked and the walk in progress, as JSON under
 * `widget.lines`. Covered until found: nothing is written until Lines has come up on the phone (WidgetLines.from),
 * and the copy goes again if the declaration takes Lines' card back, so the widget never shows Lines early.
 *
 * When: at every open of the glass, when Lines comes up, and whenever Lines writes its record; written only if it
 * changed, and each change draws the widget again. The declaration's delete takes it at once; the widget goes empty
 * until the glass next opens.
 */
object LinesWidgetBook {
    /** Told after the copy changes: the widget's provider sets it to its own refresh. */
    @Volatile var onChanged: ((Context) -> Unit)? = null

    fun copy(book: Book): WidgetLines? = WidgetLines.read(try { book.prefs.getString(LinesBook.WIDGET, null) } catch (e: ClassCastException) { null })

    fun sync(c: Context, book: Book = Book.of(c), reload: Boolean = true) {
        val want = LinesBook.story(c)?.let { WidgetLines.from(LinesBook.met(book), LinesBook.raw(book), it.tree) }
        if (want == copy(book)) return
        if (want != null) book.prefs.edit().putString(LinesBook.WIDGET, want.json).apply()
        else book.prefs.edit().remove(LinesBook.WIDGET).apply()
        if (reload) onChanged?.invoke(c.applicationContext)
    }

    /** The declaration's delete: gone now, and the widget draws nothing. */
    fun forget(c: Context, book: Book = Book.of(c), reload: Boolean = true) {
        book.prefs.edit().remove(LinesBook.WIDGET).apply()
        if (reload) onChanged?.invoke(c.applicationContext)
    }
}

/*
 * Lines' state on the glass: whether it has come up, whether its card is due at this open, and whether its screen is
 * up. The glass's other first-time cards ask `holding` and wait while it's true. Read by Compose as state; everything
 * here runs on the main thread.
 */
class LinesGate(
    c: Context,
    private val book: Book = Book.of(c),
    /** Whether this build carries the story. Where it doesn't, Lines is not here: nothing below ever turns true. */
    val here: Boolean = LinesBook.here(c),
    private val box: () -> RuneKept = { RuneKeys.of(c).keyboard.kept },
) {
    private val app = c.applicationContext

    /** Lines has come up on this phone (and this build carries it): its door stands on the glass. */
    var met by mutableStateOf(here && LinesBook.met(book)); private set
    /** Lines comes up at this open: its card rises once the glass is clear, and nothing else first-time comes first. */
    var due by mutableStateOf(false); private set
    var card by mutableStateOf(false); private set
    /** Lines' screen is up. */
    var open by mutableStateOf(false); private set
    /** Lines came up at this open (its card rose, or is due): the open belongs to Lines. */
    var thisOpen by mutableStateOf(false); private set
    /** A rune has been kept and Lines hasn't come up: until it does, at the next open, nothing else first-time rises. */
    var waiting by mutableStateOf(false); private set

    /** Every other first-time card waits while this is true. */
    val holding: Boolean get() = due || card || thisOpen || open || waiting

    /** The kept box changed (or was read at an open). */
    fun kept(k: RuneKept = box()) { waiting = here && LinesOpening.holds(k, met) }

    /** An open begins: the kept box as it stands now, before anything is typed this sitting. */
    fun opened() {
        met = here && LinesBook.met(book)
        thisOpen = false
        LinesWidgetBook.sync(app, book)
        if (!here) return
        val k = box()
        if (LinesOpening.comesUp(k, met)) { due = true; thisOpen = true }
        kept(k)
    }

    /** The glass is clear (the rune met, the keyboard down, no card up): the card rises. */
    fun rise() { if (here && due && !card) card = true }

    /** The card closed, by either button: Lines has come up, and its door stands on the glass from now on. */
    fun close(open: Boolean) {
        if (!here) return
        LinesBook.meet(book)
        met = true; due = false; card = false; waiting = false
        LinesWidgetBook.sync(app, book)
        if (open) show()
    }

    /** The door pressed: the screen comes up. */
    fun show() { if (here) open = true }

    private var made: LinesWalkHost? = null
    /** The walk on the screen, made once when the screen comes up and kept while it's up. */
    fun walk(still: Boolean): LinesWalkHost? {
        if (made == null && here) made = LinesWalkHost.make(app, book, still)
        return made
    }

    /** The screen closed: the next time it comes up, the walk is read again from the record. */
    fun shut() { open = false; made = null }

    /** The Tree widget was tapped: Lines opens, if it has come up. A tap before then opens Glass and nothing more. */
    fun tapped() { if (here && LinesBook.met(book) && !card) { met = true; open = true } }

    /**
     * A debug build's launch extras: `--ez lines.door true` met at launch (the door up, no card); `--ez lines.come
     * true` the card due at this open whatever the records hold.
     */
    fun debug(intent: Intent?, debug: Boolean = BuildConfig.DEBUG) {
        if (!debug || intent == null || !here) return
        if (intent.getBooleanExtra("lines.door", false)) { LinesBook.meet(book); met = true; due = false; thisOpen = false; waiting = false; LinesWidgetBook.sync(app, book) }
        if (intent.getBooleanExtra("lines.come", false)) { due = true; thisOpen = true }
    }

    /** The declaration deleted these rows (by id: "linesMet", "lines", "linesWidget"). */
    fun forgot(ids: Set<String>) {
        if ("linesMet" in ids) { met = false; due = false; card = false; kept() }
        if ("lines" in ids) { made?.forgot(); if (!open) made = null }
        if ("linesWidget" in ids) LinesWidgetBook.onChanged?.invoke(app)
        else if ("linesMet" in ids || "lines" in ids) LinesWidgetBook.sync(app, book)
    }
}
