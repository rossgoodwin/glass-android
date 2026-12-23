package com.rossgoodwin.glass.transit

import android.content.SharedPreferences
import com.rossgoodwin.glass.core.transit.Flight
import com.rossgoodwin.glass.core.transit.Warned
import com.rossgoodwin.glass.core.transit.Warning

/*
 * Trip on the phone (`Transit` in the code): its records, in the app's own preferences (Book.of(context).prefs).
 *
 *   transit.met       whether Trip has come up (core's Opening): the declaration's `tripMet` row
 *   transit.flight    the flight as JSON (core's Flight: the craft, its plan, its log): the `trip` row
 *   transit.warning   the crash warning chosen, in minutes (core's Warning): the `trip` row
 *   transit.warned    the crash warning last left with Android, as JSON (core's Warned): the `tripNotices` row
 *   transit.asked     that the card before Android's notification prompt was seen: the `tripNotices` row. Android's
 *                     own; it cannot say whether it has asked before, so Glass keeps that it has
 *   transit.radio     the radio's choice (0 off, 1 N. Hell's music, 2 the microphone): the `tripSound` row
 *   transit.hum       the engine hum's switch: the `tripSound` row
 *
 * Nothing runs the flight while Glass is closed: the flight kept is the craft as it last stood, and the autopilot's
 * steps depend only on the flight, so advancing the kept one to now gives the same craft as if Glass had stayed open.
 */
object TransitBook {
    const val MET = "transit.met"
    const val FLIGHT = "transit.flight"
    const val WARNING = "transit.warning"
    const val WARNED = "transit.warned"
    const val ASKED = "transit.asked"
    const val RADIO = "transit.radio"
    const val HUM = "transit.hum"

    /** Every key, by the declaration's row that holds it. */
    val rows: Map<String, List<String>> = linkedMapOf(
        "tripMet" to listOf(MET), "trip" to listOf(FLIGHT, WARNING), "tripNotices" to listOf(WARNED, ASKED), "tripSound" to listOf(RADIO, HUM))

    fun met(p: SharedPreferences): Boolean = p.getBoolean(MET, false)
    fun meet(p: SharedPreferences) { p.edit().putBoolean(MET, true).apply() }

    /** The flight kept, or null if there is none or it no longer reads: then the craft starts again over the Earth. */
    fun flight(p: SharedPreferences): Flight? {
        val s = try { p.getString(FLIGHT, null) } catch (e: ClassCastException) { null } ?: return null
        return try { Flight.fromJson(s) } catch (e: Exception) { null }
    }
    fun keep(p: SharedPreferences, f: Flight) { p.edit().putString(FLIGHT, f.toJson()).apply() }

    fun warning(p: SharedPreferences): Warning = try { Warning.of(p.getInt(WARNING, 0)) } catch (e: ClassCastException) { null } ?: Warning.OFF
    fun warn(p: SharedPreferences, w: Warning) { p.edit().putInt(WARNING, w.minutes).apply() }

    /** The warning last left with Android, so one approach is warned of once (core's Postings). */
    fun warned(p: SharedPreferences): Warned? {
        val s = try { p.getString(WARNED, null) } catch (e: ClassCastException) { null } ?: return null
        return try { Warned.fromJson(s) } catch (e: Exception) { null }
    }
    fun keepWarned(p: SharedPreferences, w: Warned?) {
        p.edit().apply { if (w == null) remove(WARNED) else putString(WARNED, w.toJson()) }.apply()
    }

    fun asked(p: SharedPreferences): Boolean = p.getBoolean(ASKED, false)
    fun ask(p: SharedPreferences) { p.edit().putBoolean(ASKED, true).apply() }

    /** The radio's choice kept: 0 off, 1 N. Hell's music, 2 the microphone. */
    fun radio(p: SharedPreferences): Int = try { p.getInt(RADIO, 0) } catch (e: ClassCastException) { 0 }
    fun radio(p: SharedPreferences, choice: Int) { p.edit().putInt(RADIO, choice).apply() }

    /** The hum's switch: on until switched off. */
    fun hum(p: SharedPreferences): Boolean = p.getBoolean(HUM, true)
    fun hum(p: SharedPreferences, on: Boolean) { p.edit().putBoolean(HUM, on).apply() }

    // ---------------------------------------------------------------- the declaration's deletes, a row each
    fun forgetMet(p: SharedPreferences) { p.edit().remove(MET).apply() }
    fun forgetFlight(p: SharedPreferences) { p.edit().remove(FLIGHT).remove(WARNING).apply() }
    fun forgetNotices(p: SharedPreferences) { p.edit().remove(WARNED).remove(ASKED).apply() }
    fun forgetSound(p: SharedPreferences) { p.edit().remove(RADIO).remove(HUM).apply() }
}
