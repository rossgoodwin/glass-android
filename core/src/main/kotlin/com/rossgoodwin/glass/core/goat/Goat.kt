package com.rossgoodwin.glass.core.goat

/*
 * The sky test ("the GOAT"): a short set of questions that sizes the user's sky. Ported from Glass for iOS (GlassCore's
 * Goat). Logic only, and no words: every question, option and label is a key, and the words live in the app's strings.
 *
 * The rules:
 *   - The test sizes the sky, from a compass up to the whole universe; the solar system if they understand the solar
 *     system. Questions in astronomy and cosmology, at the level of half-remembered high school science.
 *   - Suggested, never mandatory: "Ask the Pilot" sits on every question and lets anyone pick any tier.
 *   - Six tiers, each adding layers to the one below (GoatTier).
 *   - A ladder: a tier opens only if every tier below it passed too. Understanding the galaxy without the planets
 *     still leaves the planets' sky.
 *   - A tier passes when its right answers reach two thirds of its questions, rounded up (`passing`). With two
 *     questions a tier, that means both.
 *   - Asking the Pilot ends the test there, with the tier picked, whatever the score so far. Any tier, lower too.
 *   - Retaking replaces the record: the newest sky stands, so a retake can shrink the sky as well as grow it.
 *   - A test left half done keeps nothing; the next open starts it again from the first question.
 *
 * What gets kept on the phone, for the declaration: the tier shown, whether the score or the Pilot chose it, and the
 * day number it was chosen on. Never the answers. Deleting the row brings the test back on the next open.
 */

/** What the glass can draw on its sphere, as far as the test sizes it. The instrument ring, the rune that stands for
 *  the user and the clock stand outside the sky and show at every tier. The zodiac is a layer no tier adds: its own
 *  switch and a birth date decide it at every tier, the compass included (core's Astrology.shows). */
enum class SkyLayer {
    card, sun, moon, planets, zodiac,
    milkyWay, galacticPlane, galacticCenter, solarApex,
    nearestGalaxies, swarm,
    intergalactic, supergalacticPlane, cmbDipole,
}

/** The sizes of sky, smallest first. Each shows everything the tiers below it show. A tier's place in this list
 *  (`ordinal`) is the number the glass's Scene.tier takes. */
enum class GoatTier {
    compass,        // the card: the heading and the horizon, nothing in the sky
    sunAndMoon,     // the Sun and the Moon
    solarSystem,    // the planets, Pluto (the zodiac's ring goes by its own switch at every tier: Astrology)
    galaxy,         // the Milky Way's band, the galactic plane and its spokes, Sagittarius A*, the solar apex
    localGroup,     // the nearest galaxies, their black holes, the dwarf satellites' swarm
    universe;       // the intergalactic structures, the supergalactic plane, the CMB dipole

    /** The key for the tier's name wherever the app shows it. */
    val key: String get() = "goat.tier.$name"

    /** The key for TalkBack's account of the tier's sky on the test's sky screen, looked up whole. */
    val skyKey: String get() = "goat.sky.$name"

    /** The layers this tier adds to the one below it. */
    val adds: Set<SkyLayer> get() = when (this) {
        compass -> setOf(SkyLayer.card)
        sunAndMoon -> setOf(SkyLayer.sun, SkyLayer.moon)
        solarSystem -> setOf(SkyLayer.planets)
        galaxy -> setOf(SkyLayer.milkyWay, SkyLayer.galacticPlane, SkyLayer.galacticCenter, SkyLayer.solarApex)
        localGroup -> setOf(SkyLayer.nearestGalaxies, SkyLayer.swarm)
        universe -> setOf(SkyLayer.intergalactic, SkyLayer.supergalacticPlane, SkyLayer.cmbDipole)
    }

    /** Every layer the glass draws at this tier. */
    val shows: Set<SkyLayer> get() = entries.filter { it <= this }.flatMapTo(LinkedHashSet()) { it.adds }

    /** Which of the glass's bodies it draws at this tier, in their own order (the Sun, the Moon, then the planets). */
    fun bodies(names: List<String>): List<Boolean> {
        val s = shows
        return names.map { when (it) { "Sun" -> SkyLayer.sun in s; "Moon" -> SkyLayer.moon in s; else -> SkyLayer.planets in s } }
    }

    companion object {
        /** The tier by its name as the record keeps it, or null for anything else. */
        fun named(s: String?): GoatTier? = entries.firstOrNull { it.name == s }
    }
}

/** One question, without words. Its options are keys too: `key + ".a"`, `".b"` and so on. */
data class GoatQuestion(
    val key: String,
    /** The tier this question opens. */
    val tier: GoatTier,
    val options: Int,
    /** The right option, counted from 0. */
    val right: Int,
) {
    init { require(options >= 2 && right >= 0 && right < options) }
    fun optionKey(i: Int): String = key + "." + ('a' + i)
}

enum class GoatChooser {
    score,      // the answers chose it
    pilot;      // the user asked the Pilot

    companion object { fun named(s: String?): GoatChooser? = entries.firstOrNull { it.name == s } }
}

/** The sky test's row on the declaration. */
data class GoatRecord(
    /** The sky shown; null before the test has been finished once. */
    val sky: GoatTier? = null,
    val by: GoatChooser? = null,
    /** The day number it was chosen on (Apple.day). */
    val day: Int? = null,
) {
    /** The record as the store keeps it: three values, never an answer. */
    fun fields(): Map<String, Any> = buildMap { sky?.let { put(SKY, it.name) }; by?.let { put(BY, it.name) }; day?.let { put(DAY, it) } }

    companion object {
        const val SKY = "sky"
        const val BY = "by"
        const val DAY = "day"
        /** The record from its three stored values; anything unreadable counts as never taken. */
        fun read(sky: String?, by: String?, day: Int?): GoatRecord {
            val t = GoatTier.named(sky) ?: return GoatRecord()
            return GoatRecord(t, GoatChooser.named(by), day)
        }
    }
}

