package com.rossgoodwin.glass.core.notes

import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.goat.SkyLayer
import com.rossgoodwin.glass.core.place.Where
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * The Pilot's notes: a short note about the user's sky, written on the phone by the phone's own on-device language
 * model and by nothing else. Ported from Glass for iOS (GlassCore's Notes).
 *
 * The facts come from here, never from the model: what stands where in the user's sky right now, from the same
 * arithmetic as the glass and "where is Mars", only inside the sky the user chose, with no coordinates, no look, and
 * nothing covered on the declaration. The model only words them. `check` then holds the note to the facts (every body,
 * number, direction, phase and trend it names) and to the voice's hard rules; a note that fails gets one more try, then
 * none shows.
 *
 * The compass sky draws nothing above the card, so the model gets nothing to write about: the note there is one fixed,
 * friendly line instead.
 *
 * The sky's arithmetic lives with the glass, so it comes in as functions (NoteSky). The model's standing instructions
 * are not in this file: the app hands them in from outside the source (NotesModel in the app).
 */
object Notes {
    /** One body in the user's sky: one of eight compass points (Where.point), and its height in whole degrees
     *  (negative below the horizon). */
    data class Body(val name: String, val point: Int, val height: Int) {
        val up: Boolean get() = height >= 0
    }

    /** The Moon's phase as eight names (the phase angle: 0 new, 90 first quarter, 180 full, 270 last quarter) and how
     *  much of it is lit, a whole percent. */
    data class Moon(val phase: Int, val lit: Int) {
        val waxing: Boolean get() = phase in 1..3
        val waning: Boolean get() = phase in 5..7
    }
    val phases = listOf("new moon", "waxing crescent", "first quarter", "waxing gibbous", "full moon",
        "waning gibbous", "last quarter", "waning crescent")
    fun phase(angle: Double): Int = ((floor((angle + 22.5) / 45).toInt() % 8) + 8) % 8

    /** Everything one note may say. The pressure is sea-level, whole hectopascals, with its three-hour trend (rising,
     *  falling or steady) only once the barometer has its three hours. */
    data class Facts(val bodies: List<Body> = emptyList(), val moon: Moon? = null, val pressure: Int? = null, val trend: String? = null) {
        val isEmpty: Boolean get() = bodies.isEmpty() && moon == null && pressure == null
    }

    /** The glass's sky, handed in: the bodies' names in the glass's order, a body's [azimuth, height] in degrees for a
     *  moment and a place (null: unknown), the Moon's phase angle in degrees, and the share of the Moon lit, 0 to 1. */
    class NoteSky(
        val names: List<String>,
        val altAz: (name: String, ms: Long, lat: Double, lon: Double) -> DoubleArray?,
        val moonPhase: (ms: Long) -> Double?,
        val moonLit: (ms: Long) -> Double?,
    )

    /** The planets no eye finds unaided: never "seen" in a note. */
    val faint: Set<String> = setOf("Uranus", "Neptune", "Pluto")

    /** What the note is for a sky: none (no sky chosen yet), the compass sky's line, or a note to write. */
    enum class Plan { NONE, COMPASS, WRITE }
    fun plan(tier: GoatTier?): Plan = when (tier) { null -> Plan.NONE; GoatTier.compass -> Plan.COMPASS; else -> Plan.WRITE }
    /** The compass sky's line (`notes_compass` in the app's strings). */
    const val compassKey = "notes.compass"

    /**
     * The facts for a sky at a moment, all inside the tier: one subject, which turns with the hour among what stands
     * up (the Moon and the planets the eye can find; Uranus, Neptune and Pluto only when none of those is up; the Sun
     * only when nothing else is), and beside it either the Moon's phase or the pressure, alternating by the hour. An
     * on-device model writes a truer, less stiff note about one thing than about a list. No place, no subject (the
     * phase needs none).
     */
    fun facts(tier: GoatTier, place: Pair<Double, Double>?, ms: Long, sky: NoteSky, pressure: Double? = null, trend: String? = null): Facts {
        var bodies = emptyList<Body>()
        val shows = tier.bodies(sky.names); val hour = Math.floorDiv(ms, 3_600_000L).toInt()
        if (place != null) {
            val up = ArrayList<Body>(); var sun: Body? = null
            for ((i, name) in sky.names.withIndex()) {
                if (!shows[i]) continue
                val h = sky.altAz(name, ms, place.first, place.second) ?: continue
                if (h.size < 2 || !h[0].isFinite() || !h[1].isFinite()) continue
                val az = (h[0] % 360 + 360) % 360
                val b = Body(name, Where.point(az), whole(h[1]))
                if (name == "Sun") sun = b else if (b.up) up.add(b)
            }
            // what the eye can find comes first; Uranus, Neptune and Pluto only when nothing else stands up
            val eye = up.filter { it.name !in faint }.sortedByDescending { it.height }
            val pool = if (eye.isEmpty()) up.sortedByDescending { it.height } else eye
            if (pool.isNotEmpty()) bodies = listOf(pool[Math.floorMod(hour, pool.size)]) else sun?.let { bodies = listOf(it) }
        }
        val moonSubject = bodies.firstOrNull()?.name == "Moon"
        var moon: Moon? = null
        if (SkyLayer.moon in tier.shows && (moonSubject || Math.floorMod(hour, 2) == 0 || pressure == null)) {
            sky.moonPhase(ms)?.takeIf { it.isFinite() }?.let { a ->
                val lit = sky.moonLit(ms)?.takeIf { it.isFinite() } ?: 0.0
                moon = Moon(phase(a), Math.round(lit * 100).toInt())
            }
        }
        var p: Int? = null; var t: String? = null
        if ((moon == null || moonSubject) && pressure != null && pressure.isFinite()) { p = whole(pressure); t = trend }
        return Facts(bodies, moon, p, t)
    }

    /** A whole number, halves away from zero, so a depth rounds as "where is Mars" rounds it. */
    private fun whole(x: Double): Int = if (x >= 0) x.roundToInt() else -((-x).roundToInt())

    /** When a note gets written again: the hour, which bodies stand up and where, the phase and the trend. The same
     *  key keeps the note it has. */
    fun key(f: Facts, ms: Long): String {
        val hour = Math.floorDiv(ms, 3_600_000L)
        val b = f.bodies.joinToString(",") { "${it.name}${if (it.up) "+" else "-"}${it.point}" }
        return "$hour|$b|${f.moon?.phase?.toString() ?: ""}|${f.trend ?: ""}"
    }

    // ---------------------------------------------------------------- what the model is told

    /** The facts as the prompt gives them. */
    fun prompt(f: Facts): String {
        val lines = arrayListOf("Sky facts:")
        for (b in f.bodies) {
            val p = Where.pointNames[b.point]
            lines.add(if (b.up) "- ${b.name} stands ${how(b.height)} in the $p, ${b.height} degrees above the horizon."
                      else "- ${b.name} is ${-b.height} degrees below the horizon, toward the $p.")
        }
        f.moon?.let { lines.add("- The Moon is a ${phases[it.phase]}, ${it.lit}% lit.") }
        f.pressure?.let { p ->
            lines.add(if (f.trend != null) "- The pressure is $p hPa at sea level, ${f.trend} over the last three hours." else "- The pressure is $p hPa at sea level.")
        }
        return lines.joinToString("\n")
    }

    /** A height in words the check agrees with: low to LOW degrees, high from HIGH, partway up between. */
    const val LOW = 20
    const val HIGH = 40
    internal fun how(h: Int): String = if (h <= LOW) "low" else if (h >= HIGH) "high" else "partway up"

    // ---------------------------------------------------------------- the check

    /** Why a note failed, for the tests; null when it passes. `more` is further words a note may never use, handed
     *  in by the app beside the model's instructions. */
    fun fault(note: String, f: Facts, more: List<String> = emptyList()): String? {
        val t = note.trim()
        if (t.isEmpty()) return "empty"
        if (t.codePointCount(0, t.length) > 420) return "too long"
        if (t.contains('—')) return "an em dash"
        val lower = t.lowercase()
        for (w in banned + more) if (has(w, lower)) return "banned: $w"
        for (w in names) if (has(w, lower)) return "names something not in the facts: $w"
        // bodies: each one named is in the facts
        for (n in BODIES) {
            if (!has(n.lowercase(), lower)) continue
            if (f.bodies.none { it.name == n } && !(n == "Moon" && f.moon != null)) return "names $n, not in the facts"
        }
        // numbers: each one written is in the facts
        val allowed = numbers(f)
        for (n in written(lower)) if (n !in allowed) return "the number $n isn't in the facts"
        // the phase and the trend, if named, as they are
        phaseFault(lower, f.moon)?.let { return it }
        for (tr in listOf("rising", "falling", "steady")) if (has(tr, lower) && has("pressure", lower) && f.trend != tr) return "the trend isn't $tr"
        // each sentence: its directions belong to the bodies it names (or to some body, if it names none), its
        // numbers to the one body it names, and up or down as that body stands
        for (s in sentences(lower)) {
            val bodies = f.bodies.filter { has(it.name.lowercase(), s) }
            // the facts hold where things stand, not where they're going or how bright they look; the trend's own
            // word may stand wherever the note speaks of the pressure ("It is falling", after it)
            val trendOK = has("pressure", lower) || has("hpa", lower)
            motion.firstOrNull { has(it, s) && !(trendOK && it == f.trend) }?.let { return "not in the facts: $it: $s" }
            if (bodies.any { it.name in faint }) {
                listOf("see", "visible", "spot", "look for", "find").firstOrNull { has(it, s) }?.let { return "no eye finds that unaided: $it: $s" }
            }
            val points = pointsNamed(s).toSet()
            val pool = bodies.ifEmpty { f.bodies }
            if (!pool.map { it.point }.toSet().containsAll(points)) return "a direction no body named there stands in: $s"
            // "high" as a height ("20 degrees high") says nothing more; "high" or "low" alone has to be true of every
            // body the sentence names
            val plain = s.replace(Regex("degrees? (high|up|low)"), "degrees")
            if (has("high", plain)) bodies.firstOrNull { it.height < HIGH }?.let { return "${it.name} isn't high at ${it.height} degrees: $s" }
            if (has("low", plain)) bodies.firstOrNull { it.height > LOW }?.let { return "${it.name} isn't low at ${it.height} degrees: $s" }
            if (bodies.size == 1) {
                val b = bodies[0]
                val ns = written(s).filter { n -> f.moon?.lit != n && f.pressure != n }
                for (n in ns) if (n != abs(b.height) && n != 3) return "${b.name} isn't $n degrees: $s"
                val saysUp = listOf("above the horizon", "is up", "'s up", "stands up", "high in", "riding").any { s.contains(it) }
                val saysDown = listOf("below the horizon", "hasn't risen", "has set", "not yet risen", "under the horizon", "is down", "'s down").any { s.contains(it) }
                if (saysUp && !b.up) return "${b.name} is below the horizon: $s"
                // nothing below the horizon can be seen, glimpsed or barely there, nor described as anything but down
                val seen = listOf("visible", "see", "spot", "barely", "glimpse", "catch", "look for", "peek", "faint", "just there")
                if (!b.up) seen.firstOrNull { has(it, s) }?.let { return "${b.name} is below the horizon, not $it: $s" }
                if (!b.up && (listOf("below", "down", "under", "risen", "set").none { has(it, s) } || has("low down", s))) {
                    return "${b.name} is below the horizon, and the sentence doesn't say so: $s"
                }
                if (saysDown && b.up) return "${b.name} is up: $s"
            }
        }
        return null
    }
    fun check(note: String, f: Facts, more: List<String> = emptyList()): Boolean = fault(note, f, more) == null

    /** The glass's bodies, by the names a note would use. */
    private val BODIES = listOf("Sun", "Moon", "Mercury", "Venus", "Mars", "Jupiter", "Saturn", "Uranus", "Neptune", "Pluto")

    /** Where a body is going, or how it looks: nothing the facts say. */
    internal val motion = listOf("climb", "climbs", "climbing", "sink", "sinks", "sinking", "setting", "sets", "rises", "rising", "risen soon",
        "getting", "moving", "bright", "brighter", "brightest", "dim", "dimmer", "growing", "shrinking", "smaller", "bigger",
        "dips", "dipping", "falling", "steady", "weather", "clear", "cloudy", "dark", "night", "tonight", "morning", "evening",
        // empty asides an on-device model reaches for, true of nothing in the facts
        "stays", "stay", "still", "quiet", "quietly", "feels", "feel", "looks", "heavy", "flickers", "nothing else", "else is known",
        "fade", "fades", "fading", "glow", "barely", "hangs", "hard to see", "shifting", "drops")

    /** Words a note may never use, and names it may never bring in. The words the build's first rule holds out of
     *  every file are not spelled here either: the app hands them in as `more`. */
    internal val banned = listOf("ai", "a.i.", "artificial intelligence", "lawyer", "lawsuit", "legal", "law", "disclaimer",
        "liability", "warranty", "license", "agreement", "logo", "apple", "google", "android", "brightly")
    internal val names = listOf("milky way", "andromeda", "sirius", "polaris", "north star", "orion", "big dipper", "pleiades",
        "aries", "taurus", "gemini", "cancer", "leo", "virgo", "libra", "scorpio", "scorpius", "sagittarius",
        "capricorn", "aquarius", "pisces", "ophiuchus", "comet", "meteor", "eclipse", "iss", "space station")

    internal fun has(w: String, s: String): Boolean = Regex("(?<![a-z0-9])" + Regex.escape(w) + "(?![a-z0-9])").containsMatchIn(s)

    internal fun sentences(s: String): List<String> = s.split('.', '!', '?', ';', '\n').filter { it.isNotBlank() }

    /** The eight points named, longest first so "northwest" isn't also read as "north" and "west". */
    internal fun pointsNamed(s: String): List<Int> {
        var t = s.replace("-", "")
        val out = ArrayList<Int>()
        for ((i, n) in Where.pointNames.withIndex().sortedByDescending { it.value.length }) {
            val re = Regex("(?<![a-z])$n(?![a-z])")
            while (true) {
                val m = re.find(t) ?: break
                out.add(i); t = t.replaceRange(m.range, " ")
            }
        }
        return out
    }

    private val numberWords = mapOf(
        "zero" to 0, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
        "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17,
        "eighteen" to 18, "nineteen" to 19, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60,
        "seventy" to 70, "eighty" to 80, "ninety" to 90, "hundred" to 100,
    )
    private val figures = Regex("\\d+(?:[.,]\\d+)?")
    private val words = Regex("[a-z]+(?:-[a-z]+)?")

    /** Every number a sentence writes, in figures or in words ("one" left out: "one of" isn't a number). A figure
     *  that isn't whole comes back as -1, which no fact holds. */
    internal fun written(s: String): List<Int> {
        val out = ArrayList<Int>()
        for (m in figures.findAll(s)) {
            val d = m.value.replace(",", "").toDoubleOrNull() ?: continue
            out.add(if (d == Math.rint(d) && d < Int.MAX_VALUE) d.toInt() else -1)
        }
        for (m in words.findAll(s)) {
            val w = m.value; val parts = w.split("-")
            if (parts.size == 2) {
                val a = numberWords[parts[0]]; val b = numberWords[parts[1]]
                if (a != null && b != null && a >= 20 && b < 10) { out.add(a + b); continue }
            }
            numberWords[w]?.let { out.add(it) }
        }
        return out
    }

    /** The numbers the facts hold: heights (as written, so a depth too), the lit share, the pressure, and three (the
     *  trend's three hours) when there's a trend. */
    internal fun numbers(f: Facts): Set<Int> {
        val s = f.bodies.mapTo(HashSet()) { abs(it.height) }
        f.moon?.let { s.add(it.lit) }
        f.pressure?.let { s.add(it) }
        if (f.trend != null) s.add(3)
        return s
    }

    internal fun phaseFault(s: String, m: Moon?): String? {
        val named = listOf("crescent", "gibbous", "quarter", "full moon", "new moon", "half moon", "waxing", "waning").filterTo(ArrayList()) { has(it, s) }
        // "the Moon is full", "a full Moon": full read as the phase wherever the Moon is named
        if (has("moon", s) && has("full", s) && "full moon" !in named) named.add("full moon")
        if (has("moon is new", s) && "new moon" !in named) named.add("new moon")
        if (named.isEmpty()) return null
        if (m == null) return "a phase with no Moon in the facts"
        val name = phases[m.phase]
        for (w in named) when (w) {
            "waxing" -> if (!m.waxing) return "the Moon isn't waxing"
            "waning" -> if (!m.waning) return "the Moon isn't waning"
            "quarter", "half moon" -> if (m.phase != 2 && m.phase != 6) return "the Moon isn't at a quarter"
            else -> if (!name.contains(w)) return "the Moon isn't $w"
        }
        if (has("first quarter", s) && m.phase != 2) return "not first quarter"
        if ((has("last quarter", s) || has("third quarter", s)) && m.phase != 6) return "not last quarter"
        return null
    }
}
