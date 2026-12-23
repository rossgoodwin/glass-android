package com.rossgoodwin.glass.tablet

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.apple.AppleIntroScreen
import com.rossgoodwin.glass.core.declaration.Found
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.notes.Notes
import com.rossgoodwin.glass.declaration.DeclarationScreen
import com.rossgoodwin.glass.fares.FakeBilling
import com.rossgoodwin.glass.fares.FareScreen
import com.rossgoodwin.glass.fares.Store
import com.rossgoodwin.glass.goat.GoatScreen
import com.rossgoodwin.glass.listen.Listen
import com.rossgoodwin.glass.listen.ListenCard
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.rossgoodwin.glass.live.BoardingPassCard
import com.rossgoodwin.glass.notes.NoteBand
import com.rossgoodwin.glass.notes.NoteWriter
import com.rossgoodwin.glass.place.PlaceCard
import com.rossgoodwin.glass.risk.RiskScreen
import com.rossgoodwin.glass.runes.RuneIntroCard
import com.rossgoodwin.glass.runes.RuneKeysPanel
import com.rossgoodwin.glass.runes.RuneLedgerScreen
import com.rossgoodwin.glass.settings.SettingsRow
import com.rossgoodwin.glass.settings.SettingsRows
import com.rossgoodwin.glass.shortcuts.InstrumentsCard
import com.rossgoodwin.glass.shortcuts.WhereCard
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/*
 * Every screen and card, composed on a tablet: upright at 840dp wide and on its side at 1280dp. Each has to compose,
 * say something, and keep everything it says and everything that can be pressed inside the screen. Where a screen
 * already caps how far its words run, the cap is held. The measured widths are printed for the audit in
 * docs/port/shortcuts.md; what a screen looks like is for a real tablet.
 */
abstract class TabletScreens(private val w: Int, private val h: Int) {
    @After fun close() = Probe.closeAll()

    /** Compose, and hold what every screen owes a tablet. Returns the widest run of words and widest control, in dp. */
    private fun on(name: String, maxWords: Int? = null, maxControl: Int? = null, content: @Composable () -> Unit): Pair<Float, Float> {
        val p = Probe()
        Book.of(p.activity).prefs.edit().clear().commit()
        p.show(content = content)
        val said = p.nodes().filter { it.words().isNotBlank() }
        assertTrue("$name says nothing at ${w}dp", said.isNotEmpty())
        for (n in said) assertTrue("$name: \"${n.words().take(40)}\" runs off the screen (${p.left(n)} to ${p.right(n)} of $w)", p.left(n) >= -0.5f && p.right(n) <= w + 0.5f)
        for (n in p.nodes().filter { it.config.getOrNull(SemanticsActions.OnClick) != null }) assertTrue("$name: a control with no label", n.words().isNotBlank())
        val words = p.widestWords(); val control = p.widestControl()
        val foot = p.nodes().filter { it.config.getOrNull(SemanticsActions.OnClick) != null }.maxOfOrNull { p.bottom(it) } ?: 0f
        println("AUDIT ${w}x$h $name: widest words ${words.toInt()}dp, widest control ${control.toInt()}dp, lowest control ends at ${foot.toInt()}dp")
        if (maxWords != null) assertTrue("$name: words run ${words}dp, past $maxWords", words <= maxWords + 0.5f)
        if (maxControl != null) assertTrue("$name: a control runs ${control}dp, past $maxControl", control <= maxControl + 0.5f)
        return words to control
    }
    @Composable private fun Over(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { content() }

    // the screens that already hold their words to a column
    @Test fun theRiskScreen() { on("risk", maxWords = 560, maxControl = 560) { RiskScreen(onAccept = {}) } }
    @Test fun theSkyTest() { on("goat", maxWords = 640, maxControl = 640) { GoatScreen(onChosen = {}) } }
    @Test fun theApplesIntroduction() { on("apple intro", maxWords = 560, maxControl = 560) { AppleIntroScreen(onDone = {}) } }

    // the cards: GlassCard's 420dp
    @Test fun thePlaceCard() { on("place card", maxWords = 420, maxControl = 420) { Over { PlaceCard(onDone = {}) } } }
    @Test fun thePlaceCardRefused() { on("place card, refused", maxWords = 420) { Over { PlaceCard(onDone = {}, refused = true) } } }
    @Test fun listensCard() {
        var listen: Listen? = null
        on("listen card", maxWords = 420, maxControl = 420) {
            val c = LocalContext.current
            val l = remember { Listen(c).also { it.press(); listen = it } }
            Over { ListenCard(onDone = {}, listen = l) }
        }
        listen?.forget()
    }
    @Test fun theRunesIntroduction() { on("rune intro card", maxWords = 420) { Over { RuneIntroCard(onDone = {}) } } }
    @Test fun theBoardingPassCard() { on("boarding pass card", maxWords = 420, maxControl = 420) { Over { BoardingPassCard(prompts = true, onContinue = {}) } } }
    @Test fun findInTheSky() { on("where card", maxWords = 420, maxControl = 420) { Over { WhereCard(onDone = {}) } } }
    @Test fun theInstrumentsCard() { on("instruments card", maxWords = 420, maxControl = 420) { Over { InstrumentsCard(emptyList(), onDone = {}) } } }
    @Test fun thePilotsNote() {
        val notes = NoteWriter(); notes.wanted(GoatTier.compass, Notes.Facts(), 0L)
        on("note band", maxWords = 560) { Over { NoteBand(notes) } }
    }

    // the screens with no column of their own yet: composed and measured, their widths printed for the audit
    @Test fun theDeclaration() { on("declaration") { DeclarationScreen(onClose = {}, found = Found.all, purchasesRead = 3, hasLines = true) } }
    @Test fun theSettingsRows() {
        on("settings rows") { SettingsRows(brightly = false, onMode = {}, onRisk = {}, onDeclaration = {}, onDone = {}, extra = { SettingsRow("Fares", onClick = {}, note = "Untimed glass") }) }
    }
    @Test fun theFares() {
        val store = Store(FakeBilling { 0L }, now = { 0L }, later = { _, _ -> {} }); store.start()
        on("fares") { FareScreen(store, onBoarded = {}) }
    }
    @Test fun theFaresInTheSheet() {
        val store = Store(FakeBilling { 0L }, now = { 0L }, later = { _, _ -> {} }); store.start()
        on("fares, in the sheet") { FareScreen(store, onBoarded = {}, inSheet = true, onDeclaration = {}) }
    }
    @Test fun theRuneKeyboard() { on("rune keyboard") { RuneKeysPanel(onDone = {}) } }
    @Test fun theRuneLedger() { on("rune ledger") { RuneLedgerScreen(onKeyboard = {}, onDone = {}) } }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "sw840dp-w840dp-h1280dp-port")
class TabletUprightTest : TabletScreens(840, 1280)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "sw800dp-w1280dp-h800dp-land")
class TabletOnItsSideTest : TabletScreens(1280, 800)

/** The same, on a phone on its side: the cards were sized for an upright phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land")
class PhoneOnItsSideTest : TabletScreens(891, 411)
