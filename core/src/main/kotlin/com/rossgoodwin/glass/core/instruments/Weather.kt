package com.rossgoodwin.glass.core.instruments

import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.abs

/*
 * Wind, Air and Cloud from MET Norway's Locationforecast. The app asks MET Norway from the phone itself; this file is
 * the pure half: what goes out, when, and how the answer lands in the ring's holder. The asking is the app's.
 *
 * What goes out: the place the sky is drawn for, rounded to GRID degrees (about a kilometer), and nothing else of the
 * user's. When: only while the glass shows and the place is known; once on showing, if the last answer has run out;
 * again when MET Norway's answer says it runs out (its Expires header), never sooner than FLOOR after it; again at once
 * when the sky's place moves to a different rounded place; and after a failure, not before RETRY. Nothing is kept: the
 * last answer lives in memory with the glass.
 *
 * The figures as the holder has them (Readings.Wx): the wind's direction in degrees from true north, where it blows
 * from; its speed in whole knots; the air in °C to a tenth; the cloud in whole percent. Each with its fetch time
 * (got["wind"], got["temp"], got["cloud"]), so the ring ages each by its own rules.
 */
object Weather {
    /** The coordinates sent are rounded to this many degrees: 0.01° of latitude is about 1.1 km, of longitude less. */
    const val GRID = 0.01
    /** Never ask again sooner than this after an answer, whatever its expiry says. */
    const val FLOOR = 15 * 60000L
    /** After a failure (no network, the service not answering), wait this long before asking again. */
    const val RETRY = 5 * 60000L
    /** The ring's instruments the weather service fills. */
    val GAUGES = listOf("wind", "temp", "cloud")

    /** A place as sent: rounded to the grid, in hundredths of a degree so two are the same place exactly. */
    class Spot(lat: Double, lon: Double) {
        private val la = Readings.away(lat / GRID).toLong()
        private val lo = Readings.away(wrap(lon) / GRID).toLong()
        val lat: Double get() = la / 100.0
        val lon: Double get() = lo / 100.0
        /** Two decimals, as the request carries them. */
        val latText: String get() = text(la)
        val lonText: String get() = text(lo)
        override fun equals(other: Any?) = other is Spot && other.la == la && other.lo == lo
        override fun hashCode() = (la * 100003 + lo).hashCode()
        override fun toString() = "$latText,$lonText"
        private fun text(h: Long) = (if (h < 0) "-" else "") + String.format(Locale.ROOT, "%d.%02d", abs(h) / 100, abs(h) % 100)
    }

    internal fun wrap(lon: Double): Double {
        var l = lon % 360
        if (l > 180) l -= 360 else if (l <= -180) l += 360
        return l
    }

    /** One answer, in the ring's units. Any figure may be missing. */
    data class Reading(val windDir: Double?, val windKt: Double?, val tempC: Double?, val cloud: Double?) {
        companion object {
            /** From a service's own units: the wind's direction in degrees (from), its speed in knots, the air in °C
             *  and the cloud cover as a fraction. */
            fun from(windFromDeg: Double?, windKnots: Double?, tempC: Double?, cloudFraction: Double?): Reading {
                fun ok(d: Double?) = d?.takeIf { it.isFinite() }
                // whole degrees, 0 up to 359 (360 is north again)
                val dir = ok(windFromDeg)?.let { val w = Readings.away(it) % 360; if (w < 0) w + 360 else w + 0.0 }
                return Reading(dir,
                    ok(windKnots)?.let { Readings.away(maxOf(0.0, it)) },
                    ok(tempC)?.let { Readings.away(it * 10) / 10 },
                    ok(cloudFraction)?.let { Readings.away(maxOf(0.0, minOf(1.0, it)) * 100) })
            }
        }
    }

    /** The answer into the ring's holder: Wind, Air and Cloud, each with the fetch time, leaving Pressure as it is. A
     *  figure missing from the answer clears that instrument's, rather than leave an old one standing under a new time. */
    fun apply(w: Reading, r: Readings, at: Long) {
        r.wx = (r.wx ?: Readings.Wx()).copy(windDir = w.windDir, windKt = w.windKt, tempC = w.tempC, cloud = w.cloud)
        for (g in GAUGES) r.got[g] = at
    }

    /** When to ask, from what the app knows in memory. Times are the phone's clock in milliseconds. */
    class Asking {
        /** The place the last answer was for, the time it came, and when the service said it runs out. */
        var place: Spot? = null; private set
        var answered: Long? = null; private set
        var expires: Long? = null; private set
        /** The last ask that failed. */
        var failed: Long? = null; private set
        /** An ask is out now (no second one while it is). */
        var out = false; private set

        /** When the next ask is due (now or earlier: ask now), or null: not while the glass is off the screen or the
         *  place unknown, nor while an ask is out. */
        fun due(place: Spot?, showing: Boolean, now: Long): Long? {
            if (!showing || place == null || out) return null
            failed?.let { return it + RETRY }
            val a = answered
            if (a == null || this.place != place) return now
            return maxOf(expires ?: a, a + FLOOR)
        }

