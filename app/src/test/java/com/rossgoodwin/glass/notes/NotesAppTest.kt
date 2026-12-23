package com.rossgoodwin.glass.notes

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.notes.Notes
import com.rossgoodwin.glass.core.place.Where
import com.rossgoodwin.glass.tablet.Probe
import com.rossgoodwin.glass.tablet.words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.Executor

/*
 * The Pilot's notes in the app: the facts from the glass's own sky, the writer's two tries and its check, the band,
 * and that this build, with no model on board, never shows a written note.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class NotesAppTest {
    private val c: Context get() = RuntimeEnvironment.getApplication()
    private val london = 51.5074 to -0.1278
    private val day = 1_774_094_400_000L   // 2026-03-21, noon in London
    private val now: Executor = Executor { it.run() }
    @After fun close() = Probe.closeAll()

    // ---------------------------------------------------------------- the facts, from the glass's sky
    @Test fun theFactsStayInsideTheTierWithOneSubject() {
        val sky = NoteSkies.glass
        for (h in 0 until 24) {
            val t = day + h * 3_600_000L
            val sm = Notes.facts(GoatTier.sunAndMoon, london, t, sky, pressure = 1013.0, trend = "steady")
            assertTrue("one subject", sm.bodies.size <= 1)
            for (b in sm.bodies) assertTrue(b.name in listOf("Sun", "Moon"))
            assertTrue(sm.moon != null || sm.pressure != null)
            val all = Notes.facts(GoatTier.universe, london, t, sky)
            assertNotNull("no pressure: the phase every hour", all.moon)
            assertTrue(all.moon!!.lit in 0..100)
            for (b in all.bodies) {
                assertTrue("${b.name}: up, or the Sun when nothing else is", b.up || b.name == "Sun")
                when (val w = Where.locate(NoteSkies.altAz(b.name, t, london.first, london.second))) {
                    is Where.Answer.Up -> assertEquals(listOf(w.point, w.height), listOf(b.point, b.height))
                    is Where.Answer.Down -> assertEquals(listOf(w.point, -w.depth), listOf(b.point, b.height))
                    else -> throw AssertionError("no answer for ${b.name}")
                }
            }
            assertNull(Notes.facts(GoatTier.compass, london, t, sky).moon)
        }
        for (h in 0 until 24) {
            val t = day + h * 3_600_000L
            val b = Notes.facts(GoatTier.universe, london, t, sky).bodies.firstOrNull() ?: continue
            if (b.name !in Notes.faint) continue
            for (p in listOf("Moon", "Mercury", "Venus", "Mars", "Jupiter", "Saturn"))
                assertTrue("${b.name} chosen with $p up", NoteSkies.altAz(p, t, london.first, london.second)!![1] < 0)
        }
        val subjects = (0 until 24).mapNotNull { Notes.facts(GoatTier.universe, london, day + it * 3_600_000L, sky).bodies.firstOrNull()?.name }.toSet()
        assertTrue("the subject turns with the hour: $subjects", subjects.size > 1)
        val none = Notes.facts(GoatTier.universe, null, day, sky)
        assertTrue(none.bodies.isEmpty()); assertNotNull(none.moon)
        assertFalse(Notes.prompt(Notes.facts(GoatTier.universe, london, day, sky)).contains("51."))
        assertNull(NoteSkies.altAz("Vulcan", day, 0.0, 0.0))
    }

    @Test fun theMoonOnTheEquinoxOf2026() {
        // two days after the new moon of 2026-03-19: a thin waxing crescent
        val m = Notes.facts(GoatTier.sunAndMoon, null, day, NoteSkies.glass).moon!!
        assertEquals("waxing crescent", Notes.phases[m.phase])
        assertTrue("${m.lit}% lit", m.lit in 3..15)
    }

    // ---------------------------------------------------------------- the writer
    private class Model(var ready: Boolean = true, val answers: MutableList<String?>) : NotesModel {
        val asked = ArrayList<String>()
        override fun available() = ready
        override fun write(prompt: String): String? { asked.add(prompt); return if (answers.isEmpty()) null else answers.removeAt(0) }
    }
    private val facts = Notes.Facts(bodies = listOf(Notes.Body("Mars", 7, 17)), pressure = 1016, trend = "falling")
    private val brief = NotesBrief("Write one note.", listOf("marmalade"))
    private val good = "Mars is up in the northwest, 17 degrees above the horizon."

    @Test fun thisBuildHasNoModelSoNoNoteIsEverWritten() {
        assertFalse(NoNotesModel.available()); assertNull(NoNotesModel.write("anything"))
        // what a model is told is never in the repository: a checkout has it only under private/ (see theBrief...)
        assertFalse(File("src/main/assets/notes").exists())
        assertEquals(private.exists(), NotesBrief.read(c) != null)
        val w = NoteWriter(brief = NotesBrief.read(c), worker = now, main = now)
        assertFalse(w.canWrite)
        for (t in GoatTier.entries) if (t != GoatTier.compass) assertFalse(t.name, w.band(t))
        assertFalse(w.band(null))
        w.wanted(GoatTier.universe, facts, day)
        assertNull(w.text); assertFalse(w.compass)
        // the compass sky's line is fixed words, not the model's: it has its band all the same
        assertTrue(w.band(GoatTier.compass))
        w.wanted(GoatTier.compass, Notes.Facts(), day)
        assertTrue(w.compass); assertNull(w.text)
        // a model with nothing to tell it writes nothing either
        val m = Model(answers = arrayListOf(good))
        val bare = NoteWriter(m, null, now, now)
        assertFalse(bare.canWrite); bare.wanted(GoatTier.universe, facts, day)
        assertNull(bare.text); assertTrue(m.asked.isEmpty())
    }

    /** A checkout that has the author's own files: the brief is read, a model given it writes, and the held words hold.
     *  One that doesn't (the public build): no brief, and no note whatever the model. */
    private val private = File("../private/assets/notes/instructions.txt")
    @Test fun theBriefIsReadWhereTheCheckoutHasItAndNowhereElse() {
        val b = NotesBrief.read(c)
        val m = Model(answers = arrayListOf(good))
        val w = NoteWriter(m, b, now, now)
        if (!private.exists()) {
            assertNull("nothing to tell a model is in this build", b)
            assertFalse(w.canWrite); w.wanted(GoatTier.universe, facts, day); assertNull(w.text); assertTrue(m.asked.isEmpty())
            return
        }
        assertNotNull(b); b!!
        assertTrue(b.instructions.length > 200); assertFalse("no em dash to copy", b.instructions.contains('—'))
        assertTrue(b.held.isNotEmpty()); for (h in b.held) assertEquals(h.lowercase().trim(), h)
        assertTrue(w.canWrite); w.wanted(GoatTier.universe, facts, day)
        assertEquals(good, w.text)
        assertEquals(b.instructions + "\n\n" + Notes.prompt(facts), m.asked.single())
        // each held word fails a note that is otherwise true
        for (h in b.held) assertNotNull(h, Notes.fault("$good A $h.", facts, b.held))
        assertNull(Notes.fault(good, facts, b.held))
    }

    // ---------------------------------------------------------------- on the phone only
    /** No model off the phone, and no key for one: nothing in the app's code, its build files or its manifest names a
     *  hosted language model's library, address or key. (The on-device model's own library is not in this build
     *  either: docs/port/notes-model.md.) */
    @Test fun noModelOffThePhoneIsNamedAnywhere() {
        val roots = listOf("src/main", "src/tuning", "src/release", "../core/src/main", "build.gradle.kts", "../build.gradle.kts", "../settings.gradle.kts", "../core/build.gradle.kts")
            .map { File(it) }.filter { it.exists() }
        assertTrue(roots.size >= 5)
        var read = 0
        for (r in roots) r.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "kts", "java", "xml", "json", "txt", "properties") }.forEach { f ->
            read++
            for (found in offPhone(f.readText())) throw AssertionError("${f.path}: $found: the Pilot's notes are written on the phone only")
        }
        assertTrue(read > 100)
    }

    private val offPhoneNames = listOf("generativelanguage.googleapis", "aiplatform.googleapis", "firebase-ai", "firebase.ai", "firebase-vertexai",
        "vertexai", "com.google.ai.client.generativeai", "com.google.genai", "GenerativeBackend", "api.openai.com", "api.anthropic.com",
        "apiKey", "API_KEY", "api_key")
    private fun offPhone(code: String): List<String> = offPhoneNames.filter { code.contains(it) }.map { "names $it" }

    @Test fun theScanCatchesAModelOffThePhone() {
        assertEquals(emptyList<String>(), offPhone("class NoNotesModel : NotesModel { override fun available() = false }"))
        assertEquals(listOf("names firebase-ai"), offPhone("""implementation("com.google.firebase:firebase-ai")"""))
        assertEquals(listOf("names com.google.ai.client.generativeai", "names apiKey"), offPhone("""import com.google.ai.client.generativeai.GenerativeModel; GenerativeModel("m", apiKey = k)"""))
        assertEquals(listOf("names generativelanguage.googleapis"), offPhone("https://generativelanguage.googleapis.com/v1beta/models"))
    }

    // ---------------------------------------------------------------- a debug build's stand-in
    @Test fun aDebugLaunchStandsANoteInAndNoOtherBuildReadsIt() {
        val i = android.content.Intent().putExtra(NoteFlags.AS, " Mars stands low in the west. ")
        val off = NoteWriter(worker = now, main = now)
        assertFalse(NoteFlags.apply(i, off, debug = false))
        assertFalse(off.band(GoatTier.universe)); off.wanted(GoatTier.universe, facts, day); assertNull(off.text)
        val w = NoteWriter(worker = now, main = now)
        assertTrue(NoteFlags.apply(i, w, debug = true))
        assertTrue(w.band(GoatTier.universe)); assertFalse("no sky, no band", w.band(null))
        w.wanted(GoatTier.universe, Notes.Facts(), day)
        assertEquals("Mars stands low in the west.", w.text)
        w.drop(); assertNull(w.text)
        w.wanted(GoatTier.universe, facts, day + 1); assertEquals("Mars stands low in the west.", w.text)
        // the compass sky keeps its own line
        w.wanted(GoatTier.compass, Notes.Facts(), day); assertTrue(w.compass); assertNull(w.text)
        assertFalse(NoteFlags.apply(android.content.Intent(), w, debug = true))
    }

    // ---------------------------------------------------------------- where it stands: under the instruments read out
    @Test fun theNoteStandsUnderTheInstrumentsCardWhereABandIsKept() {
        val none = NoteWriter(worker = now, main = now)
        val p = Probe()
        // a sky to write about and no model: the card is as it was
        p.show { com.rossgoodwin.glass.shortcuts.InstrumentsCard(emptyList(), onDone = {}, foot = { NoteFoot(none, GoatTier.universe) { Notes.Facts() } }) }
        assertTrue(p.has("instruments.card")); assertFalse(p.has("notes.title"))
        Probe.closeAll()
        // the compass sky: its line
        val q = Probe()
        q.show { com.rossgoodwin.glass.shortcuts.InstrumentsCard(emptyList(), onDone = {}, foot = { NoteFoot(none, GoatTier.compass) { Notes.Facts() } }) }
        q.settle()
        assertTrue(q.tagged("notes.compass").words().startsWith("Your sky holds only the compass for now"))
        Probe.closeAll()
        // a note: asked for as the card comes up, for the moment handed in
        var asked = 0L
        val w = NoteWriter(Model(answers = arrayListOf(good)), brief, now, now)
        val r = Probe()
        r.show { com.rossgoodwin.glass.shortcuts.InstrumentsCard(emptyList(), onDone = {}, foot = { NoteFoot(w, GoatTier.universe, now = { day }) { ms -> asked = ms; facts } }) }
        r.settle()
        assertEquals(day, asked); assertEquals(listOf("The Pilot's note. $good"), r.tagged("notes.note").config.getOrNull(SemanticsProperties.ContentDescription))
    }

    @Test fun aNoteShowsOnlyOnceChecked() {
        val m = Model(answers = arrayListOf("Jupiter is up in the south.", good))
        val w = NoteWriter(m, brief, now, now)
        assertTrue(w.canWrite); assertTrue(w.band(GoatTier.universe))
        w.wanted(GoatTier.universe, facts, day)
        assertEquals("the second try passed", good, w.text)
        assertEquals(2, m.asked.size)
        assertEquals("Write one note.\n\n" + Notes.prompt(facts), m.asked[0])
        // the same hour and sky keep the note
        w.wanted(GoatTier.universe, facts, day + 60_000)
        assertEquals(2, m.asked.size)
        // two tries that stray, the app's own held words among them: none shows
        m.answers.addAll(listOf("Mars is up in the northwest, a marmalade 17 degrees.", "Mars is below the horizon."))
        w.wanted(GoatTier.universe, facts, day + 3_600_000L)
        assertNull(w.text); assertEquals(4, m.asked.size)
        // a model that isn't ready is never asked
        val off = Model(ready = false, answers = arrayListOf(good))
        NoteWriter(off, brief, now, now).wanted(GoatTier.universe, facts, day)
        assertTrue(off.asked.isEmpty())
        // nothing to say, nothing asked
        w.wanted(GoatTier.universe, Notes.Facts(), day + 7_200_000L)
        assertEquals(4, m.asked.size)
    }

    @Test fun aNoteDroppedWhileItWasBeingWrittenNeverShows() {
        val held = ArrayList<Runnable>()
        val m = Model(answers = arrayListOf(good, good))
        val w = NoteWriter(m, brief, worker = { held.add(it) }, main = now)
        w.wanted(GoatTier.universe, facts, day)
        w.drop()
        held.removeAt(0).run()
        assertNull(w.text); assertTrue("not even asked", m.asked.isEmpty())
        w.wanted(GoatTier.universe, facts, day); held.removeAt(0).run()
        assertEquals(good, w.text)
        w.wanted(null, facts, day)
        assertNull(w.text)
    }

    // ---------------------------------------------------------------- the band
    @Test fun theBandShowsTheNoteOrTheCompassLineOrTheAccount() {
        val w = NoteWriter(Model(answers = arrayListOf(good)), brief, now, now)
        w.wanted(GoatTier.universe, facts, day)
        val p = Probe()
        p.show { NoteBand(w) }
        assertEquals("The Pilot's notes", p.tagged("notes.title").words())
        assertNotNull(p.tagged("notes.title").config.getOrNull(SemanticsProperties.Heading))
        assertEquals(listOf("The Pilot's note. $good"), p.tagged("notes.note").config.getOrNull(SemanticsProperties.ContentDescription))
        p.press("notes.title")
        assertTrue(p.tagged("notes.fold").words().startsWith("Written on this phone by its own on-device language model"))
        assertFalse(p.has("notes.note"))
        p.press("notes.title")
        w.wanted(GoatTier.compass, Notes.Facts(), day); p.settle()
        assertTrue(p.tagged("notes.compass").words().startsWith("Your sky holds only the compass for now"))
        assertTrue(p.width(p.tagged("notes.compass")) <= NoteBandSize.MAXW)
    }
}
