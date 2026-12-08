package com.rossgoodwin.glass.look

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.look.Mode

/*
 * Brightly in Quick Settings, so a phone with no hinge reaches Brightly too: a tile that opens Glass in Brightly, or
 * back in Darkly, as the tent does. It reads and writes the one word the book keeps for the mode and nothing else; an
 * open Glass hears the book change and eases there (Look). The tile shows lit while the mode is Brightly.
 */
class BrightlyTile : TileService() {
    override fun onStartListening() { show(Look.read(Book.of(this))) }

    override fun onClick() {
        show(Look.flip(Book.of(this)))
        if (isLocked) unlockAndRun { open() } else open()
    }

    private fun show(m: Mode) {
        val t = qsTile ?: return
        t.state = if (m == Mode.BRIGHTLY) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = getString(R.string.brightly_control)
        t.updateTile()
    }

    /** Glass, brought to the front. */
    @Suppress("DEPRECATION")
    private fun open() {
        val i = packageManager.getLaunchIntentForPackage(packageName) ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            else startActivityAndCollapse(i)
        } catch (e: RuntimeException) { /* the mode is kept all the same; Glass shows it when next opened */ }
    }
}
