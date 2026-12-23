package com.rossgoodwin.glass.core.transit

import kotlin.math.cos
import kotlin.math.sin

/*
 * Skies and helpers the flight's tests share. From the Swift tests' own small skies (TransitTests.swift's `Still`
 * and `Round`, TransitPlacesTests.swift's `coasting` and `flown`).
 */

/** 2026-12-14 00:00 UTC: the day the tests fly on. */
const val testDay = 1_797_206_400.0

/**
 * A sky that stands still: the Sun at the middle, the planets in a row along x and y at round distances, the Moon
 * beside the Earth. The moons and the asteroids stand still too: each moon where the table has it around its planet
 * on `testDay`, each asteroid where the table has it then, unless a test moves one (`moons` holds a moon's place
 * from its planet's middle, `minors` an asteroid's place).
 */
class TestStill : TransitSky {
    val places: MutableMap<Orb, V> = mutableMapOf(
        Orb.SUN to V.zero, Orb.MERCURY to V(0.0, 0.4, 0.0) * Transit.au, Orb.VENUS to V(0.0, 0.7, 0.0) * Transit.au,
        Orb.EARTH to V(1.0, 0.0, 0.0) * Transit.au, Orb.MOON to V(1.0, 0.0, 0.0) * Transit.au + V(0.0, 384_400.0, 0.0),
        Orb.MARS to V(0.0, -1.5, 0.0) * Transit.au, Orb.JUPITER to V(0.0, 5.2, 0.0) * Transit.au, Orb.SATURN to V(0.0, -9.5, 0.0) * Transit.au,
        Orb.URANUS to V(0.0, 19.0, 0.0) * Transit.au, Orb.NEPTUNE to V(0.0, -30.0, 0.0) * Transit.au, Orb.PLUTO to V(0.0, 39.0, 0.0) * Transit.au,
    )
    val moons: MutableMap<Moon, V> = mutableMapOf()
    val minors: MutableMap<Minor, V> = mutableMapOf()

    override fun place(o: Orb, t: Double): V = places[o]!!
    override fun offset(m: Moon, t: Double): V = moons[m] ?: moonsAtRest[m.index]
    override fun place(m: Minor, t: Double): V = minors[m] ?: minorsAtRest[m.index]
    override fun moons(near: V, t: Double, range: Double): List<MoonFar> = everyMoon(near, t, range)
    override fun minors(near: V, t: Double, range: Double): List<MinorFar> = everyMinor(near, t, range)

    companion object {
        val moonsAtRest: List<V> = Moons.all.map { Moons.offset(it, testDay) }
        val minorsAtRest: List<V> = Belt.minors.map { Belt.place(it, testDay) }
    }
}

/** A sky whose Moon comes round the Earth once a day, a held craft's height away; everything else far off. */
class TestRound : TransitSky {
    override fun place(o: Orb, t: Double): V {
        val e = V(1.0, 0.0, 0.0) * Transit.au
        return when (o) {
            Orb.EARTH -> e
            Orb.MOON -> { val a = t / 3600 * 2 * Math.PI / 24; e + V(cos(a + Math.PI), sin(a + Math.PI), 0.0) * 384_400.0 }
            Orb.SUN -> V.zero
            else -> V(0.0, o.ordinal.toDouble() * 5, 3.0) * Transit.au
        }
    }
}

/** A moon, or a place, by name; the test fails if the tables hold none. */
fun testMoon(name: String): Moon = Moon.named(name) ?: throw AssertionError("no moon $name")
fun testBody(name: String): Body = Body.named(name) ?: throw AssertionError("no place $name")

/** A craft under way at full speed from `at` along `nose`, on a plan that holds that heading. */
fun testCoasting(at: V, nose: V, seconds: Double, sky: TransitSky, t: Double = testDay): Flight {
    val f = Flight.over(Body.earth, 35_786.0, t, sky)
    val n = nose.unit(); val ll = n.lonLat
    f.craft = Craft(t, at, n, n.cross(V(0.3, 0.5, 0.8)).unit(), Transit.topSpeed)
    f.status = Status.Flying; f.leaving = null
    f.file(Plan(listOf(Leg.Steer(ll.lon, ll.lat, seconds))))
    return f
}

/** A trip on the autopilot from a hold over a body, flown out. */
fun testFlown(legs: List<Leg>, from: Body = Body.earth, days: Double = 2.0, sky: TransitSky = Ephemeris()): Flight {
    val f = Flight.over(from, 35_786.0, testDay, sky)
    f.file(Plan(legs))
    f.advance(testDay + days * 86_400, sky)
    return f
}

/** A fixture kept as text in the test resources' transit folder. */
fun testFixture(name: String): String =
    TestStill::class.java.getResourceAsStream("/transit/$name")?.use { String(it.readBytes(), Charsets.UTF_8) } ?: throw AssertionError("no fixture $name")
