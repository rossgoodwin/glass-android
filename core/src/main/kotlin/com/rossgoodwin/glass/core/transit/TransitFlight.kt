package com.rossgoodwin.glass.core.transit

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * A flight: the craft, the plan it flies, what it is doing, and its log. The autopilot flies the plan a step at a
 * time, with the step's length taken from the flight alone, so a flight worked forward on any phone at any time
 * lands on the same figures. From TransitFlight.swift.
 */

/** One instruction. */
sealed class Leg {
    /** Fly to a body and hold over it, `hold` km above its surface, keeping pace with it. */
    data class To(val body: Body, val hold: Double) : Leg()
    /** Fly past a body, `miss` km above its surface at the nearest, without slowing, and carry on. */
    data class Past(val body: Body, val miss: Double) : Leg()
    /** Hold a heading (ecliptic longitude and latitude, degrees) for a time, seconds. */
    data class Steer(val lon: Double, val lat: Double, val seconds: Double) : Leg()

    fun kept(): Any = when (this) {
        is To -> mapOf("to" to linkedMapOf("_0" to body.kept(), "hold" to hold))
        is Past -> mapOf("past" to linkedMapOf("_0" to body.kept(), "miss" to miss))
        is Steer -> mapOf("steer" to linkedMapOf("lon" to lon, "lat" to lat, "seconds" to seconds))
    }

    companion object {
        fun fromKept(v: Any?): Leg {
            val (name, m) = Kept.case(v)
            return when (name) {
                "to" -> To(Kept.body(m["_0"]), Kept.num(m["hold"]))
                "past" -> Past(Kept.body(m["_0"]), Kept.num(m["miss"]))
                "steer" -> Steer(Kept.num(m["lon"]), Kept.num(m["lat"]), Kept.num(m["seconds"]))
                else -> throw Kept.Bad("no such leg")
            }
        }
    }
}

/** A flight plan: the legs in order, and the speed to cruise at as a part of the limit. */
data class Plan(val legs: List<Leg>, val cruise: Double = 1.0) {
    fun kept(): Any = linkedMapOf("legs" to legs.map { it.kept() }, "cruise" to cruise)

    companion object {
        /** The lowest hold or miss a plan may ask, km. Lower is read as this. */
        const val floor = 1.0
        /**
         * A body under this radius, km, is a small one: a hold over it is kept at least `smallFloor` km and at least
         * two of its radii up. Every Orb is larger than this, so their holds are as asked.
         */
        const val small = 1000.0
        const val smallFloor = 100.0
        /** The height a hold over a body is kept at, km, for the height asked. */
        fun hold(b: Body, asked: Double): Double = max(asked, if (b.radius < small) max(smallFloor, 2 * b.radius) else floor)

        fun fromKept(v: Any?): Plan { val m = Kept.obj(v); return Plan(Kept.list(m["legs"]).map { Leg.fromKept(it) }, Kept.num(m["cruise"])) }
    }
}

/** What the craft is doing. */
sealed class Status {
    /** Under way: on a leg, or past the plan's last leg and carrying on as it was. */
    object Flying : Status() { override fun toString() = "Flying" }
    /** Holding over a body, `offset` km from its middle. */
    data class Held(val body: Body, val offset: V) : Status()
    /** It hit a body. The flight is over. */
    data class Crashed(val body: Body) : Status()
    /** It was worn away in a planet's rings, in this band (Rings.Band.key). The flight is over. */
    data class Spent(val rings: Orb, val band: String) : Status()

    fun kept(): Any = when (this) {
        Flying -> mapOf("flying" to emptyMap<String, Any?>())
        is Held -> mapOf("held" to linkedMapOf("_0" to body.kept(), "offset" to Kept.keep(offset)))
        is Crashed -> mapOf("crashed" to mapOf("_0" to body.kept()))
        is Spent -> mapOf("spent" to linkedMapOf("rings" to rings.ordinal, "band" to band))
    }

