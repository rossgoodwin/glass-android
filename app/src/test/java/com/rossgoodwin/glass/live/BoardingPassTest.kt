package com.rossgoodwin.glass.live

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.fares.Access
import com.rossgoodwin.glass.core.live.Live
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The boarding pass's notification: the card first, then posted, moved, swiped away, cleared. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BoardingPassTest {
    private val hour = 3_600_000L
    private var clock = 1_800_000_000_000L
    private lateinit var app: Application
    private lateinit var nm: NotificationManager
    private lateinit var pass: BoardingPass

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
        nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        Book.of(app).prefs.edit().clear().commit()
        pass = BoardingPass(app) { clock }
    }

    private fun allow() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    private fun standing(): Notification? = nm.activeNotifications.firstOrNull { it.id == BoardingPass.ID }?.notification

    @Test fun theCardComesFirstAndNothingIsPostedBeforeContinue() {
        pass.sync(Access.Timed(clock + 6 * hour))
        assertEquals(Live.Plan.Show(clock + 6 * hour), pass.asking)
        assertTrue(pass.needsPrompt())
        assertNull(standing())
        assertFalse(Book.of(app).prefs.contains(BoardingPass.CARD))
    }

    @Test fun continueAndAllowPostsIt() {
        val until = clock + 6 * hour
        pass.sync(Access.Timed(until))
        allow()
        pass.answered(true)
        assertNull(pass.asking)
        assertTrue(Book.of(app).prefs.getBoolean(BoardingPass.CARD, false))
        val n = standing()
        assertNotNull(n); n!!
        assertEquals(app.getString(R.string.live_pass), n.extras.getString(Notification.EXTRA_TITLE))
        assertTrue("ongoing", n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals("Android counts down to the pass's end", until, n.`when`)
        assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals("and clears it then", 6 * hour, n.timeoutAfter)
        assertEquals(BoardingPass.CHANNEL, n.channelId)
        assertEquals("quiet: its own low-importance channel", NotificationManager.IMPORTANCE_LOW, nm.getNotificationChannel(BoardingPass.CHANNEL).importance)
    }

    @Test fun aNoOnAndroidsPromptPostsNothingAndTheCardStaysAway() {
        pass.sync(Access.Timed(clock + 6 * hour))
        pass.answered(false)
        assertNull(standing()); assertNull(pass.asking)
        pass.sync(Access.Timed(clock + 6 * hour))
        assertNull("asked once", pass.asking); assertNull(standing())
    }

    @Test fun onceSeenItStartsByItselfInThePasssLastEightHours() {
        allow()
        Book.of(app).prefs.edit().putBoolean(BoardingPass.CARD, true).commit()
        val until = clock + 24 * hour
        pass.sync(Access.Timed(until))
        assertNull("more than eight hours left: nothing yet", standing())
        clock += 17 * hour
        pass.sync(Access.Timed(until))
        assertNotNull(standing()); assertNull(pass.asking)
        // a pass bought on top moves the end
        pass.sync(Access.Timed(until + hour))
        assertEquals(until + hour, standing()!!.`when`)
    }

    @Test fun untimedGlassAndNoPassGetNone() {
        allow()
        Book.of(app).prefs.edit().putBoolean(BoardingPass.CARD, true).commit()
        pass.sync(Access.Timed(clock + hour))
        assertNotNull(standing())
        pass.sync(Access.Forever)
        assertNull("cleared", standing())
        pass.sync(Access.Timed(clock + hour))
        pass.sync(Access.Expired(clock))
        assertNull("cleared when the pass ends", standing())
        pass.sync(Access.None); assertNull(standing()); assertNull(pass.asking)
    }

    @Test fun startAndStop() {
        allow()
        pass.start(clock + hour)
        assertNotNull(standing())
        pass.stop()
        assertNull(standing())
        pass.start(clock)
        assertNull("nothing for a pass already over", standing())
    }

    @Test fun aSwipeHoldsForThatPassOnly() {
        allow()
        Book.of(app).prefs.edit().putBoolean(BoardingPass.CARD, true).commit()
        val until = System.currentTimeMillis() + 5 * hour
        clock = System.currentTimeMillis()
        pass.sync(Access.Timed(until))
        assertNotNull(standing())
        // the user swipes it away: Android sends the notification's delete intent
        nm.cancel(BoardingPass.ID)
        BoardingPass.Swiped().onReceive(app, Intent().putExtra("until", until))
        assertEquals(until, Book.of(app).prefs.getLong(BoardingPass.GONE, 0))
        pass.sync(Access.Timed(until))
        assertNull("swiped away: not brought back", standing())
        pass.sync(Access.Timed(until + hour))
        assertNotNull("a pass bought on top brings it back", standing())
    }

    // ---------------------------------------------------------------- hours of use
    private fun seen() { allow(); Book.of(app).prefs.edit().putBoolean(BoardingPass.CARD, true).commit() }

    @Test fun hoursOfUseShowTheirTimeLeftStandingStill() {
        seen()
        pass.sync(Access.Hours(23 * 3600.0), banked = 1)
        val n = standing()!!
        assertEquals(app.getString(R.string.live_use), n.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("the hours and minutes of use left", "23:00", n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT).toString())
        assertFalse("nothing counts them down while Glass is hidden", n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals("and nothing clears it by the calendar", 0L, n.timeoutAfter)
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        // as the meter runs, the figure is set again
        pass.sync(Access.Hours(5 * 3600.0 + 41 * 60 + 60), banked = 1)
        assertEquals("5:42", standing()!!.extras.getCharSequence(Notification.EXTRA_SUB_TEXT).toString())
        pass.sync(Access.Expired(null), banked = 1)
        assertNull("cleared when the hours run out", standing())
    }

    @Test fun theCardComesFirstForHoursOfUseToo() {
        pass.sync(Access.Hours(6 * 3600.0), banked = 1)
        assertEquals(Live.Plan.Use(6 * 3600.0), pass.asking); assertNull(standing())
        allow(); pass.answered(true)
        assertNotNull(standing()); assertNull(pass.asking)
    }

    @Test fun aSwipeOnTheHoursHoldsUntilMoreAreBought() {
        seen()
        pass.sync(Access.Hours(900.0), banked = 2)
        assertNotNull(standing())
        nm.cancel(BoardingPass.ID)
        BoardingPass.Swiped().onReceive(app, Intent().putExtra("banked", 2))
        assertEquals("the count of passes banked, under the same key", 2L, Book.of(app).prefs.getLong(BoardingPass.GONE, -1))
        pass.sync(Access.Hours(840.0))
        assertNull("swiped away: not brought back, the count as last told", standing())
        pass.sync(Access.Hours(840.0 + 6 * 3600), banked = 3)
        assertNotNull("a pass bought on top brings it back", standing())
        // and the hours' swipe says nothing of a pass on the calendar
        nm.cancel(BoardingPass.ID)
        BoardingPass.Swiped().onReceive(app, Intent().putExtra("banked", 3))
        pass.sync(Access.Timed(clock + hour), banked = 3)
        assertNotNull(standing())
    }

    @Test fun theDeclarationsDeleteClearsItAndForgets() {
        allow()
        pass.sync(Access.Timed(clock + hour)); pass.answered(true)
        Book.of(app).prefs.edit().putLong(BoardingPass.GONE, 1).commit()
        pass.forget()
        assertNull(standing())
        assertFalse(Book.of(app).prefs.contains(BoardingPass.CARD)); assertFalse(Book.of(app).prefs.contains(BoardingPass.GONE))
    }

    @Test fun theMoonHasAName() {
        // 2026-11-24 was a full Moon, 2026-12-09 a new one
        assertEquals(R.string.live_moon_full, BoardingPass.moonWords(1_795_502_820_000))
        assertEquals(R.string.live_moon_new, BoardingPass.moonWords(1_796_774_400_000))
    }
}
