package com.rossgoodwin.glass.astrology

import android.content.Intent
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.astrology.Astrology
import com.rossgoodwin.glass.core.astrology.AstrologyRecord
import com.rossgoodwin.glass.core.astrology.BirthDate
import com.rossgoodwin.glass.core.astrology.ZodiacDraw
import com.rossgoodwin.glass.core.astrology.ZodiacRead
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.sky.Scene
import com.rossgoodwin.glass.sky.Zodiac
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/*
 * Astrology's record as the app keeps it (AstrologyBook), ported from Glass for iOS (AstrologyBookTests, and the tests
 * of AstrologyTests that need the glass or the astronomy library): nothing until a date is given or picked, then one
 * JSON value under one key; its delete brings the question back; the glass takes the chart from it at any sky; the
 * Sun's sign by each reading; every word has its string.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AstrologyBookTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val book get() = Book.of(app)
    private val d = BirthDate(1984, 3, 14)

    @Before fun clear() { book.prefs.edit().clear().commit() }

    @Test fun nothingIsKeptUntilADateIsGivenOrPicked() {
        assertEquals(AstrologyRecord(), AstrologyBook.record(book))
        assertFalse(book.prefs.contains(AstrologyBook.KEY))
        val r = Astrology.declined(AstrologyBook.record(book), 4242, 2026)
        AstrologyBook.keep(book, r)
        assertEquals(r, AstrologyBook.record(book))
        assertTrue(AstrologyBook.record(book).picked)
        assertEquals("one record, one key", AstrologyBook.keys, book.prefs.all.keys)
        assertEquals("glass.astrology", AstrologyBook.KEY)
    }

    @Test fun theDeleteBringsTheQuestionBack() {
        AstrologyBook.keep(book, Astrology.given(AstrologyRecord(), d))
        assertTrue(Astrology.shows(AstrologyBook.record(book)))
        AstrologyBook.forget(book)
        assertEquals(AstrologyRecord(), AstrologyBook.record(book))
        assertFalse(Astrology.shows(AstrologyBook.record(book)))
        // and the declaration's own delete is the same thing: the key gone
        AstrologyBook.keep(book, Astrology.given(AstrologyRecord(), d))
        book.delete(AstrologyBook.KEY)
        assertEquals(AstrologyRecord(), AstrologyBook.record(book))
    }

    @Test fun anUnreadableRecordCountsAsNone() {
        book.prefs.edit().putString(AstrologyBook.KEY, "nonsense").commit()
        assertEquals(AstrologyRecord(), AstrologyBook.record(book))
        book.prefs.edit().putString(AstrologyBook.KEY, """{"on":true,"read":"trop"}""").commit()
        assertEquals(AstrologyRecord(), AstrologyBook.record(book))
    }

    @Test fun theRecordIsKeptInTheShapeGlassForIosKeeps() {
        val r = AstrologyRecord(on = true, birth = BirthDate(1961, 8, 4), picked = true, read = ZodiacRead.con, draw = ZodiacDraw.ring, houses = true)
        AstrologyBook.keep(book, r)
        val j = book.json(AstrologyBook.KEY)!!
        assertEquals(setOf("on", "birth", "picked", "read", "draw", "houses"), j.keys().asSequence().toSet())
        assertEquals("trad", j.getString("draw")); assertEquals("con", j.getString("read"))
        assertEquals(1961, j.getJSONObject("birth").getInt("year"))
        assertEquals(r, AstrologyBook.record(book))
    }

    @Test fun theGlassTakesTheChartAtAnySky() {
        for (t in GoatTier.entries) {
            val sc = Scene(null, null); sc.tier = t.ordinal
            AstrologyBook.forget(book); AstrologyBook.hand(sc, book)
            assertFalse("$t: no record, no zodiac", sc.zodiac.zod)
            AstrologyBook.keep(book, Astrology.declined(AstrologyRecord(), 7, 2026)); AstrologyBook.hand(sc, book)
            assertTrue("$t: a picked date and the switch on, the zodiac shows", sc.zodiac.zod)
            AstrologyBook.keep(book, Astrology.switched(AstrologyBook.record(book), false, 7, 2026)); AstrologyBook.hand(sc, book)
            assertFalse("$t: the switch off", sc.zodiac.zod)
        }
    }

    @Test fun theChartCarriesTheGlasssValues() {
        for (r in ZodiacRead.entries) assertEquals(r.raw, Zodiac.zMode(r.raw))
        val sc = Scene(40.7, -74.0)
        AstrologyBook.keep(book, AstrologyRecord(on = true, birth = d, draw = ZodiacDraw.ring, houses = true)); AstrologyBook.hand(sc, book)
        assertFalse(sc.zodiac.ztrue(true)); assertTrue(sc.zodiac.hs)
        assertEquals("the flat ring narrows the sphere", 232.0, sc.DR, 0.0)
        AstrologyBook.keep(book, AstrologyRecord(on = true, birth = d, read = ZodiacRead.con, draw = ZodiacDraw.ring)); AstrologyBook.hand(sc, book)
        assertTrue("the constellations always go by true bearings", sc.zodiac.ztrue(true)); assertFalse(sc.zodiac.hs)
        assertEquals(272.0, sc.DR, 0.0)
        AstrologyBook.keep(book, AstrologyRecord(on = true, birth = d)); AstrologyBook.hand(sc, book)
        assertEquals("the defaults: tropical, the hoop", "trop", sc.zodiac.mode); assertEquals("true", sc.zodiac.wheel)
    }

    @Test fun aDateGoesToThePickerAndBack() {
        for (b in listOf(d, BirthDate(1900, 1, 1), BirthDate(2000, 2, 29), BirthDate(1969, 12, 31), BirthDate(1850, 6, 1))) {
            assertEquals(b, AstrologyBook.birth(AstrologyBook.millis(b)))
            assertEquals("any time that day", b, AstrologyBook.birth(AstrologyBook.millis(b) + 86_399_999L))
        }
        assertEquals(0L, AstrologyBook.millis(BirthDate(1970, 1, 1)))
        assertEquals("March 14, 1984", AstrologyBook.words(d, Locale.US))
        assertTrue(AstrologyBook.words(d).contains("1984"))
        assertTrue(AstrologyBook.thisYear() >= 2026)
    }

    @Test fun theSunsSignByEachReading() {
        // 14 March 1984: the Sun at about 354 degrees: Pisces by the equinox
        assertEquals("Pisces", AstrologyBook.sun(d, ZodiacRead.trop)?.second)
        // 25 March: Aries by the equinox, still Pisces by the stars
        val e = BirthDate(1984, 3, 25)
        assertEquals("Aries", AstrologyBook.sun(e, ZodiacRead.trop)?.second)
        assertEquals("Pisces", AstrologyBook.sun(e, ZodiacRead.sid)?.second)
        // 5 December: Sagittarius by the equinox, Scorpio by the stars, Ophiuchus among the constellations
        val o = BirthDate(1990, 12, 5)
        assertEquals(8, AstrologyBook.sun(o, ZodiacRead.trop)?.first)
        assertEquals(7, AstrologyBook.sun(o, ZodiacRead.sid)?.first)
        assertEquals(Zodiac.OPH, AstrologyBook.sun(o, ZodiacRead.con)?.first)
        // every picked date has a sign, by every reading
        for (roll in listOf(0L, 1_000_000L, 2_000_000_000L, 0xffffffffL)) for (m in ZodiacRead.entries)
            assertTrue(AstrologyBook.sun(Astrology.pick(roll, 2026), m)!!.second.isNotBlank())
    }

    @Test fun everyWordHasItsString() {
        val ids = listOf(R.string.settings_astrology, R.string.astrology_title, R.string.astrology_on, R.string.astrology_on_note, R.string.astrology_birth,
            R.string.astrology_birth_ask, R.string.astrology_birth_give, R.string.astrology_birth_decline, R.string.astrology_birth_picked,
            R.string.astrology_birth_change, R.string.astrology_sun, R.string.astrology_read, R.string.astrology_read_note, R.string.astrology_draw,
            R.string.astrology_draw_note, R.string.astrology_houses, R.string.astrology_houses_note, R.string.astrology_science, R.string.astrology_kept,
            R.string.declaration_astrology, R.string.declaration_astrology_drives, R.string.declaration_astrology_after) +
            ZodiacRead.entries.map { AstrologyBook.word(it) } + ZodiacDraw.entries.map { AstrologyBook.word(it) }
        for (id in ids) assertTrue(app.resources.getResourceEntryName(id), app.getString(id).isNotBlank())
        // each choice's string is the one its key names (the key with its dots turned to underscores)
        for (m in ZodiacRead.entries) assertEquals(m.nameKey.replace('.', '_'), app.resources.getResourceEntryName(AstrologyBook.word(m)))
        for (m in ZodiacDraw.entries) assertEquals(m.nameKey.replace('.', '_'), app.resources.getResourceEntryName(AstrologyBook.word(m)))
        // the declaration's row, when it is added, finds its words by its id
        for (n in listOf("declaration_astrology", "declaration_astrology_drives", "declaration_astrology_after"))
            assertTrue(n, app.resources.getIdentifier(n, "string", app.packageName) != 0)
        // the words of Glass for iOS, with the phone named as a phone
        assertEquals("You kept your birthday to yourself, so the Pilot assigned you one: March 14, 1984. Many happy returns.", app.getString(R.string.astrology_birth_picked, AstrologyBook.words(d, Locale.US)))
        assertEquals("Read this way, your Sun stood in Pisces.", app.getString(R.string.astrology_sun, "Pisces"))
        assertEquals("No zodiac shows without a birth date. Glass keeps yours on this phone and sends it nowhere.", app.getString(R.string.astrology_birth_ask))
        assertEquals("I’d rather not say", app.getString(R.string.astrology_birth_decline))
    }

    // ---------------------------------------------------------------- the debug launch's extras

    @Test fun theDebugExtrasWriteTheRecordAndOnlyInADebugBuild() {
        val i = Intent().putExtra(AstrologyFlags.BIRTH, "1984-03-14").putExtra(AstrologyFlags.READ, "sid").putExtra(AstrologyFlags.DRAW, "ring").putExtra(AstrologyFlags.HOUSES, true)
        assertFalse("not a debug build: nothing", AstrologyFlags.apply(i, book, debug = false))
        assertFalse(book.prefs.contains(AstrologyBook.KEY))
        assertTrue(AstrologyFlags.apply(i, book, debug = true))
        assertEquals(AstrologyRecord(on = true, birth = d, read = ZodiacRead.sid, draw = ZodiacDraw.ring, houses = true), AstrologyBook.record(book))
        assertTrue(AstrologyFlags.apply(Intent().putExtra(AstrologyFlags.BIRTH, "2000-02-29"), book, debug = true))
        assertEquals("the defaults with the date alone", Astrology.given(AstrologyRecord(), BirthDate(2000, 2, 29)), AstrologyBook.record(book))
        assertFalse("a date that isn't one changes nothing", AstrologyFlags.apply(Intent().putExtra(AstrologyFlags.BIRTH, "soon"), book, debug = true))
        assertFalse(AstrologyFlags.apply(Intent(), book, debug = true))
        assertFalse(AstrologyFlags.apply(null, book, debug = true))
        assertTrue(AstrologyFlags.apply(Intent().putExtra(AstrologyFlags.FRESH, true), book, debug = true))
        assertNull(book.json(AstrologyBook.KEY))
    }
}
