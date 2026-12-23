package com.rossgoodwin.glass.core.transit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A notice's window: it ends at the notice's time, Android lets it stand as asked, and early wakes run out fast. */
class NoticeWindowTest {
    private val now = 1_800_000_000_000L
    private val waits = listOf(10_001L, 11_000L, 12_345L, 20_000L, 32_000L, 60_000L, 110_000L, 299_999L, 300_000L, 600_000L, 1_399_999L,
        1_400_000L, 1_400_001L, 1_800_000L, 3_600_000L, 86_400_000L, 7 * 86_400_000L)

    @Test fun insideTenSecondsTheNoticeIsShown() {
        for (w in listOf(-60_000L, 0L, 1L, 5_000L, 10_000L)) assertNull(NoticeWindow.before(now, now + w), "$w ms off")
        assertNotNull(NoticeWindow.before(now, now + 10_001))
    }

    @Test fun theWindowEndsAtTheNoticesTimeAndNeverAfter() {
        for (w in waits) {
            val win = NoticeWindow.before(now, now + w)!!
            assertTrue(win.end <= now + w, "$w: ends ${win.end - now - w} ms after")
            assertTrue(win.end >= now + w - 2, "$w: ends ${now + w - win.end} ms before")
            assertTrue(win.start >= now + NoticeWindow.SOONEST, "$w: starts sooner than Android starts any alarm")
            assertTrue(win.length > 0)
        }
    }

    /** Android makes a window longer only if it is shorter than its floor. The floor is worked out when Android takes
     *  the alarm, a moment after the app asked, when the start is a little nearer and the floor a little lower. */
    @Test fun androidLetsTheWindowStandAsAsked() {
        for (w in waits) for (lag in listOf(0L, 3L, 250L)) {
            val win = NoticeWindow.before(now, now + w)!!
            assertTrue(win.length >= NoticeWindow.least(now + lag, win.start), "$w ms off, taken $lag ms later: made longer, so it would end late")
        }
    }

    @Test fun farOffItOpensTenMinutesBeforeAndNearerAtFourSeventhsOfTheWait() {
        val far = NoticeWindow.before(now, now + 3_600_000)!!
        assertEquals(NoticeWindow.Window(now + 3_000_000, 600_000), far)
        val edge = NoticeWindow.before(now, now + 1_400_000)!!
        assertEquals(NoticeWindow.Window(now + 800_000, 600_000), edge)
        // five minutes off: opens 171 s in, 129 s long
        val five = NoticeWindow.before(now, now + 300_000)!!
        assertEquals(now + 171_428, five.start); assertEquals(128_571, five.length)
    }

    /** The worst case: every alarm comes the moment its window opens. */
    @Test fun earlyWakesRunOutInSevenAtMost() {
        for (w in waits) {
            var t = now; var wakes = 0
            while (true) {
                val win = NoticeWindow.before(t, now + w) ?: break
                t = win.start; wakes++
                assertTrue(wakes <= 7, "$w ms off: more than seven wakes")
            }
            assertTrue(now + w - t in 0..NoticeWindow.NEAR, "$w: shown ${now + w - t} ms before its time")
        }
    }

    /** The best case: every alarm comes as its window closes, so the first wake is the notice's time. */
    @Test fun anAlarmAtItsWindowsEndIsTheNotice() {
        for (w in waits) assertNull(NoticeWindow.before(NoticeWindow.before(now, now + w)!!.end, now + w))
    }
}
