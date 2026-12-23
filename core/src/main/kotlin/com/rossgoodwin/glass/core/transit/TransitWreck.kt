package com.rossgoodwin.glass.core.transit

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The crash report: when the craft goes into a body, how many of the body's layers it got through before it ended,
 * in real figures. TransitWreckTable.kt holds each body from the outside in; this file holds the model, the report's
 * figures, and its words. From TransitWreck.swift.
 *
 * The model is Newton's impact depth: a fast body ploughing into a medium is spent about when it has swept up its
 * own mass, which is when the column of the medium it has gone through (kg on each square meter of its path) equals
 * its own areal density. To first order that does not go by speed. "Ended" means where its matter is taken to stop.
 *
 * The path is the straight line along the craft's nose at the crash, followed from the top of the body's table
 * through a round body. The column along it is summed layer by layer: gas from the table's pressures (the column
 * above a pressure P is P / g), the rest from its densities. The speed is taken as constant, so the times are the
 * distances over the entry speed.
 *
 * Below hypervelocity the model overstates the damage, and a path that only skims a body can leave it with column
 * unspent. Both are flagged (`rough`) and never printed as if they were sound.
 */
data class Wreck(
    val body: Body,
    /** The level the depths are measured from. */
    val level: Level,
    /** km/s at entry, and the same as a part of the speed of light. */
    val speed: Double,
    val beta: Double,
    /** Degrees between the craft's nose and straight down, at the body's level: 0 to 90. */
    val angle: Double,
    /** The layers entered, outermost first. The last is the one it ended in. */
    val entered: List<Passage>,
    /** km below the level where it ended (negative above it). */
    val depth: Double,
    /** The pressure where it ended, Pa, where the table gives pressures (gas). */
    val pressure: Double?,
    /** Layers passed through whole, and layers below the one it ended in. */
    val passed: Int,
    val remained: Int,
    /** The part of the way from the level to the center, 0 to 1 (0 if it ended above the level). */
    val toCenter: Double,
    /** km along the slant from the top of the table to the end, and the seconds that took. */
    val slant: Double,
    val seconds: Double,
    /** Joules each kilogram of the craft arrived with: (gamma - 1) c^2. */
    val energy: Double,
    /** It got to the body's surface (rock, ice or water) before it ended. */
    val reachedSurface: Boolean,
    val rough: Rough?,
    /** The areal density the craft was given, kg/m^2. */
    val areal: Double,
    /** The part of that already swept up in rings before the craft got here: 0 for a craft that went through no ring. */
    val worn: Double,
) {
    /** Why the figures are rough, when they are. */
    enum class Rough {
        /** Slower than `hypervelocity`. */
        SLOW,
        /** The path reached its deepest point with column unspent: the report ends there. */
        GRAZING;

        val key: String = name.lowercase()
        companion object { fun of(key: String): Rough? = entries.firstOrNull { it.key == key } }
    }

    /** The level a body's depths are measured from. */
    enum class Level {
        /** Where the pressure is one bar: the giants have no surface. */
        BAR,
        SURFACE,
        /** The Earth over water. */
        SEA,
        /** Where the Sun turns opaque. */
        PHOTOSPHERE;

        val key: String = name.lowercase()
        companion object { fun of(key: String): Level? = entries.firstOrNull { it.key == key } }
    }

    /** A layer the craft entered. */
    data class Passage(
        /** The layer's stable name (`Words.layers`). */
        val key: String,
        /** Where the layer begins, km below the body's level (negative above it). */
        val began: Double,
        /** km flown in it along the slant, and the seconds that took at the entry speed. */
        val slant: Double,
        val seconds: Double,
    ) {
        fun kept(): Any = linkedMapOf("key" to key, "began" to began, "slant" to slant, "seconds" to seconds)
        companion object {
            fun fromKept(v: Any?): Passage {
                val m = Kept.obj(v)
                return Passage(Kept.str(m["key"]), Kept.num(m["began"]), Kept.num(m["slant"]), Kept.num(m["seconds"]))
            }
        }
    }

    /** One piece of a layer. */
    data class Row(
        /** The layer's stable name: `Words.layers` holds what a user reads for it. */
        val key: String,
        /** Where it begins, km below the body's level (negative above it). It ends where the next row begins, and the last row ends at the center. */
        val top: Double,
        val fill: Fill,
        /** The figures are a mainstream choice from a range, or uncertain. */
        val approximate: Boolean,
        /** Real, and too thin to matter to anything: the row is here because it exists. */
        val trace: Boolean,
    ) {
        sealed class Fill {
            /** Pressure at the top and at the bottom, Pa. */
            data class Gas(val top: Double, val bottom: Double) : Fill()
            /** Density at the top and at the bottom, kg/m^3. */
            data class Dense(val top: Double, val bottom: Double) : Fill()
        }
    }

    /** A layer as a reader counts it: its key and the depth where it begins, km. */
    data class Layer(val key: String, val top: Double)

    /** A body from the outside in. `layers` and `columnAboveLevel` are in TransitWreckTable.kt. */
    data class Profile(
        val body: Body,
        val level: Level,
        /** Gravity at the level, m/s^2: what turns a pressure into a column of gas. */
        val gravity: Double,
        /** The pressure scale height at the level, km, where there is gas there. A figure of record: the model reads the rows' pressures. */
        val scaleHeight: Double?,
        /** Whether depth 0 is a surface a craft can strike (rock, ice or water). */
        val hasSurface: Boolean,
        val rows: List<Row>,
    )

    /** The layer it ended in. */
    val ended: String get() = entered.lastOrNull()?.key ?: ""
    /** The same energy as megatons of TNT for each kilogram. */
    val megatons: Double get() = energy / megaton

    /** How the report is kept: the same record the iOS app writes. */
    fun kept(): Any = linkedMapOf(
        "body" to body.kept(), "level" to level.key, "speed" to speed, "beta" to beta, "angle" to angle,
        "entered" to entered.map { it.kept() }, "depth" to depth, "pressure" to pressure, "passed" to passed,
        "remained" to remained, "toCenter" to toCenter, "slant" to slant, "seconds" to seconds, "energy" to energy,
        "reachedSurface" to reachedSurface, "rough" to rough?.key, "areal" to areal, "worn" to worn)

    fun toJson(): String = Kept.write(kept())

    /** The recorder's read-back: a short list of plain sentences, every figure the model's own. */
    fun lines(words: Words = Words.draft): List<String> {
        val name = words.name(body)
        val out = ArrayList<String>()
        if (worn > 0) out.add(Certificate.filled(words.worn, mapOf("percent" to significant(worn * 100, 2))))
        out.add(Certificate.filled(words.entry, mapOf("body" to name, "speed" to kmPerSecond(speed), "angle" to Certificate.fixed(angle, 0))))
        val whole = entered.dropLast(1).map { words.layer(it.key) }
        if (whole.isNotEmpty()) out.add(Certificate.filled(words.through, mapOf("layers" to Certificate.list(whole, words.and))))

        val far = length(depth, words)
        // a depth that rounds to nothing is "at" the level
        val template = if (abs(depth) < 5e-5) words.endAt else if (depth > 0) words.end else words.endAbove
        out.add(Certificate.filled(template, mapOf("depth" to far, "level" to (words.levels[level] ?: ""), "layer" to words.layer(ended))))
        if (pressure != null) out.add(Certificate.filled(words.pressure, mapOf("pressure" to significant(pressure / 1e5, 3))))
        if (depth > 0) out.add(Certificate.filled(words.fraction, mapOf("percent" to significant(toCenter * 100, 2))))
        // the times assume the entry speed held, which a slow craft's would not
        if (rough != Rough.SLOW) out.add(Certificate.filled(words.took, mapOf("time" to time(seconds))))
        out.add(words.passed(passed) + " " + words.left(remained))
        out.add(Certificate.filled(words.energy, mapOf("joules" to significant(energy, 4), "tnt" to tnt(energy, words))))
        out.add(words.model)
        when (rough) {
            Rough.SLOW -> out.add(Certificate.filled(words.slow, mapOf("limit" to Certificate.fixed(hypervelocity, 0))))
            Rough.GRAZING -> out.add(Certificate.filled(words.grazing, mapOf("body" to name)))
            null -> {}
        }
        return out
    }

    /** One line for the notification's body. */
    fun notice(words: Words = Words.draft): String =
        Certificate.filled(words.notice, mapOf("layer" to words.layer(ended), "body" to words.name(body), "count" to words.passed(passed)))

    /** The report for a craft the rings wore away: no layers, only the band it ended in and what the crossings cost. */
    data class Ringed(
        /** The planet whose rings they were, and the band the last crossing went through (Rings.Band.key). */
        val planet: Orb,
        val band: String,
        /** How far from the planet's middle the last crossing was, km. */
        val radius: Double,
        /** km/s at the last crossing, and the same as a part of the speed of light. */
        val speed: Double,
        val beta: Double,
        /** Pieces over a centimeter the craft's face met in the last crossing, on average. */
        val strikes: Double,
        /** The column the last crossing swept, kg on each square meter of the craft's face, and the same as a part of the craft's areal density. */
        val column: Double,
        val swept: Double,
        /** The part already swept in earlier crossings, and how many crossings there were in all. */
        val before: Double,
        val crossings: Int,
        /** Joules each kilogram of the craft arrived with. */
        val energy: Double,
    ) {
        /** The recorder's read-back for an end in the rings. */
        fun lines(words: Words = Words.draft): List<String> {
            val out = arrayListOf(Certificate.filled(words.ringEntry, mapOf("band" to words.band(band), "rings" to (words.rings[planet] ?: ""),
                "speed" to kmPerSecond(speed), "radius" to Certificate.fixed(radius, 0))))
            out.add(Certificate.filled(words.ringStrikes, mapOf("count" to significant(strikes, 2))))
            out.add(Certificate.filled(words.ringColumn, mapOf("column" to significant(column, 3), "limit" to significant(craftAreal, 3))))
            if (before > 0) out.add(Certificate.filled(words.ringBefore, mapOf("percent" to significant(min(before, 1.0) * 100, 2))))
            out.add(words.ringEnd)
            out.add(Certificate.filled(words.energy, mapOf("joules" to significant(energy, 4), "tnt" to tnt(energy, words))))
            out.add(words.model)
            return out
        }

        /** One line for the notification's body. */
        fun notice(words: Words = Words.draft): String =
            Certificate.filled(words.ringNotice, mapOf("band" to words.band(band), "rings" to (words.rings[planet] ?: "")))

        fun kept(): Any = linkedMapOf("planet" to planet.ordinal, "band" to band, "radius" to radius, "speed" to speed, "beta" to beta,
            "strikes" to strikes, "column" to column, "swept" to swept, "before" to before, "crossings" to crossings, "energy" to energy)

        fun toJson(): String = Kept.write(kept())

        companion object {
            /** The report for a flight that ended in the rings; null for one that did not. */
            fun of(flight: Flight): Ringed? {
                val st = flight.status as? Status.Spent ?: return null
                var last: Event.Ringed? = null
                var count = 0; var speed = 0.0
                for (e in flight.log) {
                    if (e is Event.Ringed) { last = e; count += 1 }
                    if (e is Event.Spent) speed = e.speed
                }
                val l = last ?: return null
                return Ringed(planet = st.rings, band = st.band, radius = l.radius, speed = speed, beta = speed / Transit.c,
                    strikes = l.strikes, column = l.swept * craftAreal, swept = l.swept, before = max(0.0, flight.worn - l.swept),
                    crossings = count, energy = kinetic(speed))
            }

            fun fromKept(v: Any?): Ringed {
                val m = Kept.obj(v)
                return Ringed(Kept.orb(m["planet"]), Kept.str(m["band"]), Kept.num(m["radius"]), Kept.num(m["speed"]), Kept.num(m["beta"]),
                    Kept.num(m["strikes"]), Kept.num(m["column"]), Kept.num(m["swept"]), Kept.num(m["before"]), Kept.whole(m["crossings"]),
                    Kept.num(m["energy"]))
            }

            fun fromJson(text: String): Ringed = fromKept(Kept.read(text))
        }
    }

    /**
     * Every word of the report. core holds no word a user reads: the app fills this from its strings, and the English
     * here is the iOS app's draft, kept so the tests have something to read. Text in braces is replaced by a figure:
     * {body} {speed} {angle} {layers} {layer} {depth} {level} {pressure} {time} {percent} {joules} {tnt} {count}
     * {limit}, and for the rings {band} {rings} {radius} {column}.
     */
    data class Words(
        /** Each body as a sentence takes it. */
        val bodies: Map<Orb, String> = Certificate.Words.draft.bodies,
        /** Each layer by its key in the table, as a sentence takes it. */
        val layers: Map<String, String> = mapOf(
            "corona" to "the corona", "transition" to "the transition region", "chromosphere" to "the chromosphere",
            "photosphere" to "the photosphere", "convection" to "the convection zone", "radiative" to "the radiative zone",
            "core" to "the core",
            "thermosphere" to "the thermosphere", "mesosphere" to "the mesosphere", "stratosphere" to "the stratosphere",
            "troposphere" to "the troposphere", "ocean" to "the ocean", "crust" to "the crust", "mantle" to "the mantle",
            "outerCore" to "the outer core", "innerCore" to "the inner core", "regolith" to "the regolith",
            "upper" to "the upper atmosphere", "middle" to "the middle atmosphere", "lower" to "the lower atmosphere",
            "upperHaze" to "the upper haze", "acid" to "the sulfuric acid clouds", "lowerHaze" to "the lower haze",
            "haze" to "the haze", "ammonia" to "the ammonia clouds", "hydrosulfide" to "the ammonium hydrosulfide clouds",
            "water" to "the water clouds", "methane" to "the methane clouds", "sulfide" to "the hydrogen sulfide clouds",
            "molecular" to "the molecular hydrogen", "metallic" to "the metallic hydrogen",
            "ices" to "the mantle of water, ammonia, and methane", "rock" to "the rocky core",
            "nitrogen" to "the nitrogen haze", "ice" to "the ice shell", "deepIce" to "the high-pressure ice",
        ),
        /** A planet's rings, and each band a craft can feel by its key (Rings.Band.key), as a sentence takes them. */
        val rings: Map<Orb, String> = mapOf(Orb.SATURN to "the rings of Saturn", Orb.URANUS to "the rings of Uranus"),
        val bands: Map<String, String> = mapOf(
            "saturn.c" to "the C ring", "saturn.b" to "the B ring", "saturn.cassini" to "the Cassini Division",
            "saturn.a.inner" to "the A ring", "saturn.encke" to "the Encke Gap", "saturn.a.outer" to "the A ring",
            "saturn.keeler" to "the Keeler Gap", "saturn.a.edge" to "the A ring", "saturn.f" to "the F ring",
            "uranus.6" to "ring 6", "uranus.5" to "ring 5", "uranus.4" to "ring 4", "uranus.alpha" to "the Alpha ring",
            "uranus.beta" to "the Beta ring", "uranus.eta" to "the Eta ring", "uranus.gamma" to "the Gamma ring",
            "uranus.delta" to "the Delta ring", "uranus.epsilon" to "the Epsilon ring",
        ),
        /** The level depths are measured from. */
        val levels: Map<Level, String> = mapOf(
            Level.BAR to "the one-bar level", Level.SURFACE to "the surface", Level.SEA to "sea level", Level.PHOTOSPHERE to "the photosphere",
        ),
        /** Counts as a sentence begins with them, from two; a count past the list is written in figures. */
        val numbers: List<String> = listOf("Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "Eleven", "Twelve"),
        val and: String = "and",
        val km: String = "km",
        val m: String = "m",

        val entry: String = "The craft entered {body} at {speed} km/s, {angle} degrees from vertical.",
        val through: String = "It passed through {layers}.",
        val end: String = "It ended {depth} below {level}, in {layer}.",
        val endAbove: String = "It ended {depth} above {level}, in {layer}.",
        val endAt: String = "It ended at {level}, in {layer}.",
        val pressure: String = "The pressure there was {pressure} bar.",
        val fraction: String = "That was {percent} percent of the way to the center.",
        val took: String = "Entry to end took {time} seconds.",
        val passedNone: String = "No layers passed.",
        val passedOne: String = "One layer passed.",
        val passedMany: String = "{count} layers passed.",
        val leftNone: String = "None remained.",
        val leftOne: String = "One remained.",
        val leftMany: String = "{count} remained.",
        val energy: String = "Each kilogram of the craft arrived with {joules} joules, the energy of {tnt} of TNT.",
        val megatons: String = "megatons",
        val kilotons: String = "kilotons",
        val tons: String = "tons",
        val kilograms: String = "kilograms",
        val model: String = "This is a model: the craft is taken to end once it has swept up its own mass.",
        val slow: String = "Below {limit} km/s the model overstates the damage, and this entry was slower.",
        val grazing: String = "The craft only grazed {body}, and the model is rough at so shallow an angle.",
        /** The notification's body: one line, under 110 characters with any body and layer. */
        val notice: String = "The craft entered {body} and ended in {layer}. {count}",
        /** Before the entry, when the rings had taken some of the craft already. */
        val worn: String = "The rings had already taken {percent} percent of what the craft could take.",
        // An end in the rings.
        val ringEntry: String = "The craft went through {band} of {rings} at {speed} km/s, {radius} km from the planet's center.",
        val ringStrikes: String = "Its face met about {count} pieces of ice larger than a centimeter.",
        val ringColumn: String = "That crossing put {column} kilograms of ring in front of each square meter of its face. The craft could take {limit}.",
        val ringBefore: String = "Earlier crossings had used {percent} percent of that.",
        val ringEnd: String = "It ended there, in the ring plane.",
        val ringNotice: String = "The craft ended in {band} of {rings}.",
    ) {
        fun layer(key: String): String = layers[key] ?: key
        fun band(key: String): String = bands[key] ?: key
        /** A body as a sentence takes it: an Orb's from `bodies`, a moon's or an asteroid's its own proper name. */
        fun name(b: Body): String = b.orb?.let { bodies[it] } ?: b.name ?: ""
        /** "Three layers passed.", with the count in words. */
        fun passed(n: Int): String = counted(n, passedNone, passedOne, passedMany)
        fun left(n: Int): String = counted(n, leftNone, leftOne, leftMany)
        internal fun counted(n: Int, none: String, one: String, many: String): String {
            if (n <= 0) return none
            if (n == 1) return one
            val word = if (n - 2 < numbers.size) numbers[n - 2] else n.toString()
            return Certificate.filled(many, mapOf("count" to word))
        }

        companion object {
            val draft = Words()
        }
    }

    companion object {
        /**
         * The craft's areal density, kg/m^2: a craft 100 m long, nose first, at a mean 500 kg/m^3. Nothing else in
         * the flight gives the craft a size, so this figure is the model's own.
         */
        const val craftAreal = 50_000.0
        /** The craft's face, square meters: what it shows to whatever it flies into. The model's own figure too. */
        const val craftFace = 100.0
        /** The smallest piece of a ring counted as a strike, radius in meters: a centimeter. */
        const val pebble = 0.01
        /** How many times its own areal density in swept column ends the craft. Newton's approximation: one. */
        const val sweepFactor = 1.0
        /** Below this speed, km/s, the model is flagged: the usual line for hypervelocity. */
        const val hypervelocity = 3.0
        /** Joules in a megaton of TNT, by definition. */
        const val megaton = 4.184e15
        /** Newton's G, m^3 / (kg s^2). */
        internal const val bigG = 6.674_30e-11
        /**
         * The density taken for a moon or an asteroid with no table of its own, kg/m^3: between the icy moons and the
         * stony asteroids and inner moons. One figure for all of them, so approximate for each.
         */
        const val typicalDensity = 2_000.0

        /** The kinetic energy of one kilogram at a speed in km/s, joules: (gamma - 1) c^2. */
        fun kinetic(speed: Double): Double {
            val b = min(abs(speed) / Transit.c, 0.999_999)
            val c = Transit.c * 1000
            // sqrt(1 - b^2) is too near one to subtract from at a few km/s: this form keeps its digits
            val root = sqrt(1 - b * b)
            return c * c * (b * b) / (root * (1 + root))
        }

        /**
         * A crash into a body at a speed (km/s) and an angle from straight down (degrees). `land` is the Earth's
         * alone: null or false is open ocean, which is most of it.
         */
        fun of(body: Body, speed: Double, degrees: Double, land: Boolean? = null, areal: Double = craftAreal,
               factor: Double = sweepFactor, worn: Double = 0.0): Wreck {
            val table = profile(body, land ?: false)
            val rows = table.rows; val R = body.radius
            val angle = max(0.0, min(90.0, if (degrees.isFinite()) degrees else 0.0))
            val v = if (speed.isFinite()) max(0.0, speed) else 0.0
            // the craft ends when the column it has swept, kg/m^2, reaches this
            val budget = max(1e-9, if (areal.isFinite()) areal else craftAreal) / max(1e-9, factor)
            // the line's nearest distance to the center; along it, u is the distance still to go to that nearest point
            val b = R * sin(angle * Math.PI / 180)

            // each layer entered, as [key, began, slant]
            val keys = ArrayList<String>(); val began = ArrayList<Double>(); val slants = ArrayList<Double>()
            // what the rings took comes off the budget before the first layer
            val before = if (worn.isFinite()) max(0.0, min(1.0, worn)) else 0.0
            var swept = before * budget; var slant = 0.0
            var depth = rows[0].top; var pressure: Double? = null
            var done = false; var grazed = false

            fun enter(r: Row, km: Double) {
                if (keys.lastOrNull() == r.key) slants[slants.size - 1] = slants[slants.size - 1] + km
                else { keys.add(r.key); began.add(r.top); slants.add(km) }
                slant += km
            }

            for ((i, r) in rows.withIndex()) {
                val bottom = if (i + 1 < rows.size) rows[i + 1].top else R
                val rt = R - r.top; val rb = R - bottom
                // the path turns back up before it gets to this row
                if (rt <= b) { grazed = true; break }
                val ut = sqrt(rt * rt - b * b)
                val cut = rb <= b
                val ub = if (cut) 0.0 else sqrt(rb * rb - b * b)

                // density at a depth in this row, kg/m^3, and the pressure there for gas
                val thick = bottom - r.top
                val rate: Double; val first: Double
                var p0: Double? = null
                when (val f = r.fill) {
                    is Row.Fill.Gas -> {
                        rate = ln(f.bottom / f.top) / thick                    // per km
                        first = f.top * rate / 1000 / table.gravity            // dP/dz over g
                        p0 = f.top
                    }
                    is Row.Fill.Dense -> {
                        rate = ln(f.bottom / f.top) / thick
                        first = f.top
                    }
                }
                fun density(u: Double): Double = first * exp(rate * (R - sqrt(b * b + u * u) - r.top))
                // the column between two points of the path in this row, kg/m^2 (Simpson's rule; km to m)
                fun column(lo: Double, hi: Double): Double {
                    if (!(hi > lo)) return 0.0
                    val n = 2 * min(10_000.0, max(32.0, ceil(abs(rate) * (hi - lo) * 4))).toInt()
                    val h = (hi - lo) / n.toDouble()
                    var s = density(lo) + density(hi)
                    for (k in 1 until n) s += density(lo + h * k.toDouble()) * (if (k % 2 == 1) 4 else 2)
                    return s * h / 3 * 1000
                }

                val whole = column(ub, ut)
                if (swept + whole >= budget) {
                    // it ends in this row: find where
                    var lo = ub; var hi = ut
                    for (n in 0 until 60) {
                        val mid = (lo + hi) / 2
                        if (swept + column(mid, ut) >= budget) lo = mid else hi = mid
                    }
                    val u = (lo + hi) / 2
                    enter(r, ut - u)
                    depth = R - sqrt(b * b + u * u)
                    if (p0 != null) pressure = p0 * exp(rate * (depth - r.top))
                    done = true
                    break
                }
                swept += whole
                enter(r, ut - ub)
                if (cut) {
                    depth = R - b
                    if (p0 != null) pressure = p0 * exp(rate * (depth - r.top))
                    grazed = true
                    break
                }
            }
            if (!done) {
                // the path's deepest point, with column unspent
                grazed = true
                depth = max(depth, R - b)
                if (keys.isEmpty()) { keys.add(rows[0].key); began.add(rows[0].top); slants.add(0.0) }
            }
            val entered = keys.indices.map { Passage(keys[it], began[it], slants[it], if (v > 0) slants[it] / v else 0.0) }

            return Wreck(
                body = body, level = table.level, speed = v, beta = v / Transit.c, angle = angle, entered = entered,
                depth = depth, pressure = pressure, passed = entered.size - 1, remained = table.layers.size - entered.size,
                toCenter = max(0.0, min(1.0, depth / R)), slant = slant, seconds = if (v > 0) slant / v else 0.0,
                energy = kinetic(v),
                // a hair of slack: a path that ends on the level itself has reached it
                reachedSurface = table.hasSurface && depth >= -1e-9,
                rough = if (v < hypervelocity) Rough.SLOW else if (grazed) Rough.GRAZING else null,
                areal = areal, worn = before)
        }

        /**
         * The report for a flight that has crashed; null for one that has not. The speed is the one the flight logged
         * at the crash, and the angle is between the craft's nose and the line to the body's middle from where it
         * went in. (The body's own motion is left out of the angle: at the craft's speeds it is under a tenth of a
         * degree.)
         */
        fun of(flight: Flight, sky: TransitSky, land: Boolean? = null): Wreck? {
            val body = (flight.status as? Status.Crashed)?.body ?: return null
            var speed = 0.0
            for (e in flight.log) if (e is Event.Crashed && e.body == body) speed = e.speed
            val down = Transit.place(body, flight.craft.t, sky) - flight.craft.at
            val angle = if (down.length > 1e-9) flight.craft.nose.angle(down) * 180 / Math.PI else 0.0
            return of(body, speed, angle, land, worn = flight.worn)
        }

        fun fromKept(v: Any?): Wreck {
            val m = Kept.obj(v)
            return Wreck(
                body = Kept.body(m["body"]), level = Level.of(Kept.str(m["level"])) ?: throw Kept.Bad("no such level"),
                speed = Kept.num(m["speed"]), beta = Kept.num(m["beta"]), angle = Kept.num(m["angle"]),
                entered = Kept.list(m["entered"]).map { Passage.fromKept(it) }, depth = Kept.num(m["depth"]),
                pressure = m["pressure"]?.let { Kept.num(it) }, passed = Kept.whole(m["passed"]), remained = Kept.whole(m["remained"]),
                toCenter = Kept.num(m["toCenter"]), slant = Kept.num(m["slant"]), seconds = Kept.num(m["seconds"]),
                energy = Kept.num(m["energy"]), reachedSurface = Kept.flag(m["reachedSurface"]),
                rough = m["rough"]?.let { Rough.of(Kept.str(it)) ?: throw Kept.Bad("no such flag") },
                areal = Kept.num(m["areal"]), worn = Kept.num(m["worn"]))
        }

        /** A report read back from its text. Throws Kept.Bad when the text is not one. */
        fun fromJson(text: String): Wreck = fromKept(Kept.read(text))

        // The figures as text.

        /**
         * A positive figure to so many significant digits, grouped by commas: 59,958.49 to three is "60,000", 0.00231
         * to two is "0.0023". Nothing and less than nothing are "0".
         */
        fun significant(x: Double, digits: Int): String {
            if (!(x.isFinite() && x > 0 && digits > 0)) return "0"
            val lead = floor(log10(x)).toInt()
            val places = digits - 1 - lead
            if (places > 0) return Certificate.fixed(x, min(places, 15))
            val unit = Math.pow(10.0, (-places).toDouble())
            return Certificate.fixed(roundAway(x / unit) * unit, 0)
        }

        /** A length in km as a reader takes it: whole km from ten up, a tenth of a km from one, meters below that. */
        fun length(km: Double, words: Words = Words.draft): String {
            val a = abs(km)
            if (a >= 10) return Certificate.fixed(a, 0) + " " + words.km
            if (a >= 0.9995) return Certificate.fixed(a, 1) + " " + words.km
            val m = a * 1000
            return Certificate.fixed(m, if (m >= 9.95) 0 else 1) + " " + words.m
        }

        /** Seconds: two decimal places from one second up, two significant digits below. */
        fun time(seconds: Double): String = if (seconds >= 0.995) Certificate.fixed(seconds, 2) else significant(seconds, 2)

        /** A speed in km/s: whole from a hundred up, one decimal place below. */
        fun kmPerSecond(kmPerSecond: Double): String = Certificate.fixed(kmPerSecond, if (kmPerSecond >= 99.95) 0 else 1)

        /** An energy as a weight of TNT, to two significant digits, in the largest unit that keeps it at one or more. */
        fun tnt(joules: Double, words: Words = Words.draft): String {
            val tons = joules / (megaton / 1e6)
            if (tons >= 1e6) return significant(tons / 1e6, 2) + " " + words.megatons
            if (tons >= 1e3) return significant(tons / 1e3, 2) + " " + words.kilotons
            if (tons >= 1) return significant(tons, 2) + " " + words.tons
            return significant(tons * 1000, 2) + " " + words.kilograms
        }
    }
}
