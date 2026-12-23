package com.rossgoodwin.glass.core.listen

/*
 * Listen and Battery Saver: Battery Saver holds Listen back, and the user always sees why.
 *
 *   - Listen on when Battery Saver comes on (or still on from the last open): paused. The notice ("Battery Saver on",
 *     "Listen paused") stands for as long as the pause does: until Battery Saver goes off (Listen back, from where it
 *     was) or Listen goes off (a press, the glass leaving the screen).
 *   - Listen chosen while Battery Saver is on (the microphone or the songs): it doesn't start, and isn't left on and
 *     paused with its switch lit, where the next press would turn it off and take the notice with it. The notice
 *     shows at once and holds for HOLD seconds, a choice again holding it afresh; it goes sooner if Battery Saver goes
 *     off, since it would no longer be true. Nothing is kept by a held choice.
 *
 * Why a hold and not until Battery Saver goes off, for a choice: turning Battery Saver off means leaving the glass,
 * which stops Listen anyway, and a notice standing for hours over the glass for something not running would outstay
 * its news. Why HOLD is 6 s: long enough to read two short lines after looking up from the row that was pressed, and
 * longer than "No sound came through this time." (4 s), which follows Listen's own failing and not the user's press;
 * and every press shows it again.
 */
object ListenPower {
    /** Seconds the notice holds after a choice held back by Battery Saver. */
    const val HOLD = 6.0

    /** What a choice of source does. */
    enum class Choice {
        /** On its way: the card the first time, Android's prompt, or straight on. */
        GO,
        /** Held back by Battery Saver: the notice, and Listen stays off. */
        HELD,
    }

    /** A choice from the row (Listen off): held back while Battery Saver is on. */
    fun choose(low: Boolean): Choice = if (low) Choice.HELD else Choice.GO

    /** Whether the notice shows: Listen on and paused, or within HOLD of a held choice, in both cases only while
     *  Battery Saver is still on. heldAt: when the last held choice was made (null if none), `now` on the same clock,
     *  both in seconds. */
    fun notice(on: Boolean, low: Boolean, heldAt: Double?, now: Double): Boolean {
        if (!low) return false
        if (on) return true
        val t = heldAt ?: return false
        return now >= t && now - t < HOLD
    }
}
