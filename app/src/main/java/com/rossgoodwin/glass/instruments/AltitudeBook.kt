package com.rossgoodwin.glass.instruments

import android.content.SharedPreferences
import com.rossgoodwin.glass.core.instruments.TypedAltitude
import java.text.NumberFormat
import java.text.ParsePosition
import java.util.Locale

/*
 * The altitude a user types in for Pressure (core's TypedAltitude holds the rules): one whole number of meters in the
 * app's preferences (`altitude.typed`), the declaration's `altitude` row, until changed, cleared or deleted there.
 * PressureSource uses it before the ground's height. Nothing here leaves the phone.
 */
object AltitudeBook {
    /** The record's key: the typed altitude, whole meters. */
    const val TYPED = "altitude.typed"

    fun typed(prefs: SharedPreferences): Double? {
        if (!prefs.contains(TYPED)) return null
        return try { TypedAltitude.read(prefs.getInt(TYPED, 0)) } catch (e: ClassCastException) { null }
    }

    fun keep(prefs: SharedPreferences, meters: Int) { prefs.edit().putInt(TYPED, meters).apply() }
    fun forget(prefs: SharedPreferences) { prefs.edit().remove(TYPED).apply() }

    /** Every key the record writes. */
    val keys = setOf(TYPED)

    /** Meters or feet until the app's units say (the units' seam): feet in the countries that measure height in
     *  them, meters everywhere else. */
    fun metric(l: Locale = Locale.getDefault()): Boolean = l.country.uppercase(Locale.ROOT) !in setOf("US", "LR", "MM")

    /** The kept figure as the field shows it in `unit`, or nothing. */
    fun shown(prefs: SharedPreferences, unit: TypedAltitude.Unit): String =
        typed(prefs)?.let { TypedAltitude.shown(it.toInt(), unit).toString() } ?: ""

    private val plain = Regex("""[+-]?\d+(\.\d+)?""")

    /** A figure as a person types it, in the phone's own way of writing numbers or plainly; null for anything else. */
    fun number(text: String, l: Locale = Locale.getDefault()): Double? {
        val t = text.trim().replace('−', '-')
        if (t.isEmpty()) return null
        val at = ParsePosition(0)
        val n = try { NumberFormat.getNumberInstance(l).parse(t, at) } catch (e: RuntimeException) { null }
        if (n != null && at.index == t.length && at.errorIndex < 0 && n.toDouble().isFinite()) return n.toDouble()
        val bare = t.replace(",", "")
        return if (plain.matches(bare)) bare.toDoubleOrNull() else null
    }

    /**
     * What the field held when the keyboard went: nothing clears the record; a figure in range is kept in whole
     * meters; anything else changes nothing. Returns whether the record changed and the text the field shows next.
     */
    fun commit(prefs: SharedPreferences, text: String, unit: TypedAltitude.Unit, l: Locale = Locale.getDefault()): Pair<Boolean, String> {
        val had = typed(prefs)
        if (text.isBlank()) { if (had != null) forget(prefs); return (had != null) to "" }
        val m = number(text, l)?.let { TypedAltitude.meters(it, unit) } ?: return false to shown(prefs, unit)
        val changed = had?.toInt() != m
        if (changed) keep(prefs, m)
        return changed to TypedAltitude.shown(m, unit).toString()
    }
}
