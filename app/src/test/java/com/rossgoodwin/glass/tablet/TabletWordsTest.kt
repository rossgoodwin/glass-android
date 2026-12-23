package com.rossgoodwin.glass.tablet

import android.content.Context
import com.rossgoodwin.glass.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/*
 * The app's words on a tablet (tools/tablet/words.py): every string that names the phone has a tablet variant in
 * values-sw600dp/strings_tablet.xml, made by the tool from the phone's words. Held here so a string changed in values/
 * can't leave its tablet words behind, and so nothing says "phone" on a tablet unless the tool keeps it on purpose.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TabletWordsTest {
    /** Kept as they are on a tablet (the tool's KEEP). */
    private val kept = setOf("listen_card_story", "declaration_hinge_drives")
    private val subs = listOf(
        Regex("\\bevery phone\\b") to "every Glass",
        Regex("\\b([Tt]he|[Yy]our|[Tt]his|[Aa]|[Ee]ach|[Oo]ther) phone\\b") to "$1 tablet",
    )
    private val phone = Regex("\\bphone\\b")
    private val string = Regex("<string name=\"([^\"]+)\">(.*?)</string>", RegexOption.DOT_MATCHES_ALL)

    private fun read(f: File): Map<String, String> =
        string.findAll(f.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")).associate { it.groupValues[1] to it.groupValues[2] }
    private fun phones(): Map<String, String> =
        File("src/main/res/values").listFiles { f -> f.name.startsWith("strings") && f.extension == "xml" }!!.sortedBy { it.name }.flatMap { read(it).entries }.associate { it.key to it.value }
    private fun tablets(): Map<String, String> = read(File("src/main/res/values-sw600dp/strings_tablet.xml"))
    private fun tablet(v: String): String = subs.fold(v) { s, (re, to) -> re.replace(s, to) }

    @Test fun theTabletsWordsAreThePhonesWithTheDeviceRenamed() {
        val want = phones().filter { (k, v) -> k !in kept && phone.containsMatchIn(v) }.mapValues { tablet(it.value) }
        assertTrue(want.isNotEmpty())
        assertEquals("run python3 tools/tablet/words.py", want.toSortedMap(), tablets().toSortedMap())
    }

    @Test fun nothingSaysPhoneOnATablet() {
        val t = tablets()
        for ((k, v) in phones()) if (k !in kept) assertFalse("$k says the phone's words on a tablet: run python3 tools/tablet/words.py", phone.containsMatchIn(t[k] ?: v))
        for (k in kept) assertFalse("$k is kept as it is", k in t)
    }

    private val c: Context get() = RuntimeEnvironment.getApplication()

    @Test @Config(qualifiers = "w411dp-h891dp")
    fun aPhoneReadsThePhonesWords() {
        assertEquals("Delete from this phone?", c.getString(R.string.declaration_confirm))
        assertEquals("No data leaves your phone.*", c.getString(R.string.fares_asterisk))
    }

    @Test @Config(qualifiers = "sw800dp-w1280dp-h800dp-land")
    fun aTabletReadsTheTablets() {
        assertEquals("Delete from this tablet?", c.getString(R.string.declaration_confirm))
        assertEquals("No data leaves your tablet.*", c.getString(R.string.fares_asterisk))
        assertEquals("Kept on this tablet", c.getString(R.string.declaration_kept))
        assertTrue(c.getString(R.string.notes_fold).startsWith("Written on this tablet by its own on-device language model"))
        assertTrue("the Pilot's story stays his", c.getString(R.string.listen_card_story).contains("the phone's battery"))
    }

    @Test @Config(qualifiers = "sw600dp-w600dp-h960dp")
    fun aSmallTabletDoesToo() { assertEquals("Kept on this tablet", c.getString(R.string.declaration_kept)) }
}
