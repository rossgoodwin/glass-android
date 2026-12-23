package com.rossgoodwin.glass.core.apple

import com.rossgoodwin.glass.core.goat.GoatTier
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/*
 * The apple's introduction, ported from Glass for iOS (GlassCore's AppleIntro). Between the sky test and the first
 * glass, the apple shows large, on its own, and runs through its week once (whole, six bites, the core) with a line or
 * two under it; then it comes back whole, and on Continue it shrinks into the middle of the glass, to the size and
 * place the glass draws it, while the ground fades away and the glass shows behind it.
 *
 * It keeps nothing of its own. The apple's record holds no first day until the glass first shows, so an empty record
 * is a user who hasn't met the apple: the introduction comes then, and again after the declaration deletes the apple's
 * row (a new apple, introduced again). Left part way, it comes back on the next open.
 *
 * Times in milliseconds from the screen's first frame.
 */
object AppleIntro {
    /** Whether the introduction is due: the glass has never shown (the apple's record holds no first day). */
    fun due(r: AppleRecord): Boolean = r.firstDay == null

    /** The apple was introduced at this open. One introduction an open, so while this is true any other first-time
     *  card waits for the next open. Held in memory only: set when the glass comes up from the introduction, cleared
     *  when Glass goes to the background. Main thread only. */
    @JvmField var thisOpen = false
    /** The introduction is on screen, the glass built underneath it: from the core's hold until the apple lands.
     *  Nothing rises on the glass meanwhile. Held in memory only; main thread only. */
    @JvmField var showing = false

    /** Whether the place's card may rise now, as far as the apple's introduction goes. At any other open, yes. At the
     *  apple's own open the card used to wait for the next, and so did the sky: the glass draws no body until it has a
     *  place, so a first glass at any sky looked like the compass's. So at the apple's open the card comes once the
     *  apple has landed, when the sky chosen is more than the compass's; the compass's own sky draws nothing that needs
     *  a place at once, and its card still waits for the next open. The rune's card waits as before. */
    fun placeCardMay(thisOpen: Boolean, showing: Boolean, sky: GoatTier): Boolean {
        if (showing) return false
        return !thisOpen || sky > GoatTier.compass
    }

    // ---------------------------------------------------------------- the script
    /** The apple fades in, whole. */
    const val IN = 700L
    /** The first line shows. */
    const val LINE1 = 1200L
    /** The week begins: a bite every STEP, from the first bite to the core. */
    const val WEEK = 3200L
    const val STEP = 650L
    /** The core held, the second line shown with it. */
    const val CORE = WEEK + STEP * (Apple.bites - 1)
    const val HOLD = 1800L
    /** Back to today, whole, with the third line and Continue. */
    const val TODAY = CORE + HOLD
    /** The glass gets built underneath while the core holds still, after its line has faded in, so the build's stall
     *  falls where nothing moves. */
    const val WARM = CORE + 600
    const val FADE = 450L

    /** The bites the large apple shows at t: whole until the week, a bite each step, the core held, then whole again
     *  (today, the first day). */
    fun taken(t: Long): Int {
        if (t < WEEK || t >= TODAY) return 0
        return min(Apple.bites, ((t - WEEK) / STEP).toInt() + 1)
    }

    /** The day the week shows at t (1 to 7), or null outside the week: day 1 is the first bite's step back, so the row
     *  reads Day 1 whole, Day 2 with one bite, through Day 7, the core. */
    fun day(t: Long): Int? = if (t >= WEEK - STEP && t < TODAY) taken(t) + 1 else null

    /** How many of the three lines show at t. */
    fun lines(t: Long): Int = if (t >= TODAY) 3 else if (t >= CORE) 2 else if (t >= LINE1) 1 else 0

    /** Continue shows once the apple is back to today. */
    fun ready(t: Long): Boolean = t >= TODAY + FADE

    /** The large apple's strength at t: fades in, dips between the core and today. */
    fun strength(t: Long): Double {
        if (t < IN) return ease(max(0L, t).toDouble() / IN)
        val d = abs((t - TODAY).toDouble()) / (FADE / 2)
        return if (t > TODAY - FADE / 2 && t < TODAY + FADE / 2) 0.25 + 0.75 * d else 1.0
    }

    // ---------------------------------------------------------------- the two places
    /** A place on the screen and a size there. */
    data class Place(val x: Double, val y: Double, val size: Double)

    /** Where the apple stands large: centred in the room above the words (top: the safe area's top; words: where the
     *  words' block begins, in the same units), as large as that room allows, and never wider than 62% of the screen.
     *  With no words measured yet, the upper half. */
    fun large(w: Double, h: Double, top: Double = 0.0, words: Double? = null): Place {
        val bottom = max(top + 1, words ?: (h * 0.55)); val room = bottom - top
        // the fruit with its stem and leaf stands about 1.1 of `size` tall; a margin of a tenth of the room
        return Place(w / 2, top + room / 2, max(1.0, min(w * 0.62, room * 0.8 / 1.1)))
    }

    /** A full-grown rune's size on the glass's 1000 units: 30 on a phone held upright, 19 otherwise. The apple stands
     *  at it. */
    fun ceiling(phone: Boolean): Double = if (phone) 30.0 else 19.0

    /** The glass's phone layout: a narrow upright screen (w and h in density-independent pixels). */
    fun phone(w: Double, h: Double): Boolean = w <= 600 && h > w

    /** Where the glass draws it: the middle of the glass, at a full-grown rune's size, in the units of w and h
     *  (density-independent pixels: the glass's 1000-unit square fits the screen's shorter side). */
    fun landing(w: Double, h: Double): Place = Place(w / 2, h / 2, ceiling(phone(w, h)) * min(w, h) / 1000)

    // ---------------------------------------------------------------- the flight
    /** How long the flight into the glass takes. */
    const val FLIGHT = 1300L

    /** The flight at one moment: the apple's place and size, its strength, and the ground's. */
    data class Flight(val x: Double, val y: Double, val size: Double, val apple: Double, val ground: Double)

    /** The flight at p (0 to 1). The size shrinks in proportion (evenly in log space), so it reads as going away
     *  rather than collapsing; the ground goes first, so the glass is there to land in; the apple hands over to the
     *  glass's own in the last fifth. */
    fun flight(p0: Double, w: Double, h: Double, from: Place? = null): Flight {
        val p = max(0.0, min(1.0, p0)); val e = ease(p)
        val a = from ?: large(w, h); val b = landing(w, h)
        val size = exp(ln(a.size) + (ln(b.size) - ln(a.size)) * e)
        // the place goes as far as the size has: something going away heads straight for the point it vanishes into,
        // so it is nearly there by the time it is nearly gone
        val k = if (a.size - b.size > 1e-9) (a.size - size) / (a.size - b.size) else e
        val apple = if (p < 0.8) 1.0 else 1 - (p - 0.8) / 0.2
        val ground = 1 - ease(min(1.0, p / 0.7))
        return Flight(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k, size, apple, ground)
    }

    /** Ease in and out (a smoothstep). */
    fun ease(x0: Double): Double { val x = max(0.0, min(1.0, x0)); return x * x * (3 - 2 * x) }
}
