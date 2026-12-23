package com.rossgoodwin.glass.core.transit

/*
 * When a notice is left with Android so that it lands at its time and not after it, with no exact-alarm permission.
 *
 * Android's own rule for an alarm left with a window (AlarmManager.setWindow, for an app that targets Android 12 or
 * later): the window may be no shorter than ten minutes, or three quarters of the time from now to the window's
 * start, whichever is less; a shorter one is made that long. And no alarm starts sooner than five seconds from now.
 * So a window can end exactly at a notice's time, but it opens well before it: ten minutes before, for a notice
 * more than 23 minutes 20 seconds off, and 3/7 of the wait before, for a nearer one.
 *
 * A notice shown ten minutes early would say what is not yet true. So an alarm that comes early is not the notice:
 * it is left again, with a new window that also ends at the notice's time, and is shorter since the time is nearer.
 * Each early wake leaves at most 3/7 of the wait before it, so the wait shrinks fast (ten minutes, then at most
 * 4 min 17 s, 1 min 50 s, 47 s, 20 s, 9 s), and inside the last ten seconds the notice is shown. A notice lands
 * no later than its time and at most ten seconds before it, in at most seven wakes, while the phone is awake or
 * lightly asleep.
 *
 * A window's alarm is held back while the phone idles deeply (Doze). The app leaves a second, plain alarm at the
 * notice's time that Android allows while idle; whichever comes first with the time reached shows the notice and
 * takes the other back. That is the app's part; the arithmetic is here.
 */
object NoticeWindow {
    /** Android's floor for a window, ms: ten minutes (its `min_window`). */
    const val FLOOR = 600_000L
    /** The share of the time to a window's start that the window may be as short as, as a fraction: 3/4. */
    private const val SHARE_NUM = 3L
    private const val SHARE_DEN = 4L
    /** The soonest Android starts any alarm, ms from now (its `min_futurity`). */
    const val SOONEST = 5_000L
    /** Inside this of its time, ms, a notice is shown: no window that ends at its time can be left any more. */
    const val NEAR = 10_000L

    /** A window as AlarmManager.setWindow takes it: its start, and its length. All in ms, the wall's. */
    data class Window(val start: Long, val length: Long) {
        val end: Long get() = start + length
    }

    /** The shortest window Android lets stand for one that starts at `start`, asked at `now`. */
    fun least(now: Long, start: Long): Long = minOf((start - now) * SHARE_NUM / SHARE_DEN, FLOOR)

    /**
     * The window to leave at `now` for a notice due at `due`: the shortest Android lets stand that ends at `due`.
     * Null when the notice is inside NEAR of its time, or past it: it is shown now.
     */
    fun before(now: Long, due: Long): Window? {
        val wait = due - now
        if (wait <= NEAR) return null
        // the window's start, `far` from now: far + min(FLOOR, 3/4 far) = wait
        val far = if (wait - FLOOR >= FLOOR * SHARE_DEN / SHARE_NUM) wait - FLOOR else wait * 4 / 7
        val start = now + maxOf(far, SOONEST)
        return Window(start, maxOf(1L, minOf(least(now, start), due - start)))
    }
}
