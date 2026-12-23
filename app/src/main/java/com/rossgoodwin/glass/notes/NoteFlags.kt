package com.rossgoodwin.glass.notes

import android.content.Intent
import com.rossgoodwin.glass.shortcuts.Shortcut
import com.rossgoodwin.glass.shortcuts.ShortcutInbox

/*
 * A debug build only: the Pilot's note seen without a model on the device, by extras on the launch intent
 * (adb shell am start -n <package>/.MainActivity --es notes.as "Mars stands low in the west." --ez notes.card true).
 *
 *   --es notes.as "..."     a fixed note stood in the band, in place of a written one, at any sky but the compass's
 *                           (which keeps its own line). It is shown as given: no model, no check.
 *   --ez notes.card true    the Instruments card, where the band stands, up at launch
 */
object NoteFlags {
    const val AS = "notes.as"
    const val CARD = "notes.card"

    /** True if the launch carried either. Nothing is read outside a debug build. */
    fun apply(intent: Intent?, notes: NoteWriter, debug: Boolean): Boolean {
        if (!debug || intent == null) return false
        val note = intent.getStringExtra(AS)
        val card = intent.getBooleanExtra(CARD, false) || intent.getStringExtra(CARD) == "true"
        if (note != null) notes.stand(note)
        if (card) ShortcutInbox.press(Shortcut.INSTRUMENTS)
        return note != null || card
    }
}
