package com.rossgoodwin.glass.tablet

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlin.coroutines.ContinuationInterceptor
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.rossgoodwin.glass.ui.GlassTheme
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.util.concurrent.TimeUnit

/*
 * A screen composed on a made-up device and read as TalkBack reads it, through Compose's own RootForTest (as
 * ScreensTest does), with each node's place on the screen in dp.
 */
class Probe {
    companion object {
        private val open = ArrayList<Probe>()

        /** Compose keeps one dispatcher for the main thread for the whole run, with a note of whether it has work
         *  posted. A test that ends with work still posted leaves the note set after its queue is thrown away, and
         *  from then on nothing recomposes. Clear the note before a screen goes up. */
        private fun wake() {
            try {
                val d = AndroidUiDispatcher.Main[ContinuationInterceptor] ?: return
                for (n in listOf("scheduledTrampolineDispatch", "scheduledFrameDispatch"))
                    d.javaClass.getDeclaredField(n).apply { isAccessible = true }.setBoolean(d, false)
            } catch (e: ReflectiveOperationException) { }
        }
        /** After each test: every screen taken down and the main thread run dry, so nothing half done is left for
         *  the next test's screen to wait behind. */
        fun closeAll() {
            for (p in open) try { p.controller.pause().stop().destroy() } catch (e: RuntimeException) { }
            open.clear()
            repeat(4) { Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS) }
        }
    }
    init { open.add(this) }
    val controller: ActivityController<ComponentActivity> = wake().let { Robolectric.buildActivity(ComponentActivity::class.java).setup() }
    val activity: ComponentActivity get() = controller.get()
    private val density get() = activity.resources.displayMetrics.density

    /** The content in a box the size of the screen, as the app's one screen gives every card and screen. */
    fun show(brightly: Boolean = false, content: @Composable () -> Unit) {
        activity.setContent { GlassTheme(brightly) { Box(Modifier.fillMaxSize()) { content() } } }; settle()
    }
    /** State written outside a composition is handed on by hand: the watcher Compose starts once for the whole run
     *  can be left asleep by an earlier test's looper. */
    fun settle() { repeat(6) { Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) } }

    private fun roots(v: View, out: MutableList<RootForTest> = ArrayList()): List<RootForTest> {
        if (v is RootForTest) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) roots(v.getChildAt(i), out)
        return out
    }
    fun nodes(merged: Boolean = true): List<SemanticsNode> =
        roots(activity.window.decorView).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = merged) }

    fun tagged(tag: String): SemanticsNode = nodes().firstOrNull { it.tag() == tag } ?: throw AssertionError("nothing tagged $tag among ${nodes().mapNotNull { it.tag() }}")
    fun has(tag: String): Boolean = nodes().any { it.tag() == tag }
    fun press(tag: String) { check(tagged(tag).config.getOrNull(SemanticsActions.OnClick)!!.action!!.invoke()); settle() }

    /** A node's size and place on the screen, in dp, whole even where a scrolling parent shows only part of it. */
    fun width(n: SemanticsNode): Float = n.size.width / density
    fun left(n: SemanticsNode): Float = n.positionInRoot.x / density
    fun right(n: SemanticsNode): Float = left(n) + width(n)
    fun bottom(n: SemanticsNode): Float = (n.positionInRoot.y + n.size.height) / density

    /** The widest run of words on the screen, in dp: what a reader's eye has to cross. */
    fun widestWords(): Float = (nodes(merged = false) + nodes(merged = true))
        .filter { it.config.getOrNull(SemanticsProperties.Text) != null && it.config.getOrNull(SemanticsActions.OnClick) == null }.maxOfOrNull { width(it) } ?: 0f
    /** The widest thing that can be pressed, in dp. */
    fun widestControl(): Float = nodes().filter { it.config.getOrNull(SemanticsActions.OnClick) != null }.maxOfOrNull { width(it) } ?: 0f
}

fun SemanticsNode.words(): String =
    (config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: "") +
        (config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") ?: "")
fun SemanticsNode.tag(): String? = config.getOrNull(SemanticsProperties.TestTag)
