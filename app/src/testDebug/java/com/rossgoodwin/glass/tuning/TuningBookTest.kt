package com.rossgoodwin.glass.tuning

import android.app.Application
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.BuildConfig
import com.rossgoodwin.glass.core.tuning.Tuning
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The panel's keeper on a made-up phone (a Debug build, where the panel is): what it keeps, and what it tells of the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TuningBookTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @After fun back() { TuningBook.of(app).reset(); Tuning.now = Tuning() }

    @Test fun thisBuildHasThePanel() {
        assertTrue(BuildConfig.TUNING); assertFalse(BuildConfig.BETA); assertTrue(TuningDoor.HAS)
    }

    @Test fun aChangeIsInUseAtOnceAndKeptUnderOneKeyAndResetDeletesIt() {
        val prefs = Book.of(app).prefs
        var told = 0
        TuningDoor.load(app) { told++ }
        val book = TuningBook.of(app)
        assertNull(prefs.getString(TuningBook.KEY, null))
        book.set("listen.pace", 2.0); book.set("listen.dance", 0.0)
        assertEquals(2.0, Tuning.now["listen.pace"], 0.0); assertEquals(2, told)
        assertEquals("{\"listen.dance\":0,\"listen.pace\":2}", prefs.getString(TuningBook.KEY, null))
        assertEquals(book.t, Tuning.unkept(prefs.getString(TuningBook.KEY, null)!!))
        book.set("listen.pace", 1.65)
        assertEquals(listOf("listen.dance"), book.t.changed)
        TuningDoor.forget(app)
        assertNull("back at the defaults, nothing is kept", prefs.getString(TuningBook.KEY, null)); assertEquals(Tuning(), Tuning.now)
        assertEquals(setOf<String>(), prefs.all.keys.filter { it.startsWith("tuning") }.toSet())
    }

    @Test fun theFileSaysWhichPhoneAndNothingOfWhose() {
        val about = TuningBook.of(app).about
        assertEquals(setOf("model", "android", "build", "screen"), about.keys)
        assertTrue(about.getValue("screen").matches(Regex("\\d+x\\d+")))
        assertEquals(Tuning(), Tuning.read(Tuning().file(about)))
    }

    @Test fun aSlidersPlaceIsHeldToItsSteps() {
        assertEquals(0.15, stepped(0.1500000059604645, 0.01), 0.0); assertEquals(1.65, stepped(1.6621, 0.05), 0.0); assertEquals(8.0, stepped(7.8, 0.5), 0.0)
        assertEquals("0.15", show(0.15, 0.01)); assertEquals("8.0", show(8.0, 0.5)); assertEquals("3", show(3.0, 1.0)); assertEquals("0.005", show(0.005, 0.005))
    }
}
