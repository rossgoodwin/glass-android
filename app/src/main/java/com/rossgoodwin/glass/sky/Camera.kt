package com.rossgoodwin.glass.sky

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import android.util.Size
import android.view.Display
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max

/*
 * Mirror and AR on the native glass, side by side with the web wallpaper's:
 *
 *   Lens     Web.WALL's Mirror and AR (go, stop, start, off, __fcwLive, the pose's band, want and since, POSE_MS) and the
 *            page's own mirrorOn and mirrorOff (M.on, M.rear, #ws-glass and its four-second fade, #ws-msg's words). No
 *            Android in it, so the test drives it on a clock of its own.
 *   Camera   CameraX in place of getUserMedia: the front camera for Mirror, the rear one for AR, one at a time, and
 *            nothing at all while neither is on.
 *
 * The picture goes no further than the screen. CameraX hands each frame to an analyzer, which copies it into one of two
 * bitmaps the glass draws from and closes the frame at once; nothing is written anywhere, nothing is sent, and the
 * bitmaps are dropped the moment the camera is let go (off, out of view, the other camera, the wallpaper gone).
 * A frame reaches the glass at most every FRAME_MS, so the camera never asks for more than the page's 20 a second.
 */
class Lens(
    private val cam: Cam,
    private val awake: (Boolean) -> Unit,  // Senses.live (FCWS.live): either one keeps the wallpaper awake while on
    private val ok: () -> Boolean,         // FCWS.camOk: Android's camera permission, asked on the app's own screen
    private val clock: () -> Long,
) {
    interface Cam { fun open(rear: Boolean); fun close() }

    companion object {
        const val MIR = "mir"; const val AR = "ar"
        const val POSE_MS = 1200L                   // the pose holds this long before it switches
        const val FLAT = 0.866; const val UP = 0.707   // within 30 degrees of flat; lifted past 45
        const val GLASS_MS = 4000L                  // #ws-glass: opacity 4s ease, in and out
        const val MSG_MS = 3500L; const val MSG_FADE = 1100L   // #ws-msg: shown 3.5 seconds, opacity 1.1s ease
        const val ASK = "Open the Glass app once and allow the camera."
    }

    // Web.WALL's mode: which one the visitor has on (null: neither), and whether the wallpaper is out of view
    @JvmField var mode: String? = null
    @JvmField var hiding = false
    // the page's M: the camera is on (the .mirror class), and which
    @JvmField var on = false
    @JvmField var rear = false
    private var shownAt = 0L   // the first picture (#ws-glass gets .on)
    private var offAt = 0L     // put away: the dark glass fades out
    // #ws-msg
    @JvmField var msg: String? = null
    private var msgAt = 0L

    /** A press on Mirror or AR: the one that's on turns the camera off; the other turns to it. */
    fun press(m: String) { if (mode == m) stop() else go(m) }

    fun go(m: String) {
        if (!ok()) { say(ASK); return }
        hiding = false; mode = m; awake(true); start()
    }
    fun stop() { mode = null; awake(false); off() }

    /** __fcwLive: out of view the camera lets go; back in view it comes back, if one was on. */
    fun live(x: Boolean) { if (x) { hiding = false; if (mode != null) start() } else { hiding = true; off() } }

    private fun start() { if (hiding || mode == null) return; off(); mirrorOn(mode == AR) }
    private fun off() { if (on) mirrorOff() }

    private fun mirrorOn(r: Boolean) { on = true; rear = r; shownAt = 0L; offAt = 0L; cam.open(r) }
    private fun mirrorOff() {
        on = false; cam.close()
        offAt = if (shownAt != 0L) clock() else 0L; shownAt = 0L
    }

    /** A picture came through. The first one starts the glass's fade in. */
    fun frame() { if (on && shownAt == 0L) shownAt = clock() }

    /** The camera refused or failed: put away, the mode let go (Web.WALL's observer), and the page's words for it. */
    fun failed() {
        if (!on) return
        val r = rear; mirrorOff()
        if (mode != null && !hiding) { mode = null; awake(false) }
        say("No camera came through, so no " + (if (r) "AR" else "mirror") + " this time.")
    }

    fun say(t: String) { msg = t; msgAt = clock() }

    // ---------------------------------------------------------------- the pose picks between them
    private var band: String? = null
    private var want: String? = null
    private var since = 0L

    /**
     * deviceorientation's beta and gamma (degrees). Lying within 30 degrees of flat, face up or face down above someone
     * lying back, is Mirror's pose; lifted past 45 degrees, AR's; between them, whatever it was. Only a change of pose
     * switches, once it has held for POSE_MS, so a press holds until the phone moves into the other pose.
     */
    fun pose(beta: Double, gamma: Double, now: Long) {
        val R = Math.PI / 180; val f = abs(cos(beta * R) * cos(gamma * R))
        val b = if (f > FLAT) "flat" else if (f < UP) "up" else want
        if (b != want) { want = b; since = now; return }
        settle(now)
    }
    /** The pose has held: switch if it's a change. Also from a timer, since a phone held still sends no more readings. */
    fun settle(now: Long) {
        val b = want
        if (b == null || b == band || now - since < POSE_MS) return
        val was = band; band = b
        if (was == null || mode == null || hiding) return
        val t = if (b == "flat") MIR else AR
        if (t != mode) go(t)
    }
    /** When a pose now waiting will have held long enough, or 0. */
    fun due(): Long = if (want != null && want != band) since + POSE_MS else 0L

    // ---------------------------------------------------------------- what the glass draws
    /** How far the dark glass is in: up over four seconds from the first picture, down over four once put away. */
    fun glassA(now: Long): Float = when {
        on && shownAt != 0L -> Picture.ease((now - shownAt) / GLASS_MS.toDouble()).toFloat()
        !on && offAt != 0L -> { val k = (now - offAt) / GLASS_MS.toDouble(); if (k >= 1) { offAt = 0L; 0f } else 1 - Picture.ease(k).toFloat() }
        else -> 0f
    }
    fun msgA(now: Long): Float {
        val m = msg ?: return 0f; val t = now - msgAt
        if (t >= MSG_MS + MSG_FADE) { msg = null; return 0f }
        return if (t < MSG_MS) Picture.ease(t / MSG_FADE.toDouble()).toFloat() else 1 - Picture.ease((t - MSG_MS) / MSG_FADE.toDouble()).toFloat()
    }
    /** A fade still under way: the glass coming or going, the words. The pictures bring their own frames. */
    fun moving(now: Long): Boolean =
        (on && shownAt != 0L && now - shownAt < GLASS_MS) || (!on && offAt != 0L) || msg != null
}

