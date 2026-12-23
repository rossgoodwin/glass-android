package com.rossgoodwin.glass.instruments

import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import com.rossgoodwin.glass.GlassView
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.instruments.BoardVoice
import com.rossgoodwin.glass.core.instruments.InstrumentVoice
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.sky.Instruments
import com.rossgoodwin.glass.core.units.TempUnit
import com.rossgoodwin.glass.units.UnitsBook
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * TalkBack's words for the eight instruments. The glass's own drawing says nothing to a screen reader, so each
 * instrument gets a line: its name as the ring draws it, and its figure in words, or "No reading" whenever the ring
 * draws nothing there. Core's InstrumentVoice picks which words and with what figure; the words are the app's strings.
 */
object InstrumentWords {
    /** The instruments a touch opens a card for. */
    val CARDS = setOf("tide", "tone")

    /** One instrument: its id (baro, wind, temp, tide, kp, tone, hush, cloud), its name, and what it reads now. */
    data class Line(val id: String, val label: String, val value: String)

    /** All eight, in the ring's order, from the readings as the hub last handed them over (null: none yet). */
    fun lines(c: Context, r: Readings?, now: Long = System.currentTimeMillis()): List<Line> =
        InstrumentVoice.all(r) { id -> r?.have(id, now) == true }.map { (id, said) -> Line(id, label(c, id), value(c, id, said)) }

    fun label(c: Context, id: String): String = c.getString(when (id) {
        "baro" -> R.string.pressure_card_title
        "wind" -> R.string.weather_wind
        "temp" -> R.string.weather_temp
        "cloud" -> R.string.weather_cloud
        "tide" -> R.string.sea_card_title
        "kp" -> R.string.board_kp
        "tone" -> R.string.board_tone
        else -> R.string.board_hush
    })

    fun value(c: Context, id: String, said: InstrumentVoice.Said): String = when (said) {
        is InstrumentVoice.Said.Pressure -> {
            val figure = c.getString(R.string.pressure_voice_value, said.hPa)
            when (said.trend) {
                "rising" -> figure + ", " + c.getString(R.string.pressure_voice_rising)
                "falling" -> figure + ", " + c.getString(R.string.pressure_voice_falling)
                "steady" -> figure + ", " + c.getString(R.string.pressure_voice_steady)
                else -> figure
            }
        }
        is InstrumentVoice.Said.Wind -> c.getString(R.string.weather_voice_wind, said.from, said.knots)
        // in the units the ring prints the Air in (UnitsBook): the same figure, rounded after the change as the ring rounds it
        is InstrumentVoice.Said.Air ->
            if (UnitsBook.now(c) == TempUnit.f) c.getString(R.string.weather_voice_temp_f, Math.round(TempUnit.f.fromCelsius(said.tempC)).toInt())
            else c.getString(R.string.weather_voice_temp, said.celsius)
        is InstrumentVoice.Said.Cloud -> c.getString(R.string.weather_voice_cloud, said.percent)
        is InstrumentVoice.Said.Sea -> c.getString(when {
            said.rising && said.tide -> R.string.sea_voice_rising_tide
            said.rising -> R.string.sea_voice_rising
            said.tide -> R.string.sea_voice_falling_tide
            else -> R.string.sea_voice_falling
        })
        is InstrumentVoice.Said.Board -> when (val b = said.said) {
            is BoardVoice.Said.Kp -> c.getString(R.string.board_voice_kp, b.figure)
            is BoardVoice.Said.ToneUp -> c.getString(R.string.board_voice_tone_up, b.figure)
            is BoardVoice.Said.ToneDown -> c.getString(R.string.board_voice_tone_down, b.figure)
            BoardVoice.Said.ToneEven -> c.getString(R.string.board_voice_tone_even)
            is BoardVoice.Said.Chatter -> c.getString(R.string.board_voice_chatter, b.perSecond)
            BoardVoice.Said.Empty -> c.getString(R.string.board_voice_empty)
        }
        InstrumentVoice.Said.Empty -> c.getString(when (id) {
            "baro" -> R.string.pressure_voice_empty
            "tide" -> R.string.sea_voice_empty
            "wind", "temp", "cloud" -> R.string.weather_voice_empty
            else -> R.string.board_voice_empty
        })
    }

    /** Where an instrument stands on the glass's view, in pixels: left, top, right, bottom. Null when the ring hasn't
     *  placed it or the view has no size yet. */
    fun frame(glass: GlassView, id: String): IntArray? {
        val w = glass.width; val h = glass.height
        if (w == 0 || h == 0) return null
        val st = glass.scene.instruments.live.firstOrNull { it.g.id == id } ?: return null
        val s = min(w, h) / 1000.0; val r = Instruments.R * s
        val x = st.x * s + (w - 1000 * s) / 2; val y = st.y * s + (h - 1000 * s) / 2
        return intArrayOf((x - r).roundToInt(), (y - r).roundToInt(), (x + r).roundToInt(), (y + r).roundToInt())
    }
}

/*
 * TalkBack's elements for the instruments: one unseen box over each instrument where it stands, saying its name and
 * its reading. Lay it over the glass, the same size as the glass. The Sea's and the News tone's carry an action, as a
 * touch on either opens its card (`onOpen`, with the instrument's id); the others open nothing and carry none.
 */
@Composable
fun InstrumentVoices(lines: List<InstrumentWords.Line>, onOpen: ((String) -> Unit)? = null, frame: (String) -> IntArray?) {
    val d = LocalDensity.current
    Box {
        for (l in lines) {
            val f = frame(l.id) ?: continue
            Box(
                Modifier
                    .offset { IntOffset(f[0], f[1]) }
                    .size(with(d) { (f[2] - f[0]).toDp() }, with(d) { (f[3] - f[1]).toDp() })
                    .testTag("instrument.${l.id}")
                    .semantics {
                        contentDescription = l.label; stateDescription = l.value
                        if (onOpen != null && l.id in InstrumentWords.CARDS) onClick { onOpen(l.id); true }
                    }
            )
        }
    }
}
