package com.rossgoodwin.glass.instruments

import android.content.Context
import android.content.res.AssetManager
import com.rossgoodwin.glass.core.instruments.Board
import com.rossgoodwin.glass.core.instruments.Json
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.core.instruments.Sea
import com.rossgoodwin.glass.core.instruments.Tide
import com.rossgoodwin.glass.core.instruments.Tone
import java.io.IOException

/*
 * Kp, the news tone and the chatter from the board (core's Board holds the rules).
 *
 * What goes out, and when: a GET for the one copy every phone shares, carrying nothing of the user's: no place, no
 * account, no id, no cookie, no query, no language or version of the phone's (Board.headers, the same from every
 * Glass). The board sees the phone's internet address, as any website does. Only while the glass shows; no more often
 * than the board changes (Board.Asking).
 *
 * The news tone comes twice in that copy, from news in English and from news in every language. Which one the ring
 * draws is picked on the phone from its region setting (core's Tone), after the answer is in: nothing about the choice
 * goes into the request, which stays the same for every phone.
 *
 * What's kept: nothing. The answer goes into the ring's holder, which keeps nothing either.
 */
class BoardSource(private val net: Net, private val region: () -> String? = { null }) {
    private val asking = Board.Asking()
    private var last: Board? = null
    private var heard: Long? = null

    /** The tone the ring holds, for the card: why this one, and when the board fetched it. Null until one lands. */
    var shown: Tone.Shown? = null; private set

    /** Asks if an ask is due. True when the board answered. */
    fun poll(now: Long): Boolean {
        val due = asking.due(true, now) ?: return false
        if (due > now) return false
        asking.asked()
        try {
            val r = net.get(Board.URL, Board.headers)
            if (r.code != 200) throw IOException("status ${r.code}")
            val b = Board.decode(String(r.body, Charsets.UTF_8))
            last = b; heard = now; asking.answered(b, now)
            return true
        } catch (e: IOException) { asking.failed(now) } catch (e: Json.Bad) { asking.failed(now) } catch (e: RuntimeException) { asking.failed(now) }
        return false
    }

    /** The last answer into the holder: the tone the phone's region picks, marked as heard when the board answered. */
    fun into(r: Readings) { last?.apply(r, region(), heard)?.let { shown = it } }
}

/** The phone's region, as its first language's locale names it ("US", "FR"); null when it names none. Read on the
 *  phone and sent nowhere. */
fun phoneRegion(c: Context): String? = c.resources.configuration.locales.get(0)?.country?.takeIf { it.isNotEmpty() }

/** The app's two tide tables (assets/tide): the gauges and the open coast. Either may be missing. */
class TideTables(val gauges: Tide.Table?, val coast: Tide.Table?) {
    companion object {
        /** Both tables into memory, about 1.8 MB: call off the main thread. */
        fun read(assets: AssetManager): TideTables {
            fun table(name: String): Tide.Table? = try { assets.open("tide/$name").use { Tide.decode(it.readBytes()) } }
                catch (e: IOException) { null } catch (e: Tide.Bad) { null }
            return TideTables(table("gauges.bin"), table("coast.bin"))
        }
    }
}

/** What the Sea's card says, as the source last worked it out.
 *  empty: a place is known and nothing stands for its sea within reach: no forecast place, no gauge, no coast.
 *  km: how far the place standing for the Sea is. from: which it is; null with the Sea empty.
 *  made: when the board made the copy NOAA's forecast is read from (ms); null for the tide alone.
 *  missing: the board's copy hasn't come, the last ask failed, and no tide stands in for it. */
data class SeaState(val empty: Boolean = false, val km: Double? = null, val from: Sea.Tier? = null, val made: Long? = null, val missing: Boolean = false)

