package com.rossgoodwin.glass.runes

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.robolectric.RuntimeEnvironment
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneAngles
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.RuneGrid
import com.rossgoodwin.glass.core.runes.RuneKept
import com.rossgoodwin.glass.core.runes.RuneKeyboard
import com.rossgoodwin.glass.core.runes.RuneKeysSettings
import com.rossgoodwin.glass.core.runes.RuneRandom
import com.rossgoodwin.glass.core.runes.RuneSelf
import com.rossgoodwin.glass.core.runes.RuneSettings
import com.rossgoodwin.glass.core.runes.RuneShare
import com.rossgoodwin.glass.sky.RuneEngine
import com.rossgoodwin.glass.sky.You
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

private val RICH = RuneSettings(min = 4, max = 5, grid = RuneGrid.C, angles = RuneAngles.ANY, joined = true, curves = 0.4, rings = true, dots = true)

/*
 * The glass draws the user's rune with its own copy of the engine (sky/You.kt); the keyboard, the ledger and the box
 * use core's. These hold the two equal: the same seed gives the same runes, a code reads the same, and the rune the
 * keyboard's card shows is the rune the glass works out from the record the keyboard writes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RuneEngineTwinTest {
    @Test fun theSameSeedDrawsTheSameRunes() {
        val seeds = RuneRandom(11)
        for (grid in RuneGrid.entries) for (angles in RuneAngles.entries) for (mirror in listOf(false, true)) for (joined in listOf(false, true)) {
            val set = RuneSettings(1 + seeds.int(3), 2 + seeds.int(5), grid, angles, joined, seeds.next(), seeds.next() < 0.7, seeds.next() < 0.5, mirror)
            val sky = RuneEngine.Set(set.min, set.max, grid.raw, angles.raw, joined, set.curves, set.rings, set.dots, mirror)
            val seed = (seeds.next() * 4294967296.0).toLong()
            val a = RuneRandom(seed); val b = RuneEngine.rng(seed)
            repeat(40) { assertEquals("$set", Rune.generate(set, a).code, RuneEngine.encode(RuneEngine.generate(sky, b))) }
        }
    }

    @Test fun aCodeReadsTheSame() {
        val r = RuneRandom(5)
        val codes = ArrayList<String>()
        for (grid in RuneGrid.entries) repeat(200) { codes.add(Rune.generate(RuneSettings(1, 6, grid, curves = 0.5, rings = true, dots = true), r).code) }
        codes += listOf("", "a", "a01", "a010", "a100", "a010010", "a010120R9", "a010Rz", "a010D8", "a010D9", "b0b0Rz", "c0f1RzDf", "d010", "a01x", "a010R", "a012142", "cD0", "<svg>",
            "a010020030040050060070", "a0100200300400500600", "a010 ", "A010", "a01a0")
        for (c in codes) assertEquals(c, Rune.decode(c)?.code, RuneEngine.decode(c)?.let { RuneEngine.encode(it) })
    }

    @Test fun theStartingRuneIsTheGlasss() {
        for (seed in listOf(0L, 1L, 77L, 123456789L, 0xfffffffeL, 0xffffffffL))
            assertEquals(RuneSelf.base(seed).code, RuneEngine.encode(com.rossgoodwin.glass.sky.RuneSelf.base(seed)))
    }

    /** What the glass makes of a record, as GlassView.read has You read it. */
    private fun glass(record: JSONObject, seed: Long): String {
        val get = { k: String -> if (k == Book.RUNES) record else null }
        return RuneEngine.encode(com.rossgoodwin.glass.sky.RuneSelf.self(com.rossgoodwin.glass.sky.RuneSelf.gather(get), seed))
    }

    @Test fun theCardsRuneIsTheRuneAtTheMiddleOfTheGlass() {
        for (seed in listOf(3L, 77L, 4000000000L)) for (rich in listOf(false, true)) {
            val k = RuneKeyboard(RuneKeysSettings(builder = if (rich) RuneKeysSettings.Builder(RICH) else null), seed = seed, roll = seed + 1)
            assertEquals(glass(RuneRecord.write(k.kept, k.settings), seed), k.user.code)
            var typed = 0
            while (typed < (if (rich) 700 else 120)) {
                for (r in k.sheet(20)) if (k.keep(r)) {
                    typed++
                    if (typed < 40 || typed % 37 == 0) assertEquals("seed $seed, $typed typed", glass(RuneRecord.write(k.kept, k.settings), seed), k.user.code)
                }
                k.shuffle()
            }
            if (rich) assertTrue(k.kept.box.remnants.isNotEmpty())
        }
    }

    /** The glass reads the ends and the weight the keyboard writes: its rune's key changes when either does. */
    @Test fun theGlassReadsTheKeyboardsEndsAndWeight() {
        val you = You()
        val kept = RuneKept.of(listOf("a010120"))
        fun set(s: RuneKeysSettings): String? { val rec = RuneRecord.write(kept, s); you.set({ k -> if (k == Book.RUNES) rec else null }, 7, 0, true); return you.code }
        val angled = set(RuneKeysSettings())
        assertTrue(angled!!.contains("angled6:"))
        assertTrue(set(RuneKeysSettings(ends = RuneEnds.ROUND, weight = 9.0))!!.contains("round9:"))
        assertTrue("mixed ends fall to square on the glass for now", set(RuneKeysSettings(ends = RuneEnds.MIX))!!.contains("square6:"))
    }
}

