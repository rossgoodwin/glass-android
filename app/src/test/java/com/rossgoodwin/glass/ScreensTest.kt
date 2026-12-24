package com.rossgoodwin.glass

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import com.rossgoodwin.glass.core.declaration.Declaration
import com.rossgoodwin.glass.core.declaration.Found
import com.rossgoodwin.glass.core.declaration.Kind
import com.rossgoodwin.glass.declaration.DeclarationScreen
import com.rossgoodwin.glass.declaration.PrivacyPage
import com.rossgoodwin.glass.risk.RiskAgain
import com.rossgoodwin.glass.risk.RiskBook
import com.rossgoodwin.glass.risk.RiskGate
import com.rossgoodwin.glass.risk.RiskScreen
import com.rossgoodwin.glass.settings.SettingsRow
import com.rossgoodwin.glass.settings.SettingsRows
import com.rossgoodwin.glass.ui.GlassTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.util.concurrent.TimeUnit

/*
 * The three screens, composed on a made-up phone and read as TalkBack reads them: through their semantics. The tree is
 * reached through Compose's own RootForTest, so the build needs no test library beyond Robolectric. What a screen
 * looks like is for a real phone; what it says, what it labels and what its buttons do is held here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h6000dp")
class ScreensTest {
    private lateinit var controller: ActivityController<ComponentActivity>
    private val activity get() = controller.get()
    private val book get() = Book.of(activity)

    @Before fun start() {
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        book.prefs.edit().clear().commit()
    }

    /** The activity ends with its test, so its composition holds up no test that comes after. */
    @After fun end() { controller.pause().stop().destroy(); settle() }

    private fun show(content: @Composable () -> Unit) { activity.setContent { GlassTheme { content() } }; settle() }
    private fun settle() { repeat(6) { shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) } }

    private fun roots(v: View, out: MutableList<RootForTest> = ArrayList()): List<RootForTest> {
        if (v is RootForTest) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) roots(v.getChildAt(i), out)
        return out
    }
    /** The screen's nodes as TalkBack meets them (merged). */
    private fun nodes(of: View = activity.window.decorView): List<SemanticsNode> =
        roots(of).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
    private fun dialogNodes(): List<SemanticsNode> = nodes(ShadowDialog.getLatestDialog().window!!.decorView)

    private fun SemanticsNode.words(): String =
        (config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: "") +
            (config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") ?: "")
    private fun SemanticsNode.tag(): String? = config.getOrNull(SemanticsProperties.TestTag)
    private fun SemanticsNode.press() { assertTrue("${tag()} can be pressed", config.getOrNull(SemanticsActions.OnClick)!!.action!!.invoke()); settle() }
    private fun SemanticsNode.enabled() = config.getOrNull(SemanticsProperties.Disabled) == null
    private fun List<SemanticsNode>.tagged(tag: String): SemanticsNode = firstOrNull { it.tag() == tag } ?: throw AssertionError("nothing tagged $tag among ${mapNotNull { it.tag() }}")
    private fun List<SemanticsNode>.saying(words: String): SemanticsNode = firstOrNull { it.words() == words } ?: throw AssertionError("nothing says \"$words\" among ${map { it.words() }}")
    private fun string(id: Int) = activity.getString(id)

    /** Whatever can be pressed or ticked says what it is. */
    private fun everyControlIsLabelled(nodes: List<SemanticsNode>) {
        val controls = nodes.filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
        assertTrue(controls.isNotEmpty())
        for (n in controls) assertTrue("a control with no label (tag ${n.tag()})", n.words().isNotBlank())
    }

    // ---------------------------------------------------------------- the risk screen
    @Test fun theRiskScreenReadsAsOnePassageAndItsButtonKeepsTheRecord() {
        var accepted = 0
        show { RiskScreen(onAccept = { accepted++ }) }
        val passage = nodes().tagged("risk.passage")
        assertEquals(
            "Not for navigation. Any reading in Glass can be wrong or out of date. Never steer by Glass or stake your safety on it. You use Glass at your own risk.",
            passage.words(),
        )
        assertEquals("the passage and the button, nothing else to land on", 2, nodes().count { it.words().isNotBlank() })
        everyControlIsLabelled(nodes())

        assertTrue(RiskBook.of(activity).mustShow())
        val button = nodes().tagged("risk.accept")
        assertEquals("I understand", button.words())
        assertEquals(Role.Button, button.config.getOrNull(SemanticsProperties.Role))
        button.press()
        assertEquals(1, accepted)
        assertFalse(RiskBook.of(activity).mustShow())
    }

    @Test fun readAgainKeepsNothing() {
        var closed = 0
        show { RiskAgain(onClose = { closed++ }) }
        assertTrue(nodes().tagged("risk.passage").words().startsWith("Not for navigation."))
        assertTrue(nodes().none { it.tag() == "risk.accept" })
        nodes().tagged("risk.done").press()
        assertEquals(1, closed)
        assertTrue(book.prefs.all.isEmpty())
    }

    @Test fun theGateHoldsEverythingBehindTheScreen() {
        show { RiskGate { SettingsRow("the app", onClick = {}) } }
        assertTrue("nothing of the app shows first", nodes().none { it.words() == "the app" })
        nodes().tagged("risk.accept").press()
        assertNotNull(nodes().saying("the app"))
        assertTrue(nodes().none { it.tag() == "risk.passage" })

        // the declaration's delete: nothing jumps while the app is in front; the screen is back on the next open
        book.delete(Book.RISK)
        settle()
        assertNotNull(nodes().saying("the app"))
        controller.pause().stop(); settle()
        controller.start().resume(); settle()
        assertNotNull(nodes().tagged("risk.passage"))
        assertTrue(nodes().none { it.words() == "the app" })
    }

    @Test fun theGateStaysOpenOnceAccepted() {
        RiskBook.of(activity).accept()
        show { RiskGate { SettingsRow("the app", onClick = {}) } }
        assertNotNull(nodes().saying("the app"))
        controller.pause().stop(); settle()
        controller.start().resume(); settle()
        assertNotNull(nodes().saying("the app"))
    }

    // ---------------------------------------------------------------- the declaration
    @Test fun theDeclarationLeadsToThePrivacyPolicyInTheBrowser() {
        show { DeclarationScreen(onClose = {}, found = Found.all, hasLines = true) }
        val link = nodes().tagged("declaration.privacy")
        assertEquals("Privacy policy", link.words())
        assertNull("opened by a tap and nothing else", shadowOf(activity).nextStartedActivity)
        link.config[SemanticsActions.OnClick].action!!.invoke(); settle()
        val i = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, i.action)
        assertEquals(PrivacyPage.ADDRESS, i.dataString)
        assertNull("nothing goes with it", i.extras)
    }

    @Test fun theDeclarationListsEveryRowWithItsWordsAndSize() {
        book.put(Book.SKY, JSONObject().put("sky", "solarSystem"))
        show { DeclarationScreen(onClose = {}, found = Found.all, purchasesRead = 3, hasLines = true) }
        val all = nodes()
        for (r in Declaration.rows) {
            val n = all.tagged("declaration.row.${r.id}")
            val title = activity.getString(activity.resources.getIdentifier(r.title, "string", activity.packageName))
            assertTrue("${r.id} reads as one thing, its title first: ${n.words()}", n.words().startsWith("$title "))
        }
        assertTrue(all.tagged("declaration.row.sky").words().endsWith(" 21 B"))
        assertTrue(all.tagged("declaration.row.risk").words().endsWith(" Nothing kept"))
        assertTrue(all.tagged("declaration.row.motion").words().endsWith(" Kept nowhere"))
        assertTrue(all.tagged("declaration.row.purchases").words().endsWith(" 3 read"))
        for (h in listOf("Declaration", "Kept on this phone", "Read, kept nowhere", "Sent off this phone", "Kept by Google"))
            assertNotNull("$h is a heading", all.saying(h).config.getOrNull(SemanticsProperties.Heading))
        assertEquals("Back", all.tagged("declaration.back").words())
        everyControlIsLabelled(all)
    }

    /** A build made without the story lists none of Lines' rows, covered or found; every other row stands. */
    @Test fun aBuildWithoutLinesListsNoneOfItsRows() {
        book.prefs.edit().putBoolean(Book.LINES_MET, true).putString(Book.LINES_RECORD, "{}").commit()
        show { DeclarationScreen(onClose = {}, found = Found.all, hasLines = false) }
        val tags = nodes().mapNotNull { it.tag() }.filter { it.startsWith("declaration.row.") }.map { it.removePrefix("declaration.row.") }
        assertEquals(Declaration.rows.map { it.id }.filter { !it.startsWith("lines") }, tags)
        assertTrue(nodes().none { it.words().contains("Lines") })
    }

    @Test fun aCoveredRowSaysNothingOfWhatItHides() {
        book.seed()
        show { DeclarationScreen(onClose = {}, hasLines = true) }
        for (id in listOf("apple", "runeSeed", "runes")) {
            val w = nodes().tagged("declaration.row.$id").words()
            assertTrue(w, w.startsWith("Not found yet Something you haven't come across yet."))
        }
        assertTrue("covered, it still shows its size", nodes().tagged("declaration.row.runeSeed").words().endsWith(" 8 B"))
        assertTrue(nodes().none { it.words().contains("rune", ignoreCase = true) && it.tag()?.startsWith("declaration.row.") == true && it.tag() != "declaration.row.location" && it.tag() != "declaration.row.microphone" })
    }

    @Test fun selectIsOffWithNothingKept() {
        show { DeclarationScreen(onClose = {}, hasLines = true) }
        assertFalse(nodes().tagged("declaration.select").enabled())
        assertEquals("Select", nodes().tagged("declaration.select").words())
    }

    @Test fun selectTickDeleteAndConfirm() {
        RiskBook.of(activity).accept()
        book.place(40.7128, -74.006, 1L)
        book.prefs.edit().putString(Book.MODE, "brightly").commit()
        var forgot: Set<String>? = null
        show { DeclarationScreen(onClose = {}, onForgot = { forgot = it }, hasLines = true) }
        assertTrue(nodes().none { it.tag() == "declaration.delete" })

        nodes().tagged("declaration.select").press()
        assertEquals("Done", nodes().tagged("declaration.select").words())
        assertFalse("nothing ticked yet", nodes().tagged("declaration.delete").enabled())
        // only rows that hold something can be ticked, and each is a checkbox to TalkBack
        val boxes = nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox }
        assertEquals(setOf("declaration.row.risk", "declaration.row.place", "declaration.row.mode"), boxes.map { it.tag() }.toSet())
        for (b in boxes) assertEquals(ToggleableState.Off, b.config.getOrNull(SemanticsProperties.ToggleableState))

        nodes().tagged("declaration.row.place").press()
        nodes().tagged("declaration.row.mode").press()
        assertEquals(ToggleableState.On, nodes().tagged("declaration.row.place").config.getOrNull(SemanticsProperties.ToggleableState))
        assertTrue(nodes().tagged("declaration.delete").enabled())
        nodes().tagged("declaration.delete").press()

        // the confirmation says what comes back, row by row, and nothing has gone yet
        val dialog = dialogNodes()
        assertNotNull(dialog.saying("Delete from this phone?"))
        assertNotNull(dialog.saying(string(R.string.declaration_place_after) + "\n" + string(R.string.declaration_mode_after)))
        assertNotNull(dialog.saying("Cancel"))
        assertTrue(book.prefs.contains(Book.PLACE))
        assertNull(forgot)

        dialog.tagged("declaration.confirm").press()
        assertFalse(book.prefs.contains(Book.PLACE))
        assertFalse(book.prefs.contains(Book.MODE))
        assertTrue("what wasn't ticked stays", book.prefs.contains(Book.RISK))
        assertEquals(setOf("place", "mode"), forgot)
        assertEquals("out of Select again", "Select", nodes().tagged("declaration.select").words())
        assertTrue(nodes().tagged("declaration.row.place").words().endsWith(" Nothing kept"))
        assertEquals(Declaration.rows(Kind.KEPT).size, nodes().count { it.tag()?.startsWith("declaration.row.") == true && Declaration.row(it.tag()!!.removePrefix("declaration.row."))!!.kind == Kind.KEPT })
    }

    // ---------------------------------------------------------------- the settings sheet
    @Test fun theSheetsRowsAreLabelledAndReport() {
        val pressed = ArrayList<String>()
        var brightly by mutableStateOf(false)
        show {
            SettingsRows(
                brightly = brightly, onMode = { brightly = it; pressed.add("mode $it") }, onRisk = { pressed.add("risk") },
                onDeclaration = { pressed.add("declaration") }, onDone = { pressed.add("done") },
                extra = { SettingsRow("Fares", onClick = { pressed.add("fares") }, note = "Untimed glass") },
            )
        }
        everyControlIsLabelled(nodes())
        assertNotNull(nodes().saying("Settings").config.getOrNull(SemanticsProperties.Heading))
        assertEquals("Not for navigation", nodes().tagged("settings.risk").words())
        assertEquals("Declaration", nodes().tagged("settings.declaration").words())
        assertEquals("Darkly", nodes().tagged("settings.darkly").words())
        assertEquals("Brightly", nodes().tagged("settings.brightly").words())
        assertEquals(true, nodes().tagged("settings.darkly").config.getOrNull(SemanticsProperties.Selected))
        assertEquals(false, nodes().tagged("settings.brightly").config.getOrNull(SemanticsProperties.Selected))

        nodes().tagged("settings.brightly").press()
        assertEquals(true, nodes().tagged("settings.brightly").config.getOrNull(SemanticsProperties.Selected))
        nodes().tagged("settings.brightly").press()      // already Brightly: nothing to report
        nodes().tagged("settings.darkly").press()
        nodes().saying("Fares Untimed glass").press()
        nodes().tagged("settings.risk").press()
        nodes().tagged("settings.declaration").press()
        nodes().tagged("settings.done").press()
        assertEquals(listOf("mode true", "mode false", "fares", "risk", "declaration", "done"), pressed)
    }
}