    companion object {
        fun fromKept(v: Any?): Status {
            val (name, m) = Kept.case(v)
            return when (name) {
                "flying" -> Flying
                "held" -> Held(Kept.body(m["_0"]), Kept.v(m["offset"]))
                "crashed" -> Crashed(Kept.body(m["_0"]))
                "spent" -> Spent(Kept.orb(m["rings"]), Kept.str(m["band"]))
                else -> throw Kept.Bad("no such status")
            }
        }
    }
}

/** Something that happened, and when (the Solar System's time). */
sealed class Event {
    abstract val t: Double

    data class Left(val body: Body, override val t: Double) : Event()
    data class Reached(val body: Body, override val t: Double) : Event()
    data class Passed(val body: Body, override val t: Double, val miss: Double) : Event()
    /** A steer leg ran its time. */
    data class Turned(override val t: Double) : Event()
    /** The last leg flown and still under way: nobody is steering. */
    data class PlanDone(override val t: Double) : Event()
    data class Crashed(val body: Body, override val t: Double, val speed: Double) : Event()
    /**
     * It went through a band of a planet's rings: the band (Rings.Band.key), how far from the planet's middle, km,
     * how many pieces over a centimeter the craft's face met on average, and the part of the craft's areal density
     * the crossing swept.
     */
    data class Ringed(val orb: Orb, val band: String, override val t: Double, val radius: Double, val strikes: Double, val swept: Double) : Event()
    /** The rings wore it away: the crossing logged just before this one took `worn` to one. */
    data class Spent(val orb: Orb, val band: String, override val t: Double, val speed: Double) : Event()

    fun kept(): Any = when (this) {
        is Left -> mapOf("left" to linkedMapOf("_0" to body.kept(), "t" to t))
        is Reached -> mapOf("reached" to linkedMapOf("_0" to body.kept(), "t" to t))
        is Passed -> mapOf("passed" to linkedMapOf("_0" to body.kept(), "t" to t, "miss" to miss))
        is Turned -> mapOf("turned" to mapOf("t" to t))
        is PlanDone -> mapOf("planDone" to mapOf("t" to t))
        is Crashed -> mapOf("crashed" to linkedMapOf("_0" to body.kept(), "t" to t, "speed" to speed))
        is Ringed -> mapOf("ringed" to linkedMapOf("_0" to orb.ordinal, "band" to band, "t" to t, "radius" to radius, "strikes" to strikes, "swept" to swept))
        is Spent -> mapOf("spent" to linkedMapOf("_0" to orb.ordinal, "band" to band, "t" to t, "speed" to speed))
    }

    companion object {
        fun fromKept(v: Any?): Event {
            val (name, m) = Kept.case(v)
            return when (name) {
                "left" -> Left(Kept.body(m["_0"]), Kept.num(m["t"]))
                "reached" -> Reached(Kept.body(m["_0"]), Kept.num(m["t"]))
                "passed" -> Passed(Kept.body(m["_0"]), Kept.num(m["t"]), Kept.num(m["miss"]))
                "turned" -> Turned(Kept.num(m["t"]))
                "planDone" -> PlanDone(Kept.num(m["t"]))
                "crashed" -> Crashed(Kept.body(m["_0"]), Kept.num(m["t"]), Kept.num(m["speed"]))
                "ringed" -> Ringed(Kept.orb(m["_0"]), Kept.str(m["band"]), Kept.num(m["t"]), Kept.num(m["radius"]), Kept.num(m["strikes"]), Kept.num(m["swept"]))
                "spent" -> Spent(Kept.orb(m["_0"]), Kept.str(m["band"]), Kept.num(m["t"]), Kept.num(m["speed"]))
                else -> throw Kept.Bad("no such event")
            }
        }
    }
}

/** The craft's running figures at one moment, to measure from. */
data class Mark(val t: Double, val own: Double, val flown: Double, val over: Body? = null) {
    fun kept(): Any = linkedMapOf("t" to t, "own" to own, "flown" to flown, "over" to over?.kept())
    companion object {
        fun fromKept(v: Any?): Mark {
            val m = Kept.obj(v)
            return Mark(Kept.num(m["t"]), Kept.num(m["own"]), Kept.num(m["flown"]), m["over"]?.let { Kept.body(it) })
        }
    }
}

