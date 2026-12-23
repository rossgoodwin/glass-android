package com.rossgoodwin.glass.core.camera

/*
 * The camera sky's rules, with no platform in them: which card a press on Camera brings, and the fade of the camera's
 * picture behind the glass.
 *
 *   CameraAsk   Android can't say on its own whether it has never asked for the camera or has the user's lasting no
 *               (both read "not allowed, no reason to explain"). So the app keeps one flag, that its card has brought
 *               Android's prompt once, and the rule here reads the three together.
 *   CameraFade  in over four seconds from the first picture, out over four once the camera stops. Times on any one
 *               clock, in milliseconds.
 */
object CameraAsk {
    enum class Next {
        /** The camera is allowed: on at once. */
        START,
        /** The card before Android's prompt. */
        ASK,
        /** Android has the user's no and won't ask again: the card pointing to Settings. */
        REFUSED,
    }

    /**
     * `allowed`: Android's answer now. `asked`: the card has brought Android's prompt before (the app's record).
     * `again`: Android says a reason should be shown, which it does only after a no that still lets the app ask.
     */
    fun next(allowed: Boolean, asked: Boolean, again: Boolean): Next = when {
        allowed -> Next.START
        !asked || again -> Next.ASK
        else -> Next.REFUSED
    }
}

class CameraFade(private val fadeMs: Long = FADE_MS) {
    var on = false; private set
    private var shownAt = 0L
    private var offAt = 0L
    private var from = 0.0

    /** The camera started: nothing shows until a picture comes. */
    fun start() { on = true; shownAt = 0L }

    /** A picture came: the first one starts the fade in, from wherever a fade out had got to. */
    fun picture(now: Long) {
        if (!on || shownAt != 0L) return
        from = if (offAt != 0L) alpha(now) else 0.0
        offAt = 0L; shownAt = now
    }

    /** The camera stopped: whatever shows fades out. */
    fun stop(now: Long) {
        if (!on) return
        val a = alpha(now)
        on = false; shownAt = 0L
        offAt = if (a > 0) now else 0L; from = a
    }

    /** How far the picture shows, 0 to 1. */
    fun alpha(now: Long): Double {
        val t = fadeMs.toDouble()
        if (on && shownAt != 0L) return from + (1 - from) * ease((now - shownAt) / t)
        if (!on && offAt != 0L) return from * (1 - ease((now - offAt) / t))
        return 0.0
    }

    /** The picture has finished fading out (the last one can go). */
    fun gone(now: Long): Boolean = !on && (offAt == 0L || now - offAt >= fadeMs)

    /** A fade is under way at now. */
    fun moving(now: Long): Boolean = (on && shownAt != 0L && now - shownAt < fadeMs) || (!on && offAt != 0L && now - offAt < fadeMs)

    companion object {
        const val FADE_MS = 4000L
        fun ease(x0: Double): Double { val x = if (x0 < 0) 0.0 else if (x0 > 1) 1.0 else x0; return x * x * (3 - 2 * x) }
    }
}
