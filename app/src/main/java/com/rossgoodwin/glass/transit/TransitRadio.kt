package com.rossgoodwin.glass.transit

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.listen.ListenRules
import com.rossgoodwin.glass.core.transit.Craft
import com.rossgoodwin.glass.core.transit.Flight
import com.rossgoodwin.glass.core.transit.Hum
import com.rossgoodwin.glass.listen.Listen
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/*
 * Trip's sound: a radio in the cockpit that plays N. Hell's music or listens to the microphone, the display moving
 * to it, and a synthesized engine hum with a switch of its own. At a crash the hum stops and nothing else sounds.
 *
 * The radio is Listen. It has no player, no microphone and no transform of its own: its three choices press the same
 * Listen the glass's row presses, with the same words, so the Listen card comes before Android's microphone prompt
 * here as there and Battery Saver pauses it. The display moves to Listen's four figures (levels), handed to the
 * picture each frame; with animations removed the radio plays and the display holds still.
 *
 * The hum is core's (Hum), sounded by TransitHumPlayer. It runs only while the craft is under way, at a quarter of
 * its level while the microphone listens (Hum.under) so the phone's own speaker adds little to what the microphone
 * hears.
 *
 * Kept (the declaration's `tripSound` row): the radio's choice and the hum's switch. The hum is on until switched
 * off and the radio off until chosen. At the next open N. Hell's music comes back if it was the choice left; the
 * microphone never opens without a press that sitting, so a kept microphone choice waits.
 *
 * All of it stops when the screen comes down or Glass leaves the front.
 */
class TransitRadio(context: Context, val listen: Listen = Listen.of(context), private val hum: TransitHumPlayer = TransitHumPlayer()) {
    enum class Choice(val raw: Int) {
        OFF(0), SONGS(1), ROOM(2);
        companion object { fun of(raw: Int): Choice = entries.firstOrNull { it.raw == raw } ?: OFF }
    }

    private val book = Book.of(context)
    var humOn by mutableStateOf(TransitBook.hum(book.prefs)); private set
    /** Animations removed: the display holds still. */
    var still = false
    private var up = false
    private var last: Craft? = null
    private val shown = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
    private var shownAt = 0.0
    private var quietSince: Double? = null
    private var checked = 0.0
    /** The clock the frame runs on, seconds; a test may set it. */
    internal var clock: () -> Double = { SystemClock.uptimeMillis() / 1000.0 }

    /** The choice kept from last time. */
    val kept: Choice get() = Choice.of(TransitBook.radio(book.prefs))

    /** What the radio is doing now: Listen's own state. */
    val playing: Choice get() = if (!listen.on) Choice.OFF else if (listen.source == ListenRules.Source.SONGS) Choice.SONGS else Choice.ROOM

    /** The panel's choice: kept, and pressed on Listen. A microphone choice goes through Listen's card and prompt. */
    fun choose(c: Choice) {
        TransitBook.radio(book.prefs, c.raw)
        if (c == playing) return
        if (listen.on) listen.press()
        when (c) {
            Choice.OFF -> {}
            Choice.SONGS -> listen.press(ListenRules.Source.SONGS)
            Choice.ROOM -> listen.press(ListenRules.Source.ROOM)
        }
    }

    fun setHum(on: Boolean) {
        TransitBook.hum(book.prefs, on)
        humOn = on
        checked = 0.0
    }

    /** Whether Listen's card has been seen, so no card rises unasked. */
    private fun seen(): Boolean = book.json(Listen.KEY)?.optBoolean("seen", false) == true

    /** The screen is up with Glass in front, or not. Up: N. Hell's music comes back if it was left on and the Listen
     *  card has been seen. Not up: everything stops, the microphone included. */
    fun showing(on: Boolean) {
        if (on == up) return
        up = on
        last = null; quietSince = null; checked = 0.0
        if (on) {
            if (kept == Choice.SONGS && !listen.on && seen() && !listen.notice) listen.press(ListenRules.Source.SONGS)
        } else {
            if (listen.on) listen.press()
            hum.stop()
        }
    }

    /** The declaration deleted the row: the radio off and the hum on, as at first. */
    fun forgot() {
        if (listen.on) listen.press()
        humOn = true
        checked = 0.0
    }

    /** One frame of the view: the hum follows the craft, and the display gets the radio's figures (null with the
     *  radio off or animations removed). */
    fun frame(flight: Flight): List<Double>? {
        if (!up) return null
        val t = clock()
        val sounding = listen.on && !listen.paused

        // ---- the hum
        val level = if (listen.on && listen.source == ListenRules.Source.ROOM) Hum.under else 1.0
        val input = Hum.input(last ?: flight.craft, flight.craft, flight.status, level)
        if (last?.t != flight.craft.t) last = flight.craft.copy()
        if (input.running) quietSince = null else if (quietSince == null) quietSince = t
        // Battery Saver holds the hum back with the radio; a craft that has held for a second needs no track running
        val wanted = humOn && !listen.notice && (quietSince?.let { t - it < 1 } ?: true)
        if (!wanted) { if (hum.running) hum.stop() }
        else if (t - checked > 0.5) { checked = t; hum.start() }   // twice a second: started, or started again
        hum.set(input)

        // ---- the display's figures, eased between Listen's twenty a second
        if (!sounding || still) { shown.fill(0.0); shownAt = t; return null }
        val heard = listen.levels(); val dt = max(0.0, min(0.1, t - shownAt))
        shownAt = t
        for (i in 0 until min(4, heard.size)) {
            val k = 1 - exp(-dt / (if (heard[i] > shown[i]) 0.025 else 0.12))
            shown[i] += (heard[i] - shown[i]) * k
        }
        return shown.toList()
    }
}

/** The radio's three choices in Listen's own words. */
fun transitRadioWord(c: TransitRadio.Choice): Int = when (c) {
    TransitRadio.Choice.OFF -> com.rossgoodwin.glass.R.string.listen_off
    TransitRadio.Choice.SONGS -> com.rossgoodwin.glass.R.string.listen_songs
    TransitRadio.Choice.ROOM -> com.rossgoodwin.glass.R.string.listen_room
}
