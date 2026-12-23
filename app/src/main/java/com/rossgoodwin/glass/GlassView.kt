package com.rossgoodwin.glass

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import com.rossgoodwin.glass.core.senses.Senses
import com.rossgoodwin.glass.instruments.InstrumentTouch
import com.rossgoodwin.glass.sky.Buttons
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.RAD
import com.rossgoodwin.glass.sky.Readings
import com.rossgoodwin.glass.sky.Scene

/*
 * The glass on the app's own screen. It draws only when something changed: a reading from the phone's sensors (the
 * balls move until they come to rest), a touch (the glyphs come up and, seven seconds on, fade), the sky's own turning
 * (a frame every five seconds), an instrument easing to a new reading. Settled, it draws nothing at all.
 *
 * The compass rules the glass: the heading is the rotation vector's, turned to true north by the World Magnetic
 * Model's declination at the place, and nothing else moves the card.
 */
@SuppressLint("ViewConstructor")
class GlassView(c: Context, private val book: Book) : View(c), Motion.Sink {
    val scene = Scene(null, null)
    private val main = Handler(Looper.getMainLooper())
    private val motion = Motion(c) { display }
    private var shown = false
    private var framing = false
    private var lastFrame = 0L
    private var absSeen = false

    /** The apple at the middle of the glass: how many bites are gone, or null for no apple yet. */
    var apple: Int? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    private val fruit = com.rossgoodwin.glass.apple.GlassFruit()

    /** Something outside the scene still wants frames (the look easing, the crease moving). */
    var moving: (() -> Boolean)? = null
    /** A tap at the middle, on the rune. */
    var onRune: (() -> Unit)? = null
    /** A tap on an instrument that has a card of its own, by its id ("tide", "tone", ...). */
    var onInstrument: ((String) -> Unit)? = null
    /** The pass's clock under the rune (PassClockHost hands it what the store holds). */
    val pass = com.rossgoodwin.glass.fares.PassClockDrawer(this, scene)
    /** What the device reports (SensesBook): which rotation vector the attitude is asked against, and whether anything leans or turns the glass. */
    private val senses = com.rossgoodwin.glass.senses.SensesBook.report(c)

    /** A double tap that missed every button, for the app's chrome. */
    var onDoubleTap: (() -> Unit)? = null
    /** Any touch, so the chrome can come up with the glyphs. */
    var onTouch: (() -> Unit)? = null

    init {
        fonts(c)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO   // the drawing is hidden; the instruments speak through their own elements
        scene.instruments.whole = true
        scene.glass.calm = try { android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f } catch (e: Exception) { false }
        scene.cal.calm = scene.glass.calm; scene.instruments.calm = scene.glass.calm
        scene.buttons[Buttons.MIRROR].shown = false; scene.buttons[Buttons.AR].shown = false; scene.buttons[Buttons.MUSIC].shown = false; scene.buttons[Buttons.RECENTER].shown = false
        read()
    }

    /** The place and the rune, from the book. */
    fun read() {
        val now = System.currentTimeMillis()
        val p = book.place(); scene.place(p?.first, p?.second, now)
        com.rossgoodwin.glass.astrology.AstrologyBook.hand(scene, book)   // the zodiac, by Astrology's own switch at any sky
        if (scene.records({ k -> book.json(k) }, book.seed(), null, null, now)) frames() else invalidate()
    }

    fun readings(r: Readings) { scene.readings(r, System.currentTimeMillis()); frames() }

    fun resume() {
        shown = true
        // no compass reports: the attitude against an arbitrary heading, and north stays at the top (core's Senses)
        motion.frame = Senses.frame(senses); motion.leans = Senses.leans(senses)
        motion.start(this)
        if (!Senses.leans(senses) || !motion.tilts) { scene.glass.tilt(90.0); scene.glass.settle() }
        if (scene.glass.aim == null && (Senses.heading(senses) == Senses.Heading.northUp || !motion.compass)) scene.glass.aim = 0.0
        scene.extra?.shown(true)
        frames(); skyLater()
    }
    fun pause() { scene.extra?.shown(false); shown = false; motion.stop(); stopFrames(); main.removeCallbacksAndMessages(null) }

    // ---------------------------------------------------------------- the phone's readings
    override fun sensed(screen: Int, abs: DoubleArray?, rel: DoubleArray?, lin: FloatArray?, gyro: DoubleArray?) {
        val G = scene.glass; val now = SystemClock.uptimeMillis()
        if (abs != null) {
            absSeen = true
            val p = G.pose(abs[0], abs[1], abs[2], screen)
            G.lean(p[1], p[2], now); if (kotlin.math.abs(p[3]) > 0.25) G.uzs = if (p[3] > 0) 1.0 else -1.0
            if (!p[0].isNaN()) G.heading(p[0], now) else if (G.aim == null) G.aim = 0.0
            scene.cal.pose(abs[0], abs[1], abs[2], now)
        } else if (rel != null && !absSeen) {
            val p = G.pose(0.0, rel[1], rel[2], screen)
            G.lean(p[1], p[2], now); if (kotlin.math.abs(p[3]) > 0.25) G.uzs = if (p[3] > 0) 1.0 else -1.0
            if (G.aim == null) G.aim = 0.0
        }
        if (lin != null) {
            val u = screen * RAD; val cu = kotlin.math.cos(u); val su = kotlin.math.sin(u)
            G.shake(lin[0] * cu - lin[1] * su, lin[0] * su + lin[1] * cu)
        }
        scene.extra?.sensed(lin, gyro)
        scene.cal.gyro(gyro, now, System.currentTimeMillis())
        frames()
    }