data class Nearest(val body: Body, val height: Double)
internal data class Lead(val now: V, val then: V, val drift: V)
internal data class Stand(val point: V, val drift: V)

/**
 * The flight. Its fields change as it flies; `copy()` takes it whole as it stands (the Swift is a value, so wherever
 * the Swift keeps a flight to compare or to fly ahead, this port copies).
 */
class Flight private constructor(
    var craft: Craft,
    var plan: Plan,
    /** The leg being flown; past the last, the plan is done. */
    var leg: Int,
    /** When the leg being flown began, and the nearest the craft has come to its body's surface on it, km. */
    internal var legBegan: Double,
    internal var nearest: Double,
    /** The body the craft is still climbing away from, if any. */
    internal var leaving: Body?,
    var status: Status,
    log: List<Event>,
    /** The craft's figures when the plan it is flying was filed, and the body it was holding over then, if any: what a trip is measured from. */
    var filed: Mark,
    /** The same figures at the last arrival, if there has been one. */
    var landed: Mark?,
    /** The part of the craft's own areal density swept up in rings so far, 0 upward. At one the craft is spent. */
    var worn: Double,
) {
    val log: MutableList<Event> = ArrayList(log)

    fun copy(): Flight = Flight(craft.copy(), plan, leg, legBegan, nearest, leaving, status, log, filed, landed, worn)

    override fun equals(other: Any?): Boolean =
        other is Flight && craft == other.craft && plan == other.plan && leg == other.leg && legBegan == other.legBegan &&
            nearest == other.nearest && leaving == other.leaving && status == other.status && log == other.log &&
            filed == other.filed && landed == other.landed && worn == other.worn
    override fun hashCode(): Int = arrayOf(craft, plan, leg, status, log.size).contentHashCode()
    override fun toString(): String = "Flight(craft=$craft, plan=$plan, leg=$leg, status=$status, log=$log, filed=$filed, landed=$landed, worn=$worn)"

    fun kept(): Any = linkedMapOf(
        "craft" to linkedMapOf("t" to craft.t, "own" to craft.own, "at" to Kept.keep(craft.at), "nose" to Kept.keep(craft.nose),
            "up" to Kept.keep(craft.up), "speed" to craft.speed, "flown" to craft.flown),
        "plan" to plan.kept(), "leg" to leg, "legBegan" to legBegan, "nearest" to nearest, "leaving" to leaving?.kept(),
        "status" to status.kept(), "log" to log.map { it.kept() }, "filed" to filed.kept(), "landed" to landed?.kept(), "worn" to worn)

    /** The flight as text, to keep on the phone. */
    fun toJson(): String = Kept.write(kept())

    /** The craft as it is, with a new plan from its first leg. A crashed craft takes no plan. */
    fun file(p: Plan) {
        if (crashed) return
        plan = Plan(p.legs, max(0.01, min(1.0, p.cruise)))
        leg = 0; legBegan = craft.t; nearest = far
        val over: Body? = (status as? Status.Held)?.body
        filed = Mark(craft.t, craft.own, craft.flown, over)
    }

    /** The flight is over: it hit a body, or the rings wore it away. */
    val crashed: Boolean get() = status is Status.Crashed || status is Status.Spent

    /** Nothing more will happen on its own: crashed, or holding with the plan flown. */
    val settled: Boolean
        get() = when (status) {
            is Status.Crashed, is Status.Spent -> true
            is Status.Held -> leg >= plan.legs.size
            Status.Flying -> false
        }

    /** Height over a body's surface, km. */
    fun height(o: Body, sky: TransitSky): Double = (craft.at - Transit.place(o, craft.t, sky)).length - o.radius

    /** The body whose surface is nearest, and how far, km: an Orb, a moon or a charted asteroid. */
    fun nearestBody(sky: TransitSky): Nearest = closest(sky, Double.POSITIVE_INFINITY)

    /**
     * The same, looking no further than `cap` km for a moon or an asteroid. Every Orb is asked; a moon or an asteroid
     * is asked only if its surface could be nearer than the nearest Orb's and than the cap.
     */
    internal fun closest(sky: TransitSky, cap: Double): Nearest {
        var best = Nearest(Body.sun, Double.POSITIVE_INFINITY)
        for (o in Orb.entries) {
            val h = (craft.at - sky.place(o, craft.t)).length - o.radius
            if (h < best.height) best = Nearest(Body.OfOrb(o), h)
        }
        val range = min(best.height, cap)
        for (near in sky.moons(craft.at, craft.t, range + Moons.largest)) {
            val h = near.far - near.moon.radius
            if (h < best.height) best = Nearest(Body.OfMoon(near.moon), h)
        }
        for (near in sky.minors(craft.at, craft.t, range + Belt.largest)) {
            val h = near.far - near.minor.radius
            if (h < best.height) best = Nearest(Body.OfMinor(near.minor), h)
        }
        return best
    }

    /**
     * Works the flight forward to `t` (never back), a step at a time, stopping at the last whole step at or before
     * it, or as soon as the flight has settled. Returns what happened on the way.
     */
    fun advance(t: Double, sky: TransitSky): List<Event> {
        val from = log.size
        var guardrail = 0
        while (!crashed) {
            val dt = step(sky)
            if (craft.t + dt > t) break
            take(dt, sky)
            guardrail += 1
            if (guardrail > 50_000_000) break
        }
        return ArrayList(log.subList(from, log.size))
    }

    /** The length of the next step, seconds: from the flight alone, never from the clock on the wall. */
    internal fun step(sky: TransitSky): Double {
        when (status) {
            is Status.Crashed, is Status.Spent -> return Double.POSITIVE_INFINITY
            is Status.Held -> if (leg >= plan.legs.size) return 60.0
            Status.Flying -> {}
        }
        val v = max(craft.speed, 1.0)
        val h = max(0.0, closest(sky, 60 * v).height)
        var dt = max(0.02, min(10.0, h / v / 6))
        togo(sky)?.let { d ->
            dt = min(dt, max(0.02, d / max(craft.speed, 1.0) / 6))
            if (d < 4 * Envelope.stop(Transit.topSpeed)) dt = min(dt, 0.5)
        }
        if (current is Leg.Steer) dt = min(dt, 2.0)
        if (craft.speed < Transit.topSpeed * plan.cruise - 1) dt = min(dt, 0.5)   // still spooling
        return dt
    }

    internal val current: Leg? get() = if (leg < plan.legs.size) plan.legs[leg] else null

    /** km still to fly to the point a `to` leg stops at, if that is the leg. */
    internal fun togo(sky: TransitSky): Double? {
        val c = current as? Leg.To ?: return null
        return (stand(c.body, c.hold, sky).point - craft.at).length
    }

    /**
     * Where a body will be when the craft gets there, by its place and drift now: two rounds. A moon goes round its
     * planet too fast for a straight line to serve, so its planet is led by its drift and the moon is put where it
     * will be around it. `stops` adds the time the stop takes.
     */
    internal fun lead(o: Body, stops: Boolean, sky: TransitSky): Lead {
        val p = Transit.place(o, craft.t, sky); val u = Transit.drift(o, craft.t, sky)
        val v = max(Transit.topSpeed * plan.cruise, 1.0)
        var q = p
        if (o is Body.OfMoon) {
            val m = o.moon
            val pp = sky.place(m.parent, craft.t); val pu = sky.drift(m.parent, craft.t)
            for (n in 0 until 3) {
                val eta = Figures.toGo((q - craft.at).length, v, stops)
                q = pp + pu * eta + sky.offset(m, craft.t + eta)
            }
        } else {
            for (n in 0 until 2) q = p + u * ((q - craft.at).length / v)
        }
        return Lead(p, q, u)
    }

    /** The point a `to` leg stops at: on the craft's side of where the body will be, `hold` above its surface. */
    internal fun stand(o: Body, hold: Double, sky: TransitSky): Stand {
        val l = lead(o, true, sky)
        val r = o.radius + Plan.hold(o, hold)
        return Stand(l.then + (craft.at - l.then).unit() * r, l.drift)
    }

    /**
     * `want`, or the line that just clears a sphere if `want` would go through it: the sphere `to` from the craft,
     * `radius` across its middle, with a margin of `berth` (or half the craft's height over it if that is less). The
     * line is the one touching the sphere on the side `want` already leans to. With `short`, the craft is flying to
     * a point that far off, and a point nearer than the sphere is left alone.
     */
    internal fun around(want: V, to: V, radius: Double, berth: Double, short: Double?): V {
        val far = to.length; val height = far - radius
        val r = radius + min(berth, max(0.0, height) / 2)
        val line = to.unit(-craft.nose); val cone = if (far > r) asin(r / far) else Math.PI / 2
        if (!(want.angle(line) < cone)) return want
        if (short != null && short * short <= far * far - r * r) return want
        var side = want - line * want.dot(line)
        if (side.length < 1e-6) side = Transit.north - line * Transit.north.dot(line)
        if (side.length < 1e-6) side = V(1.0, 0.0, 0.0) - line * line.x
        return (line * cos(cone) + side.unit() * sin(cone)).unit()
    }

    /** One step of `dt` seconds. */
    internal fun take(dt: Double, sky: TransitSky) {
        (status as? Status.Held)?.let { held ->
            val o = held.body
            if (leg < plan.legs.size) {
                status = Status.Flying; leaving = o; legBegan = craft.t; nearest = far
                log.add(Event.Left(o, craft.t))
            } else {
                val before = craft.at
                craft.t += dt; craft.own += dt
                craft.at = Transit.place(o, craft.t, sky) + held.offset
                craft.speed = 0.0
                settle(before, craft.t - dt, dt, o, sky)
                return
            }
        }

        var want = craft.nose; var speed = craft.speed
        val cruise = Transit.topSpeed * plan.cruise
        var target: Body? = null
        var reach: Double? = null
        when (val c = current) {
            is Leg.To -> {
                val o = c.body
                val s = stand(o, c.hold, sky)
                val d = (s.point - craft.at).length
                target = o; reach = d
                nearest = min(nearest, height(o, sky))
                val closing = min(cruise, sqrt(2 * 0.8 * Envelope.thrust * d))
                val near = d < 2 * Envelope.stop(cruise)
                val w = (s.point - craft.at).unit(craft.nose) * max(closing, 0.5) + (if (near) s.drift else V.zero)
                want = w.unit(craft.nose); speed = min(cruise, w.length)
                if (craft.nose.angle(want) > 5 * Math.PI / 180) speed = min(speed, max(50.0, sqrt(Envelope.pull * d / 2)))
                if (d <= max(1.0, craft.speed * dt) && craft.speed <= 400) {
                    val p = Transit.place(o, craft.t, sky)
                    val offset = (craft.at - p).unit() * (o.radius + Plan.hold(o, c.hold))
                    craft.at = p + offset; craft.speed = 0.0
                    status = Status.Held(o, offset); leaving = null
                    log.add(Event.Reached(o, craft.t))
                    landed = Mark(craft.t, craft.own, craft.flown, o)
                    next()
                    return
                }
            }
            is Leg.Past -> {
                val o = c.body
                target = o
                val l = lead(o, false, sky)
                val line = (l.then - craft.at).unit(craft.nose)
                var side = Transit.north - line * Transit.north.dot(line)
                if (side.length < 1e-6) side = V(1.0, 0.0, 0.0) - line * line.x
                if (o is Body.OfMoon) {
                    val out = l.now - sky.place(o.moon.parent, craft.t)
                    val across = out - line * out.dot(line)
                    if (across.length > 0.05 * out.length) side = across
                }
                val r = o.radius + max(Plan.floor, c.miss); val far = (l.then - craft.at).length
                val off = if (far > r) asin(r / far) else 0.0
                val tangent = if (far > r) line * cos(off) + side.unit() * sin(off) else craft.nose
                val h = height(o, sky)
                nearest = min(nearest, h)
                val behind = (l.now - craft.at).dot(craft.nose) < 0
                if (behind && nearest < Flight.far / 2 && (l.now - craft.at).length < 50 * (o.radius + c.miss) + Envelope.stop(cruise)) {
                    log.add(Event.Passed(o, craft.t, nearest)); next()
                    target = null
                } else {
                    want = tangent
                }
                speed = cruise
            }
            is Leg.Steer -> {
                want = V.heading(c.lon, c.lat); speed = cruise
                if (craft.t - legBegan >= c.seconds) { log.add(Event.Turned(craft.t)); next() }
            }
            null -> speed = craft.speed   // nobody is steering
        }

        val round = ArrayList<Orb>()
        leaving?.let { o ->
            val to = Transit.place(o, craft.t, sky) - craft.at
            var clear = to.length - o.radius > 50 * o.radius
            if (!clear) want = around(want, to, o.radius, o.radius / 4, null)
            o.planet?.let { planet ->
                val height = (sky.place(planet, craft.t) - craft.at).length - planet.radius
                if (height <= max(50 * planet.radius, 1.5 * Moons.reach(planet))) { clear = false; round.add(planet) }
            }
            if (clear) leaving = null
        }
        target?.planet?.let { planet -> if (!round.contains(planet)) round.add(planet) }
        for (planet in round) {
            want = around(want, sky.place(planet, craft.t) - craft.at, planet.radius, Rings.berth[planet.ordinal], reach)
        }

        if (craft.speed < 500 && craft.nose.angle(want) > 20 * Math.PI / 180) speed = 0.0

        val before = craft.at; val t0 = craft.t
        craft.nose = craft.nose.turnedToward(want, Envelope.rate(craft.speed) * dt)
        craft.square()
        craft.run(speed, dt)
        settle(before, t0, dt, null, sky)
    }

    internal fun next() {
        leg += 1; legBegan = craft.t; nearest = far
        if (leg >= plan.legs.size && status == Status.Flying) log.add(Event.PlanDone(craft.t))
    }

    /**
     * What the step just taken met, from `a` to where the craft now is. A body entered ends the flight at the moment
     * and place of entry. A ring gone through before that is logged and adds to `worn`, and ends the flight there if
     * `worn` reaches one. Each ring plane is taken with its planet, so the crossing's place and slant are the
     * craft's own against the rings.
     */
    internal fun settle(a: V, t0: Double, dt: Double, except: Body?, sky: TransitSky) {
        val b = craft.at; val speed = craft.speed
        val hit = Transit.struck(a, b, t0, dt, except, sky)
        val path = (b - a).length
        val crossings = ArrayList<Pair<Orb, Rings.Crossing>>()
        for ((rings, outer) in Rings.felt) {
            val planet = rings.planet; val p0 = sky.place(planet, t0)
            if ((a - p0).length > outer + path + 40 * dt) continue
            val p1 = sky.place(planet, t0 + dt)
            val x = rings.crossing(a - p0, b - p1, V.zero) ?: continue
            if (x.band.faint || !(x.part <= (hit?.f ?: 1.0))) continue
            crossings.add(planet to x)
        }
        crossings.sortBy { it.second.part }
        for ((planet, x) in crossings) {
            val t = t0 + dt * x.part; val swept = x.swept()
            worn += swept
            log.add(Event.Ringed(planet, x.band.key, t, x.radius, x.strikes(Wreck.pebble, Wreck.craftFace), swept))
            if (worn >= 1) {
                craft.at = a + (b - a) * x.part
                craft.t = t
                craft.speed = 0.0
                status = Status.Spent(planet, x.band.key)
                log.add(Event.Spent(planet, x.band.key, t, speed))
                return
            }
        }
        val h = hit ?: return
        craft.at = a + (b - a) * h.f
        craft.t = t0 + dt * h.f
        craft.speed = 0.0
        status = Status.Crashed(h.body)
        log.add(Event.Crashed(h.body, craft.t, speed))
    }

    /**
     * One step by hand (a frame): the controls move the craft as Craft.fly does, and the flight keeps its books. A
     * craft holding over a body can look around, and leaves when the throttle comes up. A craft brought to rest
     * within twenty radii of a body takes up a hold there, keeping pace with it. The plan waits: `advance` flies it
     * again from wherever the hand leaves the craft.
     */
    fun fly(c: Controls, dt: Double, sky: TransitSky) {
        if (crashed || !(dt > 0)) return
        (status as? Status.Held)?.let { held ->
            if (c.throttle <= 0) {
                craft.speed = 0.0
                craft.fly(c.copy(throttle = 0.0), dt)
                craft.at = Transit.place(held.body, craft.t, sky) + held.offset
                return
            }
            status = Status.Flying; leaving = null
            log.add(Event.Left(held.body, craft.t))
        }
        val before = craft.at; val t0 = craft.t
        craft.fly(c, dt)
        settle(before, t0, dt, null, sky)
        if (!crashed && c.throttle <= 0 && craft.speed == 0.0) {
            val near = nearestBody(sky)
            if (near.height <= max(holdsWithin * near.body.radius, holdsNear)) {
                status = Status.Held(near.body, craft.at - Transit.place(near.body, craft.t, sky))
                landed = Mark(craft.t, craft.own, craft.flown, near.body)
                log.add(Event.Reached(near.body, craft.t))
            }
        }
    }

    /**
     * Takes the craft as it is at `now` (carried on from its last step, as the picture carries it), so a hand can
     * take over mid-step with no jump.
     */
    fun catchUp(now: Double, sky: TransitSky) {
        if (crashed || !(now > craft.t)) return
        val dt = min(10.0, now - craft.t)
        when (val s = status) {
            is Status.Crashed, is Status.Spent -> {}
            is Status.Held -> { craft.t += dt; craft.own += dt; craft.at = Transit.place(s.body, craft.t, sky) + s.offset }
            Status.Flying -> {
                val before = craft.at; val t0 = craft.t
                craft.run(craft.speed, dt)
                settle(before, t0, dt, null, sky)
            }
        }
    }

    /**
     * What will happen from here if nothing changes, as far as `horizon` seconds on: the events to come, the last of
     * them a crash or an end in the rings if there is to be one. The flight itself is left as it is.
     */
    fun fate(horizon: Double, sky: TransitSky): List<Event> = copy().advance(craft.t + horizon, sky)

    companion object {
        /** "Not yet near": further than anything is, and a figure JSON can keep. */
        internal const val far = 1e300

        /** How near a body (in its radii above the surface) a craft stopped by hand takes up a hold over it; and the least that is, km. */
        const val holdsWithin = 20.0
        const val holdsNear = 2_000.0

        /** A craft holding over a body with no plan: where every flight starts. */
        fun over(o: Body, hold: Double, t: Double, sky: TransitSky): Flight {
            val p = Transit.place(o, t, sky)
            val out = if (o == Body.sun) V(1.0, 0.0, 0.0) else p.unit()
            val offset = out * (o.radius + max(Plan.floor, hold))
            return Flight(Craft(t, p + offset, out), Plan(emptyList()), 0, t, far, null, Status.Held(o, offset), emptyList(),
                Mark(t, 0.0, 0.0, o), null, 0.0)
        }

        fun fromKept(v: Any?): Flight {
            val m = Kept.obj(v); val c = Kept.obj(m["craft"])
            val craft = exactly(Kept.num(c["t"]), Kept.num(c["own"]), Kept.v(c["at"]), Kept.v(c["nose"]), Kept.v(c["up"]), Kept.num(c["speed"]), Kept.num(c["flown"]))
            return Flight(craft, Plan.fromKept(m["plan"]), Kept.whole(m["leg"]), Kept.num(m["legBegan"]), Kept.num(m["nearest"]),
                m["leaving"]?.let { Kept.body(it) }, Status.fromKept(m["status"]), Kept.list(m["log"]).map { Event.fromKept(it) },
                Mark.fromKept(m["filed"]), m["landed"]?.let { Mark.fromKept(it) }, m["worn"]?.let { Kept.num(it) } ?: 0.0)
        }

        /** A flight read back from its text. Throws Kept.Bad when the text is not a flight. */
        fun fromJson(text: String): Flight = fromKept(Kept.read(text))
    }
}
