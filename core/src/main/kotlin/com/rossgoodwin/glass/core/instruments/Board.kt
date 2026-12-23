package com.rossgoodwin.glass.core.instruments

import java.time.Instant
import java.time.format.DateTimeParseException

/*
 * The board: what the app's board sends for the three readings every Glass shares, Kp, the news tone and the chatter,
 * and how it lands in the Readings holder. Decoding only; asking for it is the app's job. Each reading carries the time
 * the board fetched it, and that time is when the source last answered (Readings.got), so the instruments age it by
 * their one rule. A reading the board sends as null leaves the holder's last one, which goes on ageing: a source that
 * stops answering holds its last reading.
 *
 * The news tone comes twice: `tone` from news in English, `world` from news in every language. The phone draws one
 * of them, picked on the phone from its region setting (Tone.kt). A board from before `world` sends none, and the
 * English tone is drawn.
 *
 * Asking: the app asks the board's one address itself, with a request that carries nothing (`headers`: no cookie, no
 * language of the user's, no version of the phone's), only while the glass shows, and no more often than the board
 * changes (`Asking`). What comes back goes into the ring's holder and nowhere else; the app keeps none of it.
 *
 * The answer: { kp: { v, fetched }, tone: { z, fetched, source }, hush: { v, fetched }, world: { z, fetched, source } },
 * each null when never had. `world` is the news tone again, from every language; an older board sends none.
 */
data class Board(val kp: One?, val tone: One?, val hush: One?, val world: One? = null) {
    /** v: Kp, or the chatter's posts a second. z: the news tone. source: the tone's, search or files. */
    data class One(val v: Double?, val z: Double?, val fetched: String, val source: String?)

    /** Into the holder. A reading's time never goes back past the holder's own last answer for it. The tone is the one
     *  the phone's region picks (Tone.pick): with no region given, the English one. With the phone's time (`now`), the
     *  tone is also marked as heard from the board just now, which is what its dots go by (Readings.old). Gives back
     *  the tone that went into the holder, for the card; null when none did. */
    fun apply(r: Readings, region: String? = null, now: Long? = null): Tone.Shown? {
        fun put(one: One?, src: String, value: Double?, set: (Double) -> Unit): Long? {
            if (one == null || value == null) return null
            val t = ms(one.fetched) ?: return null
            val had = r.got[src]; if (had != null && had > t) return null
            set(value); r.got[src] = t
            return t
        }
        put(kp, "spc", kp?.v) { r.kp = it }
        val news = Tone.pick(this, region, now ?: 0)
        val placed = put(news?.one, "tone", news?.one?.z) { r.tone = it }
        // the board handed a tone over, this one or an older one than the holder's: either way it is answering
        if (now != null && news != null && r.tone != null) r.heard["tone"] = now
        put(hush, "hush", hush?.v) { r.hush = it }
        return if (news != null && placed != null) Tone.Shown(news.why, placed) else null
    }

    /** The newest of the readings' times, ms: when the board last looked and something answered. */
    val newest: Long? get() = listOfNotNull(kp, tone, hush, world).mapNotNull { ms(it.fetched) }.maxOrNull()

    companion object {
        /** The board's address for the three. */
        const val URL = "https://board.rossgoodwin.com/board"

        /** The board's answer. Throws Json.Bad when it can't be read. */
        fun decode(text: String): Board {
            val o = Json.obj(Json.parse(text)) ?: throw Json.Bad("the board's answer is no object")
            fun one(k: String): One? {
                val e = Json.obj(o[k]) ?: return null
                val f = e["fetched"] as? String ?: throw Json.Bad("$k has no time")
                return One(Json.num(e["v"]), Json.num(e["z"]), f, e["source"] as? String)
            }
            return Board(one("kp"), one("tone"), one("hush"), one("world"))
        }

        /** The board's times, ISO 8601 with or without milliseconds, as milliseconds since 1970. */
        fun ms(s: String): Long? = try { Instant.parse(s).toEpochMilli() } catch (e: DateTimeParseException) { null }

        /** The board refreshes a reading no sooner than this after the last, so the board changes no more often. */
        const val EVERY = 15 * 60000L
        /** A look takes about ten seconds once its timer fires; ask a minute after. */
        const val SLACK = 60000L
        /** The board's own cache time: asking again sooner brings the same copy. */
        const val GAP = 2 * 60000L
        /** After a failure (no network, the board not answering), wait this long before asking again. */
        const val RETRY = 5 * 60000L

        /** Every header the request carries, fixed, so nothing in it says anything about the phone or its user: not the
         *  app's version, not Android's, not the language the phone is set to. */
        val headers = mapOf("User-Agent" to "Glass", "Accept" to "application/json", "Accept-Language" to "en")
    }

    /** When to ask, from what the app knows in memory. Times are the phone's clock in milliseconds. */
    class Asking {
        var answered: Long? = null; private set
        /** The newest reading's time in the last answer. */
        var newest: Long? = null; private set
        var failed: Long? = null; private set
        var out = false; private set

        /** When the next ask is due (now or earlier: ask now), or null: not while the glass is off the screen, nor
         *  while an ask is out. Once answered, the next comes a minute after the board's next look is due (the newest
         *  reading's time and EVERY), and never within GAP of the last answer; if the board has stopped changing, once
         *  each EVERY. */
        fun due(showing: Boolean, now: Long): Long? {
            if (!showing || out) return null
            failed?.let { return it + RETRY }
            val a = answered ?: return now
            val n = newest
            if (n != null && n + EVERY + SLACK >= a + GAP) return n + EVERY + SLACK
            return a + EVERY
        }

        fun asked() { out = true }
        fun answered(b: Board?, now: Long) { out = false; failed = null; answered = now; newest = b?.newest }
        fun failed(now: Long) { out = false; failed = now }
    }
}
