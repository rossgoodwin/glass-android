package com.rossgoodwin.glass.core.astrology

import com.rossgoodwin.glass.core.apple.Apple

/*
 * Astrology's rules: what the Astrology view keeps, when the zodiac shows on the glass, and the date picked for a
 * user who won't give one. Ported from Glass for iOS (GlassCore's Astrology). Logic only: the view and its words live
 * in the app.
 *
 * The rules:
 *   - No zodiac without a birth date. The app asks for one, in the Astrology view and nowhere else.
 *   - Won't give one: the app picks a random date and tells the user which. The picked date is a record like a given
 *     one, and the view lets them swap it for their own.
 *   - The zodiac has its own switch, and the switch wins at every tier of the sky test, the compass included. The
 *     test never gates it (so SkyLayer.zodiac belongs to no tier's `adds`).
 *   - Three choices: read it by (tropical, sidereal by Lahiri, the constellations with Ophiuchus), draw it by (true
 *     bearings as a hoop, the traditional flat ring), and Placidus houses. The glass's own rules for them are the
 *     app's Zodiac's (the constellations always by true bearings; with no place the flat ring stands in; houses only
 *     with a place). The houses are the sky's over the phone's place now, so no time or place of birth is asked.
 *
 * One record, with its row on the declaration; deleting it takes the zodiac off the glass and brings the birth date's
 * question back.
 *
 * The Sun's sign for a date needs the astronomy library, which the app has and this module doesn't: it is the app's
 * AstrologySun.
 */

/** A calendar date, Gregorian, with no time and no zone: the birth date as given or picked. */
data class BirthDate(val year: Int, val month: Int, val day: Int) {
    /** Days since 1970-01-01 (Apple.civil). */
    val days: Int get() = Apple.civil(year, month, day)

    /** Noon UTC on the date, in milliseconds: the moment the date's Sun is read at, with no time of birth asked. */
    val noon: Long get() = days.toLong() * 86_400_000L + 43_200_000L

    companion object {
        /** The date `days` after 1970-01-01 (Howard Hinnant's civil_from_days), the other way from Apple.civil. */
        fun ofDays(z0: Int): BirthDate {
            val z = z0 + 719_468
            val era = (if (z >= 0) z else z - 146_096) / 146_097
            val doe = z - era * 146_097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146_096) / 365
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val d = doy - (153 * mp + 2) / 5 + 1
            val m = if (mp < 10) mp + 3 else mp - 9
            return BirthDate(yoe + era * 400 + (if (m <= 2) 1 else 0), m, d)
        }
    }
}

/** How the zodiac is divided: the Astrology view's "Read it by". `raw` is what the glass's Zodiac takes. */
enum class ZodiacRead(val raw: String) {
    trop("trop"), sid("sid"), con("con");

    val nameKey: String get() = "astrology.read.$raw"

    companion object { fun of(raw: String?): ZodiacRead? = entries.firstOrNull { it.raw == raw } }
}

/** How it is drawn: "Draw it by". `raw` is what the glass's Zodiac takes for its wheel. */
enum class ZodiacDraw(val raw: String) {
    hoop("true"), ring("trad");

    val nameKey: String get() = "astrology.draw.$name"

    companion object { fun of(raw: String?): ZodiacDraw? = entries.firstOrNull { it.raw == raw } }
}

/** Astrology's row on the declaration: the switch, the birth date and whether the app picked it, and the three
 *  choices. The defaults: tropical, by true bearings, no houses. */
data class AstrologyRecord(
    /** The view's own switch: the zodiac on the glass. */
    val on: Boolean = false,
    val birth: BirthDate? = null,
    /** The app picked the date, since the user wouldn't give one. */
    val picked: Boolean = false,
    val read: ZodiacRead = ZodiacRead.trop,
    val draw: ZodiacDraw = ZodiacDraw.hoop,
    val houses: Boolean = false,
) {
    /** The record as the store keeps it, in the shape Glass for iOS keeps its own: six values, the date as three
     *  numbers, absent with no date. */
    fun fields(): Map<String, Any> = buildMap {
        put(ON, on)
        birth?.let { put(BIRTH, mapOf(YEAR to it.year, MONTH to it.month, DAY to it.day)) }
        put(PICKED, picked); put(READ, read.raw); put(DRAW, draw.raw); put(HOUSES, houses)
    }

    companion object {
        const val ON = "on"
        const val BIRTH = "birth"
        const val YEAR = "year"
        const val MONTH = "month"
        const val DAY = "day"
        const val PICKED = "picked"
        const val READ = "read"
        const val DRAW = "draw"
        const val HOUSES = "houses"

        /** The record from its stored values, or null if any but the date is missing or unreadable (the caller then
         *  counts it as none kept). A date with a part missing is unreadable too. */
        fun read(on: Boolean?, birth: Boolean, year: Int?, month: Int?, day: Int?, picked: Boolean?, read: String?, draw: String?, houses: Boolean?): AstrologyRecord? {
            val r = ZodiacRead.of(read) ?: return null
            val d = ZodiacDraw.of(draw) ?: return null
            if (on == null || picked == null || houses == null) return null
            val b = if (birth) BirthDate(year ?: return null, month ?: return null, day ?: return null) else null
            return AstrologyRecord(on, b, picked, r, d, houses)
        }
    }
}

/** What the glass is handed (the arguments of its Scene.chart). */
data class ZodiacChart(val birth: Boolean, val zodiac: String, val wheel: String, val houses: String?)

object Astrology {
    /** The earliest year a picked date falls in. */
    const val FIRST_YEAR = 1900

    /** Whether the glass draws the zodiac: the switch and a birth date (given or picked), and nothing else. The sky
     *  test's tier has no say, which is why this takes none. */
    fun shows(r: AstrologyRecord): Boolean = r.on && r.birth != null

    /** The record as the glass takes it. */
    fun chart(r: AstrologyRecord): ZodiacChart = ZodiacChart(shows(r), r.read.raw, r.draw.raw, if (r.houses) "plac" else null)

    /** The date picked for a user who won't give one: any day from 1 January `FIRST_YEAR` to the last day of the year
     *  before `thisYear`, each as likely as the next, from one roll (any 32 bits, read as a number from 0 up). */
    fun pick(roll: Long, thisYear: Int): BirthDate {
        val first = Apple.civil(FIRST_YEAR, 1, 1); val end = Apple.civil(maxOf(thisYear, FIRST_YEAR + 1), 1, 1)
        return BirthDate.ofDays(first + ((roll and 0xffffffffL) % (end - first)).toInt())
    }

    /** The user gave a date: kept as theirs, and the zodiac goes on (it shows once there is a date). */
    fun given(r: AstrologyRecord, d: BirthDate): AstrologyRecord = r.copy(birth = d, picked = false, on = true)

    /** The user wouldn't give one: a date picked from the roll, kept like a given one and marked as picked, and the
     *  zodiac goes on. A record that already has a date keeps it. */
    fun declined(r: AstrologyRecord, roll: Long, thisYear: Int): AstrologyRecord =
        if (r.birth != null) r else r.copy(birth = pick(roll, thisYear), picked = true, on = true)

    /** The switch moved. Turned on with no date, that counts as not giving one: a date is picked (and the view says
     *  which), since no zodiac shows without a date. */
    fun switched(r: AstrologyRecord, on: Boolean, roll: Long, thisYear: Int): AstrologyRecord =
        if (on && r.birth == null) declined(r, roll, thisYear) else r.copy(on = on)
}
