package com.rossgoodwin.glass.core.listen

/*
 * When the microphone may be open and when the songs may play, as rules with no Android in them, so a test can walk
 * every path. Listen draws to one of two sources: the songs that come with Glass (SONGS), or the room through the
 * microphone (ROOM).
 *
 *   OFF       Listen is off. The microphone is shut and nothing plays.
 *   ASKING    the card is up (the first time, and before Android's own microphone prompt). Shut, silent.
 *   REFUSED   Android said no to the microphone (or won't ask again): the card points to the app's settings.
 *   ON        Listen is on. It runs only while `listening`: the glass is on screen and Battery Saver is off; with
 *             ROOM, the microphone is open then and only then (`hearing`), and with SONGS the songs play then
 *             (`singing`) and the microphone stays shut. With Battery Saver on it is `paused`: the microphone shut or
 *             the song held where it is, with a line saying so, picking up when Battery Saver ends.
 *
 * The songs need nothing from Android, so they never bring its prompt; the card still comes the first time.
 *
 * The one thing kept is the choice (`on`, `source`) and that the card was seen. Nothing here ever opens the microphone
 * without a press from the user in this run of the rules or a kept choice of theirs, and a permission taken away in
 * Settings turns the choice off instead of asking again unasked.
 */
class ListenRules(kept: Boolean = false, seen: Boolean = false, source: Source = Source.ROOM) {
    enum class State { OFF, ASKING, ON, REFUSED }
    enum class Source { SONGS, ROOM }

    var state = State.OFF; private set
    /** The kept choice: Listen is on, whether or not anything runs this moment. */
    var on = kept; private set
    /** What it draws to while on (and the choice a card stands in front of). */
    var source = source; private set
    /** The card has been seen (its Continue pressed). */
    var seen = seen; private set
    /** The glass is on screen. */
    var shown = false; private set
    /** Battery Saver is on. */
    var saver = false; private set
    /** "No sound came through this time." is due. */
    var failed = false; private set

    /** Listen runs exactly while this is true. */
    val listening: Boolean get() = state == State.ON && shown && !saver
    /** The microphone is open exactly while this is true. */
    val hearing: Boolean get() = listening && source == Source.ROOM
    /** The songs play exactly while this is true. */
    val singing: Boolean get() = listening && source == Source.SONGS
    /** Listen is on and Battery Saver holds it back. */
    val paused: Boolean get() = state == State.ON && shown && saver
    /** A card is up. */
    val card: Boolean get() = state == State.ASKING || state == State.REFUSED

    /** The glass came onto the screen or left it. granted: whether Android grants the microphone now. Off the screen
     *  nothing changes but `shown`, which alone shuts the microphone and stops the songs. */
    fun shown(now: Boolean, granted: Boolean, saving: Boolean) {
        shown = now; saver = saving
        if (!now || card) return   // a card stays up through Android's own prompt, which takes the screen for a moment
        if (on && (granted || source == Source.SONGS)) state = State.ON
        else if (state == State.ON || on) { state = State.OFF; on = false }   // taken away in Settings: off, quietly
    }

    fun saver(saving: Boolean) { saver = saving }

    /** The Listen row with a source chosen. Off if on; on if the card was seen and (for the room) Android already
     *  grants the microphone; else the card. */
    fun press(s: Source, granted: Boolean) {
        failed = false
        when (state) {
            State.ON -> { state = State.OFF; on = false }
            State.OFF -> { source = s; if (seen && (granted || s == Source.SONGS)) { state = State.ON; on = true } else state = State.ASKING }
            else -> {}
        }
    }

    /** The card's Continue. True if Android's prompt has to be put up next; false if nothing more is needed. */
    fun proceed(granted: Boolean): Boolean {
        if (state != State.ASKING) return false
        seen = true
        if (granted || source == Source.SONGS) { state = State.ON; on = true; return false }
        return true
    }

    /** Android's answer to its prompt. */
    fun answered(granted: Boolean) {
        if (state != State.ASKING) return
        if (granted) { state = State.ON; on = true } else state = State.REFUSED
    }

    /** "Not now", or the refused card's way out to Settings: the card goes, Listen stays off. */
    fun dismiss() { if (card) state = State.OFF }

    /** The microphone wouldn't open or stopped giving sound, or the songs wouldn't play: off, and a line for a few
     *  seconds. */
    fun fail() { if (state != State.ON) return; state = State.OFF; on = false; failed = true }
    fun told() { failed = false }

    /** Something else took the sound from the songs (a call, another player, headphones pulled out): off, quietly. */
    fun stopped() { if (state != State.ON) return; state = State.OFF; on = false }

    /** The declaration's delete: off, and the card unseen. */
    fun forget() { state = State.OFF; on = false; seen = false; failed = false; source = Source.ROOM }
}
