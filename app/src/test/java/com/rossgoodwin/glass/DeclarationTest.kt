package com.rossgoodwin.glass

import com.rossgoodwin.glass.core.declaration.Declaration
import com.rossgoodwin.glass.core.declaration.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/*
 * The declaration (core's Declaration) held to the app's own code.
 *
 * What goes out: the test reads every file under both modules' main sources, resources and assets, and the two folders
 * the builds differ by (src/tuning, src/release), and fails on any web address that isn't one of Declaration.calls or
 * Declaration.opens (an address the phone is handed and the app never asks itself). A new call is a flag to bring the author first; then it goes on
 * that list, with its row.
 *
 * What's kept: every key the store names (a constant in Book) has exactly one row, and every key a row names is one
 * the store knows.
 */
class DeclarationTest {
    // ---------------------------------------------------------------- what goes out

    /** A web address as written in a file: the scheme and everything up to the first character that ends one. */
    private val address = Regex("""https?://[^\s"'<>()\[\]{}\\,;`]*""")

    /** XML's own names for its vocabularies: addresses in form only, which nothing ever asks. */
    private val namespaces = listOf("http://schemas.android.com/")

    /** Files that aren't text, which the scan passes over. */
    private val pictures = setOf("png", "webp", "jpg", "jpeg", "gif", "ttf", "otf", "ogg", "mp3", "m4a", "wav", "flac", "bin")

    private fun roots() = listOf("src/main", "src/tuning", "src/release", "../core/src/main").map { File(it) }.filter { it.exists() }

    /**
     * The author's own files, where a checkout has them (private/assets joins the app's assets; see app/build.gradle.kts).
     * They ship in a build made with them, so they are under the scan whenever they are there.
     */
    private fun theirs() = File("../private/assets").takeIf { it.isDirectory }

