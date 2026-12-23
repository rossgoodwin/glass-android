package com.rossgoodwin.glass.listen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.listen.ListenPower
import com.rossgoodwin.glass.core.listen.ListenRules
import org.json.JSONObject

/*
 * Listen: the visualizer drawing itself to music: N. Hell's songs, which come with Glass and play from inside it, or
 * whatever the microphone hears. Its row offers the two; the first choice brings the Listen card (the visualizer's
 * introduction, and for the microphone the card before Android's own prompt), whose Continue starts the songs or
 * brings the prompt. From then on a press turns it on and off.
 *
 * The microphone is open only while Listen is on with the microphone chosen AND the glass is on screen AND Battery
 * Saver is off (core's ListenRules decides; this file only does what it says). It is let go at once when the glass
 * leaves the screen (shown(false), from the activity's pause). The songs play under the same rules and never open the
 * microphone. Battery Saver pauses either, with a line on the glass saying so, and it picks up when Battery Saver
 * ends. Chosen while Battery Saver is on, it stays off and the same line says why for a few seconds (core's
 * ListenPower). Nothing heard is written anywhere or sent anywhere.
 *
 * What is kept, in the Book under `listen`: whether Listen is on, which of the two it draws to, and that the card was
 * seen. forget() deletes it.
 *
 * The firewall: this file hands the visualizer only the ear; the glass hands it a Stage.
 */
class Listen(c: Context, private val book: Book = Book.of(c)) {
    companion object {
        /** The Book's key: {"on": whether Listen is on, "songs": drawing to the songs and not the microphone, "seen":
         *  the card was seen}. */
        const val KEY = "listen"
        const val NOTE_MS = 4000L
        @Volatile private var one: Listen? = null
        fun of(c: Context): Listen = one ?: synchronized(this) { one ?: Listen(c.applicationContext).also { one = it } }
    }

    private val app = c.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val power = app.getSystemService(PowerManager::class.java)
    private val rules: ListenRules

    val ear = Ear(app)
    /** N. Hell's songs, played in the app and fed to the same ear. */
    val songs = SongPlayer(app, ear)
    /** What the glass draws for it: set as the scene's extra. */
    val visualizer = Visualizer(ear)

    /** Off, asking (the card before Android's prompt), on, or refused (the card pointing to Settings). */
    var state by mutableStateOf(ListenRules.State.OFF); private set
    /** On, and held back by Battery Saver: the line shows and the microphone is let go. */
    var paused by mutableStateOf(false); private set
    /** Chosen while Battery Saver is on: Listen stays off and the line shows for ListenPower.HOLD seconds. */
    var held by mutableStateOf(false); private set
    /** The line ("Battery Saver on", "Listen paused") shows: paused, or a choice held back. The host shows
     *  ListenPaused while this is true. */
    val notice: Boolean get() = paused || held
    /** "No sound came through this time.", for a few seconds. */
    var note by mutableStateOf(false); private set
    /** Listen is on (its switch lit), paused or not. */
    val on: Boolean get() = state == ListenRules.State.ON
    /** A card is up: the host shows ListenCard. */
    val card: Boolean get() = state == ListenRules.State.ASKING || state == ListenRules.State.REFUSED
    /** What it draws to (while off: what it last drew to). */
    var source by mutableStateOf(ListenRules.Source.ROOM); private set
    /** Sound is coming in this moment: the microphone is open, or a song is playing. */
    val listening: Boolean get() = ear.playing()
    /** Told after anything changes, so the glass can ask for frames. */
    var onChange: (() -> Unit)? = null

    init {
        val kept = book.json(KEY)
        rules = ListenRules(kept?.optBoolean("on", false) == true, kept?.optBoolean("seen", false) == true,
            if (kept?.optBoolean("songs", false) == true) ListenRules.Source.SONGS else ListenRules.Source.ROOM)
        source = rules.source
        ear.onFailed = { rules.fail(); sync() }
        songs.onFailed = { rules.fail(); sync() }
        songs.onStopped = { rules.stopped(); sync() }   // a call, another player, headphones out: off, quietly
    }

    /** Four bands, low to high, each 0 to 1, as last heard from whichever source plays (the microphone, or a song);
     *  all 0 while it isn't listening. The same array each time: read it, don't keep it. For the visualizer and the
     *  rune keyboard's keys. */
    fun levels(): FloatArray = ear.levels()
    /** A count that goes up by one at each beat heard. */
    val beats: Int get() = ear.beats
    /** How far the gate stands open, 0 to 1: whether the sound counts as sound (a steady hum doesn't). */
    fun gate(): Float = ear.gate()

