package com.rossgoodwin.glass.core.transit

import kotlin.math.max
import kotlin.math.min

/*
 * Filing a plan: what the plan screen chooses from, what it files, and what the autopilot expects of it. From
 * TransitFiling.swift.
 *
 * A plan on the screen is a list of choices: a charted place, whether to go there and hold or to fly past, and how
 * high. The heights offered are a few round steps, and a hold never goes lower than the flight itself would keep it
 * (Plan.hold), so the figure shown is the figure flown.
 *
 * The outlook is the flight's own fate with the plan filed, read back leg by leg: the time to each arrival or
 * passage, and where the plan ends if it ends in a body or the rings. `foretells` turns showing it off in one place.
 */
object Filing {
    /** Whether the plan screen shows what the autopilot expects of a plan before it is filed. */
    const val foretells = true

    /** What a leg does at its place. */
    enum class Kind {
        HOLD, PAST;

        val key: String = name.lowercase()
        companion object { fun of(key: String): Kind? = entries.firstOrNull { it.key == key } }
    }

    /** One leg as the screen holds it: `km` above the surface is the hold's height, or the nearest a passage comes. */
    class Choice private constructor(val body: Body, val kind: Kind, val km: Double, @Suppress("UNUSED_PARAMETER") made: Unit) {
        /** A leg to a place at the height the screen starts from. */
        constructor(body: Body, kind: Kind = Kind.HOLD) : this(body, kind, standard(body, kind), Unit)
        /** A leg at a height asked for, lifted to the least its kind may go over the body. */
        constructor(body: Body, kind: Kind, km: Double) : this(body, kind, max(least(body, kind), km), Unit)

        val leg: Leg
            get() = when (kind) {
                Kind.HOLD -> Leg.To(body, km)
                Kind.PAST -> Leg.Past(body, km)
            }

        /** The same place with the other kind, its height kept where the kind allows it. */
        fun turned(k: Kind): Choice = Choice(body, k, km)

        override fun equals(other: Any?): Boolean = other is Choice && body == other.body && kind == other.kind && km == other.km
        override fun hashCode(): Int = arrayOf<Any>(body, kind, km).contentHashCode()
        override fun toString(): String = "Choice(${body.key}, ${kind.key}, $km)"
    }

    /** The heights offered, km. */
    val steps: List<Double> = listOf(100.0, 500.0, 1_000.0, 5_000.0, 10_000.0, 50_000.0, 100_000.0, 500_000.0, 1_000_000.0)

    /** The lowest a leg of a kind may go over a body, km. */
    fun least(b: Body, kind: Kind): Double = when (kind) {
        Kind.HOLD -> Plan.hold(b, Plan.floor)
        Kind.PAST -> Plan.floor
    }

    /** The steps a leg may take over a body. */
    fun steps(b: Body, kind: Kind): List<Double> {
        val low = least(b, kind)
        return steps.filter { it >= low }
    }

    /** The height a new leg starts at: by the body's size, clear of Saturn's rings, never under the least. */
    fun standard(b: Body, kind: Kind): Double {
        val r = b.radius
        val base: Double = if (r >= 100_000) 1_000_000.0 else if (r >= 20_000) 100_000.0 else if (r >= 3_000) 10_000.0 else if (r >= 1_000) 5_000.0 else 1_000.0
        val want = max(base, least(b, kind))
        return steps.firstOrNull { it >= want } ?: want
    }

    /** The next step up (or down) from a height, or the height itself at either end. */
    fun stepped(km: Double, up: Boolean, b: Body, kind: Kind): Double {
        val all = steps(b, kind)
        if (up) return all.firstOrNull { it > km } ?: km
        return all.lastOrNull { it < km } ?: km
    }

    /** The legs a flight still has to fly, as choices. A heading held for a time has no row on the screen and is left out. */
    fun choices(flight: Flight): List<Choice> {
        if (!(flight.leg < flight.plan.legs.size)) return emptyList()
        val out = ArrayList<Choice>()
        for (leg in flight.plan.legs.subList(flight.leg, flight.plan.legs.size)) {
            when (leg) {
                is Leg.To -> out.add(Choice(leg.body, Kind.HOLD, leg.hold))
                is Leg.Past -> out.add(Choice(leg.body, Kind.PAST, leg.miss))
                is Leg.Steer -> {}
            }
        }
        return out
    }

    fun plan(choices: List<Choice>): Plan = Plan(choices.map { it.leg })

    // The places offered.

    /** The Sun, the planets and Pluto, outward. The Earth's Moon is with the moons. */
    val planets: List<Body> = Orb.entries.filter { it != Orb.MOON }.map { Body.orb(it) }