/** What Picture needs from the camera: draw its latest picture behind the glass, filling the screen. */
interface Shown { fun paint(c: Canvas, w: Int, h: Int, flip: Boolean, p: Paint): Boolean }

class Camera(private val c: Context, private val main: Handler, private val drew: () -> Unit, private val failed: () -> Unit) : Lens.Cam, Shown {
    companion object {
        const val FRAME_MS = 48L   // Web.FPS: no more than 20 a second
        /** #ws-glass video's filter: grayscale(0.75) sepia(0.12) brightness(0.42) contrast(1.15), in that order. */
        fun cssFilter(): ColorMatrix {
            val g = 0.25f; val s = 0.88f
            val m = ColorMatrix(floatArrayOf(
                0.2126f + 0.7874f * g, 0.7152f - 0.7152f * g, 0.0722f - 0.0722f * g, 0f, 0f,
                0.2126f - 0.2126f * g, 0.7152f + 0.2848f * g, 0.0722f - 0.0722f * g, 0f, 0f,
                0.2126f - 0.2126f * g, 0.7152f - 0.7152f * g, 0.0722f + 0.9278f * g, 0f, 0f,
                0f, 0f, 0f, 1f, 0f))
            m.postConcat(ColorMatrix(floatArrayOf(
                0.393f + 0.607f * s, 0.769f - 0.769f * s, 0.189f - 0.189f * s, 0f, 0f,
                0.349f - 0.349f * s, 0.686f + 0.314f * s, 0.168f - 0.168f * s, 0f, 0f,
                0.272f - 0.272f * s, 0.534f - 0.534f * s, 0.131f + 0.869f * s, 0f, 0f,
                0f, 0f, 0f, 1f, 0f)))
            m.postConcat(ColorMatrix().apply { setScale(0.42f, 0.42f, 0.42f, 1f) })
            val k = 1.15f; val o = (0.5f - 0.5f * k) * 255
            m.postConcat(ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, o, 0f, k, 0f, 0f, o, 0f, 0f, k, 0f, o, 0f, 0f, 0f, 1f, 0f)))
            return m
        }
        val PAINT = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(cssFilter()) }
    }

    /** CameraX binds to a lifecycle; a wallpaper has none, so the camera gets its own, alive while it's open. */
    private class Owner : LifecycleOwner {
        val reg = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = reg
    }

    private var owner: Owner? = null
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var exec: ExecutorService? = null
    @Volatile private var gen = 0
    private val lock = Any()
    private var front: Bitmap? = null      // drawn (under lock)
    private var back: Bitmap? = null       // being filled (the analyzer's thread)
    private var packed: ByteBuffer? = null; private var row: ByteArray? = null
    private var rot = 0
    private var lastAt = 0L
    private val m = Matrix()

    override fun open(rear: Boolean) {
        close()
        val my = ++gen
        if (c.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { main.post { failed() }; return }
        val f = try { ProcessCameraProvider.getInstance(c) } catch (e: Exception) { Log.w("Glass", "native glass: no camera provider", e); main.post { failed() }; return }
        f.addListener({
            if (my != gen) return@addListener
            try { bind(f.get(), rear, my) } catch (e: Exception) { Log.w("Glass", "native glass: the camera didn't open", e); close(); failed() }
        }, { r -> main.post(r) })
    }

    private fun bind(p: ProcessCameraProvider, rear: Boolean, my: Int) {
        provider = p
        // the web wallpaper asks for the rear camera as an ideal, not exactly: a device without one gets the other
        val want = if (rear) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        val other = if (rear) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val sel = if (p.hasCamera(want)) want else if (p.hasCamera(other)) other else throw IllegalStateException("no camera")
        val a = ImageAnalysis.Builder()
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            // the page's ideal: 1280 by 720
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
            .setTargetRotation(screen())
            .build()
        val ex = Executors.newSingleThreadExecutor { r -> Thread(r, "fcw-camera").apply { isDaemon = true } }
        exec = ex; analysis = a
        a.setAnalyzer(ex) { img -> take(img, my) }
        val o = Owner(); owner = o; o.reg.currentState = Lifecycle.State.RESUMED
        p.unbindAll(); p.bindToLifecycle(o, sel, a)
    }

    private fun screen(): Int = try { c.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).rotation } catch (e: Exception) { Surface.ROTATION_0 }

    /** The screen turned (a tablet): the pictures come upright for the new way up. */
    fun turned() { analysis?.targetRotation = screen() }

    /** One frame from the camera: copied into the back bitmap and closed at once, then swapped to the front. */
    private fun take(img: ImageProxy, my: Int) {
        try {
            if (my != gen) return
            val t = SystemClock.uptimeMillis(); if (t - lastAt < FRAME_MS) return; lastAt = t
            val pl = img.planes[0]; val w = img.width; val h = img.height; val rs = pl.rowStride; val src = pl.buffer
            var b = back
            if (b == null || b.width != w || b.height != h) { b?.recycle(); b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); back = b }
            src.rewind()
            if (rs == w * 4) b!!.copyPixelsFromBuffer(src)
            else {
                val need = w * h * 4
                var d = packed; if (d == null || d.capacity() != need) { d = ByteBuffer.allocateDirect(need); packed = d }
                var r = row; if (r == null || r.size != w * 4) { r = ByteArray(w * 4); row = r }
                d!!.clear()
                for (y in 0 until h) { src.position(y * rs); src.get(r, 0, w * 4); d.put(r) }
                d.flip(); b!!.copyPixelsFromBuffer(d)
            }
            synchronized(lock) { if (my != gen) return; back = front; front = b; rot = img.imageInfo.rotationDegrees }
            main.post { if (my == gen) drew() }
        } catch (e: Exception) { Log.w("Glass", "native glass: a camera frame", e) }
        finally { img.close() }
    }

    override fun close() {
        gen++
        val p = provider; val ex = exec; exec = null; analysis = null
        try { p?.unbindAll() } catch (e: Exception) { Log.w("Glass", "native glass: unbinding the camera", e) }
        owner?.reg?.currentState = Lifecycle.State.DESTROYED; owner = null
        // the analyzer's thread may be filling a bitmap: drop them after it, on the same thread
        if (ex != null) { try { ex.execute { drop() } } catch (e: Exception) { drop() }; ex.shutdown() } else drop()
    }
    private fun drop() = synchronized(lock) { front?.recycle(); back?.recycle(); front = null; back = null; packed = null; row = null }

    /** object-fit: cover, upright, flipped for Mirror (#ws-glass video's scaleX(-1)) and not for AR (.fcw-rear). */
    override fun paint(c: Canvas, w: Int, h: Int, flip: Boolean, p: Paint): Boolean = synchronized(lock) {
        val b = front ?: return false
        if (b.isRecycled) return false
        val side = rot % 180 != 0; val bw = if (side) b.height else b.width; val bh = if (side) b.width else b.height
        val s = max(w / bw.toFloat(), h / bh.toFloat())
        m.reset(); m.postTranslate(-b.width / 2f, -b.height / 2f); m.postRotate(rot.toFloat())
        if (flip) m.postScale(-1f, 1f)
        m.postScale(s, s); m.postTranslate(w / 2f, h / 2f)
        c.drawBitmap(b, m, p); true
    }
}