/** How a finished test came out. The record keeps only `sky`, `by` and the day. */
data class GoatResult(
    val sky: GoatTier,
    val by: GoatChooser,
    /** Right answers and questions asked, per tier, for the questions answered before the end. */
    val right: Map<GoatTier, Int>,
    val asked: Map<GoatTier, Int>,
) {
    fun record(day: Int): GoatRecord = GoatRecord(sky, by, day)
}

object Goat {
    /** The key for "Ask the Pilot", on every question. */
    const val askKey = "goat.ask"

    /** Right answers a tier needs out of `n` questions: two thirds, rounded up. */
    fun passing(n: Int): Int = (2 * n + 2) / 3

    /** Whether the test has to show on open. The record alone decides; the store never does. */
    fun mustTake(r: GoatRecord): Boolean = r.sky == null

    /** The sky the glass draws. Before the test, nothing past the card. */
    fun sky(r: GoatRecord): GoatTier = r.sky ?: GoatTier.compass

    /** The sky a set of answers earns: up the ladder, stopping below the first tier that fails. A tier with no
     *  questions passes, so a bank must ask about every tier above the compass (GoatBank.check) for the ladder to mean
     *  anything. */
    fun score(qs: List<GoatQuestion>, answers: List<Int?>): GoatResult {
        val right = LinkedHashMap<GoatTier, Int>(); val asked = LinkedHashMap<GoatTier, Int>(); val total = HashMap<GoatTier, Int>()
        for ((i, q) in qs.withIndex()) {
            total[q.tier] = (total[q.tier] ?: 0) + 1
            val a = answers.getOrNull(i) ?: continue
            asked[q.tier] = (asked[q.tier] ?: 0) + 1
            if (a == q.right) right[q.tier] = (right[q.tier] ?: 0) + 1
        }
        var sky = GoatTier.compass
        for (t in GoatTier.entries) {
            if (t == GoatTier.compass) continue
            if ((right[t] ?: 0) >= passing(total[t] ?: 0)) sky = t else break
        }
        return GoatResult(sky, GoatChooser.score, right, asked)
    }
}

/** One sitting of the test, from the first question to its end. A value: each answer gives the sitting after it. */
data class GoatTest(
    val questions: List<GoatQuestion> = GoatBank.draft,
    val answers: List<Int?> = List(questions.size) { null },
    val result: GoatResult? = null,
) {
    init { require(questions.isNotEmpty()) }

    /** The question on screen, counted from 0; null once the test has ended. */
    val at: Int? get() = if (result == null) answers.indexOfFirst { it == null }.takeIf { it >= 0 } else null
    val current: GoatQuestion? get() = at?.let { questions[it] }
    val done: Boolean get() = result != null

    /** The current question answered with option `i`. The last answer ends the test with its score. */
    fun answer(i: Int): GoatTest {
        val n = at ?: return this
        require(i >= 0 && i < questions[n].options)
        val next = answers.toMutableList().also { it[n] = i }
        return copy(answers = next, result = if (n == questions.size - 1) Goat.score(questions, next) else null)
    }

    /** "Ask the Pilot", on whatever question is showing: the test ends with the tier picked, any tier at all. The
     *  result still carries the score of the answers given so far, which nothing keeps. */
    fun askThePilot(tier: GoatTier): GoatTest {
        if (at == null) return this
        val s = Goat.score(questions, answers)
        return copy(result = GoatResult(tier, GoatChooser.pilot, s.right, s.asked))
    }
}

/** The questions, as keys. Two a tier, ten in all. */
object GoatBank {
    val draft: List<GoatQuestion> = listOf(
        GoatQuestion("goat.q.sun.seasons", GoatTier.sunAndMoon, 4, 1),
        GoatQuestion("goat.q.moon.phases", GoatTier.sunAndMoon, 4, 2),
        GoatQuestion("goat.q.planets.largest", GoatTier.solarSystem, 4, 0),
        GoatQuestion("goat.q.planets.line", GoatTier.solarSystem, 4, 3),
        GoatQuestion("goat.q.galaxy.band", GoatTier.galaxy, 4, 1),
        GoatQuestion("goat.q.galaxy.center", GoatTier.galaxy, 4, 2),
        GoatQuestion("goat.q.local.nearest", GoatTier.localGroup, 4, 0),
        GoatQuestion("goat.q.local.light", GoatTier.localGroup, 4, 3),
        GoatQuestion("goat.q.universe.hubble", GoatTier.universe, 4, 2),
        GoatQuestion("goat.q.universe.web", GoatTier.universe, 4, 1),
    )

    /** What's wrong with a bank, if anything: a tier above the compass with no question, a key used twice, or a
     *  question on the compass, which everyone gets. Empty means fine. */
    fun check(qs: List<GoatQuestion>): List<String> {
        val out = ArrayList<String>()
        for (t in GoatTier.entries) if (t > GoatTier.compass && qs.none { it.tier == t }) out.add("no question opens ${t.name}")
        if (qs.any { it.tier == GoatTier.compass }) out.add("a question on the compass")
        val keys = qs.map { it.key }
        if (keys.toSet().size != keys.size) out.add("a key used twice")
        return out
    }
}
