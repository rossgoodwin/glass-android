package com.rossgoodwin.glass.instruments

import com.rossgoodwin.glass.core.instruments.Board
import com.rossgoodwin.glass.core.instruments.Json
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.core.instruments.Sea
import java.io.IOException

/*
 * Kp, the news tone and the chatter from the board (core's Board holds the rules).
 *
 * What goes out, and when: a GET for the one copy every phone shares, carrying nothing of the user's: no place, no
 * account, no id, no cookie, no query, no language or version of the phone's (Board.headers, the same from every
 * Glass). The board sees the phone's internet address, as any website does. Only while the glass shows; no more often
 * than the board changes (Board.Asking).
 *
 * What's kept: nothing. The answer goes into the ring's holder, which keeps nothing either.
 */
class BoardSource(private val net: Net) {
    private val asking = Board.Asking()
    private var last: Board? = null

    /** Asks if an ask is due. True when the board answered. */
    fun poll(now: Long): Boolean {
        val due = asking.due(true, now) ?: return false
        if (due > now) return false
        asking.asked()
        try {
            val r = net.get(Board.URL, Board.headers)
            if (r.code != 200) throw IOException("status ${r.code}")
            val b = Board.decode(String(r.body, Charsets.UTF_8))
            last = b; asking.answered(b, now)
            return true
        } catch (e: IOException) { asking.failed(now) } catch (e: Json.Bad) { asking.failed(now) } catch (e: RuntimeException) { asking.failed(now) }
        return false
    }

    fun into(r: Readings) { last?.apply(r) }
}

/*
 * The Sea: the board's copy of NOAA's forecast for every place at once, the same bytes for every phone, asked for the
 * same way from the board's second address while the glass shows with a place known, no more often than it changes
 * (Sea.Asking). The phone finds the forecast place nearest it in memory, so the place never leaves the phone. The
 * ring's Sea is worked out again on each round from the copy, so its dot follows the clock. Nothing kept: the copy
 * lives in memory while the app runs.
 */
class SeaSource(private val net: Net) {
    private val asking = Sea.Asking()
    private var copy: Sea.Copy? = null
    private var foundFor: Pair<Double, Double>? = null
    private var foundIn: Sea.Copy? = null
    private var found: Int? = null

    /** Asks if an ask is due. True when the board answered with a copy. */
    fun poll(place: Pair<Double, Double>?, now: Long): Boolean {
        val due = asking.due(true, place != null, now) ?: return false
        if (due > now) return false
        asking.asked()
        try {
            val r = net.get(Sea.URL, Board.headers)
            if (r.code != 200) throw IOException("status ${r.code}")
            val c = Sea.decode(r.body)
            copy = c; asking.answered(c, now)
            return true
        } catch (e: IOException) { asking.failed(now) } catch (e: Sea.Bad) { asking.failed(now) } catch (e: RuntimeException) { asking.failed(now) }
        return false
    }

    /** The nearest forecast place within the limit, worked out again for each new copy or place. */
    private fun near(place: Pair<Double, Double>?): Int? {
        val c = copy
        if (c == null || place == null) return null
        if (foundIn !== c || foundFor != place) { found = Sea.nearest(c, place.first, place.second)?.place; foundIn = c; foundFor = place }
        return found
    }

    /** The sea for the place now into the holder; the Sea empty with no copy, no place, or no forecast place near. */
    fun into(r: Readings, place: Pair<Double, Double>?, now: Long) = Sea.apply(copy, near(place), r, now)
}
