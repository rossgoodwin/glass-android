package com.rossgoodwin.glass.core.instruments

import java.util.Locale
import kotlin.math.max

/*
 * Which news tone a phone draws. The board sends two in its one copy: `tone`, from news written in English, and
 * `world`, from news in every language GDELT reads. The phone picks between them here, from its own region setting
 * (the app reads it from the phone's locale), never from where it is, and tells nobody: the request to the board stays
 * the same for every phone (Board.headers), and both figures come down whichever one is drawn.
 *
 * The rule:
 *   - a phone whose region is the United States, one of its territories, or the United Kingdom draws the English tone,
 *     and only that one;
 *   - a phone with any other region draws the world's, unless the board sent none or the one it sent is too old to
 *     draw (older than the ring keeps a reading, Readings.AGE_GONE); then it draws the English one, if the board sent
 *     that, sooner than nothing;
 *   - a phone that names no region draws the English tone.
 *
 * The territories: Puerto Rico, Guam, the US Virgin Islands, American Samoa, the Northern Mariana Islands, the Minor
 * Outlying Islands. The United Kingdom is GB alone: Jersey, Guernsey and the Isle of Man carry regions of their own
 * and draw the world's.
 *
 * Each figure is the last day against its own week, in that week's own spread, so the two share a scale and the ring
 * draws either the same way.
 *
 * No dots for the feed's own lag: GDELT's files run behind, the translated ones by most of an hour, so a tone drawn by
 * its reading's age would stand in dots most of the time. Instead the tone draws whole for as long as the board goes
 * on handing it over, and leaves at AGE_GONE like any reading; the dots come only once this phone has stopped hearing
 * from the board (Readings.heard; Readings.old), which is the board's three leaving together.
 *
 * The card says which tone the phone draws and why (`Why`), and how old the reading is, from its own fetch time
 * (`minutes`).
 */
object Tone {
    enum class Reading { ENGLISH, WORLD }

    /** The regions that draw the English tone. */
    val english: Set<String> = setOf("US", "PR", "GU", "VI", "AS", "MP", "UM", "GB")

    /** Past this age the world's tone gives way to the English one: when the ring would let a reading go. */
    const val STALE: Long = Readings.AGE_GONE

    /** The tone a region asks for, before looking at what the board sent. */
    fun wants(region: String?): Reading {
        val r = region?.uppercase(Locale.ROOT)
        if (r.isNullOrEmpty()) return Reading.ENGLISH
        return if (r in english) Reading.ENGLISH else Reading.WORLD
    }

    /** Why a phone draws the tone it does, for the card. */
    enum class Why(val raw: String) {
        /** the region is the United States, one of its territories, or the United Kingdom */
        ENGLISH("english"),
        /** the phone names no region */
        UNSET("unset"),
        /** any other region */
        WORLD("world"),
        /** any other region, but the board sent no world's tone: the English one for now */
        MISSING("missing"),
        /** any other region, but the board's world's tone is older than STALE: the English one for now */
        OLD("old");

        val reading: Reading get() = if (this == WORLD) Reading.WORLD else Reading.ENGLISH
        /** The key for the card's sentence, looked up whole. */
        val key: String get() = "tone.card.which.$raw"
    }

    /** A reading picked from a board: the reading, which of the two it is, and why. */
    data class Pick(val one: Board.One, val why: Why) {
        val reading: Reading get() = why.reading
    }

    /** What the ring holds, for the card: why this tone, and when the board fetched it (ms). */
    data class Shown(val why: Why, val fetched: Long)

    /** The reading to draw from this board, and which it is; null when the board sent nothing this phone can draw. */
    fun pick(b: Board, region: String?, now: Long): Pick? {
        fun has(o: Board.One?): Board.One? = o?.takeIf { it.z != null && Board.ms(it.fetched) != null }
        val en = has(b.tone)
        if (wants(region) != Reading.WORLD) {
            val named = !region.isNullOrEmpty()
            return en?.let { Pick(it, if (named) Why.ENGLISH else Why.UNSET) }
        }
        val w = has(b.world) ?: return en?.let { Pick(it, Why.MISSING) }
        val t = Board.ms(w.fetched)
        if (t != null && now - t <= STALE) return Pick(w, Why.WORLD)
        return en?.let { Pick(it, Why.OLD) } ?: Pick(w, Why.WORLD)
    }

    /** A reading's age in whole minutes, for the card: from its own fetch time, never below zero (a clock a little
     *  off must not print an age that hasn't happened). */
    fun minutes(fetched: Long, now: Long): Int = (max(0L, now - fetched) / 60000).toInt()
}