    /**
     * Lines' story names two sources in its note, as the page links them. In the app they are read as their words
     * alone: nothing in Lines follows a link (LinesAppTest.nothingInLinesOpensAWebPage holds that), so neither is a
     * call. The story is kept outside this repository, and so are its links: they are known here by their SHA-256.
     */
    private val storySources = setOf(
        "2613c2af3bed49b14f5e3add2fe547396b234a9cfb3de83b447e7ba3eb406153",
        "7f66392abc7d5f7d86c472acad1eee5b6b4471a75572bb4f942eeaca54f28bfa",
    )
    private fun sha256(s: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun isTheStory(file: File): Boolean = file.invariantSeparatorsPath.endsWith("private/assets/lines/story.json")

    /** What a file may hold besides the calls: an XML namespace in an XML file, the licence's own page in a font's
     *  licence, and the story's two sources in Lines' story file. */
    private fun excused(file: File, found: String): Boolean =
        (file.extension == "xml" && namespaces.any { found.startsWith(it) }) ||
            (file.extension == "txt" && file.name.startsWith("OFL") && file.parentFile?.name == "fonts") ||
            (isTheStory(file) && sha256(found) in storySources)

    /** Every web address in a text that the declaration doesn't list, as "line: address". */
    private fun strays(file: File, text: String): List<String> {
        val out = ArrayList<String>()
        text.lineSequence().forEachIndexed { i, line ->
            for (m in address.findAll(line)) {
                val found = m.value.trimEnd('.', ':', '!', '?', '*')   // a sentence's own end is no part of it
                if (!Declaration.allows(found) && !excused(file, found)) out.add("${file.path}:${i + 1}: $found")
            }
        }
        return out
    }

    @Test fun noAddressButTheDeclarationsCalls() {
        val roots = roots()
        assertEquals("run from the app module", 4, roots.size)
        val all = roots + listOfNotNull(theirs())
        val hits = ArrayList<String>()
        var read = 0
        for (r in all) r.walkTopDown().filter { it.isFile && it.extension.lowercase() !in pictures }.forEach { f ->
            read++
            hits.addAll(strays(f, f.readText(Charsets.ISO_8859_1)))
        }
        assertTrue("the scan read nothing", read > 10)
        assertTrue("these web addresses aren't on the declaration (core's Declaration.calls):\n" + hits.joinToString("\n"), hits.isEmpty())
    }

    @Test fun theScanReadsTheCallsThemselves() {
        // the list's own file is under the scan, so the calls are found there and pass
        val f = File("../core/src/main/kotlin/com/rossgoodwin/glass/core/declaration/Declaration.kt")
        val text = f.readText()
        for (c in Declaration.calls) assertTrue(c, text.contains("\"$c\""))
        assertTrue(strays(f, text).isEmpty())
    }

    /** An address in Declaration.opens is one the phone is handed: written in the one file that hands it on, and that
     *  file asks no address anything. */
    @Test fun anAddressHandedOnIsWrittenOnceAndNeverAsked() {
        // each address, and the one file that hands it on
        val from = mapOf(
            com.rossgoodwin.glass.fares.Redeem.ADDRESS to "fares/FareScreen.kt",
            com.rossgoodwin.glass.declaration.PrivacyPage.ADDRESS to "declaration/DeclarationScreen.kt",
        )
        assertEquals(from.keys.toList(), Declaration.opens)
        val asking = Regex("""\bNet\b|\bHttp\b|HttpURLConnection|HttpsURLConnection|openConnection|openStream|\bURL\(|Socket""")
        for (a in Declaration.opens) {
            val holders = roots().flatMap { r -> r.walkTopDown().filter { it.isFile && it.extension == "kt" && it.readText().contains(a) }.toList() }.map { it.name }
            assertEquals("$a is written where it is listed and where it is handed on, nowhere else", setOf("Declaration.kt", File(from.getValue(a)).name), holders.toSet())
            val hands = File("src/main/java/com/rossgoodwin/glass/${from.getValue(a)}").readText()
            assertTrue("${from[a]} hands it to the phone to open", hands.contains("Intent(Intent.ACTION_VIEW, address)"))
            assertTrue("${from[a]} asks no address anything: ${asking.find(hands)?.value}", !asking.containsMatchIn(hands))
            assertTrue("$a is not one the app calls", !Declaration.asks(a))
        }
    }

    @Test fun theScanCatchesAnyOtherAddress() {
        val kt = File("src/main/java/com/rossgoodwin/glass/Anything.kt")
        fun caught(line: String) = strays(kt, line).size
        assertEquals(1, caught("""val u = URL("https://example.com/collect")"""))
        assertEquals(1, caught("""val u = "http://board.rossgoodwin.com/board""""))
        assertEquals(1, caught("""val u = "https://board.rossgoodwin.com/board/extra""""))
        assertEquals(1, caught("""val u = "https://board.rossgoodwin.com/boards""""))
        assertEquals(1, caught("""val u = "https://" + host"""))
        assertEquals(1, caught("// see https://example.com."))
        assertEquals(2, caught("""listOf("https://a.example", "https://b.example")"""))
        assertEquals(1, caught("""xmlns:android="http://schemas.android.com/apk/res/android""""))
        assertEquals(0, caught("""val u = "https://board.rossgoodwin.com/sea""""))
        assertEquals(0, caught("""val u = "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=${'$'}lat""""))
        assertEquals(0, caught("// the board (https://board.rossgoodwin.com/board)."))
        // the one address handed on passes exactly as written, and with nothing after it
        assertEquals(0, caught("""const val ADDRESS = "https://play.google.com/redeem""""))
        assertEquals(1, caught("""val u = "https://play.google.com/redeem?code=ABC""""))
        assertEquals(1, caught("""val u = "https://play.google.com/store/apps""""))
        assertEquals(0, caught("""const val ADDRESS = "https://rossgoodwin.com/glass/android/privacy""""))
        assertEquals(1, caught("""val u = "https://rossgoodwin.com/glass/android/privacy?from=app""""))
        // the two excuses hold only where they belong
        assertEquals(0, strays(File("src/main/AndroidManifest.xml"), """<manifest xmlns:android="http://schemas.android.com/apk/res/android">""").size)
        assertEquals(1, strays(File("src/main/AndroidManifest.xml"), """<data android:host="https://example.com" />""").size)
        assertEquals(0, strays(File("src/main/assets/fonts/OFL-DM-Mono.txt"), "http://scripts.sil.org/OFL").size)
        assertEquals(1, strays(File("src/main/assets/notes.txt"), "http://scripts.sil.org/OFL").size)
        assertEquals(1, strays(File("src/main/res/raw/OFL.txt"), "http://scripts.sil.org/OFL").size)
        // the story's excuse: its own two sources, in its own file, and nothing else there or anywhere
        val story = File("../private/assets/lines/story.json")
        assertEquals(1, strays(story, """"href": "https://example.com/collect"""").size)
        assertEquals(1, strays(File("src/main/assets/lines/story.json"), """"href": "https://example.com/collect"""").size)
        theirs()?.let { dir ->
            val real = File(dir, "lines/story.json")
            val found = address.findAll(real.readText()).map { it.value }.toSet()
            assertEquals("the story's own links are the two known", storySources, found.map { sha256(it) }.toSet())
            val one = found.first()
            assertEquals(0, strays(real, "\"href\": \"$one\"").size)
            assertEquals(1, strays(real, "\"href\": \"$one/more\"").size)
            assertEquals(1, strays(File("src/main/assets/story.json"), "\"href\": \"$one\"").size)
            assertEquals(1, strays(kt, "val u = \"$one\"").size)
        }
    }

    // ---------------------------------------------------------------- what's kept

    /**
     * Keys other features keep in the same preferences ("glass") under names of their own, until Book names them.
     * Add a feature's key here with its row in core's Declaration.rows.
     */
    private val others = listOf<String>()

    /** Every key the store names: Book's string constants by value, the preferences' own name apart. */
    private fun bookKeys(): List<String> = Book::class.java.declaredFields
        .filter { Modifier.isStatic(it.modifiers) && Modifier.isFinal(it.modifiers) && it.type == String::class.java && it.name != "NAME" }
        .map { it.isAccessible = true; it.get(null) as String }

    @Test fun theStoresKeysAreRead() {
        val keys = bookKeys()
        assertTrue("Book's constants weren't found: $keys", keys.containsAll(listOf(Book.RISK, Book.PLACE, Book.SEED, Book.RUNES, Book.MODE, Book.FIRST, Book.SKY, Book.PRESSURE)))
        assertTrue("the preferences' name is no record", Book.NAME !in keys)
        assertEquals("two constants share a key", keys.size, keys.toSet().size)
    }

    @Test fun everyRowsKeyIsOneTheStoreKnows() {
        val known = (bookKeys() + others).toSet()
        for (r in Declaration.rows) for (k in r.keys)
            assertTrue("the row \"${r.id}\" names the key \"$k\", which is no constant in Book and isn't in this test's `others`", k in known)
    }

    @Test fun everyKeyTheStoreKeepsHasExactlyOneRow() {
        for (k in bookKeys() + others) {
            val rows = Declaration.rows.filter { k in it.keys }
            assertEquals("the key \"$k\" needs exactly one row on the declaration (core's Declaration.rows), has ${rows.map { it.id }}", 1, rows.size)
            assertEquals("\"$k\" is kept, so its row has a delete", Kind.KEPT, rows[0].kind)
        }
        assertEquals("a key is in Book and in `others` both", (bookKeys() + others).size, (bookKeys() + others).toSet().size)
    }
}
