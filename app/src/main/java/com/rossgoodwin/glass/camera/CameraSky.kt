package com.rossgoodwin.glass.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.camera.CameraAsk
import com.rossgoodwin.glass.sky.Camera
import com.rossgoodwin.glass.sky.Lens
import com.rossgoodwin.glass.sky.Scene

/*
 * The camera sky: the back camera's picture behind the glass, until its button is pressed again, the glass leaves the
 * screen or the app goes to the background. It never starts by itself, and it doesn't come back on by itself the next
 * time the glass shows.
 *
 * This is the one object the app's screen talks to. It gives the glass's scene its Lens and its picture (sky/Camera.kt
 * draws and holds them), and it holds what the chrome shows: whether the camera is on, and which card stands.
 *
 *   pressed    the button: on, or off; before Android has been asked, the card before its prompt; with a lasting no,
 *              the card pointing to Settings (core's CameraAsk)
 *   answered   Android's answer to its prompt, from the card
 *   shown      the glass on screen with the app in front, or not: not, the camera stops and its picture goes at once
 *
 * One record: that the card has brought Android's prompt once (`camera.asked`), since Android can't say whether it has
 * never asked or was told no for good. Nothing from the camera itself is kept or sent.
 */
object CameraBook {
    /** The record's key: the Camera card has brought Android's prompt once. */
    const val ASKED = "camera.asked"
    fun asked(book: Book): Boolean = book.prefs.getBoolean(ASKED, false)
    fun ask(book: Book) { book.prefs.edit().putBoolean(ASKED, true).apply() }
    /** The declaration's delete: the card asks again on the next press. */
    fun forget(book: Book) = book.delete(ASKED)
}

enum class CameraCardKind { ASK, REFUSED }

class CameraSky(
    private val context: Context,
    scene: Scene,
    /** The glass should draw (GlassView.frames). */
    private val frames: () -> Unit,
    /** Words for TalkBack, when no camera comes through. */
    private val announce: (String) -> Unit = {},
    private val book: Book = Book.of(context),
    cam: Lens.Cam? = null,
) {
    private val main = Handler(Looper.getMainLooper())
    private val camera: Camera? = if (cam == null) Camera(context.applicationContext, main, { pictured() }, { failed() }) else null
    val lens = Lens(cam ?: camera!!) { System.currentTimeMillis() }

    /** The camera sky is on (its button lit). */
    var on by mutableStateOf(false); private set
    /** The card that stands, if one does. */
    var card by mutableStateOf<CameraCardKind?>(null)
    /** The phone has a camera at all. Without one the button isn't offered. */
    val offered: Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    private var showing = false
    private var due = false   // allowed while Android's prompt still covered the glass: on as soon as the glass is back

    init { scene.lens = lens; scene.picture = camera }

    fun allowed(): Boolean = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    /** The camera's button. */
    fun pressed(activity: Activity) {
        due = false
        if (on) { off(); return }
        when (CameraAsk.next(allowed(), CameraBook.asked(book), activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA))) {
            CameraAsk.Next.START -> start()
            CameraAsk.Next.ASK -> card = CameraCardKind.ASK
            CameraAsk.Next.REFUSED -> card = CameraCardKind.REFUSED
        }
    }

    /**
     * Android's answer to its prompt. Yes: the camera on. A no that Android won't ask about again (it answers at once,
     * with no prompt, once the user has said no for good): the card pointing to Settings. Any other no: nothing more.
     */
    fun answered(granted: Boolean, activity: Activity) {
        CameraBook.ask(book)
        card = when {
            granted -> { start(); null }
            !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) -> CameraCardKind.REFUSED
            else -> null
        }
    }

    /** The glass on screen with the app in front, or not. */
    fun shown(x: Boolean) {
        showing = x
        if (!x) { off(); lens.drop() } else if (due) { due = false; if (allowed()) start() }
    }

    private fun start() {
        if (on) return
        if (!showing) { due = true; return }
        on = true
        lens.start()
        watchTurns(true)
        frames()
    }

    /** The camera off at once; its last picture fades from the screen and goes. */
    fun off() {
        if (!on) return
        on = false
        lens.stop()
        watchTurns(false)
        frames()
    }

    private fun pictured() { lens.frame(); frames() }

    private fun failed() {
        if (!on) return
        on = false
        val words = context.getString(R.string.camera_failed)
        lens.failed(words)
        watchTurns(false)
        announce(words)
        frames()
    }

    /** Something of the camera's still wants frames: its fade, its words. OR it into GlassView.moving. */
    fun moving(): Boolean = lens.moving(System.currentTimeMillis())

    /** The record deleted on the declaration. */
    fun forget() { CameraBook.forget(book) }

    // the screen turned while the camera is on: the pictures come upright for the new way up
    private val turns = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {}
        override fun onDisplayRemoved(id: Int) {}
        override fun onDisplayChanged(id: Int) { camera?.turned() }
    }
    private var watching = false
    private fun watchTurns(x: Boolean) {
        if (x == watching) return
        val dm = context.getSystemService(DisplayManager::class.java) ?: return
        watching = x
        if (x) dm.registerDisplayListener(turns, main) else dm.unregisterDisplayListener(turns)
    }
}
