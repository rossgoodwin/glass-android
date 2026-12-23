package com.rossgoodwin.glass.funnel

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.funnel.Funnel
import com.rossgoodwin.glass.core.funnel.FunnelRecord
import com.rossgoodwin.glass.core.funnel.FunnelSheet
import com.rossgoodwin.glass.core.funnel.FunnelStep
import com.rossgoodwin.glass.core.goat.GoatBank
import com.rossgoodwin.glass.core.goat.GoatChooser
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.senses.Senses
import com.rossgoodwin.glass.core.units.TempUnit
import com.rossgoodwin.glass.goat.GoatBook
import com.rossgoodwin.glass.senses.CompassNote
import com.rossgoodwin.glass.senses.SensesBook
import com.rossgoodwin.glass.ui.GlassTheme
import com.rossgoodwin.glass.units.UnitsBook
import com.rossgoodwin.glass.units.UnitsRow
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
 * The funnel's screens, composed on a made-up phone and walked through their semantics, as TalkBack meets them: the
 * introduction, every step in order, the place kept at each, "Ask the Pilot", the skip and the way back in from
 * Settings, the units on the first sheet, and the settings sheet's rows for the funnel, the units and the compass.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h6000dp")
class FunnelScreensTest {
    private lateinit var controller: ActivityController<ComponentActivity>
    private val activity get() = controller.get()
    private val book get() = Book.of(activity)
    private val bank = GoatBank.draft

    @Before fun start() {
        wake()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        book.prefs.edit().clear().commit()
    }
    @After fun clear() { SensesBook.standIn = null }

    /**
     * Compose runs every screen's work on the main thread through one process-wide dispatcher, which remembers that it
     * has a message waiting there. This made-up phone empties the main thread's queue between tests; if an earlier
     * test left that message waiting, the dispatcher would wait on it for good and no screen after it would ever
     * redraw. So each test starts by telling the dispatcher that nothing of its is waiting.
     */
    private fun wake() {
        try {
            val k = Class.forName("androidx.compose.ui.platform.AndroidUiDispatcher")
            val main = k.getDeclaredField("Main\$delegate").also { it.isAccessible = true }.get(null) as Lazy<*>
            val d = (main.value as kotlin.coroutines.CoroutineContext)[kotlin.coroutines.ContinuationInterceptor] ?: return
            for (f in d.javaClass.declaredFields) if (f.type == Boolean::class.javaPrimitiveType && f.name.startsWith("scheduled")) {
                f.isAccessible = true
                if (f.getBoolean(d)) f.setBoolean(d, false)
            }
        } catch (e: ReflectiveOperationException) { } catch (e: ClassCastException) { }   // a newer Compose: nothing to wake
    }

