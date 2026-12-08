package com.rossgoodwin.glass.wallpaper

import android.app.Activity
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.GlassView
import com.rossgoodwin.glass.core.wallpaper.Pace
import com.rossgoodwin.glass.core.wallpaper.Pacer
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.RAD
import com.rossgoodwin.glass.sky.Readings
import com.rossgoodwin.glass.sky.Scene
import com.rossgoodwin.glass.widget.Still

/**
 * For a settings row: Android's own screen for setting Glass as the live wallpaper. The wallpaper is off until the
 * user sets it there. False if this phone has no such screen.
 */
fun openWallpaperPicker(activity: Activity): Boolean {
    val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(activity, GlassWallpaper::class.java))
    for (i in arrayOf(direct, Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))) {
        try { activity.startActivity(i); return true } catch (e: ActivityNotFoundException) { } catch (e: SecurityException) { }
    }
    return false
}

/*
 * The glass as a live wallpaper, behind the user's apps. It draws on the wallpaper's own surface with the graphics
 * card, only when something changed, and settled it draws nothing at all. When it runs is core's Pace and Pacer:
 * nothing out of view; asleep once the phone has been still for three seconds; frozen under Battery Saver or a low
 * battery; a moment of drawing as each minute turns.
 *
 * It makes no call of its own: its instruments show the readings the app last took (Still.readings), while the app
 * is in memory. The compass rules the glass here as in the app; nothing else weighs on the balls.
 */
class GlassWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = Glass()

    private inner class Glass : Engine(), SharedPreferences.OnSharedPreferenceChangeListener, Senses.Sink {
        private val c: Context = this@GlassWallpaper
        private val book = Book.of(c)
        private val scene: Scene = Still.scene(Still.calm(c))
        private val main = Handler(Looper.getMainLooper())
        private val pacer = Pacer()
        private val senses = Senses(c, this)
        private val power = c.getSystemService(PowerManager::class.java)
        private var w = 0; private var h = 0
        private var visible = false
        private var modeWas = Pace.Mode.OFF
        private var framing = false
        private var lastFrame = 0L
        private var absSeen = false
        private var low = false
        private var watching = false
        private val heard: (Readings) -> Unit = { r -> scene.readings(r, System.currentTimeMillis()); changed() }

        private fun up() = SystemClock.uptimeMillis()

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            GlassView.fonts(c)
            if (!senses.tilts) Still.upright(scene)
            if (scene.glass.aim == null && !senses.compass) scene.glass.aim = 0.0
            Still.read(scene, book, System.currentTimeMillis())
            Still.last?.let { scene.readings(it, System.currentTimeMillis()) }
            book.prefs.registerOnSharedPreferenceChangeListener(this); Still.hear(heard)
            val f = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED).apply { addAction(Intent.ACTION_BATTERY_CHANGED) }   // the battery's is sticky: the first answer comes at once
            if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(powerWatch, f, Context.RECEIVER_NOT_EXPORTED) else c.registerReceiver(powerWatch, f)
            watching = true
            pacer.power(power?.isPowerSaveMode == true, low, up())
            setTouchEventsEnabled(true)
        }

        override fun onDestroy() {
            if (watching) { c.unregisterReceiver(powerWatch); watching = false }
            book.prefs.unregisterOnSharedPreferenceChangeListener(this); Still.unhear(heard)
            visible = false; senses.off(); stopFrames(); main.removeCallbacksAndMessages(null)
            super.onDestroy()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            w = width; h = height; scene.labels.placed = false; draw()
        }
        override fun onSurfaceDestroyed(holder: SurfaceHolder) { w = 0; h = 0; super.onSurfaceDestroyed(holder) }

        override fun onVisibilityChanged(v: Boolean) { visible = v; pacer.shown(v, up()); apply() }

        // ------------------------------------------------------------ Battery Saver and a low battery freeze the glass
        private val powerWatch = object : BroadcastReceiver() {
            override fun onReceive(cx: Context, i: Intent) {
                if (i.action == Intent.ACTION_BATTERY_CHANGED) low = Pace.low(i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                    i.getIntExtra(BatteryManager.EXTRA_SCALE, 100), i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
                pacer.power(power?.isPowerSaveMode == true, low, up()); apply()
            }
        }

        // ------------------------------------------------------------ the pacer's mode, carried out
        private fun apply() {
            val m = pacer.mode
            if (m == modeWas) return
            modeWas = m
            main.removeCallbacks(tick); main.removeCallbacks(minute); main.removeCallbacks(skyStep)
            when (m) {
                Pace.Mode.AWAKE -> { senses.awake(); main.postDelayed(tick, Pace.FRAME_MS) }
                Pace.Mode.ASLEEP -> { senses.asleep(); minuteLater() }
                Pace.Mode.FROZEN -> { senses.off(); minuteLater() }
                Pace.Mode.OFF -> { senses.off(); stopFrames(); main.removeCallbacksAndMessages(null) }
            }
            if (pacer.drawing(up())) { draw(); frames(); skyLater() }
            else scene.loop(System.currentTimeMillis(), false)   // the breath and the needle hold where they are until waking
        }

        /** Awake: look at the sensors' latest, and sleep once the phone has been still long enough. */
        private val tick = object : Runnable {
            override fun run() {
                val now = up()
                if (senses.flush()) pacer.sent(now)
                if (pacer.tick(now)) apply() else if (pacer.mode == Pace.Mode.AWAKE) main.postDelayed(this, Pace.FRAME_MS)
            }
        }

        /** Asleep or frozen: a moment of drawing just after each minute turns, so the sky keeps time. */
        private val minute = object : Runnable {
            override fun run() {
                if (pacer.mode != Pace.Mode.ASLEEP && pacer.mode != Pace.Mode.FROZEN) return
                pacer.moment(up()); draw(); frames()
                main.postDelayed(this, Pace.minuteWait(System.currentTimeMillis()))
            }
        }
        private fun minuteLater() { main.removeCallbacks(minute); main.postDelayed(minute, Pace.minuteWait(System.currentTimeMillis())) }

        /** Awake: the sky a little further on every SKY_MS, too little to see. */
        private val skyStep = Runnable { if (visible && pacer.mode == Pace.Mode.AWAKE) { frames(); skyLater() } }
        private fun skyLater() { main.removeCallbacks(skyStep); if (visible && pacer.mode == Pace.Mode.AWAKE) main.postDelayed(skyStep, Pace.SKY_MS) }

        /** Something the glass shows changed (the place, the rune, a reading): asleep or frozen, a moment to show it. */
        private fun changed() { pacer.moment(up()); draw(); frames() }

        override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
            if (!Still.shows(key)) return
            Still.read(scene, book, System.currentTimeMillis()); changed()
        }

        // ------------------------------------------------------------ the phone's readings (Senses)
        override fun sensed(screen: Int, abs: DoubleArray?, rel: DoubleArray?, lin: FloatArray?, gyro: DoubleArray?) {
            val G = scene.glass; val now = up()
            if (abs != null) {
                absSeen = true
                val p = G.pose(abs[0], abs[1], abs[2], screen)
                G.lean(p[1], p[2], now); if (kotlin.math.abs(p[3]) > 0.25) G.uzs = if (p[3] > 0) 1.0 else -1.0
                if (!p[0].isNaN()) G.heading(p[0], now) else if (G.aim == null) G.aim = 0.0
                scene.cal.pose(abs[0], abs[1], abs[2], now)
            } else if (rel != null && !absSeen) {      // no compass: the glass leans, and north stays at the top
                val p = G.pose(0.0, rel[1], rel[2], screen)
                G.lean(p[1], p[2], now); if (kotlin.math.abs(p[3]) > 0.25) G.uzs = if (p[3] > 0) 1.0 else -1.0
                if (G.aim == null) G.aim = 0.0
            }
            if (lin != null) {
                val u = screen * RAD; val cu = kotlin.math.cos(u); val su = kotlin.math.sin(u)
                G.shake(lin[0] * cu - lin[1] * su, lin[0] * su + lin[1] * cu)
            }
            scene.cal.gyro(gyro, now, System.currentTimeMillis())
            frames()
        }
        override fun stirred() { pacer.stirred(up()); apply() }

        // ------------------------------------------------------------ touches: a name shows, nothing in the sky moves
        override fun onTouchEvent(e: MotionEvent) {
            val a = e.actionMasked
            if (a != MotionEvent.ACTION_DOWN && a != MotionEvent.ACTION_MOVE) return
            val now = System.currentTimeMillis()
            if (a == MotionEvent.ACTION_DOWN) { pacer.touched(up()); apply() }
            scene.touched(now); point(e.x, e.y); frames()
            main.removeCallbacks(again); val wait = scene.labHideAt() - now; if (wait > 0) main.postDelayed(again, wait + 16)
        }
        private fun point(x: Float, y: Float) {
            if (w == 0 || h == 0) return
            val s = kotlin.math.min(w, h) / 1000.0; val dens = c.resources.displayMetrics.density
            val ux = (x - (w - 1000 * s) / 2) / s; val uy = (y - (h - 1000 * s) / 2) / s
            if (scene.bodyName(ux, uy, s / dens, System.currentTimeMillis())) { main.removeCallbacks(unname); main.postDelayed(unname, Scene.NAME_MS + 16) }
        }
        private val again = Runnable { frames() }
        private val unname = Runnable { frames() }

        // ------------------------------------------------------------ frames
        private val vsync = Choreographer.FrameCallback { t -> frame(t) }
        private fun frames() { if (!visible || framing) return; framing = true; Choreographer.getInstance().postFrameCallback(vsync) }
        private fun stopFrames() { if (framing) Choreographer.getInstance().removeFrameCallback(vsync); framing = false; lastFrame = 0L }
        private val slow = Runnable { frames() }

        private fun frame(tNanos: Long) {
            framing = false
            if (!visible) return
            val dt = if (lastFrame == 0L) 0.0 else kotlin.math.min(0.1, (tNanos - lastFrame) / 1e9)
            lastFrame = tNanos; scene.vsync = tNanos
            val rest = scene.glass.step(dt)
            draw()
            val now = System.currentTimeMillis()
            val moving = !rest || scene.labMoving(now) || scene.farMoving(now) || scene.zodiac.moving(now) || scene.buttons.moving(now)
            val easing = scene.cal.moving(now) || scene.you.moving(now) || scene.clock.moving(now, scene.labShowing(now)) || scene.instruments.moving(now) || scene.zodiac.fading(now)
            when (Pace.next(moving, easing, scene.looping(true), pacer.drawing(up()))) {
                Pace.Next.VSYNC -> { framing = true; Choreographer.getInstance().postFrameCallback(vsync) }
                Pace.Next.SLOW -> { lastFrame = 0L; main.removeCallbacks(slow); main.postDelayed(slow, Pace.SLOW_MS) }
                Pace.Next.NONE -> lastFrame = 0L
            }
        }

        private fun draw() {
            if (!visible || w == 0 || h == 0) return
            val cv = try { surfaceHolder.lockHardwareCanvas() } catch (e: RuntimeException) { Log.w("Glass", "wallpaper: no canvas", e); null } ?: return
            val now = System.currentTimeMillis()
            scene.loop(now, scene.looping(pacer.drawing(up())))   // the glass's own running time, for the breath and the needle
            try { Picture.draw(cv, w, h, Picture.Frame(now, c.resources.displayMetrics.density, null, scene)) } finally { surfaceHolder.unlockCanvasAndPost(cv) }
        }
    }
}
