package com.rossgoodwin.glass.core.transit

import kotlin.math.max

/*
 * What the flight leaves with the phone: each of a flight's notices (TransitNotices.kt) made into one local
 * notification, with its words, its name and what a tap needs. The app hands these to the system and takes back the
 * ones no longer true whenever the kept flight changes. Nothing is sent anywhere: the times come from the flight's
 * own fate, worked out on the phone. From TransitPostings.swift.
 *
 * One warning for an approach. A warning already given is remembered (`Warned`), so leaving the app a second time on
 * the same way into the same body does not warn again; a different body, or the same one after the first crash time
 * has passed without a crash, is a new approach and is warned of once.
 */

/** The warning last left with the system: which body, when the warning was due and when the crash was. */
data class Warned(val body: String, val due: Double, val crash: Double) {
    /** Whether this warning has been given and still stands for a crash into `body` seen from `now`: it came due, and the crash it spoke of has not passed. */
    fun stands(body: String, now: Double): Boolean = this.body == body && due <= now && crash > now

    fun kept(): Any = linkedMapOf("body" to body, "due" to due, "crash" to crash)
    fun toJson(): String = Kept.write(kept())

    companion object {
        fun fromKept(v: Any?): Warned { val m = Kept.obj(v); return Warned(Kept.str(m["body"]), Kept.num(m["due"]), Kept.num(m["crash"])) }
        /** A warning read back from its text. Throws Kept.Bad when the text is not one. */
        fun fromJson(text: String): Warned = fromKept(Kept.read(text))
    }
}

/** One local notification. */
data class Posting(
    /** Its name with the system, the flight's own: a later one of the same name takes its place. */
    val id: String,
    val tap: Tap,
    /** When it is due, the Solar System's time. */
    val due: Double,
    val title: String,
    val body: String,
    /** The body it speaks of, by key. */
    val place: String,
) {
    /** What a tap on it opens to. */
    enum class Tap {
        WARNING, CRASH, ARRIVAL;

        val key: String = name.lowercase()
        companion object { fun of(key: String): Tap? = entries.firstOrNull { it.key == key } }
    }

    /** What goes with the notification for a tap: text only, so it survives the system's keeping. */
    val info: Map<String, String> get() = mapOf("kind" to tap.key, "body" to place)
}

/**
 * Every word of the flight's notifications. The app fills this from its strings; the English here is the iOS app's
 * draft, kept for the tests. Text in braces is replaced: {body}, {rings}, {time}, {n}.
 */
data class PostingWords(
    val warningTitle: String = "Crash warning",
    val warning: String = "The craft enters {body} in {time}.",
    val ringWarning: String = "The craft ends in {rings} in {time}.",
    val minute: String = "1 minute",
    val minutes: String = "{n} minutes",
    val crashTitle: String = "The flight is over",
    /** The crash's body when the report itself cannot be made. */
    val crash: String = "The craft entered {body}.",
    val arrivalTitle: String = "Trip",
    val arrived: String = "Holding over {body}.",
    /** After the last arrival's line, a space between; empty to leave the certificate out. */
    val certificate: String = "A certificate of trip completion is waiting in Trip.",
) {
    /** A time to go in whole minutes, the nearest, never less than one. */
    fun span(seconds: Double): String {
        val n = max(1, roundAway(seconds / 60).toInt())
        return if (n == 1) minute else Certificate.filled(minutes, mapOf("n" to "$n"))
    }

    companion object {
        val draft = PostingWords()
    }
}

object Postings {
    /** Every name the flight gives a notification begins with this, and nothing else's does. */
    const val prefix = "transit."
    /** The thread the system groups them under. */
    const val thread = "transit"
    /** The key that carries `Posting.info` with a notification. */
    const val infoKey = "transit"
    /** The soonest the system can be asked to deliver, seconds from now. */
    const val soonest = 1.0

    /** Whether a pending notification of this name is the flight's. */
    fun own(id: String): Boolean = id.startsWith(prefix)

    /**
     * The names to take back from the system: the flight's own among `pending` that are not in the new list. A
     * posting of the same name is replaced by adding it again, so it is not taken back first.
     */
    fun stale(pending: List<String>, keeping: List<Posting>): List<String> {
        val keep = keeping.map { it.id }.toSet()
        return pending.filter { own(it) && it !in keep }
    }

    /** Seconds from `now` until a posting is due, never sooner than the system can deliver. */
    fun delay(p: Posting, now: Double): Double = max(soonest, p.due - now)