    // ---------------------------------------------------------------- the glass on screen, or not
    private var watching = false
    private val saverChanged = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { saverChanged() }
    }
    private fun saving(): Boolean = try { power?.isPowerSaveMode == true } catch (e: RuntimeException) { false }
    /** Battery Saver came on or went off, as Android tells it (PowerManager.ACTION_POWER_SAVE_MODE_CHANGED). */
    internal fun saverChanged() {
        val low = saving()
        rules.saver(low); if (!low) unhold(); sync()
    }

    /** The glass came onto the screen (the activity's resume) or left it (its pause): off the screen the microphone
     *  is let go before this returns. */
    fun shown(now: Boolean) {
        if (now != watching) {
            watching = now
            try {
                if (now) {
                    val f = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                    if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(saverChanged, f, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(saverChanged, f)
                } else app.unregisterReceiver(saverChanged)
            } catch (e: RuntimeException) { /* no word of Battery Saver: it is read again at each resume */ }
        }
        visualizer.shown(now)
        if (!now) unhold()
        rules.shown(now, ear.granted(), saving()); sync()
    }

    // ---------------------------------------------------------------- the row and the card
    /** The Listen row with a source chosen: off if on; else on, or the card first. */
    fun press(s: ListenRules.Source = rules.source) {
        // a choice while Battery Saver is on: held back, with the line saying why (a press while on still turns it off)
        if (rules.state == ListenRules.State.OFF && ListenPower.choose(saving()) == ListenPower.Choice.HELD) { hold(); return }
        rules.press(s, ear.granted()); sync()
    }

    /** The card's Continue. True if Android's microphone prompt has to be put up next (then tell answered()). */
    fun proceed(): Boolean { val ask = rules.proceed(ear.granted()); sync(); return ask }

    /** Android's answer to its prompt. */
    fun answered(granted: Boolean) { rules.answered(granted); sync() }

    /** The card's "Not now", or its way out to Settings. */
    fun dismiss() { rules.dismiss(); sync() }

    /** The declaration's delete: Listen off, the card unseen, the record gone. */
    fun forget() { rules.forget(); unhold(); sync(); book.delete(KEY) }

    // ---------------------------------------------------------------- a choice held back by Battery Saver
    private var heldAt: Double? = null
    /** The clock the hold runs on, in seconds; a test may set it. */
    internal var clock: () -> Double = { android.os.SystemClock.uptimeMillis() / 1000.0 }
    private val expire = Runnable { expire() }

    /** The line at once, for ListenPower.HOLD seconds from this choice; chosen again, held afresh. */
    private fun hold() {
        heldAt = clock(); held = true
        main.removeCallbacks(expire); main.postDelayed(expire, (ListenPower.HOLD * 1000).toLong())
        onChange?.invoke()
    }

    /** The hold over, by ListenPower's reckoning. */
    internal fun expire() { if (!ListenPower.notice(false, saving(), heldAt, clock())) { unhold(); onChange?.invoke() } }

    private fun unhold() { heldAt = null; held = false; main.removeCallbacks(expire) }

    // ---------------------------------------------------------------- doing what the rules say
    private var keptOn = rules.on; private var keptSeen = rules.seen; private var keptSource = rules.source
    private val noteOff = Runnable { rules.told(); note = false; onChange?.invoke() }

    private fun sync() {
        if (!rules.hearing) ear.stop()
        // the songs: playing, held for Battery Saver, or stopped
        if (rules.singing) {
            if (songs.playing) songs.resume() else if (!songs.start()) rules.fail()
        } else if (songs.playing) {
            if (rules.paused && rules.source == ListenRules.Source.SONGS) songs.pause() else songs.stop()
        }
        // the microphone: open exactly while the rules say so
        if (rules.hearing && !ear.playing() && !ear.start()) rules.fail()
        if (rules.on != keptOn || rules.seen != keptSeen || rules.source != keptSource) {
            keptOn = rules.on; keptSeen = rules.seen; keptSource = rules.source
            book.put(KEY, JSONObject().put("on", keptOn).put("seen", keptSeen).put("songs", keptSource == ListenRules.Source.SONGS))
        }
        state = rules.state; paused = rules.paused; source = rules.source
        if (rules.failed && !note) { note = true; main.removeCallbacks(noteOff); main.postDelayed(noteOff, NOTE_MS) }
        onChange?.invoke()
    }
}
