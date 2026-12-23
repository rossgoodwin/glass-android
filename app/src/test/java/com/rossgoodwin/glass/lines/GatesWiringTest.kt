package com.rossgoodwin.glass.lines

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.MainActivity
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneRandom
import com.rossgoodwin.glass.core.runes.RuneSelf
import com.rossgoodwin.glass.funnel.FunnelFlags
import com.rossgoodwin.glass.risk.RiskBook
import com.rossgoodwin.glass.runes.RuneKeys
import com.rossgoodwin.glass.transit.TransitBook
import com.rossgoodwin.glass.transit.TransitGate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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
 * The two gates off the concourse, Lines and Trip, where they meet on the app's one screen: their doors' places
 * beside the other corners, one first-time gate an open (Lines at the open after the first rune, Trip at a later
 * one), and a build made without the story, which has no Lines and still has Trip.
 *
 * The story is kept outside this repository. Where a checkout has the author's files the app under test carries
 * Lines and everything here runs; where it doesn't, the tests of Lines itself are skipped and the rest hold the
 * build to showing none of it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class GatesWiringTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val book get() = Book.of(app)
    private var controller: ActivityController<MainActivity>? = null
    private val here get() = LinesBook.here(app)

    @Before fun start() { wake(); book.prefs.edit().clear().commit(); RuneKeys.of(app).reload() }
    @After fun end() { controller?.pause()?.stop()?.destroy(); idle(2); TransitGate.drop(); book.prefs.edit().clear().commit(); RuneKeys.of(app).reload() }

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

    /** Opens Glass with a debug build's granted pass (minutes: it outlasts whatever the made-up phone's Play answers). */
    private fun open(): MainActivity {
        val c = Robolectric.buildActivity(MainActivity::class.java, Intent(app, MainActivity::class.java).putExtra("fare.minutes", 600)).setup()
        controller = c; settle()
        return c.get()
    }
    /** Leaves the screen and comes back: the next open. (restart, not start: Android only stops an activity again once it has restarted.) */
    private fun again() { controller!!.pause().stop(); settle(); controller!!.restart().resume(); settle() }

    /** A user past the whole first open, their rune met. */
    private fun past() {
        RiskBook(book).accept()
        FunnelFlags.apply(Intent().putExtra("funnel.at", "done"), book, debug = true)
        com.rossgoodwin.glass.apple.AppleBook.opened(book)
        RuneKeys.of(app).met()
        com.rossgoodwin.glass.place.PlaceBook.ask(book)   // the place's card is behind them too
    }
    private fun keepARune() { assertTrue(RuneKeys.of(app).keep(Rune.generate(RuneSelf.baseSettings, RuneRandom(7)))) }

    private fun roots(v: View, out: MutableList<RootForTest> = ArrayList()): List<RootForTest> {
        if (v is RootForTest) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) roots(v.getChildAt(i), out)
        return out
    }
    private fun nodes(a: MainActivity): List<SemanticsNode> = roots(a.window.decorView).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
    private fun tags(a: MainActivity) = nodes(a).mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
    private fun box(a: MainActivity, tag: String): Rect = nodes(a).first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }.boundsInRoot
    private fun press(a: MainActivity, words: String) {
        val n = nodes(a).first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == words } == true && n.config.contains(SemanticsActions.OnClick) }
        n.config[SemanticsActions.OnClick].action!!.invoke(); settle()
    }
    private fun apart(a: Rect, b: Rect) = !a.overlaps(b)

    // ---------------------------------------------------------------- the doors

    @Test fun theDoorsStandInAColumnClearOfEachOtherAndTheOtherCorners() {
        past(); if (here) LinesBook.meet(book); TransitBook.meet(book.prefs)
        val a = open()
        val dp = a.resources.displayMetrics.density
        // the camera's button stands 56 above the gear's corner at the end edge, 48 across (the made-up phone has no
        // camera, so its place is worked out from the gear's)
        val gear = box(a, "settings.button"); val trip = box(a, "transit.door")
        val camera = if ("camera.button" in tags(a)) box(a, "camera.button") else gear.translate(0f, -56 * dp).inflate(4 * dp)
        assertEquals("Trip's door is 44 across", 44 * dp, trip.width, 0.5f); assertEquals(44 * dp, trip.height, 0.5f)
        assertEquals("at the start edge", 20 * dp, trip.left, 0.5f)
        assertTrue("clear of the gear and the camera", apart(trip, gear) && apart(trip, camera))
        assertTrue("the whole door on the screen", trip.top > 0 && trip.bottom <= a.window.decorView.height)
        if (!here) { assertFalse("a build without the story has no door for Lines", "lines.door" in tags(a)); return }
        val rune = box(a, "rune.corner")
        val lines = box(a, "lines.door")
        assertEquals(44 * dp, lines.width, 0.5f); assertEquals(44 * dp, lines.height, 0.5f)
        assertEquals("one column", trip.left, lines.left, 0.5f)
        assertEquals("Lines' below, Trip's above it, one step apart", 56 * dp, lines.top - trip.top, 0.5f)
        assertTrue("a gap between them", lines.top - trip.bottom >= 8 * dp)
        assertEquals("the user's rune under them, one step down", 56 * dp, rune.top - lines.top, 0.5f)
        assertEquals("one column", rune.left, lines.left, 0.5f)
        assertEquals("the rune level with the gear's corner", gear.bottom, rune.bottom, 12 * dp)
        assertTrue("the whole rune on the screen, clear of the gear", rune.bottom <= a.window.decorView.height && apart(rune, gear))
        for ((name, other) in listOf("the gear" to gear, "the camera" to camera, "Trip's door" to trip)) assertTrue("Lines' door is clear of $name", apart(lines, other))
        assertTrue(lines.bottom <= a.window.decorView.height)
    }

    /** Trip's door keeps its place whether or not Lines' has come up, so nothing moves when a door arrives. */
    @Test fun tripsDoorKeepsItsPlaceWithoutLines() {
        past(); TransitBook.meet(book.prefs)
        val a = open()
        val alone = box(a, "transit.door")
        assertFalse("lines.door" in tags(a))
        assumeTrue("skipped: no story in this checkout, so no door of Lines' to arrive", here)
        LinesBook.meet(book); again()
        assertTrue("lines.door" in tags(a))
        assertEquals(alone, box(a, "transit.door"))
    }

    // ---------------------------------------------------------------- one gate an open

    @Test fun linesComesAtTheOpenAfterTheFirstRuneAndTripAtALaterOne() {
        assumeTrue("skipped: this checkout has no private/assets/lines (the author's files), so the app carries no Lines", here)
        past()
        val a = open()
        assertFalse("nothing before a rune is kept", "lines.card" in tags(a) || "lines.door" in tags(a))
        keepARune(); settle()
        assertFalse("never in the sitting the rune was typed in", "lines.card" in tags(a))
        again()
        assertTrue(tags(a).toString(), "lines.card" in tags(a))
        assertFalse("one first-time card an open", "transit.card" in tags(a))
        assertFalse("no door until the card has closed", "lines.door" in tags(a))
        val trip = "transit.door" in tags(a)
        assertFalse(trip)
        press(a, a.getString(com.rossgoodwin.glass.R.string.lines_card_later))
        assertFalse("lines.card" in tags(a)); assertTrue("the door stands from now on", "lines.door" in tags(a))
        assertTrue(LinesBook.met(book))
        assertFalse("Trip waits for an open that begins with Lines met", "transit.card" in tags(a))
        again()
        assertTrue(tags(a).toString(), "transit.card" in tags(a))
        assertFalse("lines.card" in tags(a))
        assertTrue("Trip's card stands clear of Lines' door", apart(box(a, "transit.card"), box(a, "lines.door")))
        assertTrue("and of the gear", apart(box(a, "transit.card"), box(a, "settings.button")))
    }

    @Test fun linesCardStandsClearOfTheCorners() {
        assumeTrue("skipped: this checkout has no private/assets/lines (the author's files), so the app carries no Lines", here)
        past(); keepARune(); TransitBook.meet(book.prefs)
        val a = open()
        val card = box(a, "lines.card")
        for (t in listOf("settings.button", "transit.door")) assertTrue("Lines' card is clear of $t", apart(card, box(a, t)))
    }



    // Lines' screen draws a frame at every tick of the made-up phone's clock without end, so it isn't brought up here:
    // the gate's own tests (LinesAppTest) hold the door, the card's Open and the widget's tap to opening it.

    // ---------------------------------------------------------------- the rune comes by itself, and the gates after it

    /** The first open behind them, the rune not met: what a new user's second open finds. */
    private fun second() { past(); book.prefs.edit().remove(RuneKeys.MET).commit(); RuneKeys.of(app).reload() }
    private fun pass(seconds: Int) = idle(seconds * 20)
    private fun introduced(a: MainActivity) = nodes(a).any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == a.getString(com.rossgoodwin.glass.R.string.rune_intro_line) } == true }
    private fun back(a: MainActivity) { a.onBackPressedDispatcher.onBackPressed(); settle() }

    @Test fun theRuneComesByItselfEightSecondsInAndThenStandsInItsCorner() {
        second()
        val a = open()
        pass(5)
        assertFalse("not yet", introduced(a)); assertFalse("no corner before the rune is met", "rune.corner" in tags(a))
        pass(4)
        assertTrue("eight seconds in, with nothing touched", introduced(a)); assertTrue(RuneKeys.of(app).met)
        assertFalse("the corner is away while the keyboard is up", "rune.corner" in tags(a))
        back(a)
        assertFalse(introduced(a)); assertTrue("the rune in its corner from now on", "rune.corner" in tags(a))
        pass(10); assertFalse("once only", introduced(a))
        again(); pass(10); assertFalse("nor at a later open", introduced(a)); assertTrue("rune.corner" in tags(a))
    }

    @Test fun leavingBeforeTheEightSecondsStartsThemOver() {
        second()
        val a = open()
        pass(5); again(); pass(5)
        assertFalse(introduced(a))
        pass(4); assertTrue(introduced(a))
    }

    @Test fun theRuneWaitsWhileAScreenIsOpen() {
        second()
        val a = open()
        nodes(a).first { it.config.getOrNull(SemanticsProperties.TestTag) == "settings.button" }.config[SemanticsActions.OnClick].action!!.invoke(); settle()
        pass(12); assertFalse("not under the settings sheet", RuneKeys.of(app).met)
    }

    /** From the second open to Trip's card, the user doing only what the cards ask: nobody has to find the rune. */
    @Test fun theRuneThenLinesThenTripWithNothingToFind() {
        second()
        val a = open()
        pass(9); assertTrue("the rune", introduced(a))
        keepARune(); back(a)
        assertFalse("lines.card" in tags(a) || "transit.card" in tags(a))
        again()
        if (here) {
            assertTrue("Lines at the next open", "lines.card" in tags(a))
            press(a, a.getString(com.rossgoodwin.glass.R.string.lines_card_later)); again()
        }
        assertTrue("and Trip after it", "transit.card" in tags(a))
    }

    /** Version codes 1 and 2 opened the keyboard from the ledger with the rune never met, and Lines then never came. */
    @Test fun aRuneKeptBeforeTheRuneWasMetIsPutRightAtTheNextOpen() {
        second(); keepARune()
        assertFalse(RuneKeys.of(app).met)
        val a = open()
        assertTrue(RuneKeys.of(app).met); assertTrue("rune.corner" in tags(a))
        assertTrue(tags(a).toString(), (if (here) "lines.card" else "transit.card") in tags(a))
        pass(10); assertFalse("no introduction to a rune already changed", introduced(a))
    }

    /** What the ledger's button, the rune at the middle and the corner all call (the button itself is walked on the
     *  emulator: the made-up phone never composes the ledger's list). */
    @Test fun theKeyboardIsTheIntroductionTheFirstTimeHoweverItIsOpened() {
        second()
        val a = open()
        a.openKeys(); settle()
        assertTrue(introduced(a)); assertTrue(RuneKeys.of(app).met)
        back(a); a.openKeys(); settle()
        assertFalse("the plain keyboard after", introduced(a))
        assertFalse("and it is up: the corner is away", "rune.corner" in tags(a))
    }

    /** Deleting the starting rune takes the corner away, and the new rune is met at the next open, never in this one. */
    @Test fun aDeletedRuneIsMetAgainAtTheNextOpen() {
        past(); TransitBook.meet(book.prefs)   // the flight's card is behind them
        val a = open()
        assertTrue("rune.corner" in tags(a))
        com.rossgoodwin.glass.declaration.DeclarationBook.forget(book, listOf(com.rossgoodwin.glass.core.declaration.Declaration.row("runeSeed")!!))
        a.forgot(setOf("runeSeed")); settle()
        assertFalse("rune.corner" in tags(a))
        pass(10); assertFalse("not in this sitting", introduced(a))
        again(); pass(9); assertTrue(introduced(a))
    }

    // ---------------------------------------------------------------- a build without the story

    /** Where the build carries no Lines, Trip still comes: the rune's record is its cue, as it was before Lines. */
    @Test fun withoutLinesTripComesByTheRune() {
        assumeTrue("skipped: this checkout has the author's files, so the app carries Lines and Trip waits for it", !here)
        past(); keepARune()
        val a = open()
        assertFalse("no card for Lines", "lines.card" in tags(a)); assertFalse("no door", "lines.door" in tags(a))
        assertTrue(tags(a).toString(), "transit.card" in tags(a))
        assertFalse("nothing of Lines' is kept", book.prefs.all.keys.any { it.startsWith("lines.") || it == LinesBook.WIDGET })
    }

    @Test fun deletingLinesCardTakesItsDoorAndBringsTheCardBack() {
        assumeTrue("skipped: this checkout has no private/assets/lines (the author's files), so the app carries no Lines", here)
        past(); keepARune(); LinesBook.meet(book); TransitBook.meet(book.prefs)
        val a = open()
        assertTrue("lines.door" in tags(a))
        com.rossgoodwin.glass.declaration.DeclarationBook.forget(book, listOf(com.rossgoodwin.glass.core.declaration.Declaration.row("linesMet")!!))
        a.forgot(setOf("linesMet")); settle()
        assertFalse("the door leaves the glass", "lines.door" in tags(a))
        again()
        assertTrue("and the card comes back at the next open with a rune kept", "lines.card" in tags(a))
    }
}
