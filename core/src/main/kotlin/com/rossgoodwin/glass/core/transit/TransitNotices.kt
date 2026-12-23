package com.rossgoodwin.glass.core.transit

/*
 * What a flight has to tell the user while the app is away: one warning before a crash, the crash, each arrival.
 * And a trip's figures, which the certificate states. From TransitNotices.swift.
 */

/** How long before a crash the craft warns, if at all. `minutes` is what is kept. */
enum class Warning(val minutes: Int) {
    OFF(0), FIVE(5), FIFTEEN(15), THIRTY(30);

    val seconds: Double get() = minutes.toDouble() * 60

    companion object {
        fun of(minutes: Int): Warning? = entries.firstOrNull { it.minutes == minutes }
    }
}

data class Notice(val kind: Kind, /** When it is due, the Solar System's time. */ val t: Double) {
    sealed class Kind {
        /** The craft will hit this body in `seconds`. */
        data class Warning(val body: Body, val seconds: Double) : Kind()
        data class Crashed(val body: Body) : Kind()
        /** Holding over a body; `last` when the plan is flown and a trip is complete. */
        data class Arrived(val body: Body, val last: Boolean) : Kind()
        /** The craft will be worn away in this planet's rings in `seconds`. */
        data class RingWarning(val orb: Orb, val seconds: Double) : Kind()
        /** The moment it is. */
        data class Spent(val orb: Orb) : Kind()

        fun kept(): Any = when (this) {
            is Warning -> mapOf("warning" to linkedMapOf("_0" to body.kept(), "seconds" to seconds))
            is Crashed -> mapOf("crashed" to mapOf("_0" to body.kept()))
            is Arrived -> mapOf("arrived" to linkedMapOf("_0" to body.kept(), "last" to last))
            is RingWarning -> mapOf("ringWarning" to linkedMapOf("_0" to orb.ordinal, "seconds" to seconds))
            is Spent -> mapOf("spent" to mapOf("_0" to orb.ordinal))
        }

        companion object {
            fun fromKept(v: Any?): Kind {
                val (name, m) = Kept.case(v)
                return when (name) {
                    "warning" -> Warning(Kept.body(m["_0"]), Kept.num(m["seconds"]))
                    "crashed" -> Crashed(Kept.body(m["_0"]))
                    "arrived" -> Arrived(Kept.body(m["_0"]), Kept.flag(m["last"]))
                    "ringWarning" -> RingWarning(Kept.orb(m["_0"]), Kept.num(m["seconds"]))
                    "spent" -> Spent(Kept.orb(m["_0"]))
                    else -> throw Kept.Bad("no such notice")
                }
            }
        }
    }

    fun kept(): Any = linkedMapOf("kind" to kind.kept(), "t" to t)

    companion object {
        fun fromKept(v: Any?): Notice { val m = Kept.obj(v); return Notice(Kind.fromKept(m["kind"]), Kept.num(m["t"])) }
    }
}

/**
 * The shortest warning worth giving, seconds. A crash nearer than the user's setting when the plan is filed is warned
 * of at once if at least this long remains, and not at all otherwise.
 */
val Transit.shortestWarning: Double get() = 60.0

/** How far ahead a flight's notices are worked out, seconds: a week. */
val Transit.lookAhead: Double get() = 7 * 86_400.0

