package com.rossgoodwin.glass.core.tuning

import com.rossgoodwin.glass.core.instruments.Json
import java.math.BigDecimal
import java.math.MathContext
import java.time.Instant
import java.time.temporal.ChronoUnit

/*
 * The tuning panel's values. The Beta builds carry switches that aren't meant for the final version, set on a real
 * phone and sent back as a file, so the choices made there can become the defaults. Each switch is a guess the build
 * was made on and that waits on the hardware checklist; its default is that guess, so a build that never opens the
 * panel (the production one) runs exactly as before.
 *
 * Only the app's Beta and Debug builds can change these (the panel is compiled into those two alone, which a test
 * holds). Here they are only a table with defaults, read where the guesses used to be constants.
 *
 * A Tuning never changes once made: `with` gives a new one. The one in use is `Tuning.now`.
 */
class Tuning private constructor(
    /** What's set, by key; a key missing is its switch's default. */
    val values: Map<String, Double>,
) {
    constructor() : this(emptyMap())

    /** One switch: its key in the file, where it sits on the panel, its label, and what it can be. */
    data class Knob(
        val key: String,
        val section: String,
        val label: String,
        /** The checklist's line it answers, short. */
        val hint: String,
        val kind: Kind,
        val initial: Double,
    )

    sealed interface Kind {
        /** A slider from `min` to `max` in steps of `step`, shown with `unit`. */
        data class Range(val min: Double, val max: Double, val step: Double, val unit: String) : Kind
        data object Toggle : Kind
        /** One of a few, stored as the index. */
        data class Choice(val names: List<String>) : Kind
    }

    /** A switch's value: what's set, or its default; 0 for a key that is no switch. */
    operator fun get(key: String): Double = values[key] ?: byKey[key]?.initial ?: 0.0

    /** These values with one switch set: held to its range, and forgotten when it is its default. A key that is no
     *  switch changes nothing. */
    fun with(key: String, value: Double): Tuning {
        val k = byKey[key] ?: return this
        val v = clamp(value, k)
        val m = HashMap(values)
        if (v == k.initial) m.remove(key) else m[key] = v
        return Tuning(m)
    }

    /** The keys set away from their defaults, in the panel's order. */
    val changed: List<String> get() = knobs.map { it.key }.filter { values.containsKey(it) }

    override fun equals(other: Any?): Boolean = other is Tuning && other.values == values
    override fun hashCode(): Int = values.hashCode()
    override fun toString(): String = "Tuning($values)"

    // ---------------------------------------------------------------- the file

    /** The file the panel sends: every value (changed or not), which were changed, and the phone it was set on.
     *  `about`: the phone, Android and the build, as the app reads them. Keys sorted, two spaces a level. */
    fun file(about: Map<String, String>, whenMs: Long = System.currentTimeMillis()): String {
        val b = StringBuilder("{\n")
        b.append("  \"about\" : {")
        about.keys.sorted().forEachIndexed { i, k -> b.append(if (i == 0) "\n" else ",\n").append("    ").append(quote(k)).append(" : ").append(quote(about.getValue(k))) }
        b.append(if (about.isEmpty()) "},\n" else "\n  },\n")
        val ch = changed
        b.append("  \"changed\" : [")
        ch.forEachIndexed { i, k -> b.append(if (i == 0) "\n" else ",\n").append("    ").append(quote(k)) }
        b.append(if (ch.isEmpty()) "],\n" else "\n  ],\n")
        b.append("  \"glassTuning\" : 1,\n")
        b.append("  \"values\" : {")
        knobs.map { it.key }.sorted().forEachIndexed { i, k -> b.append(if (i == 0) "\n" else ",\n").append("    ").append(quote(k)).append(" : ").append(number(this[k])) }
        b.append("\n  },\n")
        b.append("  \"when\" : ").append(quote(Instant.ofEpochMilli(whenMs).truncatedTo(ChronoUnit.SECONDS).toString())).append("\n}")
        return b.toString()
    }

    /** The short form for a QR code: only what changed, and the phone. */
    fun short(about: Map<String, String>): String {
        val v = changed.joinToString(";") { "$it=${number(this[it])}" }
        val a = about.keys.sorted().joinToString(";") { "$it=${about.getValue(it)}" }
        return "glass-tuning 1|$a|$v"
    }

    /** The values alone, for keeping them across launches in a Beta (the panel's own). */
    val kept: String get() = values.keys.sorted().joinToString(",", "{", "}") { quote(it) + ":" + number(values.getValue(it)) }

    // ---------------------------------------------------------------- what the glass reads

    val landscapeSwap: Boolean get() = this["compass.landscapeSwap"] == 1.0
    val trueNorth: Boolean get() = this["compass.trueNorth"] == 1.0

    companion object {
        private fun range(min: Double, max: Double, step: Double, unit: String) = Kind.Range(min, max, step, unit)

        /** Every switch, in the panel's order. */
        val knobs: List<Knob> = listOf(
            // the compass (the app's Motion and the sky's Glass)
            Knob("compass.landscapeSwap", "Compass", "Swap the two landscapes",
                "Horizon off by 180 degrees in one landscape only", Kind.Toggle, 0.0),
            Knob("compass.trueNorth", "Compass", "True north (declination)",
                "Off to compare against magnetic", Kind.Toggle, 1.0),
            Knob("compass.headingSmooth", "Compass", "Heading smoothing",
                "The card's follow: lower snaps, higher glides", range(0.0, 1.0, 0.01, "s"), 0.15),
            Knob("compass.headingWobble", "Compass", "Heading wobble ignored",
                "Jitter at rest against lag", range(0.0, 5.0, 0.1, "°"), 1.5),
            Knob("compass.leanSmooth", "Compass", "Lean smoothing",
                "The glass's tilt follow", range(0.0, 1.0, 0.01, "s"), 0.15),
            // the tent (fold's Tent)
            Knob("tent.faceDown", "Tent", "Facing down",
                "Share of gravity into the screen for a tent", range(0.0, 0.9, 0.01, "g"), 0.25),
            Knob("tent.still", "Tent", "Still below",
                "Movement a standing tent shows", range(0.1, 3.0, 0.05, "m/s²"), 0.6),
            Knob("tent.hold", "Tent", "Hold",
                "How long it stands before Brightly", range(0.5, 8.0, 0.25, "s"), 3.0),
            // Listen: the hypercube and its ear (listen's Hyper and Hear, the app's Visualizer)
            Knob("listen.sensitivity", "Listen", "Sensitivity",
                "A song across the room moves it, not pinned; a quiet room stays still", range(0.0, 1.0, 0.01, ""), 0.5),
            Knob("listen.pace", "Listen", "Pace",
                "How fast loud music draws the graph", range(0.5, 4.0, 0.05, ""), 1.65),
            Knob("listen.back", "Listen", "Way back",
                "Undrawing speed against drawing", range(1.0, 16.0, 0.5, "×"), 8.0),
            Knob("listen.holdMax", "Listen", "Longest stand",
                "The whole cube's longest pause", range(1.0, 16.0, 0.5, "s"), 8.0),
            Knob("listen.weight", "Listen", "Line weight",
                "The graph's lines on a phone", range(0.5, 3.0, 0.05, "×"), 1.5),
            Knob("listen.veil", "Listen", "Behind the glass",
                "How much the spheres dim the lines behind them", range(0.0, 1.4, 0.05, "×"), 1.0),
            Knob("listen.arrow", "Listen", "Arrowhead",
                "The pen's chevron on a phone", range(5.0, 30.0, 0.5, ""), 15.0),
            Knob("listen.heading", "Listen", "Depth from the heading",
                "Turning where you stand brings other corners forward", Kind.Toggle, 1.0),
            Knob("listen.dance", "Listen", "Rune dance",
                "The rune traces and swells on a beat", Kind.Toggle, 1.0),
            // the fare screen
            Knob("fares.split", "Fares", "Split when wide",
                "Wide: timed on the left, untimed on the right; off for one column", Kind.Toggle, 1.0),
            Knob("fares.perDay", "Fares", "Per-day figure",
                "The price a day under each pass", Kind.Toggle, 1.0),
            // a Beta's testers past the fare screen without buying (FareGate.tester), and the fare screen seen again
            // on an account that holds a pass (FareGate.acting)
            Knob("fares.testerPass", "Fares", "Tester pass",
                "A Beta build only: on, Glass opens without a pass; off, the fare screen shows as it would to a buyer", Kind.Toggle, 1.0),
            Knob("fares.act", "Fares", "Act as",
                "See the fare screen again on an account that holds a pass: as no pass, or as one just ended",
                Kind.Choice(listOf("Off", "No pass", "Ended")), 0.0),
        )

        private val byKey: Map<String, Knob> = knobs.associateBy { it.key }

        fun knob(key: String): Knob? = byKey[key]

        internal fun clamp(v: Double, k: Knob): Double {
            if (!v.isFinite()) return k.initial
            return when (val kind = k.kind) {
                is Kind.Range -> maxOf(kind.min, minOf(kind.max, v))
                Kind.Toggle -> if (v >= 0.5) 1.0 else 0.0
                is Kind.Choice -> maxOf(0, minOf(kind.names.size - 1, Math.round(v).toInt())).toDouble()
            }
        }

        // ------------------------------------------------------------ the one in use

        /** The values in use. Read from any thread (the sensors', the frame's); set by the panel. */
        @Volatile @JvmStatic var now: Tuning = Tuning()

        // ------------------------------------------------------------ the file

        /** A figure as the file writes it: a whole number plainly, anything else to six figures with no zeros after. */
        internal fun number(v: Double): String =
            if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong().toString()
            else BigDecimal(v).round(MathContext(6)).stripTrailingZeros().toPlainString()

        private fun quote(s: String): String {
            val b = StringBuilder("\"")
            for (c in s) when {
                c == '"' -> b.append("\\\"")
                c == '\\' -> b.append("\\\\")
                c == '\n' -> b.append("\\n")
                c == '\r' -> b.append("\\r")
                c == '\t' -> b.append("\\t")
                c < ' ' -> b.append("\\u%04x".format(c.code))
                else -> b.append(c)
            }
            return b.append('"').toString()
        }

        /** Values read back from a file the panel sent (or one written by hand to try): known keys only, each held to
         *  its range. Null for anything that isn't one. */
        fun read(text: String): Tuning? {
            val f = try { Json.obj(Json.parse(text)) } catch (e: Json.Bad) { null } ?: return null
            if (Json.num(f["glassTuning"]) != 1.0) return null
            if (f["when"] !is String || Json.obj(f["about"]) == null || Json.list(f["changed"]) == null) return null
            val values = Json.obj(f["values"]) ?: return null
            var t = Tuning()
            for ((k, v) in values) { val n = Json.num(v) ?: return null; t = t.with(k, n) }
            return t
        }

        /** The kept values back again; anything unreadable is the defaults. */
        fun unkept(text: String): Tuning {
            val m = try { Json.obj(Json.parse(text)) } catch (e: Json.Bad) { null } ?: return Tuning()
            var t = Tuning()
            for ((k, v) in m) Json.num(v)?.let { t = t.with(k, it) }
            return t
        }
    }
}
