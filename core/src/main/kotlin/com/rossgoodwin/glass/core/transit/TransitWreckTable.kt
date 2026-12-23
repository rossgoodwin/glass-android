package com.rossgoodwin.glass.core.transit

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/*
 * What each body is made of, from the outside in: the tables the crash report reads. From TransitWreckTable.swift.
 *
 * Every depth is in km below a stated level (the one-bar level for the giants, the surface or sea level for the rocky
 * bodies, the photosphere for the Sun), so a height above that level is a negative depth. A gas row carries the
 * pressure at its top and bottom in pascals; a dense row (liquid, rock, ice, a giant's deep interior) carries the
 * density at its top and bottom in kg/m^3. Between a row's top and bottom both are read along an exponential.
 *
 * Rows next to each other may share a key: they are one layer to the reader, cut up so the curve is closer.
 *
 * The figures are textbook values. A row marked `approximate` is a mainstream choice from a range. None of the marked
 * rows changes the order of the layers.
 *
 * The types (Wreck.Level, Wreck.Row, Wreck.Profile) are declared with Wreck in TransitWreck.kt, since Kotlin nests
 * a type only where its outer class is written.
 */

/** A body's table. `land` matters to the Earth alone: false is open ocean, true is a continent. */
fun Wreck.Companion.profile(b: Body, land: Boolean = false): Wreck.Profile = when (b) {
    is Body.OfOrb -> WreckTable.table(b.o, land)
    is Body.OfMoon -> if (b.moon.code == 606) WreckTable.titan(b) else WreckTable.airless(b)
    is Body.OfMinor -> WreckTable.airless(b)
}

/** The layers as a reader counts them: each key once, with the depth where it begins, km. */
val Wreck.Profile.layers: List<Wreck.Layer>
    get() {
        val out = ArrayList<Wreck.Layer>()
        for (r in rows) if (out.lastOrNull()?.key != r.key) out.add(Wreck.Layer(r.key, r.top))
        return out
    }

/** The whole column of gas above the level's depth 0, kg/m^2: the pressure there over gravity. Nothing for a body with no gas. */
val Wreck.Profile.columnAboveLevel: Double
    get() {
        var p = 0.0
        for ((i, r) in rows.withIndex()) {
            val f = r.fill as? Wreck.Row.Fill.Gas ?: continue
            if (!(r.top < 0)) continue
            val bottom = if (i + 1 < rows.size) rows[i + 1].top else body.radius
            // a row that crosses the level is read at the level
            p = if (bottom <= 0) f.bottom else f.top * exp(ln(f.bottom / f.top) * (0 - r.top) / (bottom - r.top))
        }
        return p / gravity
    }

internal object WreckTable {
    private fun g(key: String, top: Number, a: Number, b: Number, approximate: Boolean = false, trace: Boolean = false): Wreck.Row =
        Wreck.Row(key, top.toDouble(), Wreck.Row.Fill.Gas(a.toDouble(), b.toDouble()), approximate, trace)
    private fun d(key: String, top: Number, a: Number, b: Number, approximate: Boolean = false): Wreck.Row =
        Wreck.Row(key, top.toDouble(), Wreck.Row.Fill.Dense(a.toDouble(), b.toDouble()), approximate, false)

    /**
     * A moon or an asteroid with no air: loose regolith over rock and ice to the middle, at the typical density, with
     * the body's own radius. Gravity is what a ball of that density and size has at its surface.
     */
    fun airless(b: Body): Wreck.Profile {
        val g = 4.0 / 3 * Math.PI * Wreck.bigG * Wreck.typicalDensity * b.radius * 1000
        return Wreck.Profile(b, Wreck.Level.SURFACE, g, null, true, listOf(
            d("regolith", 0, 1_500, 1_800, approximate = true),
            d("crust", min(0.01, b.radius / 2), Wreck.typicalDensity, Wreck.typicalDensity, approximate = true),
        ))
    }

    /**
     * Titan, the one moon with a thick atmosphere. The air from Huygens' descent (Fulchignoni and others 2005), the
     * hazes from Cassini's pictures; inside, models from Cassini's gravity (Iess and others 2012). The pressures above
     * the tropopause and every depth below the surface are round figures.
     */
    fun titan(b: Body): Wreck.Profile =
        Wreck.Profile(b, Wreck.Level.SURFACE, 1.352, 20.0, true, listOf(
            g("thermosphere", -1_200, 1e-6, 0.1, approximate = true),
            g("upperHaze", -500, 0.1, 10, approximate = true),
            g("haze", -300, 10, 1.15e4, approximate = true),
            g("troposphere", -44, 1.15e4, 1.467e5),
            d("ice", 0, 930, 950, approximate = true),
            d("ocean", 100, 1_100, 1_200, approximate = true),
            d("deepIce", 300, 1_300, 1_400, approximate = true),
            d("rock", 575, 2_500, 2_600, approximate = true),
        ))