    private fun show(content: @Composable () -> Unit) { activity.setContent { GlassTheme { content() } }; settle() }
    /** Long enough for a step to have stood its moment (Funnel.SETTLE). */
    private fun settle() { idle(14); layout(); idle(2) }
    private fun blink() { idle(2); layout() }
    /** Changes to a state are sent to the screens by hand before each wait, for the same reason as `wake`. */
    private fun idle(n: Int) { repeat(n) { Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) } }
    /** A layout pass by hand: what a screen composes only once it is measured (the Pilot's pictures) needs one here. */
    private fun layout() {
        val v = activity.window.decorView; val w = v.width; val h = v.height
        if (w == 0 || h == 0) return
        fun force(x: View) { x.forceLayout(); if (x is ViewGroup) for (i in 0 until x.childCount) force(x.getChildAt(i)) }
        force(v)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    private fun roots(v: View, out: MutableList<RootForTest> = ArrayList()): List<RootForTest> {
        if (v is RootForTest) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) roots(v.getChildAt(i), out)
        return out
    }
    private fun nodes(): List<SemanticsNode> = roots(activity.window.decorView).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
    private fun SemanticsNode.words(): String =
        (config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: "") +
            (config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") ?: "")
    private fun SemanticsNode.tag(): String? = config.getOrNull(SemanticsProperties.TestTag)
    private fun has(tag: String) = nodes().any { it.tag() == tag }
    private fun tagged(tag: String): SemanticsNode = nodes().firstOrNull { it.tag() == tag } ?: throw AssertionError("nothing tagged $tag among ${nodes().mapNotNull { it.tag() }}")
    private fun press(tag: String, wait: Boolean = true) {
        assertTrue("$tag can be pressed", tagged(tag).config.getOrNull(SemanticsActions.OnClick)!!.action!!.invoke())
        if (wait) settle() else blink()
    }
    private fun says(words: String) = nodes().any { it.words().contains(words) }
    private fun string(id: Int, vararg a: Any) = activity.getString(id, *a)
    /** The step on screen, by the funnel's own name for it. */
    private fun at(): String = nodes().mapNotNull { it.tag() }.first { it.startsWith("funnel-") && !it.startsWith("funnel-sky") && it != "funnel-units" }

    private var sky: GoatTier? = null
    private var skies = 0
    private fun firstOpen() = show { FunnelIntroGate { FunnelGate(onSky = { sky = it; if (it != null) skies++ }) { Text("CONCOURSE") } } }

    // ---------------------------------------------------------------- the first open

    @Test fun theWholeFunnelInOrderWithThePlaceKeptAtEveryStep() {
        firstOpen()
        assertEquals("funnel-intro", at())
        assertTrue(says(string(R.string.funnel_intro_title)))
        assertNull("nothing kept before a step is taken", FunnelBook.record(book))
        assertNull(sky)
        press("funnel.next")
        assertEquals(FunnelRecord(intro = true), FunnelBook.record(book))

        val seen = ArrayList<String>()
        for (i in 0 until 30) {
            val here = at(); seen.add(here)
            // closed and opened again, the phone's record stands on the step shown
            val step = Funnel.inside(FunnelBook.settled(book))
            assertEquals(here, when (step) {
                FunnelStep.Opening -> "funnel-opening"
                is FunnelStep.Question -> "funnel-q${step.n + 1}"
                is FunnelStep.Sheet -> "funnel-p${step.sheet.number}"
                else -> "funnel-done"
            })
            assertFalse("nothing of the glass shows inside the funnel", says("CONCOURSE"))
            if (step is FunnelStep.Question) {
                assertTrue(says(string(com.rossgoodwin.glass.goat.GoatWords.question(bank[step.n]))))
                press("goat.option.${bank[step.n].right}")
            } else {
                if (step is FunnelStep.Sheet) assertTrue(says(string(R.string.funnel_sheet, step.sheet.position, 7).uppercase()))
                press("funnel.next")
            }
            if (!nodes().any { it.tag()?.startsWith("funnel-") == true }) break
        }
        assertEquals(listOf("funnel-opening", "funnel-q1", "funnel-p1", "funnel-q2", "funnel-p2", "funnel-q3", "funnel-p3", "funnel-q4", "funnel-p4",
            "funnel-q5", "funnel-p5", "funnel-q6", "funnel-p7", "funnel-q7", "funnel-q8", "funnel-q9", "funnel-q10", "funnel-p10"), seen)
        assertTrue("past Checks: the content", says("CONCOURSE"))
        assertEquals(GoatTier.universe, sky)
        assertEquals(GoatTier.universe, GoatBook.record(book).sky)
        assertEquals("the answers go when the funnel ends", FunnelRecord.finished, FunnelBook.record(book))
    }

    @Test fun aTouchAsAStepArrivesAnswersNothing() {
        FunnelBook.keep(book, FunnelRecord(intro = true))
        firstOpen()
        assertEquals("funnel-opening", at())
        press("funnel.next")
        assertEquals("funnel-q1", at())
        press("goat.option.0", wait = false)
        assertEquals("funnel-p1", at())
        press("funnel.next", wait = false)          // too soon: the sheet has stood a tenth of a second
        assertEquals("funnel-p1", at())
        assertEquals(0, FunnelBook.record(book)!!.sheets)
        settle(); press("funnel.next")
        assertEquals("funnel-q2", at())
    }

    @Test fun theBarSaysTheStep() {
        FunnelBook.keep(book, FunnelFlags.record("p3")!!)
        firstOpen()
        assertEquals("funnel-p3", at())
        val bar = nodes().first { it.words() == string(R.string.funnel_bar) }
        assertEquals(string(R.string.funnel_bar_value, 7, 18), bar.config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test fun askThePilotEndsTheTestAndTheSheetsStillShow() {
        FunnelBook.keep(book, FunnelFlags.record("q2")!!)
        firstOpen()
        assertEquals("funnel-q2", at())
        press("funnel.ask")
        assertEquals("funnel-pilot", at())
        assertEquals("every sky, each a labelled picture", GoatTier.entries.size, nodes().count { it.tag()?.startsWith("funnel.pilot.") == true && it.tag() != "funnel.pilot.back" })
        press("funnel.pilot.back")
        assertEquals("funnel-q2", at())
        press("funnel.ask"); press("funnel.pilot.galaxy")
        val seen = ArrayList<String>()
        while (has("funnel.next")) { seen.add(at()); press("funnel.next") }
        assertEquals(listOf("funnel-p2", "funnel-p3", "funnel-p4", "funnel-p5", "funnel-p7", "funnel-p10"), seen)
        assertEquals(GoatTier.galaxy, sky)
        assertEquals(GoatChooser.pilot, GoatBook.record(book).by)
    }

    @Test fun checksShowsTheSkyAndOffersTheTestAgainOnACompass() {
        FunnelBook.keep(book, FunnelFlags.record("p10", "wrong")!!)
        firstOpen()
        assertEquals("funnel-p10", at())
        assertTrue(has("funnel-sky-compass"))
        assertTrue(says(string(R.string.funnel_p10_compass_score)))
        assertFalse("no skip on the last sheet", has("funnel.skip"))
        press("funnel.retake")
        assertEquals("the questions alone, back to back", "funnel-q1", at())
        for (n in bank.indices) { assertEquals("funnel-q${n + 1}", at()); press("goat.option.${bank[n].right}") }
        assertEquals("funnel-p10", at())
        assertTrue(has("funnel-sky-universe"))
        assertTrue(says(string(R.string.funnel_p10_sky_score)))
        assertFalse(has("funnel.retake"))
    }

    @Test fun theUnitsOnTheFirstSheetAreThePhonesUntilPicked() {
        FunnelBook.keep(book, FunnelFlags.record("p1")!!)
        firstOpen()
        assertEquals("funnel-p1", at())
        assertNull(UnitsBook.chosen(book))
        val phone = UnitsBook.now(book)
        assertEquals("the phone's own shows as picked", true, tagged("funnel-units.${phone.name}").config.getOrNull(SemanticsProperties.Selected))
        val other = TempUnit.entries.first { it != phone }
        press("funnel-units.${other.name}")
        assertEquals(other, UnitsBook.chosen(book))
        assertEquals(true, tagged("funnel-units.${other.name}").config.getOrNull(SemanticsProperties.Selected))
    }

    // ---------------------------------------------------------------- the skip and the way back

    @Test fun skippingWarnsThenGivesTheCompassAndKeepsThePlace() {
        FunnelBook.keep(book, FunnelFlags.record("q3")!!)
        firstOpen()
        press("funnel.skip")
        assertEquals("funnel-skip", at())
        assertTrue(says(string(R.string.funnel_skip_title)))
        press("funnel.skip.no")
        assertEquals("funnel-q3", at())
        assertNull(GoatBook.record(book).sky)
        press("funnel.skip"); press("funnel.skip.yes")
        assertTrue(says("CONCOURSE"))
        assertEquals(GoatTier.compass, sky)
        assertEquals(GoatTier.compass, GoatBook.record(book).sky)
        assertEquals(FunnelFlags.record("q3")!!.copy(skipped = true), FunnelBook.record(book))
    }

    @Test fun settingsOffersTheWayBackInAndFinishingBringsTheSkyEarned() {
        FunnelBook.finish(book, Funnel.skip(FunnelFlags.record("p5")!!)!!)
        var resume = 0
        show { FunnelSettings(onResume = { resume++ }) }
        assertTrue(nodes().any { it.words().startsWith(string(R.string.settings_funnel)) && it.words().contains(string(R.string.settings_funnel_note)) })
        press("settings.funnel")
        assertEquals(1, resume)

        var closed = 0; var finished: GoatTier? = null
        show { FunnelResume(onClose = { closed++ }, onFinished = { finished = it }) }
        assertEquals("at the place left", "funnel-p5", at())
        assertFalse("no skip from Settings: Close leaves instead", has("funnel.skip"))
        press("funnel.next")
        assertEquals("funnel-q6", at())
        assertTrue("the stored record stays skipped until the end", FunnelBook.record(book)!!.skipped)
        assertEquals(5, FunnelBook.record(book)!!.sheets)
        assertEquals("and the sky underneath stays as it is", GoatTier.compass, GoatBook.record(book).sky)
        press("funnel.close")
        assertEquals(1, closed)

        // back in again, at the new place, and through to the end
        show { Text("settings") }
        show { FunnelResume(onClose = { closed++ }, onFinished = { finished = it }) }
        assertEquals("funnel-q6", at())
        for (i in 0 until 12) {
            val s = Funnel.inside(Funnel.resume(FunnelBook.settled(book))) ?: break
            if (s is FunnelStep.Question) press("goat.option.${bank[s.n].right}") else press("funnel.next")
            if (finished != null) break
        }
        assertEquals(GoatTier.universe, finished)
        assertEquals(GoatTier.universe, GoatBook.record(book).sky)
        assertEquals(FunnelRecord.finished, FunnelBook.record(book))
        assertFalse(funnelOffered(book))
    }

    @Test fun settingsExplainsACompassTheTestChoseAndSaysNothingOtherwise() {
        FunnelBook.finish(book, Funnel.finish(FunnelFlags.record("p10", "wrong")!!)!!)
        show { FunnelSettings(onResume = {}) }
        assertFalse(has("settings.funnel"))
        assertEquals(string(R.string.settings_goat_compass), tagged("settings.goat.compass").words())

        FunnelBook.finish(book, Funnel.finish(FunnelFlags.record("p10")!!)!!)
        show { Text("other rows"); FunnelSettings(onResume = {}) }
        assertFalse(has("settings.funnel")); assertFalse(has("settings.goat.compass"))
    }

    // ---------------------------------------------------------------- the gates

    @Test fun anInstallFromBeforeTheFunnelGoesStraightThrough() {
        GoatBook.keep(book, Funnel.finish(FunnelFlags.record("p10", "pilot")!!)!!.result)
        assertNull(FunnelBook.record(book))
        firstOpen()
        assertTrue(says("CONCOURSE"))
        assertEquals(GoatTier.galaxy, sky)
        assertNull("and nothing is written for it", FunnelBook.record(book))
    }

    @Test fun theDeclarationsDeleteBringsTheTestBackOnTheNextOpenOnly() {
        FunnelBook.finish(book, Funnel.finish(FunnelFlags.record("p10")!!)!!)
        firstOpen()
        assertTrue(says("CONCOURSE"))
        GoatBook.forget(book); settle()
        assertTrue("nothing jumps while the app is in front", says("CONCOURSE"))
        controller.pause().stop(); settle()
        controller.start().resume(); settle()
        assertEquals("the questions alone", "funnel-q1", at())
        assertNull(sky)
    }

    // ---------------------------------------------------------------- the settings sheet's other rows

    @Test fun theUnitsRowKeepsAPickAndTellsItsCaller() {
        var picked: TempUnit? = null
        show { UnitsRow(onPicked = { picked = it }) }
        assertTrue(says(string(R.string.settings_units)) && says(string(R.string.settings_units_note)))
        val phone = UnitsBook.now(book); val other = TempUnit.entries.first { it != phone }
        press("settings.units.${phone.name}")
        assertEquals("a press on the phone's own is a pick too", phone, UnitsBook.chosen(book))
        press("settings.units.${other.name}")
        assertEquals(other, picked); assertEquals(other, UnitsBook.now(book))
    }

    @Test fun theCompassLineShowsOnlyWhereNoCompassReports() {
        SensesBook.standIn = Senses.Report.phone
        show { CompassNote() }
        assertFalse(has("settings.compass.none"))
        SensesBook.standIn = Senses.named("nocompass")
        show { Text("rows"); CompassNote() }
        assertEquals(string(R.string.settings_compass_none), tagged("settings.compass.none").words())
        SensesBook.standIn = Senses.Report.none
        show { CompassNote() }
        assertFalse(has("settings.compass.none"))
    }
}
