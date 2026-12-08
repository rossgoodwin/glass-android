package com.rossgoodwin.glass.core.runes

/*
 * When the user meets their rune (GlassCore's RuneIntro, in RuneStart.swift): its card comes 8 seconds into the glass,
 * once only, and never at the app's first open, which has its own introductions; so it comes at the second open. The
 * 8 seconds are counted from when the glass shows with the app in front, started again on each visit; a user who
 * leaves before then meets the rune 8 seconds into their next visit. Times are milliseconds on any steady clock.
 */
class RuneIntro {
    /** When the glass came on screen this visit; null while it isn't showing. */
    var since: Long? = null
        private set

    /** The glass on screen with the app in front, or not. Leaving starts the count again next time. */
    fun showing(on: Boolean, now: Long) {
        if (!on) since = null else if (since == null) since = now
    }

    /** How long until the rune is due, 0 if it's due now; null if it never will be this visit (met already, the
     *  app's first open, or the glass isn't showing). */
    fun left(met: Boolean, firstOpen: Boolean, now: Long): Long? {
        val t = since
        if (met || firstOpen || t == null) return null
        return maxOf(0L, WAIT - (now - t))
    }

    fun due(met: Boolean, firstOpen: Boolean, now: Long): Boolean = left(met, firstOpen, now) == 0L

    companion object {
        const val WAIT = 8000L
    }
}