    /** What `plan` answers: the notifications, soonest first, and the warning to remember. */
    data class Planned(val postings: List<Posting>, val warned: Warned?)

    /**
     * The notifications for a flight as it stands at `now`, flown on by the autopilot, soonest first, and the warning
     * to remember. `warned` is the warning remembered from before, if any. The flight handed in is left as it was.
     *
     * `land` says whether a flight that ended in the Earth ended over land (null: not the Earth, or not known), for
     * the crash report's own line. The Swift asks the flight recorder's `land(under:sky:)` itself; that file is
     * ported apart from this one, so here the caller hands it in.
     */
    fun plan(flight: Flight, warning: Warning, now: Double, warned: Warned?, sky: TransitSky,
             words: PostingWords = PostingWords.draft, wreck: Wreck.Words = Wreck.Words.draft,
             land: (Flight, TransitSky) -> Boolean? = { _, _ -> null }): Planned {
        val f = flight.copy()
        f.advance(now, sky)
        val notices: List<Notice> = Transit.notices(f, warning, now, sky)
        // the crash to come, if any: the body, and the moment
        var endPlace: String? = null; var endT = 0.0
        for (n in notices) {
            when (val k = n.kind) {
                is Notice.Kind.Crashed -> { endPlace = k.body.key; endT = n.t }
                is Notice.Kind.Spent -> { endPlace = Body.orb(k.orb).key; endT = n.t }
                is Notice.Kind.Warning, is Notice.Kind.RingWarning, is Notice.Kind.Arrived -> {}
            }
        }
        val end = endPlace
        // an approach already warned of is not warned of again
        val given: Boolean = end?.let { warned?.stands(it, now) ?: false } ?: false
        // the flight as it ends, for the report's own line
        var ended: Flight? = null
        if (end != null) {
            val g = f.copy()
            g.advance(endT + 120, sky)   // past the step that holds the end
            if (g.crashed) ended = g
        }

        val out = ArrayList<Posting>()
        var mark: Warned? = if (given) warned else null
        var stop = 0
        for (n in notices) {
            when (val k = n.kind) {
                is Notice.Kind.Warning -> {
                    if (given || end == null) continue
                    val due = max(n.t, now + soonest)
                    val body = Certificate.filled(words.warning, mapOf("body" to wreck.name(k.body), "time" to words.span(k.seconds)))
                    out.add(Posting(prefix + "warning", Posting.Tap.WARNING, due, words.warningTitle, body, k.body.key))
                    mark = Warned(end, due, endT)
                }
                is Notice.Kind.RingWarning -> {
                    if (given || end == null) continue
                    val due = max(n.t, now + soonest)
                    val rings = wreck.rings[k.orb] ?: wreck.name(Body.orb(k.orb))
                    val body = Certificate.filled(words.ringWarning, mapOf("rings" to rings, "time" to words.span(k.seconds)))
                    out.add(Posting(prefix + "warning", Posting.Tap.WARNING, due, words.warningTitle, body, Body.orb(k.orb).key))
                    mark = Warned(end, due, endT)
                }
                is Notice.Kind.Crashed -> {
                    var body = Certificate.filled(words.crash, mapOf("body" to wreck.name(k.body)))
                    val g = ended
                    if (g != null) Wreck.of(g, sky, land(g, sky))?.let { body = it.notice(wreck) }
                    out.add(Posting(prefix + "crash", Posting.Tap.CRASH, n.t, words.crashTitle, body, k.body.key))
                }
                is Notice.Kind.Spent -> {
                    var body = Certificate.filled(words.crash, mapOf("body" to (wreck.rings[k.orb] ?: wreck.name(Body.orb(k.orb)))))
                    val g = ended
                    if (g != null) Wreck.Ringed.of(g)?.let { body = it.notice(wreck) }
                    out.add(Posting(prefix + "crash", Posting.Tap.CRASH, n.t, words.crashTitle, body, Body.orb(k.orb).key))
                }
                is Notice.Kind.Arrived -> {
                    var body = Certificate.filled(words.arrived, mapOf("body" to wreck.name(k.body)))
                    if (k.last && words.certificate.isNotEmpty()) body += " " + words.certificate
                    out.add(Posting(prefix + "arrival.$stop", Posting.Tap.ARRIVAL, n.t, words.arrivalTitle, body, k.body.key))
                    stop += 1
                }
            }
        }
        return Planned(out.sortedBy { it.due }, mark)
    }
}
