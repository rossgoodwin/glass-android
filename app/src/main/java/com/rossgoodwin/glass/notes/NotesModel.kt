package com.rossgoodwin.glass.notes

import android.content.Context

/*
 * The model that words the Pilot's notes: the phone's own on-device language model and nothing else. A model that
 * would take the facts off the phone is never one of these.
 *
 * This build carries no such model, so the only one here answers "not available", and the notes never show. A real
 * one goes behind the same two calls.
 */
interface NotesModel {
    /** Whether this phone can write a note right now: it has the model, the model is ready, and it writes the
     *  phone's language. Cheap, and safe on the main thread. */
    fun available(): Boolean

    /** One answer to `prompt`, or null if the model refuses or fails. Called off the main thread; may take seconds. */
    fun write(prompt: String): String?
}

/** No model: this build's only one. */
object NoNotesModel : NotesModel {
    override fun available() = false
    override fun write(prompt: String): String? = null
}

/*
 * What the model is told before the facts, and the further words a note may never use. Neither is in the source: both
 * are read from the app's assets, and a build without them writes no notes whatever model it has.
 */
class NotesBrief(val instructions: String, val held: List<String>) {
    companion object {
        const val INSTRUCTIONS = "notes/instructions.txt"
        const val HELD = "notes/held.txt"      // one word or phrase a line

        fun read(c: Context): NotesBrief? {
            val text = asset(c, INSTRUCTIONS)?.trim().orEmpty()
            if (text.isEmpty()) return null
            val held = asset(c, HELD)?.lines()?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }.orEmpty()
            return NotesBrief(text, held)
        }

        private fun asset(c: Context, name: String): String? =
            try { c.assets.open(name).use { it.readBytes().toString(Charsets.UTF_8) } } catch (e: java.io.IOException) { null }
    }
}
