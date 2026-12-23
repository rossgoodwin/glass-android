package com.rossgoodwin.glass.runes

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneAngles
import com.rossgoodwin.glass.core.runes.RuneBox
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.RuneGrid
import com.rossgoodwin.glass.core.runes.RuneKept
import com.rossgoodwin.glass.core.runes.RuneKeyboard
import com.rossgoodwin.glass.core.runes.RuneKeysSettings
import org.json.JSONArray
import org.json.JSONObject

/*
 * The rune keyboard's record on the phone, one JSON object under Book.RUNES ("glass.runes"):
 *
 *   { "v": 1,
 *     "kept": [codes],                      what the glass reads to make the user's rune: every cell of the box that
 *                                           still has a line, oldest first (sky/You.kt's RuneSelf.gather)
 *     "box":  { "n", "gone", "c": [[level, place, code], ...] },    the box itself, oldest first (core's RuneBox)
 *     "set":  { "ends", "weight", "dance", "danceSeen", "builder": { min, max, grid, angles, joined, curves, rings,
 *               dots, mirror } } }          the keyboard's settings; the glass reads ends and weight for its own rune
 *
 * A record with no "box" (a plain list of kept codes) reads into one, the codes pushed oldest first. Nothing here
 * leaves the phone; the user's rune is worked out from it and the seed each time and never kept.
 */
object RuneRecord {
    fun read(o: JSONObject?): Pair<RuneKept, RuneKeysSettings> = kept(o) to settings(o?.optJSONObject("set"))

    private fun kept(o: JSONObject?): RuneKept {
        val b = o?.optJSONObject("box")
        if (b != null) {
            val rows = ArrayList<RuneBox.Row>()
            val c = b.optJSONArray("c")
            if (c != null) for (i in 0 until c.length()) {
                val r = c.optJSONArray(i) ?: continue
                val code = r.opt(2) as? String ?: continue
                rows.add(RuneBox.Row(r.optInt(0, -1), r.optInt(1, -1), code))
            }
            return RuneKept(RuneBox.of(b.optInt("n", 0), b.optInt("gone", 0), rows))
        }
        val list = o?.optJSONArray("kept") ?: return RuneKept()
        return RuneKept.of((0 until list.length()).mapNotNull { list.opt(it) as? String })
    }

    private fun settings(s: JSONObject?): RuneKeysSettings {
        if (s == null) return RuneKeysSettings()
        val b = s.optJSONObject("builder")?.let { d ->
            val grid = RuneGrid.of(d.optString("grid", "a").firstOrNull() ?: 'a') ?: RuneGrid.A
            RuneKeysSettings.Builder(d.optInt("min", 2), d.optInt("max", 3), grid, RuneAngles.of(d.optString("angles")) ?: RuneAngles.ANY,
                d.optBoolean("joined", true), d.optDouble("curves", 0.0), d.optBoolean("rings", true), d.optBoolean("dots", false), d.optBoolean("mirror", false))
        }
        return RuneKeysSettings(b, RuneEnds.of(s.optString("ends")) ?: RuneEnds.ANGLED, s.optDouble("weight", 6.0).let { if (it.isFinite()) it else 6.0 },
            s.optBoolean("dance", true), s.optBoolean("danceSeen", false))
    }

    fun write(kept: RuneKept, s: RuneKeysSettings): JSONObject {
        val c = JSONArray()
        for (row in kept.box.rows()) c.put(JSONArray().put(row.k).put(row.at).put(row.code))
        val set = JSONObject().put("ends", s.ends.raw).put("weight", s.lineWeight).put("dance", s.dance).put("danceSeen", s.danceSeen)
        s.builder?.let { b ->
            set.put("builder", JSONObject().put("min", b.min).put("max", b.max).put("grid", b.grid.raw.toString()).put("angles", b.angles.raw)
                .put("joined", b.joined).put("curves", if (b.curves.isFinite()) b.curves else 0.0).put("rings", b.rings).put("dots", b.dots).put("mirror", b.mirror))
        }
        return JSONObject().put("v", 1).put("kept", JSONArray(kept.lines))
            .put("box", JSONObject().put("n", kept.box.n).put("gone", kept.box.gone).put("c", c)).put("set", set)
    }
}

