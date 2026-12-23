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
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.rossgoodwin.glass.core.camera.CameraFade
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max

/*
 * The camera sky: the back camera's picture behind the glass, darkened like obsidian, fading in over four seconds
 * from the first picture and out over four once the camera stops.
 *
 *   Lens     what the glass's drawing reads (Picture's glassDraw and msgDraw): whether the camera is on, how far its
 *            picture shows (core's CameraFade), and the few words for when no camera comes through. No Android in
 *            it, so a test drives it on a clock of its own.
 *   Camera   CameraX's image analysis on the back camera, and nothing at all while the camera is off.
 *
 * The picture goes no further than the screen. CameraX hands each frame to an analyzer, which copies it into one of two
 * bitmaps the glass draws from and closes the frame at once; nothing is written anywhere and nothing is sent. No
 * photo, movie or file use case is ever bound (the app's CameraSkyTest fails on any). When the camera stops, the last
 * picture stays only until it has faded from the screen, then it is dropped; out of view it is dropped at once.
 * A frame reaches the glass at most every FRAME_MS, so the glass never draws more than 20 of them a second.
 */
class Lens(
    private val cam: Cam,
    private val clock: () -> Long,   // the clock the glass draws by (Picture's Frame.time)
) {
    interface Cam { fun open(rear: Boolean); fun close(); fun drop() }

    companion object {
        const val GLASS_MS = CameraFade.FADE_MS             // the fade, in and out
        const val MSG_MS = 3500L; const val MSG_FADE = 1100L   // the words: shown 3.5 seconds, easing over 1.1
    }

    /** The camera is on (the glass takes the night look while it is, whether or not a picture has come). */
    @JvmField var on = false
    /** Always the back camera: its picture is drawn unflipped. */
    @JvmField val rear = true
    private val fade = CameraFade(GLASS_MS)
    private var held = false   // a picture may still be in memory
    /** A picture to draw: the camera on, or its last picture still fading out. */
    val showing: Boolean get() = on || held
    // the words in the middle of the glass
    @JvmField var msg: String? = null
    private var msgAt = 0L

    fun start() { if (on) return; on = true; fade.start(); cam.open(true) }

    /** The camera off at once. Its last picture fades from the screen, then goes (glassA lets it go). */
    fun stop() { if (!on) return; on = false; fade.stop(clock()); cam.close() }

    /** The last picture let go now, with no fade (the glass has left the screen). */
    fun drop() { held = false; cam.drop() }

    /** A picture came through. The first one starts the fade in. */
    fun frame() { if (on) { held = true; fade.picture(clock()) } }

    /** The camera refused or failed: off, and a few words in the middle of the glass. */
    fun failed(words: String) { if (!on) return; stop(); say(words) }

    fun say(t: String) { msg = t; msgAt = clock() }

    // ---------------------------------------------------------------- what the glass draws
    /** How far the camera's picture and its dark glass show, 0 to 1. Faded out, the last picture is dropped. */
    fun glassA(now: Long): Float {
        if (!on && held && fade.gone(now)) drop()
        return fade.alpha(now).toFloat()
    }
    fun msgA(now: Long): Float {
        msg ?: return 0f; val t = now - msgAt
        if (t >= MSG_MS + MSG_FADE) { msg = null; return 0f }
        return if (t < MSG_MS) Picture.ease(t / MSG_FADE.toDouble()).toFloat() else 1 - Picture.ease((t - MSG_MS) / MSG_FADE.toDouble()).toFloat()
    }
    /** A fade still under way: the picture coming or going, the words. The pictures bring their own frames. */
    fun moving(now: Long): Boolean = fade.moving(now) || (!on && held) || msg != null
}

/** What Picture needs from the camera: draw its latest picture behind the glass, filling the screen. */
interface Shown { fun paint(c: Canvas, w: Int, h: Int, flip: Boolean, p: Paint): Boolean }

class Camera(private val c: Context, private val main: Handler, private val drew: () -> Unit, private val failed: () -> Unit) : Lens.Cam, Shown {
    companion object {
        const val FRAME_MS = 48L   // no more than 20 a second
        /** The picture's filter: grayscale(0.75) sepia(0.12) brightness(0.42) contrast(1.15), in that order. */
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

    /** CameraX binds to a lifecycle; the camera gets its own, alive only while it's open. */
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
        val f = try { ProcessCameraProvider.getInstance(c) } catch (e: Exception) { Log.w("Glass", "no camera provider", e); main.post { failed() }; return }
        f.addListener({
            if (my != gen) return@addListener
            try { bind(f.get(), rear, my) } catch (e: Exception) { Log.w("Glass", "the camera didn't open", e); close(); failed() }
        }, { r -> main.post(r) })
    }

    private fun bind(p: ProcessCameraProvider, rear: Boolean, my: Int) {
        provider = p
        // the back camera, or on a phone without one, the only camera it has
        val want = if (rear) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        val other = if (rear) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val sel = if (p.hasCamera(want)) want else if (p.hasCamera(other)) other else throw IllegalStateException("no camera")
        val a = ImageAnalysis.Builder()
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            // 1280 by 720, or the nearest the camera has
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
            .setTargetRotation(screen())
            .build()
        val ex = Executors.newSingleThreadExecutor { r -> Thread(r, "glass-camera").apply { isDaemon = true } }
        exec = ex; analysis = a
        a.setAnalyzer(ex) { img -> take(img, my) }
        val o = Owner(); owner = o; o.reg.currentState = Lifecycle.State.RESUMED
        p.unbindAll()
        val bound = p.bindToLifecycle(o, sel, a)
        // the camera stopped by itself for good (taken away, switched off for the phone): say so, as a refusal does
        bound.cameraInfo.cameraState.observe(o) { st ->
            if (my == gen && st.error?.type == CameraState.ErrorType.CRITICAL) { close(); failed() }
        }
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
        } catch (e: Exception) { Log.w("Glass", "a camera frame", e) }
        finally { img.close() }
    }

    /** The camera let go at once. The last picture drawn stays until drop(), for its fade out. */
    override fun close() {
        gen++
        val p = provider; val ex = exec; exec = null; analysis = null
        try { p?.unbindAll() } catch (e: Exception) { Log.w("Glass", "unbinding the camera", e) }
        owner?.reg?.currentState = Lifecycle.State.DESTROYED; owner = null
        // the analyzer's thread may be filling a bitmap: drop it after it, on the same thread
        if (ex != null) { try { ex.execute { spare() } } catch (e: Exception) { spare() }; ex.shutdown() } else spare()
    }
    private fun spare() = synchronized(lock) { back?.recycle(); back = null; packed = null; row = null }

    /** The last picture let go. */
    override fun drop() = synchronized(lock) { front?.recycle(); front = null }

    /** Filling the screen (cut to its shape, never stretched), upright, flipped only when asked. */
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
