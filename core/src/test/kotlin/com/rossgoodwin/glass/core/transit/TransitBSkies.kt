package com.rossgoodwin.glass.core.transit

// Skies that stand still, and a craft under way, for the tests of the crash report, the postings and filing.

/** A sky that stands still: the Sun at the middle, the planets in a row at round distances, the Moon beside the Earth. */
internal fun wreckStillPlaces(): MutableMap<Orb, V> = mutableMapOf(
    Orb.SUN to V.zero, Orb.MERCURY to V(0.0, 0.4, 0.0) * Transit.au, Orb.VENUS to V(0.0, 0.7, 0.0) * Transit.au,
    Orb.EARTH to V(1.0, 0.0, 0.0) * Transit.au, Orb.MOON to V(1.0, 0.0, 0.0) * Transit.au + V(0.0, 384_400.0, 0.0),
    Orb.MARS to V(0.0, -1.5, 0.0) * Transit.au, Orb.JUPITER to V(0.0, 5.2, 0.0) * Transit.au, Orb.SATURN to V(0.0, -9.5, 0.0) * Transit.au,
    Orb.URANUS to V(0.0, 19.0, 0.0) * Transit.au, Orb.NEPTUNE to V(0.0, -30.0, 0.0) * Transit.au, Orb.PLUTO to V(0.0, 39.0, 0.0) * Transit.au,
)

/** The crash report's test sky: only the Orbs stand still; the moons and asteroids are where the tables have them. */
internal class WreckStill : TransitSky {
    val places = wreckStillPlaces()
    override fun place(o: Orb, t: Double): V = places[o]!!
}

/** 2026-12-14 00:00 UTC. */
internal const val wreckStillDay = 1_797_206_400.0

/** The flight tests' still sky: the moons and the asteroids stand still too, each where its table has it on `wreckStillDay`. */
internal class WreckFlightStill : TransitSky {
    val places = wreckStillPlaces()
    override fun place(o: Orb, t: Double): V = places[o]!!
    override fun offset(m: Moon, t: Double): V = moonsAtRest[m.index]
    override fun place(m: Minor, t: Double): V = minorsAtRest[m.index]
    override fun moons(near: V, t: Double, range: Double): List<MoonFar> = everyMoon(near, t, range)
    override fun minors(near: V, t: Double, range: Double): List<MinorFar> = everyMinor(near, t, range)

    companion object {
        val moonsAtRest: List<V> = Moons.all.map { Moons.offset(it, wreckStillDay) }
        val minorsAtRest: List<V> = Belt.minors.map { Belt.place(it, wreckStillDay) }
    }
}

/** A craft under way at full speed from `at` along `nose`, on a plan that holds that heading. */
internal fun wreckCoasting(at: V, nose: V, seconds: Double, sky: TransitSky, t: Double = wreckStillDay): Flight {
    val f = Flight.over(Body.earth, 35_786.0, t, sky)
    val n = nose.unit(); val ll = n.lonLat
    f.craft = Craft(t, at, n, n.cross(V(0.3, 0.5, 0.8)).unit(), Transit.topSpeed)
    f.status = Status.Flying; f.leaving = null
    f.file(Plan(listOf(Leg.Steer(ll.lon, ll.lat, seconds))))
    return f
}
