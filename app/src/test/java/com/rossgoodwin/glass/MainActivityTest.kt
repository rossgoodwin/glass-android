package com.rossgoodwin.glass

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.rossgoodwin.glass.core.fares.Access
import com.rossgoodwin.glass.core.place.TypedPlace
import com.rossgoodwin.glass.core.tuning.Tuning
import com.rossgoodwin.glass.core.units.TempUnit
import com.rossgoodwin.glass.declaration.DeclarationBook
import com.rossgoodwin.glass.core.declaration.Declaration
import com.rossgoodwin.glass.funnel.FunnelFlags
import com.rossgoodwin.glass.place.TypedPlaceBook
import com.rossgoodwin.glass.risk.RiskBook
import com.rossgoodwin.glass.sky.Readings
import com.rossgoodwin.glass.tuning.TuningDoor
import com.rossgoodwin.glass.units.UnitsBook
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/*
 * The app's one screen, whole, on a made-up phone: that it opens on each step of the first open as the records
 * stand, and that the declaration's delete of each row starts what it drove over. The store reaches no Play here
 * (the made-up phone has none); a pass is the debug build's pretend one.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class MainActivityTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val book get() = Book.of(app)
    private var controller: ActivityController<MainActivity>? = null

    @Before fun start() { wake(); book.prefs.edit().clear().commit(); Tuning.now = Tuning() }
    @After fun end() { controller?.pause()?.stop()?.destroy(); idle(2); TuningDoor.forget(app); Tuning.now = Tuning() }

    private fun wake() {
        try {
            val k = Class.forName("androidx.compose.ui.platform.AndroidUiDispatcher")
            val main = k.getDeclaredField("Main\$delegate").also { it.isAccessible = true }.get(null) as Lazy<*>
            val d = (main.value as kotlin.coroutines.CoroutineContext)[kotlin.coroutines.ContinuationInterceptor] ?: return
            for (f in d.javaClass.declaredFields) if (f.type == Boolean::class.javaPrimitiveType && f.name.startsWith("scheduled")) {
                f.isAccessible = true
                if (f.getBoolean(d)) f.setBoolean(d, false)
            }
        } catch (e: ReflectiveOperationException) { } catch (e: ClassCastException) { }
    }
    private fun idle(n: Int) { repeat(n) { Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) } }
    private fun settle() { idle(14) }

    /** Opens Glass with a pretend pass (`fare`: PassFlags' name for it), the records as they stand. */
    private fun open(fare: String? = "week"): MainActivity {
        val i = Intent(app, MainActivity::class.java)
        if (fare != null) i.putExtra("fare.as", fare)
        val c = Robolectric.buildActivity(MainActivity::class.java, i).setup()
        controller = c; settle()
        return c.get()
    }
    /** The records of a user past the whole first open, at the solar system's sky. */
    private fun past() {
        RiskBook(book).accept()
        FunnelFlags.apply(Intent().putExtra("funnel.at", "done"), book, debug = true)
        com.rossgoodwin.glass.apple.AppleBook.opened(book)   // the apple's first day: its introduction is behind
    }

    private fun roots(v: View, out: MutableList<RootForTest> = ArrayList()): List<RootForTest> {
        if (v is RootForTest) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) roots(v.getChildAt(i), out)
        return out
    }
    private fun nodes(a: MainActivity): List<SemanticsNode> = roots(a.window.decorView).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
    private fun tags(a: MainActivity) = nodes(a).mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }

    // ---------------------------------------------------------------- what it opens on

    @Test fun aNewPhoneOpensOnTheRiskScreenAndNothingElse() {
        val a = open(fare = null)
        assertTrue(tags(a).toString(), "risk.accept" in tags(a))
        assertFalse("settings.button" in tags(a)); assertFalse("funnel-intro" in tags(a))
        assertEquals("nothing has reached the store before \"I understand\"", Access.None, a.store.access)
    }

    @Test fun afterTheRiskScreenTheIntroductionComesBeforeTheFares() {
        RiskBook(book).accept()
        val a = open(fare = null)
        assertTrue(tags(a).toString(), "funnel-intro" in tags(a))
        assertFalse("settings.button" in tags(a))
    }

    @Test fun withAPassTheFunnelStandsWhereTheGlassWillBe() {
        RiskBook(book).accept()
        FunnelFlags.apply(Intent().putExtra("funnel.at", "opening"), book, debug = true)
        val a = open()
        assertTrue(tags(a).toString(), "funnel-opening" in tags(a))
        assertFalse("nothing of the glass's chrome yet", "settings.button" in tags(a))
    }

    /** The clock's and the battery's icons follow Glass's look, whatever the phone's own theme: dark on Brightly's paper, light on Darkly. */
    private fun iconsFollowTheLook() {
        past()
        val a = open()
        fun dark() = androidx.core.view.WindowCompat.getInsetsController(a.window, a.window.decorView).let { it.isAppearanceLightStatusBars to it.isAppearanceLightNavigationBars }
        assertEquals("light on Darkly", false to false, dark())
        com.rossgoodwin.glass.look.Look.write(book, com.rossgoodwin.glass.core.look.Mode.BRIGHTLY); settle()
        assertEquals("dark on Brightly", true to true, dark())
        com.rossgoodwin.glass.look.Look.write(book, com.rossgoodwin.glass.core.look.Mode.DARKLY); settle()
        assertEquals("and light again", false to false, dark())
    }
    @Test @Config(qualifiers = "+night") fun theBarsIconsFollowTheLookOnADarkPhone() = iconsFollowTheLook()
    @Test @Config(qualifiers = "+notnight") fun theBarsIconsFollowTheLookOnALightPhone() = iconsFollowTheLook()

    @Test fun pastTheFirstOpenItIsTheGlass() {
        past()
        val a = open()
        assertTrue(tags(a).toString(), "settings.button" in tags(a))
        assertFalse("funnel-opening" in tags(a)); assertFalse("risk.accept" in tags(a))
        assertTrue("a pass on the calendar", a.store.access is Access.Timed)
    }

    // ---------------------------------------------------------------- the declaration's deletes

    private fun delete(a: MainActivity, vararg ids: String) {
        val rows = ids.map { Declaration.row(it)!! }
        DeclarationBook.forget(book, rows)
        a.forgot(ids.toSet()); settle()
    }

    @Test fun deletingTheUnitsHandsThemBackToThePhone() {
        past(); val a = open()
        val r = Readings().also { it.wx = Readings.Wx(tempC = 20.0) }
        UnitsBook.choose(book, TempUnit.c)
        a.hand(r)
        assertEquals("the pick", "c", r.units)
        delete(a, "units")
        assertNull(UnitsBook.chosen(book))
        assertEquals("this made-up phone is set to the United States: the same readings, printed again", "f", r.units)
    }

    @Test fun deletingTheMeterBanksEveryPassStillListedAtFull() {
        past(); val a = open(fare = "hours6")
        val before = (a.store.access as Access.Hours).left
        assertTrue("some of the six hours are spent", before < 6 * 3600.0)
        delete(a, "meter")
        assertEquals(6 * 3600.0, (a.store.access as Access.Hours).left, 0.0)
    }

    @Test fun deletingTheReviewCodeBringsTheFaresBack() {
        past()
        book.prefs.edit().putString(Book.FARES_REVIEW, com.rossgoodwin.glass.core.fares.ReviewCode.DIGEST).commit()
        val a = open(fare = null)
        assertTrue("open with no pass", "settings.button" in tags(a))
        delete(a, "review")
        assertFalse(a.store.gate.boarded); assertFalse("settings.button" in tags(a))
    }

    @Test fun deletingTheTypedPlaceGivesThePlaceBackToThePhone() {
        past()
        TypedPlaceBook.keep(book, TypedPlace.Point(48.86, 2.35), 1L)
        val a = open()
        assertEquals(48.86 to 2.35, book.place())
        delete(a, "typedPlace")
        assertNull(TypedPlaceBook.typed(book))
        assertNull("this phone lets Glass read no location, so nothing would ever replace the place that was typed", book.place())
    }

    @Test fun deletingThePlaceWhileATypedOneStandsSeatsItAgain() {
        past()
        TypedPlaceBook.keep(book, TypedPlace.Point(48.86, 2.35), 1L)
        val a = open()
        delete(a, "place")
        assertEquals("the typed place is still the place", 48.86 to 2.35, book.place())
    }

    @Test fun deletingTheTuningPutsEverySwitchBackAtOnce() {
        past(); val a = open()
        assertTrue("the debug build has the panel", TuningDoor.HAS)
        com.rossgoodwin.glass.tuning.TuningBook.of(app).set("tent.hold", 5.0)
        assertEquals(5.0, Tuning.now["tent.hold"], 0.0)
        assertTrue(book.prefs.contains(Book.TUNING))
        delete(a, "tuning")
        assertEquals(Tuning(), Tuning.now)
        assertFalse(book.prefs.contains(Book.TUNING))
    }

    @Test fun deletingTheSkyChangesNothingUntilTheNextOpen() {
        past(); val a = open()
        delete(a, "sky", "funnel")
        assertTrue("nothing jumps under the open sheet", "settings.button" in tags(a))
        controller!!.pause().stop(); settle()
        controller!!.start().resume(); settle()
        assertFalse("the glass's chrome is gone", "settings.button" in tags(a))
        assertTrue(tags(a).toString(), tags(a).any { it.startsWith("funnel-") })
    }

    @Test fun everyKeptRowCanBeDeletedWithTheGlassUp() {
        past(); val a = open(fare = "hours6")
        val all = Declaration.rows.filter { it.deletable }.map { it.id }.toTypedArray()
        delete(a, *all)
        assertTrue(book.prefs.all.keys.none { k -> Declaration.rows.any { k in it.keys } && k != Book.FARES_METER && k != Book.SEED && k != Book.FIRST })
        assertNotNull(a.store.gate)
    }
}