/** The record on the phone: what the keyboard writes, the glass and a new keyboard read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RuneKeysTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun aRuneKeptIsWrittenAndTheGlassIsTold() {
        val book = Book(context)
        val keys = RuneKeys(book)
        var told = 0
        keys.onChanged = { told++ }
        assertNull(book.json(Book.RUNES))
        val sheet = keys.keyboard.sheet(20)
        assertTrue(keys.keep(sheet[0])); assertTrue(keys.keep(sheet[1]))
        assertFalse(keys.keep(sheet[1]))
        assertEquals(2, told)
        val rec = book.json(Book.RUNES)!!
        assertEquals(1, rec.getInt("v"))
        assertEquals(listOf(sheet[0].code, sheet[1].code), (0 until rec.getJSONArray("kept").length()).map { rec.getJSONArray("kept").getString(it) })
        assertEquals(2, rec.getJSONObject("box").getInt("n"))
        assertEquals("angled", rec.getJSONObject("set").getString("ends"))
        assertEquals(setOf("v", "kept", "box", "set"), rec.keys().asSequence().toSet())

        // a new keyboard (Glass opened again) reads the same runes, and has nothing for delete to take back
        val again = RuneKeys(book)
        assertEquals(keys.keyboard.kept, again.keyboard.kept)
        assertEquals(keys.user, again.user)
        assertFalse(again.takeBack())

        // delete: the last rune typed, once
        assertTrue(keys.takeBack()); assertFalse(keys.takeBack())
        assertEquals(1, book.json(Book.RUNES)!!.getJSONArray("kept").length())
        assertEquals(3, told)
    }

    @Test fun theSettingsAndABoxOfManyReadBack() {
        val book = Book(context)
        val keys = RuneKeys(book)
        keys.settings(RuneKeysSettings(RuneKeysSettings.Builder(RICH).copy(mirror = true, angles = RuneAngles.FORTY_FIVE), RuneEnds.MIX, 8.5, dance = false, danceSeen = true))
        val sv = keys.sheetVersion
        while (keys.keyboard.kept.box.n < 450) { for (r in keys.keyboard.sheet(35)) keys.keep(r); keys.shuffle() }
        assertTrue(keys.sheetVersion > sv)
        val again = RuneKeys(book)
        assertEquals(keys.settings, again.settings)
        assertEquals(keys.keyboard.kept, again.keyboard.kept)
        assertTrue(again.keyboard.kept.box.remnants.isNotEmpty())
        assertTrue("the record stays small", book.prefs.getString(Book.RUNES, "")!!.length < 16000)
    }

    @Test fun aPlainListOfCodesAndABrokenRecordStillRead() {
        val (kept, set) = RuneRecord.read(JSONObject("""{"v":1,"kept":["a010120","nonsense",7,"a010"],"set":{"ends":"round","weight":"heavy"}}"""))
        assertEquals(listOf("a010120", "a010"), kept.codes)
        assertEquals(RuneKeysSettings(ends = RuneEnds.ROUND), set)
        val (none, plain) = RuneRecord.read(null)
        assertEquals(RuneKept(), none); assertEquals(RuneKeysSettings(), plain)
        val (broken, _) = RuneRecord.read(JSONObject("""{"box":{"n":3,"c":[[0,0,"a010"],"x",[0,1],[0,2,"zz"],[9,9,"a010"]]}}"""))
        assertEquals(listOf("a010"), broken.codes); assertEquals(3, broken.box.n)
    }

    @Test fun theKeyboardSeenWritesItsSettingsOnceAndTheRuneIsMetOnce() {
        val book = Book(context)
        val keys = RuneKeys(book)
        var told = 0
        keys.onChanged = { told++ }
        keys.settle(); keys.settle()
        assertEquals(1, told)
        assertEquals("angled", book.json(Book.RUNES)!!.getJSONObject("set").getString("ends"))
        assertFalse(keys.met)
        keys.met()
        assertTrue(RuneKeys(book).met)
        // the declaration deletes the record: read again, the starting rune stands
        keys.keep(keys.keyboard.sheet(3)[0])
        book.delete(Book.RUNES)
        keys.reload()
        assertEquals(RuneSelf.base(book.seed()), keys.user)
    }

    @Test fun unfedTheKeysAreNotListening() {
        val keys = RuneKeys(Book(context))
        assertFalse(keys.listening)
        keys.dance(0.5f)
        assertTrue(keys.listening)
        assertEquals(0.5, keys.low, 1e-9); assertEquals(0.5, keys.mid, 1e-9)
    }
}

/** Sharing: one text file, in its own folder of the cache, lent for reading; no picture, no other words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RuneShareKitTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun share(n: Int): RuneShare {
        val k = RuneKeyboard(RuneKeysSettings(builder = RuneKeysSettings.Builder(RICH)), seed = 4, roll = 8)
        while (k.kept.box.n < n) { for (r in k.sheet(35)) if (k.kept.box.n < n) k.keep(r); k.shuffle() }
        return RuneShare(k.user, k.kept)
    }

    @Test fun theTextIsTheApprovedWordsAndTheCodes() {
        val s = share(25)
        val lines = RuneShareKit.text(context, s).split("\n")
        assertEquals("Runes from Glass", lines[0])
        assertEquals("My rune: ${s.rune!!.code}", lines[2])
        assertEquals("What my runes share:", lines[4])
        assertTrue(lines[5].startsWith("Lines per rune "))
        val from = lines.indexOf("My runes as Glass writes them, oldest first:")
        assertEquals(s.runes.map { it.code }, lines.drop(from + 1).flatMap { it.split(" ") })
        assertTrue(RuneShareKit.text(context, share(3)).contains("With only 3 kept, these figures are mostly noise."))
    }

    @Test fun oneTextFileInItsOwnFolderLentForReading() {
        val s = share(12)
        val i = RuneShareKit.intent(context, s)
        assertEquals(Intent.ACTION_SEND, i.action)
        assertEquals("text/plain", i.type)
        @Suppress("DEPRECATION") val uri = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals(context.packageName + ".runes", uri.authority)
        assertEquals(listOf("runes", "Runes.txt"), uri.pathSegments)
        assertTrue(i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, i.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        assertFalse("the words go in the file only", i.hasExtra(Intent.EXTRA_TEXT))
        val dir = File(context.cacheDir, RuneShareKit.DIR)
        assertEquals(listOf("Runes.txt"), dir.list()!!.toList())
        assertEquals(RuneShareKit.text(context, s) + "\n", File(dir, "Runes.txt").readText())
        assertEquals(RuneShareKit.text(context, s) + "\n", context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
        RuneShareKit.sweep(context)
        assertEquals(0, dir.list()!!.size)
    }
}
