package com.rossgoodwin.glass.core.instruments

/*
 * The altitude a user types in, for Pressure. The barometer reads the pressure where the phone is, and an altitude
 * brings it to sea level. Android gives an approximate location no altitude, so Glass has only what it can work out:
 * the height of the ground at the rounded place, which comes with the weather's answer, or, failing that, an altitude
 * from the weather's sea-level pressure and the barometer's own reading. Either can miss the phone's real height (a
 * tall building, a hillside inside the same kilometer), so the user can type the altitude instead, once, and it is
 * kept on the phone (the declaration's `altitude` row) until changed or deleted.
 *
 * The order: the typed figure, then the ground's height, then the altitude worked out from the weather's pressure.
 *
 * Kept in whole meters. Shown in feet or meters, by the app's units.
 */
object TypedAltitude {
    /** The lowest a typed altitude may stand, meters: below the Dead Sea's shore (about -430 m). */
    const val LOW = -450.0
    /** The highest, meters: above Everest's summit (8,849 m). */
    const val HIGH = 9000.0
    /** Meters in a foot. */
    const val FOOT = 0.3048

    enum class Unit { METERS, FEET }

    /** Feet where the measurement system is US customary ("ussystem"), else meters. */
    fun unit(system: String?): Unit = if (system?.lowercase() == "ussystem") Unit.FEET else Unit.METERS

    /** The app's units as a unit: meters for metric, feet otherwise. */
    fun unit(metric: Boolean): Unit = if (metric) Unit.METERS else Unit.FEET

    /** A figure as typed, in `unit`, to whole meters to keep; null for anything outside LOW..HIGH or not finite. */
    fun meters(typed: Double, unit: Unit): Int? {
        if (!typed.isFinite()) return null
        val m = if (unit == Unit.FEET) typed * FOOT else typed
        if (m < LOW || m > HIGH) return null
        return Readings.away(m).toInt()
    }

    /** A kept figure (meters) in `unit`, whole. */
    fun shown(meters: Int, unit: Unit): Int = if (unit == Unit.FEET) Readings.away(meters / FOOT).toInt() else meters

    /** A kept value read back: null for anything missing, not a number, or outside LOW..HIGH (never trusted blindly). */
    fun read(v: Any?): Double? {
        val m = (v as? Number)?.toDouble() ?: return null
        return if (m.isFinite() && m >= LOW && m <= HIGH) m else null
    }

    /** A device's own altitude before a typed one, where a device gives one. Glass for Android asks none of the
     *  phone (see `pick`); the rule is kept as the iOS app has it. */
    fun used(device: Double?, typed: Double?): Double? = device ?: typed

    /** Where the altitude in use came from. */
    enum class From {
        /** The user typed it. */
        TYPED,
        /** The height of the ground at the rounded place, from the weather's answer. */
        GROUND,
        /** Worked out from the weather's sea-level pressure and the barometer's own reading. */
        WEATHER,
    }

    /** The altitude the reduction uses, and where it came from: the typed one first, then the ground's height, then
     *  the one worked out from the weather's pressure; null with none. */
    fun pick(typed: Double?, ground: Double?, weather: Double?): Pair<From, Double>? = when {
        typed != null -> From.TYPED to typed
        ground != null -> From.GROUND to ground
        weather != null -> From.WEATHER to weather
        else -> null
    }

    /** How long the barometer reads with no altitude before the app offers to have one typed, milliseconds. */
    const val WAIT = 20_000L
}
