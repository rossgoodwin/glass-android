package com.rossgoodwin.glass.notes

import com.rossgoodwin.glass.core.notes.Notes
import com.rossgoodwin.glass.sky.Sky
import io.github.cosinekitty.astronomy.Body
import io.github.cosinekitty.astronomy.Observer
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.illumination
import io.github.cosinekitty.astronomy.moonPhase

/** The glass's own sky, for the rules in core that can't hold its arithmetic: the notes' facts and "where is Mars". */
object NoteSkies {
    val names: List<String> = Sky.PL.map { it.first }

    /** A body's [azimuth, height] in degrees, as the glass places it; null for no such body or no answer. */
    fun altAz(name: String, ms: Long, lat: Double, lon: Double): DoubleArray? =
        if (name !in names) null
        else try { Sky.altAz(name, Observer(lat, lon, 0.0), Time.fromMillisecondsSince1970(ms)) } catch (e: Exception) { null }

    val glass = Notes.NoteSky(
        names = names,
        altAz = ::altAz,
        moonPhase = { ms -> try { moonPhase(Time.fromMillisecondsSince1970(ms)) } catch (e: Exception) { null } },
        moonLit = { ms -> try { illumination(Body.Moon, Time.fromMillisecondsSince1970(ms)).phaseFraction } catch (e: Exception) { null } },
    )
}
