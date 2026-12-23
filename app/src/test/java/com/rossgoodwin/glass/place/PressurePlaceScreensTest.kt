package com.rossgoodwin.glass.place

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.instruments.TypedAltitude
import com.rossgoodwin.glass.core.place.TypedPlace
import com.rossgoodwin.glass.instruments.AltitudeBook
import com.rossgoodwin.glass.instruments.AltitudeSection
import com.rossgoodwin.glass.instruments.PressureSource
import com.rossgoodwin.glass.ui.GlassTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/*
 * Settings' Place and Altitude, composed on a made-up phone and read through their semantics: what each says for
 * where the place and Pressure's altitude come from, and what typing into each keeps.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h3000dp")
class PressurePlaceScreensTest {
    private lateinit var controller: ActivityController<ComponentActivity>
    private val activity get() = controller.get()
    private val book get() = Book.of(activity)

    @Before fun start() {
        wakeCompose()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        book.prefs.edit().clear().commit()
    }

    /**
     * Compose keeps one dispatcher for the main thread for the life of the process, and it posts to the main thread
     * only when it believes nothing of its own is posted already. Robolectric empties the main thread's queue between
     * tests. A composition an earlier test class left alive can post in real time (a timer) just before that, and
     * then the dispatcher waits for ever on a message that is gone, and nothing composed after it ever recomposes.
     * So each test here starts by telling the dispatcher nothing is posted, and posting through it once. If Compose
     * renames these fields, this does nothing, and the tests say so by failing under load.
     */
    private fun wakeCompose() {
        try {
            val c = Class.forName("androidx.compose.ui.platform.AndroidUiDispatcher")
            val lazy = c.getDeclaredField("Main\$delegate").also { it.isAccessible = true }.get(null) as Lazy<*>
            val d = (lazy.value as kotlin.coroutines.CoroutineContext)[kotlin.coroutines.ContinuationInterceptor] ?: return
            for (f in c.declaredFields) {
                if (java.lang.reflect.Modifier.isStatic(f.modifiers) || f.type != Boolean::class.javaPrimitiveType || !f.name.startsWith("scheduled")) continue
                f.isAccessible = true; f.setBoolean(d, false)
            }
            // and one thing posted through it, so whatever it held is run at the next idle
            (d as? kotlinx.coroutines.CoroutineDispatcher)?.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable {})
        } catch (e: ReflectiveOperationException) {} catch (e: ClassCastException) {}
    }

    /** The screens go before the next test: Altitude's section reads Pressure's state again each second, on a timer
     *  that runs in real time, and a composition left alive would post to the next test's main thread. */
    @After fun end() { controller.pause().stop().destroy(); settle() }

    private fun show(content: @Composable () -> Unit) { activity.setContent { GlassTheme { content() } }; settle() }
    private fun settle() { repeat(6) { shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) } }
    private fun roots(v: View, out: MutableList<RootForTest> = ArrayList()): List<RootForTest> {
        if (v is RootForTest) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) roots(v.getChildAt(i), out)
        return out
    }
    private fun nodes(): List<SemanticsNode> = roots(activity.window.decorView).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
    private fun SemanticsNode.words(): String = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: ""
    private fun tagged(tag: String): SemanticsNode? = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
    private fun SemanticsNode.press() { assertTrue(config.getOrNull(SemanticsActions.OnClick)!!.action!!.invoke()); settle() }
    private fun SemanticsNode.type(t: String) { assertTrue(config.getOrNull(SemanticsActions.SetText)!!.action!!.invoke(AnnotatedString(t))); settle() }
    private fun says(words: String) = nodes().any { it.words().contains(words) }
    private fun string(id: Int, vararg a: Any) = activity.getString(id, *a)

    // ---------------------------------------------------------------- Place
    @Test fun figuresTypedBecomeThePlaceAndClearGivesItBack() {
        var placed = 0
        show { PlaceSection(onPlaced = { placed++ }, addresses = null) }
        assertEquals(string(R.string.place_typed_off), tagged("place.typed.line")!!.words())
        assertNull("no location allowed: nothing to refresh", tagged("place.refresh"))
        assertTrue("a phone with no address service is told figures only", says(string(R.string.settings_place_note_figures)))
        assertFalse(says(string(R.string.settings_place_note)))

        tagged("place.typed.field")!!.type("Boston")
        tagged("place.typed.find")!!.press(); await { tagged("place.typed.missed") != null }
        assertEquals(string(R.string.place_typed_missed_figures), tagged("place.typed.missed")!!.words())
        assertNull(TypedPlaceBook.typed(book)); assertEquals(0, placed)

        tagged("place.typed.field")!!.type("40.7128, -74.0060")
        tagged("place.typed.find")!!.press(); await { TypedPlaceBook.typed(book) != null }
        assertEquals(TypedPlace.Point(40.71, -74.01), TypedPlaceBook.typed(book)); assertEquals(40.71 to -74.01, book.place())
        assertEquals(1, placed)
        assertEquals(string(R.string.place_typed_using, "40.71, -74.01"), tagged("place.typed.line")!!.words())

        tagged("place.typed.clear")!!.press()
        assertNull(TypedPlaceBook.typed(book)); assertNull(tagged("place.typed.clear"))
        assertNull("with the location off nothing would replace it, so it goes from the book too", book.place()); assertEquals(2, placed)
        assertEquals(string(R.string.place_typed_off), tagged("place.typed.line")!!.words())
    }

    @Test fun anAddressIsFoundByThePhonesServiceAndNeverKept() {
        val asked = ArrayList<String>()
        show { PlaceSection(onPlaced = {}, addresses = AddressFinder { asked.add(it); 51.503_363 to -0.127_625 }) }
        assertTrue(says(string(R.string.settings_place_note)))
        tagged("place.typed.field")!!.type("10 Downing Street")
        tagged("place.typed.find")!!.press(); await { TypedPlaceBook.typed(book) != null }
        assertEquals(listOf("10 Downing Street"), asked)
        assertEquals(TypedPlace.Point(51.5, -0.13), TypedPlaceBook.typed(book))
        for ((k, v) in book.prefs.all) assertFalse("$k holds the address", v.toString().contains("Downing"))
    }

    private fun await(what: () -> Boolean) {
        repeat(100) { if (what()) return; Thread.sleep(20); settle() }
        throw AssertionError("it never came")
    }

    // ---------------------------------------------------------------- Altitude
    @Test fun withNoBarometerTheSectionOnlySaysWherePressureComesFrom() {
        show { AltitudeSection(state = { PressureSource.State(false, null, false) }, metric = true, changed = {}) }
        assertEquals(string(R.string.pressure_card_none), tagged("altitude.line")!!.words())
        assertNull(tagged("altitude.field")); assertNull(tagged("altitude.more"))
    }

    @Test fun whereGlassHasAnAltitudeTheFieldFoldsAway() {
        var changed = 0
        show { AltitudeSection(state = { PressureSource.State(true, TypedAltitude.From.GROUND, false) }, metric = false, changed = { changed++ }) }
        assertEquals(string(R.string.pressure_card_altitude_ground), tagged("altitude.line")!!.words())
        assertNull("folded", tagged("altitude.field"))
        tagged("altitude.more")!!.press()
        assertTrue(says(string(R.string.altitude_closer)))
        val field = tagged("altitude.field")!!
        field.type("1000")
        assertTrue(tagged("altitude.field")!!.config.getOrNull(SemanticsActions.OnImeAction)!!.action!!.invoke()); settle()
        assertEquals("feet first, kept in meters", 305.0, AltitudeBook.typed(book.prefs)); assertEquals(1, changed)
        tagged("altitude.clear")!!.press()
        assertNull(AltitudeBook.typed(book.prefs)); assertEquals(2, changed); assertNull(tagged("altitude.clear"))
    }

    @Test fun withNoAltitudeYetTheFieldStandsOpenInTheAppsUnits() {
        AltitudeBook.keep(book.prefs, 300)
        show { AltitudeSection(state = { PressureSource.State(true, TypedAltitude.From.TYPED, false) }, metric = true, changed = {}) }
        assertEquals(string(R.string.pressure_card_altitude_typed), tagged("altitude.line")!!.words())
        assertTrue("meters first, the kept figure shown", tagged("altitude.field")!!.config.getOrNull(SemanticsProperties.EditableText)!!.text == "300")
    }
}