/** The notices to leave with the phone for a flight as it stands at `now`, soonest first. Events already past are left out. The flight handed in is left as it is. */
fun Transit.notices(flight: Flight, warning: Warning, now: Double, sky: TransitSky): List<Notice> {
    val f = flight.copy()
    f.advance(now, sky)
    val fate = f.fate(lookAhead, sky)
    val out = ArrayList<Notice>()
    for (e in fate) {
        when (e) {
            is Event.Reached -> {
                val after = fate.any { it is Event.Left && it.t >= e.t }
                out.add(Notice(Notice.Kind.Arrived(e.body, !after), e.t))
            }
            is Event.Crashed -> {
                if (warning != Warning.OFF) {
                    val left = e.t - now
                    if (left >= warning.seconds) out.add(Notice(Notice.Kind.Warning(e.body, warning.seconds), e.t - warning.seconds))
                    else if (left >= shortestWarning) out.add(Notice(Notice.Kind.Warning(e.body, left), now))
                }
                out.add(Notice(Notice.Kind.Crashed(e.body), e.t))
            }
            is Event.Spent -> {
                if (warning != Warning.OFF) {
                    val left = e.t - now
                    if (left >= warning.seconds) out.add(Notice(Notice.Kind.RingWarning(e.orb, warning.seconds), e.t - warning.seconds))
                    else if (left >= shortestWarning) out.add(Notice(Notice.Kind.RingWarning(e.orb, left), now))
                }
                out.add(Notice(Notice.Kind.Spent(e.orb), e.t))
            }
            is Event.Left, is Event.Passed, is Event.Turned, is Event.PlanDone, is Event.Ringed -> {}
        }
    }
    return out.sortedBy { it.t }
}

/** A trip flown to its end: what the certificate says. */
data class Trip(
    /** Where it began, if the craft was holding over a body when the plan was filed, and where it ended. */
    val from: Body?,
    val to: Body,
    /** Departure and arrival, the Solar System's time. */
    val left: Double, val arrived: Double,
    /** Seconds it took by the craft's own clock: less than `arrived - left`. */
    val own: Double,
    /** km flown. */
    val flown: Double,
    /** The bodies passed on the way, in order. */
    val passed: List<Body>,
    /** The ring bands gone through on the way, in order, by key (Rings.Band.key). */
    val rings: List<String> = emptyList(),
    /** A number of its own, from its figures, 0 to 4,294,967,295: the same trip always has the same one. */
    val serial: Long,
) {
    /** Seconds the craft's clock fell behind. */
    val lag: Double get() = (arrived - left) - own
    /** Mean speed as a part of the speed of light. */
    val mean: Double get() = if (arrived > left) flown / (arrived - left) / Transit.c else 0.0

    fun kept(): Any = linkedMapOf("from" to from?.kept(), "to" to to.kept(), "left" to left, "arrived" to arrived, "own" to own,
        "flown" to flown, "passed" to passed.map { it.kept() }, "rings" to rings, "serial" to serial)

    companion object {
        fun fromKept(v: Any?): Trip {
            val m = Kept.obj(v)
            return Trip(m["from"]?.let { Kept.body(it) }, Kept.body(m["to"]), Kept.num(m["left"]), Kept.num(m["arrived"]), Kept.num(m["own"]),
                Kept.num(m["flown"]), Kept.list(m["passed"]).map { Kept.body(it) }, m["rings"]?.let { r -> Kept.list(r).map { Kept.str(it) } } ?: emptyList(),
                Kept.num(m["serial"]).toLong())
        }
    }
}

/** The trip just completed, if the craft is holding with its plan flown and the plan took it somewhere. */
val Flight.trip: Trip?
    get() {
        val held = status as? Status.Held ?: return null
        val o = held.body; val end = landed
        if (!settled || plan.legs.isEmpty() || end == null || end.over != o || !(end.t >= filed.t)) return null
        val passed = log.mapNotNull { e -> (e as? Event.Passed)?.takeIf { it.t >= filed.t }?.body }
        val rings = log.mapNotNull { e -> (e as? Event.Ringed)?.takeIf { it.t >= filed.t }?.band }
        fun mark(b: Body?): String = if (b == null) "-1" else b.orb?.ordinal?.toString() ?: b.key
        var h = 2_166_136_261L
        for (b in "${mark(filed.over)}.${mark(o)}.${filed.t.toLong()}.${end.t.toLong()}".toByteArray(Charsets.UTF_8)) {
            h = ((h xor (b.toLong() and 0xFF)) * 16_777_619L) and 0xFFFF_FFFFL
        }
        return Trip(filed.over, o, filed.t, end.t, end.own - filed.own, end.flown - filed.flown, passed, rings, h)
    }
