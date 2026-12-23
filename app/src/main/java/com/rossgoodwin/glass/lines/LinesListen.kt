package com.rossgoodwin.glass.lines

import android.content.Context
import android.os.SystemClock
import com.rossgoodwin.glass.core.lines.LinesDance
import com.rossgoodwin.glass.core.lines.LinesPrint
import com.rossgoodwin.glass.core.lines.LinesRoom
import com.rossgoodwin.glass.core.lines.LinesSound
import com.rossgoodwin.glass.core.listen.ListenRules
import com.rossgoodwin.glass.listen.Listen

/*
 * Lines' dancing on the phone: Listen feeds it, as it feeds the glass's graph. Lines' screen asks this once a frame
 * (the print's songFn, which the tree reads after it), and it answers from whichever source Listen plays:
 *   - N. Hell's music: the piece and how far into it (SongPlayer.now), and the piece's figures from its bands file
 *     in the app (assets/lines/bands/<name>.bands.bin), through LinesSound into LinesDance, as the page dances to a
 *     song it carries. Nothing here hears the music; it looks up where it is.
 *   - The microphone: Glass's ear's four figures and its gate, as the graph gets them, through LinesRoom's hand-over.
 * Nothing else. Nothing kept, nothing new read: the microphone is the one Listen already opened, for the same four
 * figures. With animations removed nothing dances.
 */
class LinesListen(private val listen: Listen, still: Boolean, bands: (String) -> LinesDance.Bands?) {
    val sound = LinesSound(bands)
    val room = LinesRoom {
        if (listen.on && !listen.paused && listen.source == ListenRules.Source.ROOM) {
            val l = listen.levels()
            LinesRoom.Reading(List(l.size) { l[it].toDouble() }, listen.gate().toDouble())
        } else null
    }

    init {
        sound.dance.allowed = { !still }
        sound.dance.room = { held -> room.now(SystemClock.uptimeMillis().toDouble(), held) }
    }

    /** Hands the walk's print its song: the frame's share and bands, each frame it draws. */
    fun feed(print: LinesPrint) { print.songFn = { frame() } }

    private fun frame(): LinesPrint.Song? {
        val now = if (listen.on && !listen.paused && listen.source == ListenRules.Source.SONGS) listen.songs.now() else null
        sound.player(now?.let { LinesSound.Now(it.first, it.second) })
        return sound.now(SystemClock.uptimeMillis().toDouble())
    }

    companion object {
        const val FOLDER = "lines/bands"
        /** A piece's figures, from the app's assets: null if it has none (it plays, and nothing dances). */
        fun bands(c: Context, name: String): LinesDance.Bands? {
            val d = try { c.assets.open("$FOLDER/$name.bands.bin").use { it.readBytes() } } catch (e: java.io.IOException) { return null }
            val b = LinesDance.Bands(d)
            return if (b.ok) b else null
        }
    }
}
