package com.rossgoodwin.glass.core.transit

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/*
 * The certificate of a completed flight: its words and its figures as text. The sheet itself is drawn in
 * TransitCertificatePage.kt. From TransitCertificate.swift.
 *
 * core holds no word a user reads. `Words` is filled by the app from its strings; the English written here as each
 * field's default is the iOS app's draft, kept so the tests have something to lay out, and nothing the app ships
 * unless the app's strings say the same.
 */
object Certificate {
    /** US Letter, points. */
    const val width = 612.0
    const val height = 792.0

    /**
     * Every word on the sheet. Text in braces is replaced by a figure of the flight: {serial} {from} {to} {departed}
     * {arrived} {elapsed} {own} {lag} {seconds} {km} {au} {mean} {passed} {light}, and in the map's notes {points}
     * and {list}.
     */
    data class Words(
        val title: String = "Certificate of Trip Completion",
        val issuer: String = "Glass",
        val kicker: String = "Office of Arrivals",
        val number: String = "No. {serial}",
        /** The line over the name. */
        val lead: String = "Presented to",
        /** Repeated along the name line as microtext. */
        val nameLine: String = "Write the name here by hand",
        val nameNote: String = "Name of traveler. Glass never learns it, so no machine can print it here.",

        val opening: String = "The craft left {from} on {departed} and came to a hold over {to} on {arrived}.",
        val openingNoOrigin: String = "The craft left open space on {departed} and came to a hold over {to} on {arrived}.",
        val flew: String = "It flew {km}, which comes to {au}, at a mean speed of {mean}.",
        val clock: String = "Its clock arrived {seconds} seconds behind the Solar System's, so anything aboard aged that much less than it would have at home.",
        val passedLine: String = "On the way it passed {passed}, as its plan said it would.",
        val lightLine: String = "At departure, {to} was seen from {from} as it had been {light} earlier.",
        val closing: String = "No fuel was used, because none is modeled. Nobody witnessed the trip.",

        val from: String = "From",
        val to: String = "To",
        val departed: String = "Departed",
        val arrived: String = "Arrived",
        val elapsed: String = "Elapsed, by the Solar System's clock",
        val own: String = "Elapsed, by the craft's clock",
        val lag: String = "The craft's clock fell behind by",
        val flown: String = "Distance flown",
        val flownAU: String = "The same, in astronomical units",
        val mean: String = "Mean speed, as a part of the speed of light",
        val passed: String = "Passed on the way",
        val light: String = "Light time, origin to destination, at departure",
        /** The origin when the craft was holding over nothing. */
        val openSpace: String = "Open space",
        /** Bodies passed, when there were none. */
        val nothing: String = "Nothing on the plan",
        /** A figure that does not exist for this flight. */
        val noFigure: String = "No figure",
        val and: String = "and",

        val signer: String = "Traveler, sign here",
        val witness: String = "Witness",
        val witnessName: String = "Nobody",
        val seal: String = "Trip completed. Arrival safe.",
        val foot: String = "Not for navigation. The craft does not exist. The Sun and the planets do.",

        val mapTitle: String = "The route",
        val mapView: String = "Seen from the ecliptic's north at the moment of arrival.",
        val mapScale: String = "Scale: 1 AU to {points} points.",
        val mapOrbits: String = "Each orbit is drawn as a circle through the planet's distance from the Sun at arrival.",
        val mapSmall: String = "Too small to draw at this scale: the orbits of {list}.",
        val mapBeyond: String = "Beyond the frame: the orbits of {list}.",
        val mapShort: String = "At this scale the route is shorter than its own line is wide.",
        val mapPlaces: String = "Places at arrival",
        val mapBody: String = "Body",
        val mapDistance: String = "AU from Sun",
        val mapLongitude: String = "Longitude",

        /** Fine print for the microtext rows, taken in turn. */
        val fine: List<String> = listOf(
            "Certificate of Trip Completion",
            "The speed of light is 299,792.458 km per second",
            "The craft's limit is one fifth of that",
            "One astronomical unit is 149,597,870.7 km",
            "No fuel was used because none is modeled",
            "Witnessed by nobody",
            "This sheet measures 612 by 792 points",
            "The border is a Koch curve and has no bearing on the trip",
            "Every figure on this sheet came from the trip itself",
            "Not for navigation",
        ),
        /** The border's inner row, which states this flight's own figures so that no two sheets match. */
        val figures: String = "No. {serial}. {from} to {to}. Departed {departed}. Arrived {arrived}. Flew {km}. Mean speed {mean}. Clock behind {lag}.",

        val bodies: Map<Orb, String> = mapOf(
            Orb.SUN to "the Sun", Orb.MERCURY to "Mercury", Orb.VENUS to "Venus", Orb.EARTH to "the Earth", Orb.MOON to "the Moon",
            Orb.MARS to "Mars", Orb.JUPITER to "Jupiter", Orb.SATURN to "Saturn", Orb.URANUS to "Uranus", Orb.NEPTUNE to "Neptune",
            Orb.PLUTO to "Pluto",
        ),
    ) {
        /**
         * A body's name as a sentence takes it ("the Earth"). A moon or an asteroid goes by its proper name alone
         * ("Titan", "Ceres"), which is data and not a word of the sheet's.
         */
        fun name(o: Body): String = o.orb?.let { bodies[it] } ?: o.name ?: ""
        /** A body's name as a label or a table takes it ("Earth"). */
        fun label(o: Body): String { val n = name(o); return if (n.startsWith("the ")) n.substring(4) else n }

        companion object {
            val draft = Words()
        }
    }

