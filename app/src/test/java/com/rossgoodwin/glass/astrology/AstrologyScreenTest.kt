package com.rossgoodwin.glass.astrology

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.astrology.Astrology
import com.rossgoodwin.glass.core.astrology.AstrologyRecord
import com.rossgoodwin.glass.core.astrology.BirthDate
import com.rossgoodwin.glass.core.astrology.ZodiacDraw
import com.rossgoodwin.glass.core.astrology.ZodiacRead
import com.rossgoodwin.glass.ui.GlassTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.concurrent.TimeUnit

/*
 * The Astrology view, composed on a made-up phone and read as TalkBack reads it, through its semantics (as
 * ScreensTest reads the others). What it says, what it labels, and what each control keeps; how it looks over the
 * glass is for a real phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h6000dp")
class AstrologyScreenTest {
    private lateinit var controller: ActivityController<ComponentActivity>
    private val activity get() = controller.get()
    private val book get() = Book.of(activity)
    private var changed = 0
    private var done = 0
    private val d = BirthDate(1984, 3, 14)

    @Before fun start() {
        Locale.setDefault(Locale.US)
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        book.prefs.edit().clear().commit()
        changed = 0; done = 0
    }

    private fun show(roll: Long = 4242) {
        activity.setContent { GlassTheme { AstrologyRows(onChanged = { changed++ }, onDone = { done++ }, roll = { roll }) } }; settle()
    }
    private fun settle() { repeat(6) { shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) } }
    private fun roots(v: View, out: MutableList<RootForTest> = ArrayList()): List<RootForTest> {
        if (v is RootForTest) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) roots(v.getChildAt(i), out)
        return out
    }
    private fun nodes(): List<SemanticsNode> = roots(activity.window.decorView).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
    private fun SemanticsNode.words(): String = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: ""
    private fun SemanticsNode.tag(): String? = config.getOrNull(SemanticsProperties.TestTag)
    private fun SemanticsNode.press() { assertTrue("${tag()} can be pressed", config.getOrNull(SemanticsActions.OnClick)!!.action!!.invoke()); settle() }
    private fun tagged(tag: String): SemanticsNode = nodes().firstOrNull { it.tag() == tag } ?: throw AssertionError("nothing tagged $tag among ${nodes().mapNotNull { it.tag() }}")
    private fun has(tag: String) = nodes().any { it.tag() == tag }
    private fun says(words: String) = nodes().any { it.words() == words }
    private fun on(tag: String) = tagged(tag).config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On
    private fun chosen(tag: String) = tagged(tag).config.getOrNull(SemanticsProperties.Selected) == true

    @Test fun withNoDateTheViewAsksAndKeepsNothing() {
        show()
        assertNotNull(nodes().first { it.words() == "Astrology" }.config.getOrNull(SemanticsProperties.Heading))
        assertEquals("Zodiac on the glass", tagged("astrology.switch").words())
        assertEquals(Role.Switch, tagged("astrology.switch").config.getOrNull(SemanticsProperties.Role))
        assertFalse(on("astrology.switch"))
        assertEquals("January 1, 1990", tagged("astrology.choosing").words())
        assertEquals("Use this date", tagged("astrology.give").words())
        assertEquals("I’d rather not say", tagged("astrology.decline").words())
        assertTrue(says("No zodiac shows without a birth date. Glass keeps yours on this phone and sends it nowhere."))
        assertFalse(has("astrology.date")); assertFalse(has("astrology.picked")); assertFalse(has("astrology.sun"))
        // the defaults, shown as chosen
        assertTrue(chosen("astrology.read.trop")); assertFalse(chosen("astrology.read.sid")); assertFalse(chosen("astrology.read.con"))
        assertTrue(chosen("astrology.draw.hoop")); assertFalse(chosen("astrology.draw.ring"))
        assertFalse(on("astrology.houses"))
        assertEquals("Tropical signs", tagged("astrology.read.trop").words())
        assertEquals("Sidereal signs (Lahiri)", tagged("astrology.read.sid").words())
        assertEquals("Constellations, Ophiuchus included", tagged("astrology.read.con").words())
        assertEquals("True bearings, a hoop in the sky", tagged("astrology.draw.hoop").words())
        assertEquals("The traditional chart, a flat ring", tagged("astrology.draw.ring").words())
        assertEquals("Placidus houses", tagged("astrology.houses").words())
        for (n in nodes().filter { it.config.getOrNull(SemanticsActions.OnClick) != null }) assertTrue("a control with no label (tag ${n.tag()})", n.words().isNotBlank())
        assertTrue("looking keeps nothing", book.prefs.all.isEmpty())
        assertEquals(0, changed)
        tagged("astrology.done").press()
        assertEquals(1, done)
    }

    @Test fun aGivenDateIsKeptAndTheZodiacGoesOn() {
        show()
        tagged("astrology.give").press()
        assertEquals(Astrology.given(AstrologyRecord(), BirthDate(1990, 1, 1)), AstrologyBook.record(book))
        assertEquals(1, changed)
        assertTrue(on("astrology.switch"))
        assertEquals("January 1, 1990", tagged("astrology.date").words())
        assertFalse("given, not picked", has("astrology.picked"))
        assertEquals("Read this way, your Sun stood in Capricorn.", tagged("astrology.sun").words())
        assertFalse(has("astrology.give")); assertFalse(has("astrology.decline"))
        // the switch off keeps the date; on again shows it, with nothing picked
        tagged("astrology.switch").press()
        assertFalse(on("astrology.switch"))
        assertEquals(AstrologyRecord(on = false, birth = BirthDate(1990, 1, 1)), AstrologyBook.record(book))
        tagged("astrology.switch").press()
        assertTrue(Astrology.shows(AstrologyBook.record(book))); assertFalse(AstrologyBook.record(book).picked)
        assertEquals(3, changed)
    }

    @Test fun aRefusedDateGetsOnePickedAndIsTold() {
        show(roll = 4242)
        tagged("astrology.decline").press()
        val r = AstrologyBook.record(book)
        assertEquals(Astrology.declined(AstrologyRecord(), 4242, AstrologyBook.thisYear()), r)
        assertTrue(r.picked && Astrology.shows(r))
        val line = tagged("astrology.picked")
        assertEquals("You kept your birthday to yourself, so the Pilot assigned you one: ${AstrologyBook.words(r.birth!!)}. Many happy returns.", line.words())
        assertEquals("TalkBack says it as it arrives", LiveRegionMode.Polite, line.config.getOrNull(SemanticsProperties.LiveRegion))
        assertEquals(AstrologyBook.words(r.birth!!), tagged("astrology.date").words())
        // "Change the date" swaps it for the user's own: the picker's row opens on the picked date, and no way to decline again
        tagged("astrology.change").press()
        assertEquals(AstrologyBook.words(r.birth!!), tagged("astrology.choosing").words())
        assertFalse(has("astrology.decline"))
        assertEquals("nothing kept until the date is used", r, AstrologyBook.record(book))
        tagged("astrology.give").press()
        assertEquals(r.copy(picked = false), AstrologyBook.record(book))
        assertFalse(has("astrology.picked"))
    }

    @Test fun theSwitchOnWithNoDatePicksOne() {
        show(roll = 31)
        tagged("astrology.switch").press()
        assertEquals(Astrology.switched(AstrologyRecord(), true, 31, AstrologyBook.thisYear()), AstrologyBook.record(book))
        assertTrue(on("astrology.switch"))
        assertTrue(has("astrology.picked"))
        assertEquals(1, changed)
    }

    @Test fun eachChoiceIsKeptAsItIsMade() {
        AstrologyBook.keep(book, Astrology.given(AstrologyRecord(), d))
        show()
        assertEquals("March 14, 1984", tagged("astrology.date").words())
        assertEquals("Read this way, your Sun stood in Pisces.", tagged("astrology.sun").words())
        tagged("astrology.read.sid").press()
        assertTrue(chosen("astrology.read.sid")); assertFalse(chosen("astrology.read.trop"))
        assertEquals(ZodiacRead.sid, AstrologyBook.record(book).read)
        tagged("astrology.read.sid").press()   // already chosen: nothing kept again
        assertEquals(1, changed)
        tagged("astrology.draw.ring").press()
        assertEquals(ZodiacDraw.ring, AstrologyBook.record(book).draw)
        tagged("astrology.houses").press()
        assertTrue(on("astrology.houses"))
        assertEquals(AstrologyRecord(on = true, birth = d, read = ZodiacRead.sid, draw = ZodiacDraw.ring, houses = true), AstrologyBook.record(book))
        assertEquals(3, changed)
    }

    /** 25 March is Aries by the equinox, Pisces by the stars. */
    @Test fun theSunsSignFollowsTheReading() {
        AstrologyBook.keep(book, Astrology.given(AstrologyRecord(), BirthDate(1984, 3, 25)))
        show()
        assertEquals("Read this way, your Sun stood in Aries.", tagged("astrology.sun").words())
        tagged("astrology.read.sid").press()
        assertEquals("Read this way, your Sun stood in Pisces.", tagged("astrology.sun").words())
    }
}
