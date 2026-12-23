package com.rossgoodwin.glass.shortcuts

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.look.Look

/*
 * Where a shortcut lands: it shows nothing, does the one thing the shortcut is for, brings Glass to the front and is
 * gone. Brightly turns the mode the book keeps, as the Quick Settings tile does, and an open Glass eases there; the
 * other two leave a press for the glass to take (ShortcutInbox). Not exported: only Glass's own shortcuts reach it.
 */
class ShortcutActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // a fresh press only: Android handing back an old task from Recents is not one
        val fresh = b == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
        if (fresh) take(Shortcut.of(intent.action))
        packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it) }
        finish()
    }

    private fun take(s: Shortcut?) {
        when (s) {
            Shortcut.BRIGHTLY -> Look.flip(Book.of(this))
            Shortcut.WHERE, Shortcut.INSTRUMENTS -> ShortcutInbox.press(s)
            null -> {}
        }
    }
}
