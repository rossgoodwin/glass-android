package com.rossgoodwin.glass.runes

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.rossgoodwin.glass.core.runes.RuneIntro

/*
 * When the rune's introduction comes by itself: core's RuneIntro (8 seconds into the glass, once only, never at the
 * open the apple is introduced at), run on the phone's clock. MainActivity says when the glass shows; this counts, and
 * at the end waits for a clear glass, looking again each second, since a card that comes by itself never pushes
 * another off (core's Layers). Main thread only.
 */
class RuneMeeting(
    private val met: () -> Boolean,
    /** The apple was introduced at this open: the rune waits for the next. */
    private val firstOpen: () -> Boolean,
    /** Nothing else is up: no card, no screen, no keyboard. */
    private val clear: () -> Boolean,
    /** The introduction rises. */
    private val meet: () -> Unit,
) {
    private val intro = RuneIntro()
    private val main = Handler(Looper.getMainLooper())
    private val step = Runnable { look() }

    /** The glass on screen with the app in front, or not. Said again while it still shows, the count goes on; leaving starts it over. */
    fun showing(on: Boolean) {
        intro.showing(on, SystemClock.uptimeMillis())
        main.removeCallbacks(step)
        if (on) look()
    }

    private fun look() {
        val left = intro.left(met(), firstOpen(), SystemClock.uptimeMillis()) ?: return
        when {
            left > 0 -> main.postDelayed(step, left)
            !clear() -> main.postDelayed(step, AGAIN)
            else -> meet()
        }
    }

    companion object { const val AGAIN = 1000L }
}
