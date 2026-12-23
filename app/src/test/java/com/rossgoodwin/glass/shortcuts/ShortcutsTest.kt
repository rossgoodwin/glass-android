package com.rossgoodwin.glass.shortcuts

import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.MainActivity
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.instruments.Readings
import com.rossgoodwin.glass.core.look.Mode
import com.rossgoodwin.glass.core.place.Where
import com.rossgoodwin.glass.instruments.InstrumentWords
import com.rossgoodwin.glass.look.Look
import com.rossgoodwin.glass.risk.RiskBook
import com.rossgoodwin.glass.tablet.Probe
import com.rossgoodwin.glass.tablet.words
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/*
 * The app's shortcuts: what the manifest publishes, what a press does on its way into Glass, and the two cards, read
 * as TalkBack reads them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class ShortcutsTest {
    private val c: Context get() = RuntimeEnvironment.getApplication()
    private val book get() = Book.of(c)
    private val NS = "http://schemas.android.com/apk/res/android"
    // London at noon on the 2026 March equinox: the Sun stands south, about 38.6 degrees up
    private val noon = 1_774_094_400_000L
    private val london = 51.5074 to -0.1278

    @After fun close() = Probe.closeAll()
    @Before fun clean() { book.prefs.edit().clear().commit(); ShortcutInbox.close() }

    // ---------------------------------------------------------------- what the manifest publishes
    private fun published(path: String): List<Map<String, String>> {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(File(path))
        val all = doc.getElementsByTagName("shortcut")
        return (0 until all.length).map { i ->
            val s = all.item(i) as Element; val intent = s.getElementsByTagName("intent").item(0) as Element
            mapOf("id" to s.getAttributeNS(NS, "shortcutId"), "short" to s.getAttributeNS(NS, "shortcutShortLabel"),
                "long" to s.getAttributeNS(NS, "shortcutLongLabel"), "icon" to s.getAttributeNS(NS, "icon"),
                "action" to intent.getAttributeNS(NS, "action"), "package" to intent.getAttributeNS(NS, "targetPackage"),
                "class" to intent.getAttributeNS(NS, "targetClass"))
        }
    }

    @Test fun theThreeShortcutsAreTheOnesTheCodeKnows() {
        val main = published("src/main/res/xml/shortcuts.xml")
        assertEquals(Shortcut.entries.map { it.id to it.action }, main.map { it["id"] to it["action"] })
        for (s in main) {
            assertEquals("com.rossgoodwin.glass", s["package"])
            assertEquals(ShortcutActivity::class.java.name, s["class"])
            for (k in listOf("short", "long", "icon")) assertTrue("${s["id"]} $k", s.getValue(k).startsWith("@"))
        }
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:name=\"android.app.shortcuts\" android:resource=\"@xml/shortcuts\""))
        assertTrue("only Glass's own shortcuts reach the landing", Regex("ShortcutActivity\"\\s+android:exported=\"false\"").containsMatchIn(manifest))
    }

    @Test fun theBetaBuildsShortcutsDifferOnlyInTheirPackage() {
        val main = published("src/main/res/xml/shortcuts.xml"); val beta = published("src/beta/res/xml/shortcuts.xml")
        assertEquals(main.map { it - "package" }, beta.map { it - "package" })
        for (s in beta) assertEquals("com.rossgoodwin.glass.beta", s["package"])
    }

    @Test fun theNamesFitALauncher() {
        // Android's guidance: a long name within 25 characters. (The short one is asked to stay near 10; see docs/words.)
        for (id in listOf(R.string.shortcut_where_long, R.string.shortcut_instruments_long, R.string.shortcut_brightly_long))
            assertTrue(c.getString(id), c.getString(id).length <= 25)
    }

    // ---------------------------------------------------------------- the landing
    private fun land(s: Shortcut?, flags: Int = 0): ShortcutActivity {
        val i = Intent(c, ShortcutActivity::class.java).setAction(s?.action).addFlags(flags)
        return Robolectric.buildActivity(ShortcutActivity::class.java, i).create().get()
    }

    @Test fun aPressLeavesItsCardForTheGlassAndOpensGlass() {
        val a = land(Shortcut.WHERE)
        assertEquals(Shortcut.WHERE, ShortcutInbox.showing)
        assertTrue(a.isFinishing)
        assertEquals(MainActivity::class.java.name, shadowOf(a).nextStartedActivity.component!!.className)
        land(Shortcut.INSTRUMENTS)
        assertEquals("the newest press stands", Shortcut.INSTRUMENTS, ShortcutInbox.showing)
        assertTrue("nothing is written down for it", book.prefs.all.isEmpty())
    }

    @Test fun brightlyTurnsTheModeAsTheTileDoesAndOpensNoCard() {
        assertEquals(Mode.DARKLY, Look.read(book))
        val a = land(Shortcut.BRIGHTLY)
        assertEquals(Mode.BRIGHTLY, Look.read(book))
        assertNull(ShortcutInbox.showing)
        assertNotNull(shadowOf(a).nextStartedActivity)
        land(Shortcut.BRIGHTLY)
        assertEquals(Mode.DARKLY, Look.read(book))
        assertEquals(setOf(Book.MODE), book.prefs.all.keys)
    }

    @Test fun anOldTaskHandedBackIsNoPress() {
        land(Shortcut.BRIGHTLY, Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertEquals(Mode.DARKLY, Look.read(book))
        val a = land(null)
        assertNull(ShortcutInbox.showing)
        assertTrue(a.isFinishing)
    }

    // ---------------------------------------------------------------- where is Mars
    private fun sky(tier: String) = book.put(Book.SKY, JSONObject().put("sky", tier).put("by", "pilot").put("day", 1))

    @Test fun theGatesComeInOrderAndTheWordsAreTheApps() {
        book.place(london.first, london.second, noon)
        assertEquals(Where.Answer.Risk, WhereBook.answer(c, "Mars", noon))
        assertEquals("Open Glass first. There's a screen to read before it shows you any sky.", WhereBook.words(c, Where.Answer.Risk, "Mars"))
        RiskBook(book).accept()
        assertEquals(Where.Answer.NoSky, WhereBook.answer(c, "Mars", noon))
        sky("sunAndMoon")
        assertEquals(Where.Answer.Past, WhereBook.answer(c, "Mars", noon))
        assertEquals("Mars isn't in your sky. The GOAT decides how far it reaches.", WhereBook.words(c, Where.Answer.Past, "Mars"))
        assertEquals(Where.Answer.Past, WhereBook.answer(c, "Vulcan", noon))
        book.delete(Book.PLACE)
        assertEquals(Where.Answer.NoPlace, WhereBook.answer(c, "Sun", noon))
        sky("compass")
        assertEquals("nothing in a compass's sky", Where.Answer.Past, WhereBook.answer(c, "Sun", noon))
    }

    @Test fun theSunAtNoonOverLondon() {
        RiskBook(book).accept(); sky("universe"); book.place(london.first, london.second, noon)
        val a = WhereBook.answer(c, "Sun", noon)
        assertTrue("south, 39 degrees up: $a", a is Where.Answer.Up && a.point == 4 && a.height == 39)
        assertEquals("Sun is in the south, 39° above the horizon.", WhereBook.words(c, a, "Sun"))
        assertEquals("Pluto is below the horizon in the northwest, 7° down.", WhereBook.words(c, Where.Answer.Down(7, 310, 7), "Pluto"))
        for (b in WhereBook.bodies) assertTrue(b, WhereBook.answer(c, b, noon).let { it is Where.Answer.Up || it is Where.Answer.Down })
    }

    // ---------------------------------------------------------------- the cards
    @Test fun nothingShowsUntilAShortcutIsPressed() {
        val p = Probe()
        p.show { ShortcutHost(emptyList()) }
        assertTrue(p.nodes().none { it.words().isNotBlank() })
        ShortcutInbox.press(Shortcut.BRIGHTLY); p.settle()
        assertTrue(p.nodes().none { it.words().isNotBlank() })
    }

    @Test fun findInTheSkyAsksWhichAndAnswersOnTheCard() {
        RiskBook(book).accept(); sky("sunAndMoon"); book.place(london.first, london.second, noon)
        val p = Probe()
        p.show { ShortcutHost(emptyList(), now = { noon }) }
        ShortcutInbox.press(Shortcut.WHERE); p.settle()
        assertNotNull(p.nodes().first { it.words() == "Find in the Sky" }.config.getOrNull(SemanticsProperties.Heading))
        assertNotNull(p.nodes().first { it.words() == "Which one? The Sun, the Moon, a planet or Pluto." })
        assertFalse(p.has("where.answer"))
        for (b in WhereBook.bodies) assertEquals(WhereBook.name(c, b), p.tagged("where.body.$b").words())
        p.press("where.body.Sun")
        assertEquals("Sun is in the south, 39° above the horizon.", p.tagged("where.answer").words())
        assertNotNull(p.tagged("where.answer").config.getOrNull(SemanticsProperties.LiveRegion))
        assertEquals(true, p.tagged("where.body.Sun").config.getOrNull(SemanticsProperties.Selected))
        p.press("where.body.Mars")
        assertEquals("Mars isn't in your sky. The GOAT decides how far it reaches.", p.tagged("where.answer").words())
        p.press("shortcut.done")
        assertNull(ShortcutInbox.showing)
        assertFalse(p.has("where.card"))
        assertEquals("the card kept nothing", setOf(Book.RISK, Book.SKY, Book.PLACE), book.prefs.all.keys)
    }

    @Test fun theInstrumentsCardSaysWhatTalkBackIsGivenOnTheGlass() {
        val r = Readings(); r.wx = Readings.Wx(baro = 1016.0, trend = "falling", windDir = 270.0, windKt = 12.0, tempC = 8.4, cloud = 40.0); r.kp = 1.7
        val lines = InstrumentWords.lines(c, r, noon)
        val p = Probe()
        p.show { ShortcutHost(lines) }
        ShortcutInbox.press(Shortcut.INSTRUMENTS); p.settle()
        assertEquals(Readings.GAUGES, lines.map { it.id })
        for (l in lines) {
            val n = p.tagged("instruments.line.${l.id}")
            assertEquals(listOf(l.label), n.config.getOrNull(SemanticsProperties.ContentDescription))
            assertEquals(l.value, n.config.getOrNull(SemanticsProperties.StateDescription))
        }
        assertTrue(lines.first { it.id == "baro" }.value.startsWith("1016"))
        p.press("shortcut.done")
        assertFalse(p.has("instruments.card"))
    }

    @Test fun withNoReadingsYetEachInstrumentSaysSo() {
        val p = Probe()
        p.show { InstrumentsCard(emptyList(), onDone = {}) }
        val none = InstrumentWords.lines(c, null)
        assertEquals(8, none.size)
        for (l in none) assertEquals(l.value, p.tagged("instruments.line.${l.id}").config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land")
    fun onAPhoneOnItsSideDoneStaysOnTheScreen() {
        val p = Probe()
        p.show { InstrumentsCard(emptyList(), onDone = {}) }
        assertTrue("Done at ${p.bottom(p.tagged("shortcut.done"))}dp of 411", p.bottom(p.tagged("shortcut.done")) <= 411f)
        assertTrue(p.width(p.tagged("instruments.card")) <= 420f)
    }
}
