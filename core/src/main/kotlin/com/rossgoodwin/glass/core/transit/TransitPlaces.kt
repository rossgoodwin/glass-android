package com.rossgoodwin.glass.core.transit

import kotlin.math.sqrt

/*
 * One type for a place: an Orb, a moon or an asteroid, so a leg can end at any of them and the craft can strike any.
 * From TransitPlaces.swift.
 */
sealed class Body {
    data class OfOrb(val o: Orb) : Body()
    data class OfMoon(val moon: Moon) : Body()
    data class OfMinor(val minor: Minor) : Body()

    /** Mean radius, km. A craft nearer its middle than this has hit it. */
    val radius: Double
        get() = when (this) {
            is OfOrb -> o.radius
            is OfMoon -> moon.radius
            is OfMinor -> minor.radius
        }

    /** A stable name for code and for looking words up: "jupiter", "moon.io", "minor.1". */
    val key: String
        get() = when (this) {
            is OfOrb -> o.key
            is OfMoon -> "moon." + moon.name.lowercase()
            is OfMinor -> "minor.${minor.number}"
        }

    /** The proper name of a moon or an asteroid, as its table spells it: data, not a word of the app's. The Orbs have none here, since their names are the app's words. */
    val name: String?
        get() = when (this) {
            is OfOrb -> null
            is OfMoon -> moon.name
            is OfMinor -> minor.name
        }

    /** What it goes round: nothing for the Sun, the Sun for a planet or an asteroid, its planet for a moon. */
    val parent: Body?
        get() = when (this) {
            is OfOrb -> when (o) { Orb.SUN -> null; Orb.MOON -> earth; else -> sun }
            is OfMinor -> sun
            is OfMoon -> OfOrb(moon.parent)
        }

    /** The planet a moon goes round, and nothing for anything else. */
    val planet: Orb?
        get() = when (this) {
            is OfOrb -> if (o == Orb.MOON) Orb.EARTH else null
            is OfMoon -> moon.parent
            is OfMinor -> null
        }

    /** The Orb, if it is one. */
    val orb: Orb? get() = (this as? OfOrb)?.o

    /**
     * How a body is kept: an Orb as its number, a moon as {"moon": its NAIF code}, an asteroid as {"minor": its
     * number}. Never a table's row, so a kept flight still names the same body after a table is written again.
     */
    fun kept(): Any = when (this) {
        is OfOrb -> o.ordinal
        is OfMoon -> mapOf("moon" to moon.code)
        is OfMinor -> mapOf("minor" to minor.number)
    }

    companion object {
        fun orb(o: Orb): Body = OfOrb(o)
        fun satellite(m: Moon): Body = OfMoon(m)
        fun minor(m: Minor): Body = OfMinor(m)

        val sun: Body = OfOrb(Orb.SUN)
        val mercury: Body = OfOrb(Orb.MERCURY)
        val venus: Body = OfOrb(Orb.VENUS)
        val earth: Body = OfOrb(Orb.EARTH)
        val moon: Body = OfOrb(Orb.MOON)
        val mars: Body = OfOrb(Orb.MARS)
        val jupiter: Body = OfOrb(Orb.JUPITER)
        val saturn: Body = OfOrb(Orb.SATURN)
        val uranus: Body = OfOrb(Orb.URANUS)
        val neptune: Body = OfOrb(Orb.NEPTUNE)
        val pluto: Body = OfOrb(Orb.PLUTO)

        /** Every place there is: the Orbs, then the moons, then the asteroids, each in its table's order. */
        val all: List<Body> by lazy { Orb.entries.map { OfOrb(it) } + Moons.all.map { OfMoon(it) } + Belt.minors.map { OfMinor(it) } }

        /**
         * The place with this name, whatever the capitals: an Orb's ("earth"), a moon's ("titan") or an asteroid's
         * ("ceres"). Europa and Dione are moons and asteroids both, and the moon wins.
         */
        fun named(s: String): Body? {
            val n = s.lowercase()
            Orb.entries.firstOrNull { it.key == n }?.let { return OfOrb(it) }
            Moons.all.firstOrNull { it.name.lowercase() == n }?.let { return OfMoon(it) }
            Belt.minors.firstOrNull { it.name.lowercase() == n }?.let { return OfMinor(it) }
            return null
        }

        /** A body from how it was kept (`kept()`, read back from JSON), or null when it names nothing. */
        fun fromKept(v: Any?): Body? = when (v) {
            is Number -> Orb.of(v.toInt())?.let { OfOrb(it) }
            is Map<*, *> -> (v["moon"] as? Number)?.let { n -> Moon.ofCode(n.toInt())?.let { OfMoon(it) } }
                ?: (v["minor"] as? Number)?.let { n -> Minor.ofNumber(n.toInt())?.let { OfMinor(it) } }
            else -> null
        }
    }
}