        fun asked() { out = true }
        fun answered(p: Spot, now: Long, expires: Long?) { out = false; failed = null; place = p; answered = now; this.expires = expires }
        fun failed(now: Long) { out = false; failed = now }
    }

    /** A sea-level pressure taken only when it is one, hPa: 870 to 1,085 are on record anywhere on Earth. */
    fun seaLevel(hPa: Double?): Double? = hPa?.takeIf { it.isFinite() && it in 850.0..1100.0 }

    /** The most asks one visit of `minutes` on screen can make: one on showing, then one each FLOOR, plus one for each
     *  move of the sky's place. */
    fun mostCalls(minutes: Int, moves: Int = 0): Int = 1 + (minutes * 60000L / FLOOR).toInt() + moves
}

/*
 * MET Norway's Locationforecast 2.0, "compact": the request and the answer.
 *
 * The answer, as documented: { geometry: { coordinates: [lon, lat, altitude] }, properties: { timeseries: [ { time,
 * data: { instant: { details: { air_pressure_at_sea_level (hPa), air_temperature (°C), cloud_area_fraction (%),
 * wind_from_direction (degrees), wind_speed (m/s), ... } } } } ] } }. The series runs by the hour from about now; the
 * entry nearest the phone's clock is the reading. The altitude is the ground's height in meters at the place asked
 * for, which brings the phone's barometer to sea level.
 *
 * MET Norway's terms ask every client to say who it is (a User-Agent naming the app and a way to reach its maker), to
 * send no more than four decimals of a coordinate (two go), and to ask again no sooner than the answer's Expires, with
 * If-Modified-Since carrying the answer's Last-Modified.
 */
object Met {
    const val BASE = "https://api.met.no/weatherapi/locationforecast/2.0/compact"
    /** Knots in a meter a second. */
    const val KT_MS = 3600.0 / 1852.0

    /** The request's address: the rounded place and nothing else. */
    fun url(p: Weather.Spot) = "$BASE?lat=${p.latText}&lon=${p.lonText}"

    /** Who is asking, as MET Norway's terms require: the app, its version, and where its maker can be reached. */
    fun agent(version: String) = "Glass-Android/$version github.com/rossgoodwin/glass-android"

    /** One hour of the series, in the service's own units. */
    class Hour(val at: Long, val windFrom: Double?, val windMs: Double?, val tempC: Double?, val cloudPct: Double?, val seaLevelHPa: Double?)

    class Forecast(val hours: List<Hour>, val altitude: Double?) {
        /** The hour nearest `now`, if one lies within two hours of it: an answer held too long is no reading. */
        fun hour(now: Long): Hour? = hours.minByOrNull { abs(it.at - now) }?.takeIf { abs(it.at - now) <= 2 * 3600_000L }

        /** Wind, Air and Cloud now, in the ring's units. */
        fun reading(now: Long): Weather.Reading? = hour(now)?.let {
            Weather.Reading.from(it.windFrom, it.windMs?.let { v -> v * KT_MS }, it.tempC, it.cloudPct?.let { v -> v / 100 })
        }

        /** Sea-level pressure now, hPa: Pressure's figure on a phone with no barometer, and the reference that gives
         *  a phone with a barometer and no altitude one (Barometer.altitude). */
        fun pressure(now: Long): Double? = Weather.seaLevel(hour(now)?.seaLevelHPa)
    }

    /** The answer. Throws Json.Bad when it can't be read. */
    fun parse(text: String): Forecast {
        val o = Json.obj(Json.parse(text)) ?: throw Json.Bad("the forecast is no object")
        val series = Json.list(Json.obj(o["properties"])?.get("timeseries")) ?: throw Json.Bad("the forecast has no series")
        val hours = series.mapNotNull { e ->
            val h = Json.obj(e) ?: return@mapNotNull null
            val at = (h["time"] as? String)?.let { iso(it) } ?: return@mapNotNull null
            val d = Json.obj(Json.obj(Json.obj(h["data"])?.get("instant"))?.get("details")) ?: return@mapNotNull null
            Hour(at, Json.num(d["wind_from_direction"]), Json.num(d["wind_speed"]), Json.num(d["air_temperature"]),
                Json.num(d["cloud_area_fraction"]), Json.num(d["air_pressure_at_sea_level"])?.takeIf { it in 800.0..1100.0 })
        }
        if (hours.isEmpty()) throw Json.Bad("the forecast has no hours")
        val alt = Json.list(Json.obj(o["geometry"])?.get("coordinates"))?.getOrNull(2)?.let { Json.num(it) }?.takeIf { it in -500.0..9000.0 }
        return Forecast(hours, alt)
    }

    fun iso(s: String): Long? = try { Instant.parse(s).toEpochMilli() } catch (e: DateTimeParseException) { null }

    /** An HTTP date (Expires, Last-Modified) as milliseconds since 1970. */
    fun httpDate(s: String?): Long? = try {
        s?.let { ZonedDateTime.parse(it.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
    } catch (e: DateTimeParseException) { null }
}
