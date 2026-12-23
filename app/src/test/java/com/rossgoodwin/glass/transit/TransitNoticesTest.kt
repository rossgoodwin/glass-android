package com.rossgoodwin.glass.transit

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.transit.Posting
import com.rossgoodwin.glass.core.transit.Postings
import com.rossgoodwin.glass.core.transit.Warning
import org.junit.After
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

/** What Trip leaves with Android: planned from the flight kept, replaced when it changes, taken back when it may not
 *  be shown or the declaration deletes it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransitNoticesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = Book.of(app).prefs

    /** Android's notifications and alarms, stood in for. */
    private class Center(var granted: Boolean = true, var prompts: Boolean = false) : TransitNoticeCenter {
        val waiting = LinkedHashMap<String, Pair<Posting, Double>>()
        var cleared = 0
        override fun granted() = granted
        override fun prompts() = prompts
        override fun pending() = waiting.keys.toList()
        override fun add(p: Posting, after: Double) { waiting[p.id] = p to after }
        override fun remove(ids: List<String>) { for (i in ids) waiting.remove(i) }
        override fun clearShown() { cleared++ }
    }

    private var now = TransitFixtures.T
    private fun notices(c: TransitNoticeCenter) = TransitNotices(app, c).also { it.clock = { now } }

    @Before fun setUp() { prefs.edit().clear().commit(); now = TransitFixtures.T; TransitGate.deck = null }
    @After fun tearDown() { TransitGate.drop() }

    @Test fun aPlanLeavesOneNoticeAtItsHold() {
        val c = Center(); val n = notices(c)
        TransitBook.keep(prefs, TransitFixtures.planned())
        n.leave()
        assertEquals(TransitNotices.Status.AUTHORIZED, n.allowed)
        assertEquals(listOf(Postings.prefix + "arrival.0"), c.pending())
        val (p, after) = c.waiting.values.first()
        assertEquals(Posting.Tap.ARRIVAL, p.tap)
        assertTrue(p.body.isNotBlank()); assertTrue(p.title.isNotBlank())
        assertTrue("due while the craft is still on its way", after > 0)
        assertEquals(n.left, listOf(p))
        for (id in c.pending()) assertTrue("every name is one the system center can find again", id in TransitSystemCenter.names)
    }

    @Test fun aCrashAheadLeavesItsNoticeAndTheOneWarningChosen() {
        val c = Center(); val n = notices(c)
        TransitBook.keep(prefs, TransitFixtures.doomed(lead = 1_200.0))
        n.leave()
        assertEquals(listOf(Postings.prefix + "crash"), c.pending())
        assertNull(TransitBook.warned(prefs))
        TransitBook.warn(prefs, Warning.FIVE)
        n.leave()
        assertEquals(setOf(Postings.prefix + "crash", Postings.prefix + "warning"), c.pending().toSet())
        assertNotNull("the warning left is kept, so the approach is warned of once", TransitBook.warned(prefs))
        val warning = c.waiting[Postings.prefix + "warning"]!!; val crash = c.waiting[Postings.prefix + "crash"]!!
        assertTrue("the warning comes before the crash", warning.second < crash.second)
        for (id in c.pending()) assertTrue(id in TransitSystemCenter.names)
    }

    @Test fun whatNoLongerHoldsIsTakenBack() {
        val c = Center(); val n = notices(c)
        TransitBook.keep(prefs, TransitFixtures.planned())
        n.leave()
        assertEquals(1, c.pending().size)
        // the plan is cleared: the craft holds, and nothing is due
        TransitBook.keep(prefs, TransitFixtures.holding())
        n.leave()
        assertTrue(c.pending().isEmpty()); assertTrue(n.left.isEmpty())
        // no flight at all
        TransitBook.keep(prefs, TransitFixtures.planned()); n.leave()
        TransitBook.forgetFlight(prefs); n.leave()
        assertTrue(c.pending().isEmpty())
    }

    @Test fun refusedLeavesNothingAndSaysSo() {
        val c = Center(granted = true); val n = notices(c)
        TransitBook.keep(prefs, TransitFixtures.planned())
        n.leave()
        c.granted = false
        n.leave()
        assertTrue("nothing of Trip's stays with Android", c.pending().isEmpty())
        assertEquals(TransitNotices.Status.DENIED, n.allowed)
    }

    @Test fun theCardComesOnceBeforeAndroidsPromptAndNeverWhenTheAnswerIsIn() {
        val c = Center(granted = false, prompts = true); val n = notices(c)
        n.read()
        assertEquals(TransitNotices.Status.NOT_DETERMINED, n.allowed)
        n.matters()
        assertTrue(n.card)
        // Continue, and Android's prompt allowed
        c.granted = true; c.prompts = false
        n.answered()
        assertFalse(n.card); assertTrue(TransitBook.asked(prefs)); assertEquals(TransitNotices.Status.AUTHORIZED, n.allowed)
        n.matters()
        assertFalse("allowed already: no card", n.card)
        // refused at the prompt instead: asked once, and never again
        val d = Center(granted = false, prompts = true); val m = notices(d)
        m.matters()
        assertEquals("the card was seen", TransitNotices.Status.DENIED, m.allowed)
        assertFalse(m.card)
    }

    @Test fun theDeclarationsDeleteTakesEverythingBack() {
        val c = Center(); val n = notices(c)
        TransitBook.keep(prefs, TransitFixtures.doomed(lead = 1_200.0)); TransitBook.warn(prefs, Warning.FIVE)
        n.leave()
        assertEquals(2, c.pending().size)
        TransitBook.forgetNotices(prefs)
        n.forgot(setOf("tripNotices"))
        assertTrue(c.pending().isEmpty()); assertTrue(n.left.isEmpty()); assertEquals(1, c.cleared)
        assertNull(TransitBook.warned(prefs))
    }

    @Test fun aTappedNoticeOpensTrip() {
        val n = notices(Center())
        assertFalse(n.tapped(Intent()))
        assertNull(TransitGate.deck)
        val i = Intent().putExtra(TransitSystemCenter.KIND, Posting.Tap.ARRIVAL.key)
        assertTrue(n.tapped(i))
        assertNotNull(TransitGate.deck)
        assertFalse("read once", n.tapped(i))
    }

    // ---------------------------------------------------------------- Android's own
    @Test fun theSystemCenterLeavesAlarmsItCanFindAndTakeBack() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val c = TransitSystemCenter(app)
        assertTrue(c.granted()); assertFalse(c.prompts())
        assertTrue(c.pending().isEmpty())
        val n = TransitNotices(app, c).also { it.clock = { now } }
        TransitBook.keep(prefs, TransitFixtures.doomed(lead = 1_200.0)); TransitBook.warn(prefs, Warning.FIVE)
        n.leave()
        assertEquals(setOf(Postings.prefix + "crash", Postings.prefix + "warning"), c.pending().toSet())
        val alarms = shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).scheduledAlarms
        assertEquals(2, alarms.size)
        for (a in alarms) assertEquals("inexact, and allowed while the phone idles", AlarmManager.RTC_WAKEUP, a.type)
        c.remove(c.pending())
        assertTrue(c.pending().isEmpty())
    }

    @Test fun aNoticeComeDueIsShownUnlessTripIsUpInFront() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val id = Postings.prefix + "crash"
        val due = Intent(app, TransitNotices.Due::class.java).putExtra(TransitSystemCenter.ID, id).putExtra(TransitSystemCenter.TITLE, "The flight is over")
            .putExtra(TransitSystemCenter.BODY, "The craft entered the Moon.").putExtra(TransitSystemCenter.KIND, Posting.Tap.CRASH.key)
        TransitGate.front = true; TransitGate.open(app)
        TransitNotices.Due().onReceive(app, due)
        assertTrue("the screen says it", nm.activeNotifications.isEmpty())
        TransitGate.front = false
        TransitNotices.Due().onReceive(app, due)
        val shown = nm.activeNotifications.single()
        assertEquals(id, shown.tag); assertEquals(TransitSystemCenter.NOTE, shown.id)
        assertEquals(TransitSystemCenter.CHANNEL, shown.notification.channelId)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, nm.getNotificationChannel(TransitSystemCenter.CHANNEL).importance)
        // a name that is not Trip's is nobody's
        TransitNotices.Due().onReceive(app, Intent().putExtra(TransitSystemCenter.ID, "other.thing"))
        assertEquals(1, nm.activeNotifications.size)
        TransitSystemCenter(app).clearShown()
        assertTrue(nm.activeNotifications.isEmpty())
    }
}