    /** A whole number with commas between its thousands. */
    fun grouped(n: Long): String {
        val digits = if (n == Long.MIN_VALUE) "9223372036854775808" else abs(n).toString()
        val out = StringBuilder()
        for ((i, d) in digits.withIndex()) {
            if (i > 0 && (digits.length - i) % 3 == 0) out.append(",")
            out.append(d)
        }
        return if (n < 0) "-$out" else out.toString()
    }

    /**
     * A figure to so many decimal places, rounded half away from nothing, its whole part grouped by commas. Worked in
     * whole numbers so that every machine prints the same digits.
     */
    fun fixed(x: Double, places: Int, grouping: Boolean = true): String {
        if (!(x.isFinite() && abs(x) < 9e17)) return "0"
        var scale = 1L
        for (n in 0 until max(0, places)) scale *= 10
        if (!(abs(x) * scale.toDouble() < 9e18)) return "0"
        val whole = roundAway(abs(x) * scale.toDouble()).toLong()
        val head = whole / scale; val tail = whole % scale
        var s = if (grouping) grouped(head) else head.toString()
        if (places > 0) {
            val t = tail.toString()
            s += "." + "0".repeat(places - t.length) + t
        }
        return if (x < 0 && whole != 0L) "-$s" else s
    }

    data class Civil(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int, val second: Int)

    /**
     * The civil date and the time of day, UTC, of a moment in seconds since 1970 (the proleptic Gregorian calendar's
     * arithmetic, done here so that no formatter's locale can change it).
     */
    fun civil(t: Double): Civil {
        val whole = (if (t.isFinite()) floor(t) else 0.0).toLong()
        var days = whole / 86_400; var rest = whole % 86_400
        if (rest < 0) { rest += 86_400; days -= 1 }
        val z = days + 719_468
        val era = (if (z >= 0) z else z - 146_096) / 146_097
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val day = doy - (153 * mp + 2) / 5 + 1
        val month = if (mp < 10) mp + 3 else mp - 9
        val year = yoe + era * 400 + (if (month <= 2) 1 else 0)
        return Civil(year.toInt(), month.toInt(), day.toInt(), (rest / 3_600).toInt(), (rest % 3_600 / 60).toInt(), (rest % 60).toInt())
    }

    internal fun two(n: Int): String = if (n < 10) "0$n" else "$n"

    /** A moment as the sheet prints it: 2026-12-14 00:00:00 UTC. */
    fun utc(t: Double): String {
        val c = civil(t)
        val year = if (c.year < 0) "-" + (-c.year).toString() else "0".repeat(max(0, 4 - c.year.toString().length)) + c.year.toString()
        return "$year-${two(c.month)}-${two(c.day)} ${two(c.hour)}:${two(c.minute)}:${two(c.second)} UTC"
    }

    /** A length of time from its largest unit down: 20 h 35 min 12 s, or to the millisecond, 20 h 35 min 12.345 s. */
    fun span(seconds: Double, millis: Boolean = false): String {
        if (!(seconds.isFinite() && abs(seconds) < 9e14)) return "0 s"
        val ms = roundAway(abs(seconds) * (if (millis) 1000 else 1)).toLong() * (if (millis) 1 else 1000)
        val d = ms / 86_400_000; val h = ms % 86_400_000 / 3_600_000; val m = ms % 3_600_000 / 60_000; val s = ms % 60_000 / 1000; val f = ms % 1000
        val parts = ArrayList<String>()
        if (d > 0) parts.add("${grouped(d)} d")
        if (d > 0 || h > 0) parts.add("$h h")
        if (d > 0 || h > 0 || m > 0) parts.add("$m min")
        val frac = f.toString()
        parts.add(if (millis) "$s.${"0".repeat(3 - frac.length)}$frac s" else "$s s")
        return (if (seconds < 0 && ms != 0L) "-" else "") + parts.joinToString(" ")
    }

    /** The serial as eight hexadecimal digits. */
    fun hex(n: Long): String {
        val s = (n and 0xFFFF_FFFFL).toString(16).uppercase()
        return "0".repeat(8 - s.length) + s
    }