    /** An Orb's table. */
    fun table(o: Orb, land: Boolean = false): Wreck.Profile = when (o) {
        // Sources: the air from the VAL-C mean quiet Sun (Vernazza, Avrett and Loeser 1981); below, a standard solar model (Model S), the
        // convection zone's base from helioseismology. The corona has no top: the table begins where it is taken to.
        Orb.SUN ->
            Wreck.Profile(Body.OfOrb(o), Wreck.Level.PHOTOSPHERE, 274.0, 135.0, false, listOf(
                g("corona", -100_000, 0.004, 0.014, approximate = true),
                g("transition", -2_200, 0.014, 0.015, approximate = true),
                g("chromosphere", -2_100, 0.015, 100),
                g("photosphere", -500, 100, 1.2e4),
                g("convection", 0, 1.2e4, 1e6, approximate = true),
                g("convection", 2_000, 1e6, 7e7, approximate = true),
                g("convection", 5_000, 7e7, 1.2e9, approximate = true),
                g("convection", 10_000, 1.2e9, 8e9, approximate = true),
                d("convection", 20_000, 3, 190, approximate = true),
                d("radiative", 199_700, 190, 20_000),
                d("core", 521_800, 20_000, 150_000),
            ))
        // Sources: MESSENGER's gravity and topography. Its exosphere is no layer; the regolith's depth is a guess from the Moon's.
        Orb.MERCURY ->
            Wreck.Profile(Body.OfOrb(o), Wreck.Level.SURFACE, 3.70, null, true, listOf(
                d("regolith", 0, 1_500, 1_800, approximate = true),
                d("crust", 0.01, 2_800, 2_900, approximate = true),
                d("mantle", 35, 3_300, 3_400, approximate = true),
                d("core", 420, 7_000, 8_000, approximate = true),
            ))
        // Sources: the Venus International Reference Atmosphere (Seiff and others 1985); cloud decks from Pioneer Venus and Venera.
        // The inside is by likeness to the Earth.
        Orb.VENUS ->
            Wreck.Profile(Body.OfOrb(o), Wreck.Level.SURFACE, 8.87, 15.9, true, listOf(
                g("upper", -150, 1e-5, 37.4, approximate = true),
                g("upperHaze", -90, 37.4, 3_690),
                g("acid", -70, 3_690, 1.375e5),
                g("lowerHaze", -48, 1.375e5, 8.9e5, approximate = true),
                g("lower", -31, 8.9e5, 2.25e6),
                g("lower", -20, 2.25e6, 4.74e6),
                g("lower", -10, 4.74e6, 9.21e6),
                d("crust", 0, 2_800, 2_900, approximate = true),
                d("mantle", 30, 3_300, 5_500, approximate = true),
                d("core", 2_850, 9_500, 12_000, approximate = true),
            ))
        // Sources: the U.S. Standard Atmosphere, 1976, for the air; the Preliminary Reference Earth Model (Dziewonski and Anderson
        // 1981) inside. The ocean at its mean depth over oceanic crust; a continent's crust with its mean height left out.
        Orb.EARTH -> {
            val air = listOf(
                g("thermosphere", -600, 8.2e-8, 0.3734),
                g("mesosphere", -86, 0.3734, 3.956),
                g("mesosphere", -71.8, 3.956, 110.9),
                g("stratosphere", -47.4, 110.9, 868.0),
                g("stratosphere", -32.2, 868.0, 5_474.9),
                g("stratosphere", -20.1, 5_474.9, 22_632),
                g("troposphere", -11, 22_632, 101_325),
            )
            val top = if (land) listOf(d("crust", 0, 2_700, 2_900), d("mantle", 35, 3_380, 5_566))
            else listOf(d("ocean", 0, 1_025, 1_041), d("crust", 3.7, 2_900, 2_900), d("mantle", 10.7, 3_380, 5_566))
            Wreck.Profile(Body.OfOrb(o), if (land) Wreck.Level.SURFACE else Wreck.Level.SEA, 9.80665, 8.5, true,
                air + top + listOf(d("outerCore", 2_891, 9_903, 12_166), d("innerCore", 5_150, 12_764, 13_088)))
        }
        // Sources: Apollo's cores and seismometers, GRAIL for the crust, Weber and others 2011 for the core. Its exosphere is no layer.
        Orb.MOON ->
            Wreck.Profile(Body.OfOrb(o), Wreck.Level.SURFACE, 1.62, null, true, listOf(
                d("regolith", 0, 1_500, 1_800, approximate = true),
                d("crust", 0.01, 2_550, 2_550),
                d("mantle", 40, 3_300, 3_400),
                d("core", 1_407, 5_000, 7_000, approximate = true),
            ))
        // Sources: Viking and later landers for the air; InSight for the inside (Stahler and others 2021).
        Orb.MARS ->
            Wreck.Profile(Body.OfOrb(o), Wreck.Level.SURFACE, 3.71, 11.1, true, listOf(
                g("upper", -200, 1e-7, 3e-3, approximate = true),
                g("middle", -110, 3e-3, 8, approximate = true),
                g("lower", -45, 8, 610),
                d("crust", 0, 2_600, 2_900, approximate = true),
                d("mantle", 50, 3_400, 4_000, approximate = true),
                d("core", 1_560, 6_000, 6_300, approximate = true),
            ))
        // Sources: the Galileo probe (Seiff and others 1998) down to where it was last heard; cloud bases from equilibrium models
        // (Atreya and others 1999); deeper, an adiabat and models fitted to Juno's gravity (Wahl and others 2017).
        Orb.JUPITER ->
            Wreck.Profile(Body.OfOrb(o), Wreck.Level.BAR, 24.79, 27.0, false, listOf(
                g("thermosphere", -1_000, 1e-4, 0.1, approximate = true),
                g("stratosphere", -320, 0.1, 1e4, approximate = true),
                g("haze", -50, 1e4, 4e4, approximate = true),
                g("ammonia", -20, 4e4, 1e5),
                g("hydrosulfide", 0, 1e5, 2.5e5),
                g("water", 27, 2.5e5, 7e5, approximate = true),
                g("molecular", 68, 7e5, 2.2e6),
                g("molecular", 132, 2.2e6, 1e8, approximate = true),
                d("molecular", 609, 19, 800, approximate = true),
                d("metallic", 11_200, 800, 2_500, approximate = true),
                d("core", 35_000, 2_500, 4_500, approximate = true),
            ))
        // Sources: Voyager and Cassini radio occultations; cloud bases from equilibrium models (Atreya and Wong 2005); inside, the
        // standard three-layer models with a compact core.
        Orb.SATURN ->
            Wreck.Profile(Body.OfOrb(o), Wreck.Level.BAR, 10.44, 59.5, false, listOf(
                g("thermosphere", -1_700, 1e-4, 0.1, approximate = true),
                g("stratosphere", -600, 0.1, 1e4, approximate = true),
                g("haze", -80, 1e4, 5e4, approximate = true),
                g("ammonia", -30, 5e4, 1.7e5),
                g("hydrosulfide", 27, 1.7e5, 5.7e5, approximate = true),
                g("water", 108, 5.7e5, 2e6, approximate = true),
                g("molecular", 230, 2e6, 1e8, approximate = true),
                d("molecular", 1_100, 25, 1_000, approximate = true),
                d("metallic", 29_000, 1_000, 3_000, approximate = true),
                d("core", 46_600, 7_000, 12_000, approximate = true),
            ))
        // Sources: Voyager 2's radio occultation (Lindal and others 1987); hydrogen sulfide over the main deck (Irwin and others
        // 2018); deeper decks predicted, never seen; inside, three-layer models (Nettelmann and others 2013).
        Orb.URANUS ->
            Wreck.Profile(Body.OfOrb(o), Wreck.Level.BAR, 8.87, 27.7, false, listOf(
                g("thermosphere", -2_400, 1e-4, 0.1, approximate = true),
                g("stratosphere", -480, 0.1, 1e4, approximate = true),
                g("haze", -55, 1e4, 8e4, approximate = true),
                g("methane", -7, 8e4, 1.3e5),
                g("sulfide", 8.5, 1.3e5, 6e5, approximate = true),
                g("hydrosulfide", 74, 6e5, 4e6, approximate = true),
                g("water", 214, 4e6, 2e7, approximate = true),
                g("molecular", 416, 2e7, 1e8, approximate = true),
                d("molecular", 750, 43, 400, approximate = true),
                d("ices", 5_000, 1_300, 4_500, approximate = true),
                d("rock", 19_000, 8_000, 10_000, approximate = true),
            ))
        // Sources: Voyager 2's radio occultation (Lindal 1992); hydrogen sulfide from Irwin and others 2019; the rest as for Uranus.
        Orb.NEPTUNE ->
            Wreck.Profile(Body.OfOrb(o), Wreck.Level.BAR, 11.15, 19.7, false, listOf(
                g("thermosphere", -1_950, 1e-4, 0.1, approximate = true),
                g("stratosphere", -420, 0.1, 1e4, approximate = true),
                g("haze", -45, 1e4, 8e4, approximate = true),
                g("methane", -5, 8e4, 1.5e5),
                g("sulfide", 10, 1.5e5, 6e5, approximate = true),
                g("hydrosulfide", 56, 6e5, 4e6, approximate = true),
                g("water", 161, 4e6, 2e7, approximate = true),
                g("molecular", 314, 2e7, 1e8, approximate = true),
                d("molecular", 566, 45, 400, approximate = true),
                d("ices", 3_700, 1_400, 5_000, approximate = true),
                d("rock", 18_500, 9_000, 11_000, approximate = true),
            ))
        // Sources: New Horizons (Stern and others 2015; Gladstone and others 2016): a trace of nitrogen with haze. Inside: models.
        Orb.PLUTO ->
            Wreck.Profile(Body.OfOrb(o), Wreck.Level.SURFACE, 0.62, 50.0, true, listOf(
                g("nitrogen", -200, 0.03, 1.0, approximate = true, trace = true),
                d("ice", 0, 920, 1_000, approximate = true),
                d("rock", 300, 3_000, 3_500, approximate = true),
            ))
    }
}
