package com.rossgoodwin.glass.core.units

import kotlin.math.max

/*
 * The units the readings print in. Ported from Glass for iOS (GlassCore's Units). The page's S.units, c or f: the
 * Air's figure in degrees Celsius or Fahrenheit.
 *
 * The rule: the units are the temperature's alone. Wind reads in knots and Pressure in hectopascals for every user.
 *
 * Which of the two: the user's own choice once made (a kept record, the declaration's `units` row), else what the
 * phone says. The phone's facts come in as plain values, read by the app (its locale), so the rule runs on any JVM:
 *   - the phone's own temperature setting, where it has one (the locale's `mu` keyword), which a user can change;
 *   - the region, where that says nothing: Fahrenheit in the United States and its territories and the few countries
 *     that keep it (CLDR's unit preferences for temperature);
 *   - then the measurement system (US customary: Fahrenheit), then Celsius.
 *
 * Distances (the Sea's "how far the forecast place is") are apart from the switch: miles where the phone measures the
 * US way, kilometers everywhere else.
 */
enum class TempUnit {
    c, f;

    /** The page's S.units value (the glass's Readings.units). */
    val units: String get() = name
    /** The key for the unit's words on the settings' control, looked up whole (never as a format). */
    val nameKey: String get() = "settings.units.$name"
    /** A figure in °C as this unit gives it, unrounded. */
    fun fromCelsius(celsius: Double): Double = if (this == f) celsius * 9 / 5 + 32 else celsius

    companion object {
        /** From a stored value or the page's; null for anything else. */
        fun read(s: String?): TempUnit? = s?.lowercase()?.let { v -> entries.firstOrNull { it.name == v } }
    }
}

/** What the phone says about how its owner measures, as the app reads it from the locale. Any of it may be missing. */
data class RegionFacts(
    /** The phone's temperature setting: "fahrenheit" or "celsius" (anything else counts as missing). */
    val temperature: String? = null,
    /** The region's code ("US", "GB"), ISO 3166 alpha-2. */
    val region: String? = null,
    /** The measurement system: "ussystem", "uksystem" or "metric" (CLDR's names). */
    val system: String? = null,
)

/** A distance as a card prints it: a whole figure, 1 at least, and whether it is in miles. */
data class Distance(val figure: Int, val miles: Boolean)

object Units {
    /** The regions whose default is Fahrenheit: the United States, its territories, and the countries CLDR lists for
     *  it (the Bahamas, Belize, the Cayman Islands, Palau, the Marshall Islands, Micronesia, Liberia). */
    val fahrenheit: Set<String> = setOf("US", "PR", "GU", "VI", "AS", "MP", "UM", "BS", "BZ", "KY", "PW", "MH", "FM", "LR")

    /** The phone's own unit, from its facts. */
    fun phone(f: RegionFacts): TempUnit {
        when (f.temperature?.lowercase()) {
            "fahrenheit" -> return TempUnit.f
            "celsius" -> return TempUnit.c
        }
        val r = f.region?.uppercase()
        if (!r.isNullOrEmpty()) return if (r in fahrenheit) TempUnit.f else TempUnit.c
        return if (f.system?.lowercase() == "ussystem") TempUnit.f else TempUnit.c
    }

    /** The unit the readings print in: the user's choice once made, else the phone's. */
    fun now(chosen: TempUnit?, phone: RegionFacts): TempUnit = chosen ?: phone(phone)

    // ---------------------------------------------------------------- distances

    const val KM_PER_MILE = 1.609344

    /** Whether distances read in miles: only where the phone measures the US way. Kilometers everywhere else, the
     *  United Kingdom included (as Glass for iOS has it). */
    fun miles(f: RegionFacts): Boolean = f.system?.lowercase() == "ussystem"

    /** A distance in whole kilometers or miles, as the phone measures (1 at least). */
    fun distance(km: Double, f: RegionFacts): Distance {
        val mi = miles(f)
        val v = if (mi) km / KM_PER_MILE else km
        return Distance(max(1, Math.round(if (v.isFinite()) v else 0.0).toInt()), mi)
    }
}
