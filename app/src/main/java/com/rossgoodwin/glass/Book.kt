package com.rossgoodwin.glass

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/*
 * Everything Glass keeps on the phone, in one place: the app's own preferences and nothing else. Every key here has a
 * row on the declaration (core's Declaration), and a test holds the two lists equal. Nothing in it leaves the phone.
 */
class Book(c: Context) {
    val prefs: SharedPreferences = c.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    companion object {
        const val NAME = "glass"
        const val RISK = "risk"                 // the risk screen: the version accepted and the day
        const val PLACE = "place"               // lat, lon rounded to about a kilometre, and when
        const val SEED = "rune.seed"            // the starting rune's number
        const val RUNES = "glass.runes"         // runes kept, and the keyboard's settings
        const val MODE = "mode"                 // darkly or brightly
        const val FIRST = "first"               // the first day opened, and the latest (the apple)
        const val SKY = "sky"                   // the sky chosen
        const val PRESSURE = "pressure"         // three hours of sea-level pressure
        const val PLACE_ASKED = "place.asked"   // that the Location card was seen
        const val LIVE_GONE = "live.gone"       // the end of a pass whose boarding pass was swiped away
        const val LIVE_CARD = "live.card"       // that the boarding pass card was seen
        const val LISTEN = "listen"             // Listen on or off, its card seen, the songs or the microphone
        const val RUNE_MET = "rune.met"         // that the rune's introduction was seen
        const val ASTROLOGY = "glass.astrology" // the zodiac's switch, the birth date (given or picked), how it is read and drawn
        const val CAMERA_ASKED = "camera.asked" // that the Camera card brought Android's prompt once
        const val APPLE_FELT = "apple.felt"     // the bites the phone has knocked for
        const val FARES_METER = "fares.meter"   // the hours of use left from six-hour and day passes, and which purchases they came from
        const val FARES_REVIEW = "fares.review" // that a Google Play reviewer's code opened Glass here: the code's digest, never the code
        const val FUNNEL = "glass.funnel"       // the place in the first open's pages, and the test's answers until it ends
        const val UNITS_TEMP = "units.temp"     // degrees Celsius or Fahrenheit, once picked
        const val ALTITUDE_TYPED = "altitude.typed" // the altitude typed in for Pressure, whole meters
        const val PLACE_TYPED = "place.typed"   // the place typed in, rounded to about a kilometer
        const val TUNING = "tuning.values"      // a Debug or Beta build's tuning panel: the switches set away from their defaults
        const val TRANSIT_MET = "transit.met"         // that Trip has come up
        const val TRANSIT_FLIGHT = "transit.flight"   // Trip's flight: the craft, its plan, its log
        const val TRANSIT_WARNING = "transit.warning" // Trip's crash warning, minutes
        const val TRANSIT_WARNED = "transit.warned"   // the crash warning last left with Android
        const val TRANSIT_ASKED = "transit.asked"     // that Trip's notices card brought Android's prompt once
        const val TRANSIT_RADIO = "transit.radio"     // Trip's radio: off, the songs or the microphone
        const val TRANSIT_HUM = "transit.hum"         // Trip's engine hum, on or off
        const val LINES_MET = "lines.met"             // that Lines has come up
        const val LINES_RECORD = "lines.record"       // Lines' walks: the ways walked, the walk in progress
        const val WIDGET_LINES = "widget.lines"       // the copy of the walks the Tree widget draws from
        @Volatile private var one: Book? = null
        fun of(c: Context): Book = one ?: synchronized(this) { one ?: Book(c).also { one = it } }
    }

    fun json(key: String): JSONObject? = try { prefs.getString(key, null)?.let { JSONObject(it) } } catch (e: Exception) { null }
    fun put(key: String, v: JSONObject?) { prefs.edit().apply { if (v == null) remove(key) else putString(key, v.toString()) }.apply() }
    fun delete(key: String) { prefs.edit().remove(key).apply() }

    /** The starting rune's number: made once, on the phone, from the system's own randomness. */
    fun seed(): Long {
        if (!prefs.contains(SEED)) prefs.edit().putLong(SEED, java.security.SecureRandom().nextInt().toLong() and 0xffffffffL).apply()
        return prefs.getLong(SEED, 0L)
    }

    /** The place, rounded before it is ever kept (two decimals: about a kilometre). */
    fun place(): Pair<Double, Double>? { val p = json(PLACE) ?: return null; return if (p.has("lat") && p.has("lon")) p.getDouble("lat") to p.getDouble("lon") else null }
    fun place(lat: Double, lon: Double, now: Long) {
        put(PLACE, JSONObject().put("lat", Math.round(lat * 100) / 100.0).put("lon", Math.round(lon * 100) / 100.0).put("at", now))
    }
}