    // ---------------------------------------------------------------- touches: a name shows, nothing in the sky moves
    private var downAt = 0L; private var lastTap = 0L
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val now = System.currentTimeMillis()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { downAt = now; onTouch?.invoke() }
                scene.touched(now); point(e.x, e.y); frames(); fadeLater()
            }
            MotionEvent.ACTION_UP -> if (now - downAt < 300) {
                val s = kotlin.math.min(width, height) / 1000.0
                // the pass's clock first: its frame reaches down from under the rune, and a tap there is never the rune's
                if (pass.tap(e.x, e.y, now)) { frames(); fadeLater() }
                else if (kotlin.math.hypot(e.x - width / 2.0, e.y - height / 2.0) < 60 * s) onRune?.invoke()
                else {
                    InstrumentTouch.at(this, e.x, e.y)?.let { onInstrument?.invoke(it) }
                    if (now - lastTap < 350) { lastTap = 0; onDoubleTap?.invoke() } else lastTap = now
                }
            }
        }
        return true
    }
    private fun point(x: Float, y: Float) {
        if (width == 0 || height == 0) return
        val s = kotlin.math.min(width, height) / 1000.0; val dens = resources.displayMetrics.density
        val ux = (x - (width - 1000 * s) / 2) / s; val uy = (y - (height - 1000 * s) / 2) / s
        if (scene.bodyName(ux, uy, s / dens, System.currentTimeMillis())) { main.removeCallbacks(again); main.postDelayed(again, Scene.NAME_MS + 16) }
    }
    private val again = Runnable { frames() }
    private fun fadeLater() { main.removeCallbacks(again2); val wait = scene.labHideAt() - System.currentTimeMillis(); if (wait > 0) main.postDelayed(again2, wait + 16) }
    private val again2 = Runnable { frames() }

    // ---------------------------------------------------------------- frames
    private val tick = Choreographer.FrameCallback { t -> frame(t) }
    fun frames() { if (!shown || framing) return; framing = true; Choreographer.getInstance().postFrameCallback(tick) }
    private fun stopFrames() { if (framing) Choreographer.getInstance().removeFrameCallback(tick); framing = false; lastFrame = 0L }

    private fun frame(tNanos: Long) {
        framing = false
        if (!shown) return
        val dt = if (lastFrame == 0L) 0.0 else kotlin.math.min(0.1, (tNanos - lastFrame) / 1e9)
        lastFrame = tNanos; scene.vsync = tNanos
        val rest = scene.glass.step(dt)
        invalidate()
        val now = System.currentTimeMillis()
        if (!rest || scene.labMoving(now) || scene.farMoving(now) || scene.zodiac.moving(now) || scene.buttons.moving(now) || scene.extra?.moving(now) == true || scene.extra?.fading(now) == true || moving?.invoke() == true) { framing = true; Choreographer.getInstance().postFrameCallback(tick) }
        else {
            lastFrame = 0L
            if (scene.cal.moving(now) || scene.you.moving(now) || scene.clock.moving(now, scene.labShowing(now)) || scene.instruments.moving(now) || scene.zodiac.fading(now) || scene.looping(true)) { main.removeCallbacks(slow); main.postDelayed(slow, SLOW_MS) }
        }
    }
    private val slow = Runnable { frames() }
    private fun skyLater() { main.removeCallbacks(skyStep); if (shown) main.postDelayed(skyStep, SKY_MS) }
    private val skyStep = Runnable { if (shown) { if (apple != null) apple = com.rossgoodwin.glass.apple.AppleBook.opened(book); frames(); skyLater() } }

    override fun onDraw(c: Canvas) {
        if (width == 0 || height == 0) return
        val now = System.currentTimeMillis()
        scene.loop(now, scene.looping(shown))
        Picture.draw(c, width, height, Picture.Frame(now, resources.displayMetrics.density, null, scene))
        apple?.let { fruit.draw(c, width, height, resources.displayMetrics.density, it, scene) }
        // the pass's line stands in a row of its own under the time aloft: the clock's box grows by it, so nothing is lettered over it
        val under = pass.under()
        if (scene.clock.under != under) { scene.clock.under = under; scene.labels.placed = false; invalidate() }
        pass.draw(c, now, apple != null)
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { scene.labels.placed = false; frames() }

    companion object {
        const val SKY_MS = 5000L; const val SLOW_MS = 100L
        /** DM Mono and Sofia Sans Extra Condensed, carried in the app with their licences. */
        fun fonts(c: Context) {
            if (Picture.mono != Typeface.MONOSPACE) return
            try { Picture.mono = Typeface.createFromAsset(c.assets, Picture.MONO_ASSET) } catch (e: RuntimeException) { Log.w("Glass", "no DM Mono", e) }
            try { Picture.cond = Typeface.createFromAsset(c.assets, Picture.COND_ASSET) } catch (e: RuntimeException) { Log.w("Glass", "no Sofia", e) }
            try { Picture.cond300 = Typeface.createFromAsset(c.assets, Picture.COND300_ASSET) } catch (e: RuntimeException) { Log.w("Glass", "no Sofia at 300", e) }
        }
    }
}
