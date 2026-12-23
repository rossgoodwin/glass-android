package com.rossgoodwin.glass.notes

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.notes.Notes
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/*
 * One note for the sky as it stands, written by the phone's own model from the facts core lists (Notes), and checked
 * against them before it shows.
 *
 * Nothing is kept: the note and its facts live in memory and go when Glass closes. It's written off the main thread,
 * so a frame never waits on it, and shows only once checked. With no model, the model not ready, or nothing to tell it
 * (NotesBrief), nothing shows. The compass sky gets a fixed line, never the model.
 *
 *   val notes = NoteWriter(brief = NotesBrief.read(context))   // this build: no model, so no note is written
 *   NoteFoot(notes, tier) { now -> Notes.facts(tier, place, now, NoteSkies.glass, pressure, trend) }
 *
 * NoteFoot is the band where the instruments are read out (the Instruments card): it shows only where `band(tier)`
 * says a band is kept, and asks for the note for the sky as it stands when it comes up.
 */
class NoteWriter(
    private val model: NotesModel = NoNotesModel,
    private val brief: NotesBrief? = null,
    private val worker: Executor = Executors.newSingleThreadExecutor { r -> Thread(r, "glass-notes").apply { isDaemon = true } },
    private val main: Executor = Handler(Looper.getMainLooper()).let { h -> Executor { r -> h.post(r) } },
) {
    /** The checked note, or null while writing or with none. Compose reads it as state. */
    var text: String? by mutableStateOf(null); private set
    /** The compass sky's line shows instead of a note. */
    var compass: Boolean by mutableStateOf(false); private set

    /** Whether this phone writes notes at all, read once. */
    val canWrite: Boolean = brief != null && try { model.available() } catch (e: RuntimeException) { false }

    private var key: String? = null
    private var turn = 0
    /** A debug build's fixed note (NoteFlags), shown in place of a written one so the band can be seen on a device
     *  with no model. Never set in a build for testers or for production. */
    private var stood: String? by mutableStateOf(null)
    fun stand(note: String?) { stood = note?.trim()?.takeIf { it.isNotEmpty() }; drop() }

    /** Whether the screen keeps a band for a note at this sky. */
    fun band(tier: GoatTier?): Boolean = when (Notes.plan(tier)) {
        Notes.Plan.NONE -> false
        Notes.Plan.COMPASS -> true
        Notes.Plan.WRITE -> canWrite || stood != null
    }

    /** The band has opened on these facts: the note it has stands if the sky hasn't moved on; otherwise a new one
     *  gets written. Main thread. */
    fun wanted(tier: GoatTier?, facts: Notes.Facts, ms: Long) {
        when (Notes.plan(tier)) {
            Notes.Plan.NONE -> { compass = false; drop() }
            Notes.Plan.COMPASS -> { compass = true; drop() }
            Notes.Plan.WRITE -> {
                compass = false
                stood?.let { drop(); text = it; return }
                val b = brief
                if (!canWrite || b == null || facts.isEmpty) { drop(); return }
                val k = Notes.key(facts, ms)
                if (k == key) return
                drop(); key = k
                val mine = turn
                worker.execute {
                    val note = write(model, b, facts) { mine != turn }
                    main.execute { if (mine == turn && key == k) text = note }
                }
            }
        }
    }

    /** Everything forgotten (no sky any more, or a new one): the next opening writes afresh. */
    fun drop() { turn++; key = null; text = null }

    companion object {
        /** Two tries at a note that passes the check; none if neither does, or the model refuses, or anything else
         *  goes wrong. */
        fun write(model: NotesModel, brief: NotesBrief, f: Notes.Facts, dropped: () -> Boolean = { false }): String? {
            val prompt = brief.instructions + "\n\n" + Notes.prompt(f)
            repeat(2) {
                if (dropped()) return null
                val t = try { model.write(prompt)?.trim() } catch (e: RuntimeException) { null }
                if (t != null && Notes.check(t, f, brief.held)) return t
            }
            return null
        }
    }
}
