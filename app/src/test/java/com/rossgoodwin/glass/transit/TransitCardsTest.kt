package com.rossgoodwin.glass.transit

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.transit.Posting
import com.rossgoodwin.glass.ui.GlassTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** The cards over the view ahead stand one at a time. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h900dp")
class TransitCardsTest {
    private lateinit var controller: ActivityController<ComponentActivity>
    private val activity get() = controller.get()
    private val prefs get() = Book.of(activity).prefs

    /** Android with its prompt still to come. */
    private class Unasked : TransitNoticeCenter {
        override fun granted() = false
        override fun prompts() = true
        override fun pending() = emptyList<String>()
        override fun add(p: Posting, after: Double) {}
        override fun remove(ids: List<String>) {}
        override fun clearShown() {}
    }

    @Before fun start() {
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        prefs.edit().clear().commit(); TransitGate.deck = null
    }
    @After fun end() { controller.pause().stop().destroy(); settle() }

    private fun settle() { repeat(6) { shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) } }
    private fun roots(v: View, out: MutableList<RootForTest> = ArrayList()): List<RootForTest> {
        if (v is RootForTest) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) roots(v.getChildAt(i), out)
        return out
    }
    private fun tags(): List<String> = roots(activity.window.decorView)
        .flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }

    /** Seen on the emulator: a plan filed for a hold seconds away reached it while the card before Android's prompt
     *  was still being read, and the certificate's card came up over it. */
    @Test fun theCertificatesCardWaitsWhileTheNoticesCardIsUp() {
        // the craft got to its plan's end since the flight was last kept, so the certificate's card is due
        TransitBook.keep(prefs, TransitFixtures.planned())
        val deck = TransitDeck(activity, TransitFixtures.arrived()).also { it.onKept = null }
        val notices = TransitNotices(activity, Unasked())
        notices.matters()
        assertTrue(notices.card)
        activity.setContent { GlassTheme { Box { TransitCertificateLayer(deck, null, RuneEnds.ANGLED, Modifier, Modifier, notices) } } }
        settle()
        assertFalse("the certificate's card stood over the notices' card", "transit.certificate" in tags())
        notices.answered(); settle()
        assertTrue("the certificate's card never came", "transit.certificate" in tags())
    }

    /** Seen on the emulator at the largest text size: the controls over the view grew until Plan stood on
     *  Certificate and Done on Radio. Their words now stop growing at 1.3 times. */
    @Test fun aControlsWordsStopGrowingBeforeTheControlsMeet() {
        fun shown(scale: Float) = transitChipSize(scale) * scale   // the size on screen, in dp
        assertEquals(14f, shown(1f), 1e-4f)
        assertEquals(14f * 0.85f, shown(0.85f), 1e-4f)
        assertEquals(14f * 1.3f, shown(1.3f), 1e-4f)
        assertEquals(14f * 1.3f, shown(2f), 1e-4f)
        // a line of this size and the control's own 10 dp above and below stay inside its 48 dp, so the controls
        // keep their 52 dp from top to top
        assertTrue(shown(2f) * 1.4f + 20f <= 48f)
    }

    /** Seen on the emulator: the picture itself was in TalkBack's tree as something to press, with no name. */
    @Test fun talkBackPassesOverThePictureAndAFingerStillFliesIt() {
        val deck = TransitDeck(activity, TransitFixtures.holding()).also { it.onKept = null }
        val v = TransitAheadView(activity, deck)
        assertFalse(v.isClickable)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, v.importantForAccessibility)
        val down = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        assertTrue("the picture takes the touch", v.onTouchEvent(down))
        down.recycle()
    }
}
