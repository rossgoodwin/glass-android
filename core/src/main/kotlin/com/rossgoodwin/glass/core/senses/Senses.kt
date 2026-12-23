package com.rossgoodwin.glass.core.senses

/*
 * What the glass does with the sensors a device reports. Ported from Glass for iOS (GlassCore's Senses). Android
 * devices differ in what they carry: some report no compass (magnetometer), some no barometer, some no vibrator. The
 * rule goes by what the device reports, never by what it calls itself. The app hands in the sensor manager's answers
 * (the app's SensesBook); nothing here reads a sensor, so it runs on any JVM and its tests hold it.
 *
 * - No compass: nothing turns and north stays at the top of the glass; the attitude is read against an arbitrary
 *   heading, so the glass still leans with the device. The user is told once, in Settings (settings.compass.none).
 *   Never a card: the one-introduction-an-open rule stays for the cards that ask something.
 * - No motion at all (an emulator with its sensors off): the glass holds still as it draws, and nothing is said,
 *   since there is no compass to miss on a device that can't tell which way up it is.
 * - No barometer: Pressure stays empty.
 * - No boarding pass: no boarding pass card, no prompt; the pass itself works and its time shows in the app.
 * - No haptics: nothing plays and nothing is kept.
 */
object Senses {
    /** What the device reports, read once a run. */
    data class Report(
        /** The fused attitude: a rotation vector of either kind (the gyroscope and accelerometer fused). */
        val motion: Boolean,
        /** A magnetometer, and the rotation vector that turns with it. */
        val compass: Boolean,
        /** A pressure sensor (the barometer). */
        val barometer: Boolean,
        /** The boarding pass may be posted (an ongoing notification on Android). */
        val live: Boolean,
        /** A vibrator reports. */
        val haptics: Boolean,
    ) {
        companion object {
            /** A phone today: everything. */
            val phone = Report(motion = true, compass = true, barometer = true, live = true, haptics = true)
            /** A device with no compass, no barometer, no boarding pass and no haptics: the barest Glass runs on. */
            val bare = Report(motion = true, compass = false, barometer = false, live = false, haptics = false)
            /** Nothing reports. */
            val none = Report(motion = false, compass = false, barometer = false, live = false, haptics = false)
        }
    }

    /** Which way the glass's compass card stands. */
    enum class Heading {
        /** It turns with the device's heading (corrected to true north at the place). */
        turns,
        /** North stays at the top: no compass reports. */
        northUp,
    }

    /** The reference the attitude is asked against: the rotation vector (magnetic north), or the game rotation vector
     *  (an arbitrary heading). */
    enum class Frame { magneticNorth, arbitrary }

    fun heading(r: Report): Heading = if (r.motion && r.compass) Heading.turns else Heading.northUp

    fun frame(r: Report): Frame = if (r.compass) Frame.magneticNorth else Frame.arbitrary

    /** Whether the glass leans with the device. */
    fun leans(r: Report): Boolean = r.motion

    /** Whether Settings says that north stays at the top: a device that tells which way up it is but not which way it
     *  faces. A device with no motion at all says nothing. */
    fun tellsNoCompass(r: Report): Boolean = r.motion && !r.compass

    /** The key of Settings' line where it shows. */
    const val noCompassKey = "settings.compass.none"

    /** Whether the boarding pass may be offered (its card, then the notification). */
    fun live(r: Report): Boolean = r.live

    /** Whether Pressure can read anything. */
    fun pressure(r: Report): Boolean = r.barometer

    /** The Debug launch flag's names for a report (`senses.as phone|bare|none|nocompass`): an emulator reports
     *  everything, so a device with less is looked at this way. Null for anything else (the device's own report
     *  stands). */
    fun named(s: String?): Report? = when (s) {
        "phone" -> Report.phone
        "bare" -> Report.bare
        "none" -> Report.none
        "nocompass" -> Report(motion = true, compass = false, barometer = true, live = true, haptics = true)
        else -> null
    }
}
