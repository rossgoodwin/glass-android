package com.rossgoodwin.glass.sky


/*
 * The readings the instruments draw: one holder, filled by the app's sources (the phone's barometer, the weather
 * service, the board). Any of it may be missing; a source that stops answering keeps its last figures and ages on
 * the glass (Instruments).
 */
class Readings {
    /** R.wx: the weather, from the first service in the chain that answered. Any of it may be missing. */
    class Wx(
        @JvmField val baro: Double? = null,          // baro_hpa, whole hectopascals
        @JvmField val trend: String? = null,         // baro_trend: rising, falling or steady
        @JvmField val windDir: Double? = null,       // wind_dir, degrees from true north
        @JvmField val windKt: Double? = null,        // wind_kt, whole knots
        @JvmField val tempC: Double? = null,         // temp_c
        @JvmField val cloud: Double? = null,         // cloud, whole percent
    )
    /** gndRaw and R.gnd.tide: the sea's level by the hour (sea_level_height_msl, gaps as null), the hour that is now, and
     *  whether it is rising or falling. */
    class Sea(@JvmField val sl: List<Double?>, @JvmField val i: Int, @JvmField val state: String)

    @JvmField var wx: Wx? = null
    @JvmField var kp: Double? = null         // R.spc.kp
    @JvmField var tone: Double? = null       // R.cul.pressure.z
    @JvmField var hush: Double? = null       // R.cul.hush.posts_per_s
    @JvmField var sea: Sea? = null
    @JvmField var units: String = "c"        // S.units: c or f
    /** AGE: when each source last answered (got), by GAUGE_SRC's names: wx, gnd, spc, tone, hush. In milliseconds; a
     *  source with no time counts as fresh, as sample data does on the page. */
    @JvmField val got = HashMap<String, Long>()
}

/** S.loc, as the page keeps it: the place's name (usPlace reads it) and its coordinates, already rounded. */
data class Loc(val name: String, val lat: Double, val lon: Double)
