package com.rossgoodwin.glass.goat

import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.goat.GoatQuestion
import com.rossgoodwin.glass.core.goat.GoatTier

/*
 * The sky test's keys and their words: core's Goat speaks in keys (goat.q.…, goat.sky.…), and the words are the app's
 * strings (strings_goat.xml: the key with its dots turned to underscores). Each is named here outright, never looked
 * up by name at run time, so nothing is lost if the build ever drops strings it can't see used. A test holds that
 * every key the bank asks for has its words.
 */
object GoatWords {
    private val ids = HashMap<String, Int>()
    private fun q(key: String, ask: Int, vararg options: Int) { ids[key] = ask; for ((i, o) in options.withIndex()) ids[key + "." + ('a' + i)] = o }

    init {
        ids["goat.sky.compass"] = R.string.goat_sky_compass
        ids["goat.sky.sunAndMoon"] = R.string.goat_sky_sunAndMoon
        ids["goat.sky.solarSystem"] = R.string.goat_sky_solarSystem
        ids["goat.sky.galaxy"] = R.string.goat_sky_galaxy
        ids["goat.sky.localGroup"] = R.string.goat_sky_localGroup
        ids["goat.sky.universe"] = R.string.goat_sky_universe
        q("goat.q.sun.seasons", R.string.goat_q_sun_seasons, R.string.goat_q_sun_seasons_a, R.string.goat_q_sun_seasons_b, R.string.goat_q_sun_seasons_c, R.string.goat_q_sun_seasons_d)
        q("goat.q.moon.phases", R.string.goat_q_moon_phases, R.string.goat_q_moon_phases_a, R.string.goat_q_moon_phases_b, R.string.goat_q_moon_phases_c, R.string.goat_q_moon_phases_d)
        q("goat.q.planets.largest", R.string.goat_q_planets_largest, R.string.goat_q_planets_largest_a, R.string.goat_q_planets_largest_b, R.string.goat_q_planets_largest_c, R.string.goat_q_planets_largest_d)
        q("goat.q.planets.line", R.string.goat_q_planets_line, R.string.goat_q_planets_line_a, R.string.goat_q_planets_line_b, R.string.goat_q_planets_line_c, R.string.goat_q_planets_line_d)
        q("goat.q.galaxy.band", R.string.goat_q_galaxy_band, R.string.goat_q_galaxy_band_a, R.string.goat_q_galaxy_band_b, R.string.goat_q_galaxy_band_c, R.string.goat_q_galaxy_band_d)
        q("goat.q.galaxy.center", R.string.goat_q_galaxy_center, R.string.goat_q_galaxy_center_a, R.string.goat_q_galaxy_center_b, R.string.goat_q_galaxy_center_c, R.string.goat_q_galaxy_center_d)
        q("goat.q.local.nearest", R.string.goat_q_local_nearest, R.string.goat_q_local_nearest_a, R.string.goat_q_local_nearest_b, R.string.goat_q_local_nearest_c, R.string.goat_q_local_nearest_d)
        q("goat.q.local.light", R.string.goat_q_local_light, R.string.goat_q_local_light_a, R.string.goat_q_local_light_b, R.string.goat_q_local_light_c, R.string.goat_q_local_light_d)
        q("goat.q.universe.hubble", R.string.goat_q_universe_hubble, R.string.goat_q_universe_hubble_a, R.string.goat_q_universe_hubble_b, R.string.goat_q_universe_hubble_c, R.string.goat_q_universe_hubble_d)
        q("goat.q.universe.web", R.string.goat_q_universe_web, R.string.goat_q_universe_web_a, R.string.goat_q_universe_web_b, R.string.goat_q_universe_web_c, R.string.goat_q_universe_web_d)
    }

    /** The string for a key, or 0 for a key with no words. */
    fun id(key: String): Int = ids[key] ?: 0
    fun question(q: GoatQuestion): Int = id(q.key)
    fun option(q: GoatQuestion, i: Int): Int = id(q.optionKey(i))
    /** What TalkBack says for a tier's picture, since none carries a word. */
    fun sky(t: GoatTier): Int = id(t.skyKey)
}
