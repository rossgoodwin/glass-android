package com.rossgoodwin.glass.shortcuts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/*
 * Glass's app shortcuts: the three a long press on the app's icon offers (res/xml/shortcuts.xml), each of which can be
 * dragged out to the home screen as an icon of its own.
 *
 *   Find in the Sky   opens Glass on a card that says where the Sun, the Moon, a planet or Pluto is
 *   Instruments       opens Glass on a card that reads the eight instruments, in the words TalkBack is given
 *   Brightly          opens Glass in Brightly, or back in Darkly, as the Quick Settings tile does
 *
 * All three are static: the same for everyone, published by the manifest. None is made at run time, so the launcher is
 * never told anything about the user (the sky chosen, or the last body asked about), and Glass keeps nothing for them.
 */
enum class Shortcut(val id: String, val action: String) {
    WHERE("where", "com.rossgoodwin.glass.shortcut.WHERE"),
    INSTRUMENTS("instruments", "com.rossgoodwin.glass.shortcut.INSTRUMENTS"),
    BRIGHTLY("brightly", "com.rossgoodwin.glass.shortcut.BRIGHTLY");

    companion object { fun of(action: String?): Shortcut? = entries.firstOrNull { it.action == action } }
}

/*
 * A press on a shortcut that opens a card, held in memory until the glass takes it: at once if Glass is up, else when
 * the glass next shows (a shortcut that launched Glass gets there before the glass does, and the risk screen and the
 * sky test come first). Never written down. The newest press stands. Main thread.
 */
object ShortcutInbox {
    /** The card asked for and not yet closed. Compose reads it as state. */
    var showing: Shortcut? by mutableStateOf(null); private set

    fun press(s: Shortcut) { if (s != Shortcut.BRIGHTLY) showing = s }
    fun close() { showing = null }
}
