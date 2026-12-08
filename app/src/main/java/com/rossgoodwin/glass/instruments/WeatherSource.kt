package com.rossgoodwin.glass.instruments

import com.rossgoodwin.glass.core.instruments.Json
import com.rossgoodwin.glass.core.instruments.Met
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.core.instruments.Weather
import java.io.IOException

/*
 * Wind, Air and Cloud from MET Norway's Locationforecast (core's Weather and Met hold the rules).
 *
 * What goes out, and when: a GET carrying the place rounded to two decimals (about a kilometer) and nothing else of
 * the user's, with a User-Agent that says truthfully who is asking (the app, its version, where its maker can be
 * reached), as MET Norway's terms require. Only while the glass shows and the place is known; no sooner than the
 * answer's Expires, and never more often than every 15 minutes; If-Modified-Since carries the last answer's
 * Last-Modified, so an unchanged forecast comes back as a short "not modified". After "too many requests" or
 * "forbidden" the source keeps quiet for half an hour.
 *
 * What's kept: nothing. The last forecast lives in memory while the app runs.
 *
 * Not safe to call from two threads at once: the hub asks from its one worker thread.
 */
class WeatherSource(private val net: Net, version: String) {
    private val agent = Met.agent(version)
    private val asking = Weather.Asking()
    private var forecast: Met.Forecast? = null
    private var spot: Weather.Spot? = null         // the place the forecast held is for
    private var modified: String? = null           // its Last-Modified, verbatim
    private var answered = 0L                       // when the service last said the forecast stands
    private var quiet = 0L                          // after a 429 or 403: nothing before this

    /** Asks if an ask is due. True when the forecast held was confirmed or replaced. */
    fun poll(place: Pair<Double, Double>?, now: Long): Boolean {
        val p = place?.let { Weather.Spot(it.first, it.second) }
        val due = asking.due(p, true, now) ?: return false
        if (p == null || due > now || now < quiet) return false
        asking.asked()
        try {
            val headers = LinkedHashMap<String, String>()
            headers["User-Agent"] = agent; headers["Accept"] = "application/json"
            val since = modified; if (since != null && spot == p && forecast != null) headers["If-Modified-Since"] = since
            val r = net.get(Met.url(p), headers)
            when (r.code) {
                200, 203 -> {                      // 203: this version of the service is on its way out, and still answers
                    forecast = Met.parse(String(r.body, Charsets.UTF_8)); spot = p; modified = r.header("Last-Modified")
                }
                304 -> if (forecast == null || spot != p) throw IOException("not modified, with nothing held")
                429, 403 -> { quiet = now + 2 * Weather.FLOOR; throw IOException("asked to wait: ${r.code}") }
                else -> throw IOException("status ${r.code}")
            }
            answered = now
            asking.answered(p, now, Met.httpDate(r.header("Expires")))
            return true
        } catch (e: IOException) { asking.failed(now) } catch (e: Json.Bad) { asking.failed(now) } catch (e: RuntimeException) { asking.failed(now) }
        return false
    }

    /** Wind, Air and Cloud into the holder, for the place the forecast is for. With the place moved and no answer for
     *  the new one yet, the old place's weather leaves. */
    fun into(r: Readings, place: Pair<Double, Double>?, now: Long) {
        val w = here(place)?.reading(now)
        if (w == null) { if (r.wx != null) Weather.apply(Weather.Reading(null, null, null, null), r, answered); return }
        Weather.apply(w, r, answered)
    }

    private fun here(place: Pair<Double, Double>?): Met.Forecast? = if (place != null && spot == Weather.Spot(place.first, place.second)) forecast else null

    /** The ground's height at the place, meters, for bringing the barometer to sea level. Memory only. */
    fun altitude(place: Pair<Double, Double>?): Double? = here(place)?.altitude

    /** Sea-level pressure now, hPa, and when the service last stood by it: for a phone with no barometer. */
    fun pressure(place: Pair<Double, Double>?, now: Long): Pair<Double, Long>? = here(place)?.pressure(now)?.let { it to answered }
}
