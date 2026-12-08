package com.rossgoodwin.glass.look

import android.content.SharedPreferences
import android.os.SystemClock
import android.view.Choreographer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.look.Mode
import com.rossgoodwin.glass.core.look.ModeFade
import com.rossgoodwin.glass.sky.Picture

/*
 * Darkly or Brightly, for the app: the mode as the book keeps it (one word under Book.MODE, Darkly when nothing is
 * kept), and the glass easing from one look into the other over a second, every color together.
 *
 * Whatever turns the mode writes the word (turn, set, the Quick Settings tile, the declaration's delete); Look hears
 * the book change and eases the glass there. While it eases it sets the picture's palette before each frame and asks
 * its listener to redraw; settled, it does nothing at all.
 *
 *   val look = Look(book); look.onRedraw = { glass.invalidate() }
 *   onResume: look.start()    onPause: look.stop()
 *   GlassTheme(brightly = look.brightly) { ... }
 */
class Look(private val book: Book, private val clock: () -> Long = SystemClock::uptimeMillis) : SharedPreferences.OnSharedPreferenceChangeListener {
    /** The mode kept now. */
    var mode: Mode = read(book); private set
    /** Whether the chrome is Brightly's (for GlassTheme): it turns with the mode, at once. Compose reads it as state. */
    var brightly: Boolean by mutableStateOf(mode == Mode.BRIGHTLY); private set
    /** Animations are removed on this phone: the look turns at once. */
    var calm = false
    /** Called on the main thread whenever the glass should draw again for the look. */
    var onRedraw: (() -> Unit)? = null

    private var fade = ModeFade(mode)
    private var started = false
    private var framing = false

    /** Brightly's share on the glass now, 0 to 1. */
    val amount: Double get() = fade.bright(clock())
    /** Whether the look is still easing. */
    val moving: Boolean get() = !fade.done(clock())

    init { apply() }

    /** Begin following the book. The mode as kept shows at once, with no fade (the glass's first appearance). */
    fun start() {
        if (started) return
        started = true
        book.prefs.registerOnSharedPreferenceChangeListener(this)
        val m = read(book)
        if (m != mode || moving) { mode = m; brightly = m == Mode.BRIGHTLY; fade = ModeFade(m) }
        apply(); onRedraw?.invoke()
    }

    fun stop() {
        if (!started) return
        started = false
        book.prefs.unregisterOnSharedPreferenceChangeListener(this)
        if (framing) { Choreographer.getInstance().removeFrameCallback(tick); framing = false }
        if (moving) fade = ModeFade(mode)
        apply()
    }

    /** Darkly to Brightly, or back: what the tent does. */
    fun turn() = set(mode.other)

    /** Keep this mode and ease the glass to it. */
    fun set(m: Mode) { write(book, m); go(m) }

    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
        if (key == null || key == Book.MODE) go(read(book))
    }

    private fun go(m: Mode) {
        if (m == mode) return
        mode = m; brightly = m == Mode.BRIGHTLY
        fade.go(m, clock(), calm || !started)
        apply(); onRedraw?.invoke()
        frames()
    }

    private val tick = Choreographer.FrameCallback { framing = false; step() }
    private fun frames() { if (started && !framing && moving) { framing = true; Choreographer.getInstance().postFrameCallback(tick) } }

    /** One frame of the fade: the palette set, the listener told, and another frame asked for until it lands. */
    internal fun step() { apply(); onRedraw?.invoke(); frames() }

    private fun apply() { Picture.palette.brightly = amount }

    companion object {
        /** The mode the book keeps; Darkly when it keeps none. */
        fun read(book: Book): Mode = Mode.read(try { book.prefs.getString(Book.MODE, null) } catch (e: ClassCastException) { null })
        fun write(book: Book, m: Mode) { book.prefs.edit().putString(Book.MODE, m.key).apply() }
        /** The other mode, kept; for a control outside the app's screen (the tile). */
        fun flip(book: Book): Mode = read(book).other.also { write(book, it) }
    }
}