/*
 * The rune keyboard's state for the app: core's RuneKeyboard, read from the book and written back on every change,
 * with the glass told each time (onChanged), so the rune at its middle moves as keys are pressed. One for the app.
 * Everything here runs on the main thread.
 */
class RuneKeys(private val book: Book) {
    /** Called after every change to the record: the lead sets it to GlassView.read(). */
    var onChanged: (() -> Unit)? = null

    var keyboard: RuneKeyboard = make()
        private set

    /** Bumped on every change, so a composable that reads it is drawn again. */
    var version by mutableIntStateOf(0)
        private set
    /** Bumped when the keys take a new sheet (a new sheet, "more like these", a control, the record read again). */
    var sheetVersion by mutableIntStateOf(0)
        private set

    private fun make(): RuneKeyboard {
        val (kept, settings) = RuneRecord.read(book.json(Book.RUNES))
        return RuneKeyboard(settings, kept, book.seed(), java.security.SecureRandom().nextInt().toLong() and 0xffffffffL)
    }

    private fun save() {
        book.put(Book.RUNES, RuneRecord.write(keyboard.kept, keyboard.settings))
        version++
        onChanged?.invoke()
    }

    val user: Rune get() = keyboard.user
    val settings: RuneKeysSettings get() = keyboard.settings

    /** A key pressed: its rune kept. True if it was new. */
    fun keep(r: Rune): Boolean = keyboard.keep(r).also { if (it) save() }
    /** Delete: the last rune typed taken back, while it is still whole. */
    fun takeBack(): Boolean = keyboard.takeBack().also { if (it) save() }
    fun shuffle() { keyboard.shuffle(); sheetVersion++ }
    fun moreLike() { keyboard.moreLike(); sheetVersion++ }

    fun settings(s: RuneKeysSettings) {
        val was = keyboard.settings
        if (s == was) return
        if (s.builder != was.builder) { keyboard.builder(s.builder); sheetVersion++ }
        keyboard.settings = s
        save()
    }

    /** The keyboard seen for the first time: its settings are written down, so the glass draws the rune with the
     *  ends the keys show. */
    fun settle() { if (book.json(Book.RUNES)?.optJSONObject("set") == null) save() }

    /** The record changed from outside (the declaration deleted it): read again. Delete then has nothing to take back. */
    fun reload() { keyboard = make(); sheetVersion++; version++; onChanged?.invoke() }

    // ---------------------------------------------------------------- meeting the rune

    /** Whether the user has met their rune (core's RuneIntro): once only. */
    val met: Boolean get() { version; return book.prefs.getBoolean(MET, false) }   // version: a composable that reads it is drawn again
    fun met() { if (!met) { book.prefs.edit().putBoolean(MET, true).apply(); version++ } }

    /** An open begins: whoever has kept a rune has met theirs. Before version code 3 the keyboard could be opened from
     *  the ledger with the rune not met, and Lines, which waits on both, never came. */
    fun opened() { if (!met && keyboard.kept.box.cells.isNotEmpty()) met() }

    // ---------------------------------------------------------------- the dance's ear

    /** Listen is feeding sound now: the keys may start to dance. Goes false a second after the last dance(). */
    var listening by mutableStateOf(false)
        internal set
    internal var low = 0.0
    internal var mid = 0.0
    internal var fedAt = 0L

    /** Sound for the keys to dance to, from Listen: one level, 0 to 1, called as often as Listen has one (each frame
     *  or so), on the main thread. Unfed, the keys are a plain keyboard. */
    fun dance(level: Float) = dance(level, level)

    /** The same with Listen's two lowest bands, each 0 to 1, where it has them. */
    fun dance(low: Float, mid: Float) {
        this.low = low.toDouble(); this.mid = mid.toDouble(); fedAt = SystemClock.uptimeMillis()
        if (!listening) listening = true
    }

    companion object {
        /** Whether the rune's introduction has been shown: a boolean in the book's preferences. */
        const val MET = "rune.met"
        /** How long after the last dance() the keys still count Listen as on. */
        const val FED_MS = 1000L

        @Volatile private var one: RuneKeys? = null
        fun of(c: Context): RuneKeys = one ?: synchronized(this) { one ?: RuneKeys(Book.of(c)).also { one = it } }
    }
}
