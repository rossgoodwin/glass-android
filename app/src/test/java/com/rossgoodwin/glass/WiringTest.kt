package com.rossgoodwin.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.rossgoodwin.glass.core.fares.PassClock
import com.rossgoodwin.glass.core.funnel.FunnelStep
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.funnel.FunnelBook
import com.rossgoodwin.glass.instruments.InstrumentVoices
import com.rossgoodwin.glass.instruments.InstrumentWords
import com.rossgoodwin.glass.risk.RiskBook
import com.rossgoodwin.glass.ui.GlassTheme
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/*
 * Where the features meet: the order of the first open (the risk screen, the introduction, the fares, the funnel, the
 * glass), the glass's taps (the pass's clock before the rune, an instrument's card), and TalkBack's way to the Sea's
 * and the News tone's cards. Each piece is held by its own tests; these hold the joins.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h6000dp")
class WiringTest {
    private lateinit var controller: ActivityController<ComponentActivity>
    private val activity get() = controller.get()
    private val book get() = Book.of(activity)

    @Before fun start() {
        wake()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        book.prefs.edit().clear().commit()
    }
    @After fun end() { controller.pause().stop().destroy(); idle(2) }

    /** Compose's one dispatcher may still think a message of an earlier test's is waiting (see FunnelScreensTest.wake). */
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

    private fun show(content: @Composable () -> Unit) { activity.setContent { GlassTheme { content() } }; settle() }
    private fun settle() { idle(14); layout(); idle(2) }
    private fun idle(n: Int) { repeat(n) { Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) } }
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
    private fun says(words: String) = nodes().any { it.words() == words }
    private fun tagged(tag: String): SemanticsNode = nodes().firstOrNull { it.tag() == tag } ?: throw AssertionError("nothing tagged $tag among ${nodes().mapNotNull { it.tag() }}")
    private fun press(tag: String) { assertTrue("$tag can be pressed", tagged(tag).config.getOrNull(SemanticsActions.OnClick)!!.action!!.invoke()); settle() }

    // ---------------------------------------------------------------- the first open's order

    @Test fun theRiskScreenThenTheIntroductionThenTheFaresThenTheFunnelThenTheGlass() {
        var risk by mutableStateOf(false)
        var boarded by mutableStateOf(false)
        var sky: GoatTier? = GoatTier.galaxy
        var told = 0
        show {
            FirstOpen(
                risk = risk, boarded = boarded, onSky = { sky = it; told++ },
                riskScreen = { Text("RISK") }, fares = { Text("FARES") }, glass = { Text("GLASS") },
            )
        }
        fun only(what: String) { for (w in listOf("RISK", "FARES", "GLASS")) assertEquals("$w while $what stands", w == what, says(w)) }

        // the risk screen, alone: nothing for sale, nothing of the funnel, nothing of the glass
        only("RISK"); assertFalse(has("funnel-intro"))
        assertEquals(FunnelStep.Risk, FunnelBook.step(book, boarded = false))

        // accepted: the general introduction, before anything is for sale
        RiskBook(book).accept(); risk = true; settle()
        only("the introduction"); assertTrue(has("funnel-intro"))
        assertEquals(FunnelStep.Intro, FunnelBook.step(book, boarded = false))

        // read: the fares, until a pass is held
        press("funnel.next")
        only("FARES"); assertFalse(has("funnel-intro"))
        assertEquals(FunnelStep.Fares, FunnelBook.step(book, boarded = false))
        assertEquals("nothing has told the glass a sky yet", 0, told)

        // boarded: the funnel, and the glass told to hold back
        boarded = true; settle()
        only("the funnel"); assertTrue(has("funnel-opening"))
        assertEquals(FunnelStep.Opening, FunnelBook.step(book, boarded = true))
        assertNull("the funnel shows: nothing of the glass starts", sky)

        // skipped (the short way to its end): the glass, at the sky the skip leaves
        press("funnel.skip"); press("funnel.skip.yes")
        only("GLASS")
        assertEquals(GoatTier.compass, sky)
        assertEquals("the apple's introduction is the glass's own first screen", FunnelStep.Apple, FunnelBook.step(book, boarded = true))

        // the pass runs out: the fares again, the glass off the screen, the funnel not asked again
        boarded = false; settle()
        only("FARES")
        boarded = true; settle()
        only("GLASS")
    }

    @Test fun aFinishedFunnelGoesStraightToTheGlass() {
        RiskBook(book).accept()
        com.rossgoodwin.glass.funnel.FunnelFlags.apply(android.content.Intent().putExtra("funnel.at", "done"), book, debug = true)
        var sky: GoatTier? = null
        show { FirstOpen(risk = true, boarded = true, onSky = { sky = it }, riskScreen = { Text("RISK") }, fares = { Text("FARES") }, glass = { Text("GLASS") }) }
        assertTrue(says("GLASS")); assertFalse(says("FARES")); assertFalse(has("funnel-intro"))
        assertNotNull(sky)
        assertEquals(FunnelBook.sky(book), sky)
    }

    // ---------------------------------------------------------------- the glass's taps

    private fun glass(w: Int = 1080, h: Int = 1920): GlassView {
        val g = GlassView(activity, book)
        g.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        g.layout(0, 0, w, h)
        g.draw(Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)))   // the ring takes its places as it draws
        return g
    }
    private fun tap(g: GlassView, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        for (a in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t, a, x, y, 0).also { g.onTouchEvent(it); it.recycle() }
        shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)   // past a double tap's wait
    }

    @Test fun aTapOnThePassesClockIsNeverTheRunes() {
        val g = glass()
        var runes = 0; g.onRune = { runes++ }
        val cx = g.width / 2f; val cy = g.height / 2f

        // no pass: the count's place is the rune's to take
        assertNull(g.pass.frame())
        tap(g, cx, cy); assertEquals(1, runes)

        g.pass.set(PassClock.Down(5 * 3600.0 + 42 * 60), null)
        val f = g.pass.frame()!!
        val y = f[1] + 4f
        val s = minOf(g.width, g.height) / 1000.0
        assertTrue("the count's top lies inside the rune's own reach, so the order of the two tests decides", Math.hypot(0.0, (y - cy).toDouble()) < 60 * s)
        tap(g, cx, y)
        assertEquals("the pass's clock took it", 1, runes)
        tap(g, cx, cy)
        assertEquals("the rune itself still answers", 2, runes)
    }

    @Test fun aTapOnTheSeaOrTheToneAsksForItsCard() {
        val g = glass()
        val asked = ArrayList<String>(); g.onInstrument = { asked.add(it) }
        var runes = 0; g.onRune = { runes++ }
        for (id in listOf("tide", "tone")) {
            val f = InstrumentWords.frame(g, id) ?: throw AssertionError("the ring hasn't placed $id")
            tap(g, (f[0] + f[2]) / 2f, (f[1] + f[3]) / 2f)
        }
        assertEquals(listOf("tide", "tone"), asked)
        tap(g, g.width / 2f, g.height / 2f)
        assertEquals("a tap on the rune is no instrument's", listOf("tide", "tone"), asked); assertEquals(1, runes)
        tap(g, 3f, 3f)
        assertEquals("nor is a tap on the empty sky", 2, asked.size)
    }

    // ---------------------------------------------------------------- TalkBack's way to the two cards

    @Test fun theSeasAndTheTonesElementsOpenTheirCardsAndNoOtherOpensAnything() {
        val lines = InstrumentWords.lines(activity, null)
        val opened = ArrayList<String>()
        show { InstrumentVoices(lines, onOpen = { opened.add(it) }) { intArrayOf(10, 10, 110, 110) } }
        assertEquals(8, lines.size)
        for (l in lines) {
            val n = tagged("instrument.${l.id}")
            assertEquals(l.label, n.words())
            assertEquals("${l.id} has an action only if a touch on it opens a card", l.id in setOf("tide", "tone"), n.config.getOrNull(SemanticsActions.OnClick) != null)
        }
        press("instrument.tide"); press("instrument.tone")
        assertEquals(listOf("tide", "tone"), opened)
    }

    @Test fun withNoCardToOpenNoElementCarriesAnAction() {
        show { InstrumentVoices(InstrumentWords.lines(activity, null)) { intArrayOf(10, 10, 110, 110) } }
        assertTrue(nodes().filter { it.tag()?.startsWith("instrument.") == true }.none { it.config.getOrNull(SemanticsActions.OnClick) != null })
    }

    @Test fun theFaresFromSettingsCarryTheirNameAndAWayOut() {
        val store = com.rossgoodwin.glass.fares.Store(com.rossgoodwin.glass.fares.FakeBilling { 0L }, now = { 0L }, later = { _, _ -> {} }); store.start()
        var closed = false
        show { com.rossgoodwin.glass.fares.FareScreen(store, onBoarded = {}, inSheet = true, onClose = { closed = true }) }
        assertTrue("the sheet says what it is", says(activity.getString(R.string.fares_title)))
        press("fares.done")
        assertTrue(closed)
    }
}
