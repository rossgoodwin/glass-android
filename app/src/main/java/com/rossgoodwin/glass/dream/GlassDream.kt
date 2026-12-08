package com.rossgoodwin.glass.dream

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.dreams.DreamService
import android.view.View
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.GlassView
import com.rossgoodwin.glass.core.dream.Drift
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.Readings
import com.rossgoodwin.glass.sky.Scene
import com.rossgoodwin.glass.widget.Still

/*
 * The glass as Android's screensaver, shown while the phone charges or sits in a dock: the whole screen, dimmed, and
 * nothing to press (any touch ends it, as with every screensaver).
 *
 * A docked phone stands still for hours, so this glass reads no sensors: it is held upright with north at the top, as
 * the widget's is. It draws one frame each half minute, in which the sky moves about half a pixel, and one more when
 * the place, the rune or the app's readings change. Each frame the whole picture stands a pixel or so further along a
 * slow path round the middle (Drift), so nothing rests on the same pixels all night. It makes no call of its own.
 */
class GlassDream : DreamService() {
    private var glass: DreamGlass? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false; isFullscreen = true; isScreenBright = false
        val g = DreamGlass(this, Book.of(this)); glass = g
        setContentView(g)
    }
    override fun onDreamingStarted() { super.onDreamingStarted(); glass?.start() }
    override fun onDreamingStopped() { glass?.stop(); super.onDreamingStopped() }
    override fun onDetachedFromWindow() { glass?.stop(); glass = null; super.onDetachedFromWindow() }
}

/** The screensaver's own host for the glass. GlassView is the app's: it reads the sensors and answers touches, and a
 *  screensaver does neither. */
@SuppressLint("ViewConstructor")
internal class DreamGlass(c: Context, private val book: Book) : View(c), SharedPreferences.OnSharedPreferenceChangeListener {
    private val scene: Scene = Still.scene(true)   // everything takes its figures at once: no frame is spent on a fade
    private val main = Handler(Looper.getMainLooper())
    private var running = false
    private var began = 0L
    private val heard: (Readings) -> Unit = { r -> scene.readings(r, System.currentTimeMillis()); invalidate() }
    private val step = object : Runnable {
        override fun run() { if (!running) return; invalidate(); main.postDelayed(this, Drift.wait(System.currentTimeMillis())) }
    }

    init { GlassView.fonts(c); Still.upright(scene); read() }

    private fun read() { Still.read(scene, book, System.currentTimeMillis()); invalidate() }

    fun start() {
        if (running) return
        running = true; began = SystemClock.elapsedRealtime()
        book.prefs.registerOnSharedPreferenceChangeListener(this); Still.hear(heard)
        read(); Still.last?.let { scene.readings(it, System.currentTimeMillis()) }
        main.postDelayed(step, Drift.wait(System.currentTimeMillis()))
    }
    fun stop() {
        if (!running) return
        running = false; main.removeCallbacks(step)
        book.prefs.unregisterOnSharedPreferenceChangeListener(this); Still.unhear(heard)
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) { if (Still.shows(key)) read() }

    override fun onDraw(c: Canvas) {
        if (width == 0 || height == 0) return
        val now = System.currentTimeMillis(); val dens = resources.displayMetrics.density
        val d = Drift.at(if (running) SystemClock.elapsedRealtime() - began else 0L, dens)
        c.save(); c.translate(d[0].toFloat(), d[1].toFloat())   // the ground still reaches every edge: the picture fills the whole canvas with it first
        try { Picture.draw(c, width, height, Picture.Frame(now, dens, null, scene)) } finally { c.restore() }
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { scene.labels.placed = false; invalidate() }
}