data class Seen(val place: V, val age: Double)
data class Struck(val body: Body, val f: Double)

/** Where a body's middle is, km, in the flight's frame, at a moment (seconds since 1970). */
fun Transit.place(b: Body, t: Double, sky: TransitSky): V = when (b) {
    is Body.OfOrb -> sky.place(b.o, t)
    is Body.OfMoon -> sky.place(b.moon.parent, t) + sky.offset(b.moon, t)
    is Body.OfMinor -> sky.place(b.minor, t)
}

/** How fast a body is moving round the Sun, km/s, measured across a minute as an Orb's drift is. */
fun Transit.drift(b: Body, t: Double, sky: TransitSky): V = when (b) {
    is Body.OfOrb -> sky.drift(b.o, t)
    is Body.OfMoon -> sky.drift(b.moon.parent, t) + (sky.offset(b.moon, t + 30) - sky.offset(b.moon, t - 30)) * (1.0 / 60)
    is Body.OfMinor -> (sky.place(b.minor, t + 30) - sky.place(b.minor, t - 30)) * (1.0 / 60)
}

/** Where a body is seen from a place at a moment: where it was when the light now arriving left it, and how old that light is, seconds. */
fun Transit.seen(b: Body, from: V, t: Double, sky: TransitSky): Seen {
    var age = 0.0; var p = place(b, t, sky)
    for (n in 0 until 3) { age = lightTime((p - from).length); p = place(b, t - age, sky) }
    return Seen(p, age)
}

/**
 * The first body a point enters on a straight path from `a` to `b` across `dt` seconds from `t0`, and how far along
 * the path (0 to 1). Each body is taken as moving in a straight line across the step, from where it is at the start
 * to where it is at the end, so a step of any length is tested whole: a craft cannot step over a body.
 *
 * The eleven Orbs are always asked. The moons and the asteroids are asked only when one could be reached.
 */
internal fun Transit.struck(a: V, b: V, t0: Double, dt: Double, except: Body?, sky: TransitSky): Struck? {
    var first: Struck? = null
    fun test(body: Body, p0: V, p1: V, radius: Double) {
        val r0 = a - p0; val dr = (b - p1) - r0          // the craft from the body, start and change
        val A = dr.dot(dr); val B = 2 * r0.dot(dr); val C = r0.dot(r0) - radius * radius
        var f: Double? = null
        if (C <= 0) f = 0.0
        else if (A > 0) {
            val disc = B * B - 4 * A * C
            if (disc >= 0) { val x = (-B - sqrt(disc)) / (2 * A); if (x >= 0 && x <= 1) f = x }
        }
        val was = first
        if (f != null && (was == null || f < was.f)) first = Struck(body, f)
    }
    val held = except?.orb
    for (o in Orb.entries) { if (o != held) test(Body.OfOrb(o), sky.place(o, t0), sky.place(o, t0 + dt), o.radius) }
    val path = (b - a).length
    for (near in sky.moons(a, t0, path + Moons.largest + 40 * dt)) {
        val m = near.moon
        if (Body.OfMoon(m) == except) continue
        test(Body.OfMoon(m), sky.place(m.parent, t0) + sky.offset(m, t0), sky.place(m.parent, t0 + dt) + sky.offset(m, t0 + dt), m.radius)
    }
    for (near in sky.minors(a, t0, path + Belt.largest + 30 * dt)) {
        if (Body.OfMinor(near.minor) == except) continue
        test(Body.OfMinor(near.minor), sky.place(near.minor, t0), sky.place(near.minor, t0 + dt), near.minor.radius)
    }
    return first
}