    /** A planet that has moons to offer, with its moons. */
    data class Family(val planet: Orb, val moons: List<Body>)

    /** The planets that have moons to offer, outward, each with its moons. */
    val moons: List<Family> by lazy {
        val out = ArrayList<Family>()
        for (o in Orb.entries) {
            val list = ArrayList<Body>()
            if (o == Orb.EARTH) list.add(Body.moon)
            list.addAll(Moons.of(o).map { Body.satellite(it) })
            if (list.isNotEmpty()) out.add(Family(o, list))
        }
        out
    }

    /** The largest charted asteroids, largest first. */
    fun largest(count: Int): List<Body> {
        val sorted = Belt.minors.sortedWith { a, b -> if (a.radius != b.radius) b.radius.compareTo(a.radius) else a.index.compareTo(b.index) }
        return sorted.take(max(0, count)).map { Body.minor(it) }
    }

    /** Every place whose name holds the letters typed, whatever the capitals: Orbs, then moons, then asteroids. */
    fun found(typed: String, legends: Legends = Legends.draft): List<Body> {
        val q = typed.trim { Character.isSpaceChar(it) || it == '\t' }.lowercase()
        if (q.isEmpty()) return emptyList()
        return Body.all.filter { legends.name(it).lowercase().contains(q) }
    }

    // The outlook.

    /** What the autopilot expects of one leg. Times are seconds from the filing. */
    sealed class Outcome {
        /** It takes up its hold then. */
        data class Arrives(val t: Double) : Outcome()
        /** It goes by then. */
        data class Passes(val t: Double) : Outcome()
        /** The flight ends in this body on this leg. */
        data class Crashes(val body: Body, val t: Double) : Outcome()
        /** The flight ends in this planet's rings on this leg. */
        data class Spent(val orb: Orb, val band: String, val t: Double) : Outcome()
        /** The flight ended on an earlier leg. */
        object Unreached : Outcome() { override fun toString() = "Unreached" }
        /** Not flown within the time looked ahead. */
        object Beyond : Outcome() { override fun toString() = "Beyond" }
    }

    data class Outlook(
        /** One outcome a leg, in the plan's order. */
        val legs: List<Outcome>,
        /** A crash after the last leg, with nobody steering, if one comes within the time looked ahead. */
        val after: Outcome?,
    ) {
        /** The plan as filed ends the flight. */
        val ends: Boolean
            get() = after != null || legs.any { it is Outcome.Crashes || it is Outcome.Spent }
    }

    /**
     * What will come of filing these choices on a flight as it stands. The flight is left as it is. It looks
     * `horizon` seconds ahead at most, and past the plan's last leg only `coast` seconds more, since a craft nobody
     * is steering has left the planets by then.
     */
    fun outlook(flight: Flight, filing: List<Choice>, sky: TransitSky, horizon: Double = Transit.lookAhead, coast: Double = 86_400.0): Outlook {
        val f = flight.copy()
        f.file(plan(filing))
        val n = filing.size; val t0 = f.craft.t
        val legs = MutableList<Outcome>(n) { Outcome.Beyond }
        var after: Outcome? = null
        if (f.crashed) return Outlook(List(n) { Outcome.Unreached }, null)
        var leg = 0; var seen = f.log.size; var target = t0
        var doneAt: Double? = null
        while (true) {
            target = min(target + 3600, t0 + horizon)
            f.advance(target, sky)
            for (e in f.log.subList(seen, f.log.size)) {
                var end: Outcome? = null
                when (e) {
                    is Event.Reached -> if (leg < n) { legs[leg] = Outcome.Arrives(e.t - t0); leg += 1 }
                    is Event.Passed -> if (leg < n) { legs[leg] = Outcome.Passes(e.t - t0); leg += 1 }
                    is Event.Crashed -> end = Outcome.Crashes(e.body, e.t - t0)
                    is Event.Spent -> end = Outcome.Spent(e.orb, e.band, e.t - t0)
                    is Event.Left, is Event.Turned, is Event.PlanDone, is Event.Ringed -> {}
                }
                if (end != null) {
                    if (leg < n) {
                        legs[leg] = end
                        for (k in (leg + 1) until max(leg + 1, n)) legs[k] = Outcome.Unreached
                    } else {
                        after = end
                    }
                }
            }
            seen = f.log.size
            if (f.crashed || f.settled) break
            if (leg >= n) {
                val d = doneAt ?: target.also { doneAt = it }
                if (target - d >= coast) break
            }
            if (target >= t0 + horizon) break
        }
        return Outlook(legs, after)
    }
}