    /** Names in a row, with the serial comma before the last of three or more. */
    fun list(names: List<String>, and: String): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        2 -> "${names[0]} $and ${names[1]}"
        else -> names.dropLast(1).joinToString(", ") + ", $and " + names[names.size - 1]
    }

    /** A template with each {key} replaced by its figure. A key with no figure is left as written. */
    fun filled(template: String, with: Map<String, String>): String {
        var out = template
        for ((k, v) in with.toSortedMap()) out = out.replace("{$k}", v)
        return out
    }

    /**
     * The seconds light took from the destination to the origin, arriving at departure: how old the destination
     * looked as the craft left. Null when there is no origin or it is the destination.
     */
    fun lightAge(trip: Trip, sky: TransitSky): Double? {
        val from = trip.from ?: return null
        if (from == trip.to) return null
        return Transit.seen(trip.to, Transit.place(from, trip.left, sky), trip.left, sky).age
    }

    /** What one flight's sheet states, as text. */
    data class Figures(
        val serial: String, val from: String, val to: String, val departed: String, val arrived: String, val elapsed: String,
        val own: String, val lag: String, val seconds: String, val km: String, val au: String, val mean: String, val passed: String,
        val light: String,
        /** The names as a sentence takes them. */
        val fromName: String, val toName: String, val passedNames: String,
    ) {
        /**
         * The figures by the names the templates use. With `joined`, a figure's own spaces are ones a line may not
         * break at, since a number never breaks inside itself.
         */
        fun keys(sentence: Boolean, joined: Boolean = false): Map<String, String> {
            val k = linkedMapOf("serial" to serial, "from" to (if (sentence) fromName else from), "to" to (if (sentence) toName else to),
                "departed" to departed, "arrived" to arrived, "elapsed" to elapsed, "own" to own, "lag" to lag, "seconds" to seconds,
                "km" to km, "au" to au, "mean" to mean, "passed" to (if (sentence) passedNames else passed), "light" to light)
            if (joined) {
                for (name in listOf("departed", "arrived", "elapsed", "own", "lag", "km", "au", "mean", "light")) {
                    k[name]?.let { k[name] = it.replace(" ", " ") }
                }
            }
            return k
        }

        companion object {
            fun of(trip: Trip, sky: TransitSky, words: Words = Words.draft): Figures {
                val seconds = fixed(trip.lag, 3)
                return Figures(
                    serial = hex(trip.serial),
                    from = trip.from?.let { words.label(it) } ?: words.openSpace,
                    to = words.label(trip.to),
                    departed = utc(trip.left),
                    arrived = utc(trip.arrived),
                    elapsed = span(trip.arrived - trip.left, millis = true),
                    own = span(trip.own, millis = true),
                    lag = "$seconds s",
                    seconds = seconds,
                    km = fixed(trip.flown, 0) + " km",
                    au = fixed(trip.flown / Transit.au, 6) + " AU",
                    mean = fixed(trip.mean, 6) + " c",
                    passed = if (trip.passed.isEmpty()) words.nothing else list(trip.passed.map { words.label(it) }, words.and),
                    light = lightAge(trip, sky)?.let { span(it) } ?: words.noFigure,
                    fromName = trip.from?.let { words.name(it) } ?: words.openSpace,
                    toName = words.name(trip.to),
                    passedNames = list(trip.passed.map { words.name(it) }, words.and),
                )
            }
        }
    }

    /** The statement paragraph for a flight. */
    fun statement(trip: Trip, sky: TransitSky, words: Words = Words.draft): String {
        val f = Figures.of(trip, sky, words); val k = f.keys(sentence = true, joined = true)
        val parts = arrayListOf(if (trip.from == null) words.openingNoOrigin else words.opening, words.flew, words.clock)
        if (trip.passed.isNotEmpty()) parts.add(words.passedLine)
        if (lightAge(trip, sky) != null) parts.add(words.lightLine)
        parts.add(words.closing)
        return parts.filter { it.isNotEmpty() }.joinToString(" ") { sentence(filled(it, k)) }
    }

    /** A sentence with its first letter a capital, for one that opens with a body's name ("the Earth"). */
    internal fun sentence(s: String): String = s.take(1).uppercase() + s.drop(1)

    /**
     * Text broken into lines of no more than `count` letters at its spaces (never at a figure's own), for the mono
     * face, where every letter is as wide as the next.
     */
    fun wrapped(text: String, count: Int): List<String> {
        val lines = ArrayList<String>(); var line = ""
        for (word in text.split(' ').filter { it.isNotEmpty() }) {
            if (line.isEmpty()) line = word
            else if (line.length + 1 + word.length <= count) line += " $word"
            else { lines.add(line); line = word }
        }
        if (line.isNotEmpty()) lines.add(line)
        return lines.map { it.replace(" ", " ") }
    }
}
