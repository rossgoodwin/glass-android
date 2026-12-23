package com.rossgoodwin.glass.transit

import android.content.Context
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.transit.Certificate
import com.rossgoodwin.glass.core.transit.Legends
import com.rossgoodwin.glass.core.transit.Orb
import com.rossgoodwin.glass.core.transit.PostingWords
import com.rossgoodwin.glass.core.transit.Wreck

/*
 * Trip's words handed to core, which holds none a user reads. The display's (Legends) and the notifications'
 * (PostingWords) come from the app's strings. The certificate's sheet and the crash report are long texts the iOS app
 * holds in its code, not its strings; core carries the same texts, and they are taken from there with the few words
 * the strings also hold put in.
 */
object TransitWords {
    fun legends(c: Context): Legends = Legends(
        names = mapOf(
            Orb.SUN to c.getString(R.string.transit_legend_sun), Orb.MERCURY to c.getString(R.string.transit_legend_mercury),
            Orb.VENUS to c.getString(R.string.transit_legend_venus), Orb.EARTH to c.getString(R.string.transit_legend_earth),
            Orb.MOON to c.getString(R.string.transit_legend_moon), Orb.MARS to c.getString(R.string.transit_legend_mars),
            Orb.JUPITER to c.getString(R.string.transit_legend_jupiter), Orb.SATURN to c.getString(R.string.transit_legend_saturn),
            Orb.URANUS to c.getString(R.string.transit_legend_uranus), Orb.NEPTUNE to c.getString(R.string.transit_legend_neptune),
            Orb.PLUTO to c.getString(R.string.transit_legend_pluto)),
        c = c.getString(R.string.transit_legend_c), kmPerSecond = c.getString(R.string.transit_legend_km_per_second),
        km = c.getString(R.string.transit_legend_km), thousandKm = c.getString(R.string.transit_legend_thousand_km),
        millionKm = c.getString(R.string.transit_legend_million_km), au = c.getString(R.string.transit_legend_au),
        seconds = c.getString(R.string.transit_legend_seconds), minutes = c.getString(R.string.transit_legend_minutes),
        hours = c.getString(R.string.transit_legend_hours), days = c.getString(R.string.transit_legend_days),
        ago = c.getString(R.string.transit_legend_ago), toGo = c.getString(R.string.transit_legend_to_go),
        ahead = c.getString(R.string.transit_legend_ahead), system = c.getString(R.string.transit_legend_system),
        own = c.getString(R.string.transit_legend_own), behind = c.getString(R.string.transit_legend_behind))

    /** The notifications' words. The crash's own line is the recorder's (wreck). */
    fun postings(c: Context): PostingWords = PostingWords(
        warningTitle = c.getString(R.string.transit_notice_warning_title), warning = c.getString(R.string.transit_notice_warning),
        ringWarning = c.getString(R.string.transit_notice_warning_rings), minute = c.getString(R.string.transit_notice_minute),
        minutes = c.getString(R.string.transit_notice_minutes), crashTitle = c.getString(R.string.transit_notice_crash_title),
        crash = c.getString(R.string.transit_notice_crash), arrivalTitle = c.getString(R.string.transit_notice_arrival_title),
        arrived = c.getString(R.string.transit_notice_arrived), certificate = c.getString(R.string.transit_notice_certificate))

    /** The certificate's sheet: core's text, under the title and the office the card shows. */
    fun certificate(c: Context): Certificate.Words = Certificate.Words.draft.copy(
        title = c.getString(R.string.transit_certificate_title), kicker = c.getString(R.string.transit_certificate_kicker))

    /** The crash report's words: core's text. */
    @Suppress("UNUSED_PARAMETER")
    fun wreck(c: Context): Wreck.Words = Wreck.Words.draft
}
