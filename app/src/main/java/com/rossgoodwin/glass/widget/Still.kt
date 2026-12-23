package com.rossgoodwin.glass.widget

import com.rossgoodwin.glass.astrology.AstrologyBook
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.GlassView
import com.rossgoodwin.glass.sky.Buttons
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.Readings
import com.rossgoodwin.glass.sky.Scene
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.max
import kotlin.math.min

/*
 * What the glass outside the app draws from: the widget's still, the screensaver and the live wallpaper all read the
 * place and the rune here, the same way, from the app's own book.
 *
 * None of the three makes a call of its own. Their instruments show the readings the app last took, handed over by
 * `readings` and kept in memory only, so with the app not running each place on the ring stands empty. A reading ages
 * on the glass by the one rule (Instruments: dots after half an hour, gone after two).
 */
object Still {
    const val MAX_PX = 400   // a bitmap crosses to the launcher in one call of a megabyte at most: 400 square is 640 KB
    const val BIG_PX = 800   // a large widget on a tablet, handed over as shared memory where Android can (GlassWidgetProvider)
    private val main = Handler(Looper.getMainLooper())
    private val hearers = CopyOnWriteArrayList<(Readings) -> Unit>()

    /** The readings the app last took, or null. In memory only. */
    @Volatile var last: Readings? = null
        private set

    /** From the app, each time its instruments get new readings: the wallpaper and the screensaver take them, and the
     *  widget draws again. From any thread. */
    fun readings(c: Context, r: Readings) {
        last = r
        val app = c.applicationContext
        main.post { for (h in hearers) h(r); GlassWidgetProvider.refresh(app) }
    }
    fun hear(h: (Readings) -> Unit) { hearers.addIfAbsent(h) }
    fun unhear(h: (Readings) -> Unit) { hearers.remove(h) }

    /** The records a glass outside the app draws from. A change to any other key changes nothing it shows. */
    fun shows(key: String?): Boolean = key == null || key == Book.PLACE || key == Book.SEED || key == Book.RUNES || key == Book.MODE || key == Book.SKY || key == Book.ASTROLOGY

    /** A scene as these three keep it: all eight places standing, and none of the app's buttons. */
    fun scene(calm: Boolean): Scene {
        val sc = Scene(null, null)
        sc.instruments.whole = true
        sc.glass.calm = calm; sc.cal.calm = calm; sc.instruments.calm = calm
        for (id in arrayOf(Buttons.MIRROR, Buttons.AR, Buttons.MUSIC, Buttons.RECENTER)) sc.buttons[id].shown = false
        return sc
    }

    /** The place and the rune, from the book. True if the rune changed. */
    fun read(sc: Scene, book: Book, now: Long): Boolean {
        val p = book.place(); sc.place(p?.first, p?.second, now)
        AstrologyBook.hand(sc, book)   // the zodiac, by Astrology's own switch, as the app's glass draws it
        return sc.records({ k -> book.json(k) }, book.seed(), null, null, now)
    }

    /** With no sensor to lean it: held upright, north at the top. */
    fun upright(sc: Scene) { sc.glass.tilt(90.0); sc.glass.settle() }

    /** Whether Android's "Remove animations" is on. */
    fun calm(c: Context): Boolean = try {
        android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (e: Exception) { false }

    /**
     * The widget's still: the glass as it stands at `now`, side by side pixels, cut to a circle. Held upright with
     * north at the top, since a home screen gives a widget no sensors. Everything takes its figures at once, and the
     * labels stay down. Draws on the caller's thread, which must be the main one (the glass's paints are shared).
     */
    fun bitmap(c: Context, side0: Int, dens: Float, now: Long, cap: Int = MAX_PX): Bitmap {
        val side = max(1, min(min(cap, BIG_PX), side0))
        GlassView.fonts(c)
        val sc = scene(true)
        val dm = c.resources.displayMetrics   // the glass's own pixel on this screen, so the wind's arrow shrinks with the still
        sc.instruments.held = 1000.0 * dm.density / max(1, min(dm.widthPixels, dm.heightPixels))
        read(sc, Book.of(c), now)
        upright(sc)
        last?.let { sc.readings(it, now) }
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.clipPath(Path().apply { addCircle(side / 2f, side / 2f, side / 2f, Path.Direction.CW) })
        Picture.draw(cv, side, side, Picture.Frame(now, dens, null, sc))
        return bmp
    }
}
