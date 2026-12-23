package com.rossgoodwin.glass.fares

import android.content.Intent
import android.net.Uri
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.fares.Meter
import com.rossgoodwin.glass.core.fares.Pass
import com.rossgoodwin.glass.core.fares.PassClock
import com.rossgoodwin.glass.core.fares.Purchase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The meter's record on the phone, the debug launch's pretend pass, and the address "Have a code?" opens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MeterBookTest {
    private val app = RuntimeEnvironment.getApplication()
    private val t0 = 1_800_000_000_000L
    private val hour = 3600.0

    @Before fun setUp() { Book.of(app).prefs.edit().clear().commit() }

    @Test fun theRecordRoundTripsThroughThePhonesOwnPreferences() {
        val book = MeterBook.of(app)
        assertNull("a phone with no record", book.record())
        val a = Purchase(Pass.HOURS, t0); val b = Purchase(Pass.DAY, t0 + 5); val c = Purchase(Pass.HOURS, t0 + 9, copy = 1)
        val m = Meter()
        m.listed(listOf(a, b, c)); m.spend(1234.5); m.use(a.key); m.listed(listOf(b))   // a used up by the app, c refunded
        book.keep(m)
        assertEquals(m, book.record())
        assertEquals(setOf(MeterBook.KEY), Book.of(app).prefs.all.keys)
        assertEquals("fares.meter", MeterBook.KEY)
    }

    @Test fun theRecordHoldsTheHoursThemselves() {
        val m = Meter(); m.read(listOf(Purchase(Pass.HOURS, t0))); m.spend(hour)
        val kept = MeterBook.read(MeterBook.json(m))!!
        assertEquals(5 * hour, kept.left, 0.0)
        assertEquals(listOf("hours6@1800000000000"), kept.seen)
        assertFalse("a pass already banked is never banked again", kept.read(listOf(Purchase(Pass.HOURS, t0))))
    }

    @Test fun anythingThatIsntARecordCountsAsNone() {
        assertNull(MeterBook.read(null))
        assertNull(MeterBook.read("not a meter"))
        assertNull(MeterBook.read("{}"))
        assertNull("a bank below nothing isn't a record", MeterBook.read("""{"left":-5,"seen":[],"back":[]}"""))
        assertEquals("the plain record, as iOS writes it", 60.0, MeterBook.read("""{"left":60,"seen":["1@5"],"back":[]}""")!!.left, 0.0)
    }

    // ---------------------------------------------------------------- the debug launch's pretend pass
    private fun store() = Store(FakeBilling { t0 }, now = { t0 }, later = { _, _ -> {} }, uptime = { 0.0 })

    @Test fun aDebugLaunchCanHoldAnyPass() {
        val six = store()
        assertTrue(PassFlags.apply(Intent().putExtra(PassFlags.AS, "hours6"), six, now = t0, debug = true))
        assertEquals("P-05:42", six.passClock.figures(t0))
        val used = store()
        PassFlags.apply(Intent().putExtra(PassFlags.AS, "day").putExtra(PassFlags.USED, "2"), used, now = t0, debug = true)
        assertEquals("P-22:00", used.passClock.figures(t0))
        val week = store()
        PassFlags.apply(Intent().putExtra(PassFlags.AS, "week").putExtra(PassFlags.SINCE, "1.5").putExtra(PassFlags.BANK, true), week, now = t0, debug = true)
        assertEquals("P+1d 12:00", week.passClock.figures(t0))
        assertEquals("the six hours wait under the week", 6 * hour, week.meter.left, 0.0)
        val forever = store()
        PassFlags.apply(Intent().putExtra(PassFlags.AS, "forever"), forever, now = t0, debug = true)
        assertEquals(PassClock.Supporter, forever.passClock)
    }

    @Test fun thePretendPassIsAbsentOutsideADebugBuild() {
        val s = store()
        assertFalse(PassFlags.apply(Intent().putExtra(PassFlags.AS, "forever"), s, now = t0, debug = false))
        assertFalse(PassFlags.apply(Intent(), s, now = t0, debug = true))
        assertFalse(PassFlags.apply(Intent().putExtra(PassFlags.AS, "decade"), s, now = t0, debug = true))
        assertFalse(s.gate.boarded)
    }

    // ---------------------------------------------------------------- "Have a code?"
    @Test fun aCodeIsRedeemedOnGooglePlaysOwnScreenAndNoCodeIsInTheAddress() {
        assertEquals(Uri.parse("https" + "://play.google.com/redeem"), Redeem.address)
        assertNull(Redeem.address.query)
        val i = Redeem.intent()
        assertEquals(Intent.ACTION_VIEW, i.action); assertEquals(Redeem.address, i.data)
        assertNull("no code, and nothing else, rides along", i.extras)
    }
}