/*
 * The Sea: the board's copy of NOAA's forecast for every place at once, the same bytes for every phone, asked for the
 * same way from the board's second address while the glass shows with a place known, no more often than it changes
 * (Sea.Asking). The phone finds the forecast place nearest it in memory, so the place never leaves the phone. Where
 * NOAA has no place in reach, or its copy hasn't come, the tide alone from the app's two tables (core's Tide: a
 * gauge's constants, then the open coast's model), worked out on the phone with nothing asked. The ring's Sea is
 * worked out again on each round, so its dot follows the clock. Nothing kept: the copy and the tables live in memory
 * while the app runs.
 */
class SeaSource(private val net: Net, private val read: (() -> TideTables)? = null) {
    private val asking = Sea.Asking()
    private var copy: Sea.Copy? = null
    private var tables: TideTables? = null
    private var failed = false
    private var asked: Pair<Double, Double>? = null
    // what was found, and for which place, copy and tables
    private var foundFor: Pair<Double, Double>? = null
    private var foundIn: Sea.Copy? = null
    private var foundWith: TideTables? = null
    private var noaa: Sea.Near? = null
    private var pick: Tide.Pick? = null

    /** The app's tables, read once at the first round with a place (the hub's worker thread). */
    private fun tables(): TideTables = tables ?: (read?.invoke() ?: TideTables(null, null)).also { tables = it }

    /** The glass is back on screen, or the card's Try again: with no copy yet, ask at once whatever wait a failure left. */
    fun again() { asking.again() }

    /** Asks if an ask is due. True when the board answered with a copy. */
    fun poll(place: Pair<Double, Double>?, now: Long): Boolean {
        if (place != null && place != asked) { asked = place; asking.again() }   // a new place asks at once
        val due = asking.due(true, place != null, now) ?: return false
        if (due > now) return false
        asking.asked()
        try {
            val r = net.get(Sea.URL, Board.headers)
            if (r.code != 200) throw IOException("status ${r.code}")
            val c = Sea.decode(r.body)
            copy = c; failed = false; asking.answered(c, now)
            return true
        } catch (e: IOException) { asking.failed(now) } catch (e: Sea.Bad) { asking.failed(now) } catch (e: RuntimeException) { asking.failed(now) }
        failed = true
        return false
    }

    /** NOAA's nearest forecast place and the tide's place, worked out again for each new copy or place. */
    private fun find(place: Pair<Double, Double>?) {
        if (place == null) { noaa = null; pick = null; foundFor = null; return }
        val c = copy; val t = tables()
        if (foundFor == place && foundIn === c && foundWith === t) return
        if (foundFor != place || foundWith !== t) pick = Tide.pick(t.gauges, t.coast, place.first, place.second)
        noaa = c?.let { Sea.nearest(it, place.first, place.second) }
        foundFor = place; foundIn = c; foundWith = t
    }

    /** The ring's sea at `now` and the place it comes from, the first tier that answers (Tide.sea). */
    fun stand(place: Pair<Double, Double>?, now: Long): Tide.Stand? {
        find(place); if (place == null) return null
        val t = tables()
        return Tide.sea(copy, noaa, pick, t.gauges, t.coast, now)
    }

    /** The sea for the place now into the holder; the Sea empty with no place, or nothing standing for its sea. */
    fun into(r: Readings, place: Pair<Double, Double>?, now: Long) = Tide.apply(stand(place, now)?.sea, r, now)

    /** What the card says now. */
    fun state(place: Pair<Double, Double>?, now: Long): SeaState {
        val s = stand(place, now)
        // whether any place stands for the phone's sea: unknown while NOAA's copy is still to come with no tide place
        val near: Boolean? = when {
            s != null -> true
            place == null -> null
            noaa != null || pick != null -> true
            else -> if (copy == null) null else false
        }
        return SeaState(
            empty = near == false, km = s?.from?.km, from = s?.sea?.from,
            made = if (s?.from?.tier == Sea.Tier.NOAA) copy?.fetched else null,
            missing = failed && copy == null && pick == null)
    }
}
