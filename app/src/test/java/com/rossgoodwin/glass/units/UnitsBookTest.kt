package com.rossgoodwin.glass.units

import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.units.RegionFacts
import com.rossgoodwin.glass.core.units.TempUnit
import com.rossgoodwin.glass.sky.Instruments
import com.rossgoodwin.glass.sky.Readings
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
 * The units as the app keeps and reads them (UnitsBook), on a made-up phone: what the locale says, the user's choice
 * kept under one key, the declaration's delete, the distances, and the ring's own Air figure in each unit.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UnitsBookTest {
    private lateinit var book: Book
    private val us = Locale.forLanguageTag("en-US")
    private val fr = Locale.forLanguageTag("fr-FR")
    private val gb = Locale.forLanguageTag("en-GB")

    @Before fun fresh() { book = Book(RuntimeEnvironment.getApplication()); book.prefs.edit().clear().commit() }

    @Test fun thePhoneSaysItsRegionAndHowItMeasures() {
        assertEquals(RegionFacts(null, "US", "ussystem"), UnitsBook.phone(us))
        assertEquals(RegionFacts(null, "FR", "metric"), UnitsBook.phone(fr))
        assertEquals(RegionFacts(null, "GB", "uksystem"), UnitsBook.phone(gb))
        assertNull("a language with no region", UnitsBook.phone(Locale.forLanguageTag("en")).region)
    }

    @Test fun thePhonesTemperatureSettingComesAsTheLocaleCarriesIt() {
        // Android's Temperature setting reaches the locale as CLDR's `mu` keyword (its values cut to eight letters)
        assertEquals("celsius", UnitsBook.phone(Locale.forLanguageTag("en-US-u-mu-celsius")).temperature)
        assertEquals("fahrenheit", UnitsBook.phone(Locale.forLanguageTag("fr-FR-u-mu-fahrenhe")).temperature)
        assertNull("kelvin counts as missing", UnitsBook.phone(Locale.forLanguageTag("en-US-u-mu-kelvin")).temperature)
        assertEquals("an American phone set to Celsius", TempUnit.c, UnitsBook.now(book, Locale.forLanguageTag("en-US-u-mu-celsius")))
        assertEquals("a French phone set to Fahrenheit", TempUnit.f, UnitsBook.now(book, Locale.forLanguageTag("fr-FR-u-mu-fahrenhe")))
        // and its measurement system, where the user has set one
        assertEquals("metric", UnitsBook.phone(Locale.forLanguageTag("en-US-u-ms-metric")).system)
        assertEquals("ussystem", UnitsBook.phone(Locale.forLanguageTag("fr-FR-u-ms-ussystem")).system)
    }

    @Test fun theChoiceIsTheOneThingKeptAndForgettingHandsTheUnitsBack() {
        assertEquals("an American phone, untouched", TempUnit.f, UnitsBook.now(book, us))
        assertEquals(TempUnit.c, UnitsBook.now(book, fr))
        assertNull(UnitsBook.chosen(book))
        assertTrue("while the phone decides, nothing is kept", book.prefs.all.isEmpty())

        UnitsBook.choose(book, TempUnit.c)
        assertEquals(TempUnit.c, UnitsBook.chosen(book))
        assertEquals("the choice wins over the phone", TempUnit.c, UnitsBook.now(book, us))
        assertEquals(setOf(UnitsBook.KEY), book.prefs.all.keys)
        assertEquals("c", book.prefs.getString("units.temp", null))
        assertEquals(UnitsBook.keys, book.prefs.all.keys)

        UnitsBook.forget(book)
        assertTrue(book.prefs.all.isEmpty())
        assertEquals("back to the phone's", TempUnit.f, UnitsBook.now(book, us))
    }

    @Test fun anUnreadableChoiceCountsAsNone() {
        book.prefs.edit().putString(UnitsBook.KEY, "kelvin").commit()
        assertNull(UnitsBook.chosen(book))
        book.prefs.edit().putInt(UnitsBook.KEY, 3).commit()
        assertNull(UnitsBook.chosen(book))
        assertEquals(TempUnit.f, UnitsBook.now(book, us))
    }

    @Test fun distancesReadInKilometersOutsideTheUnitedStates() {
        // the phone's own short form; its space may be a narrow or a no-break one
        fun plain(s: String) = s.replace('\u202f', ' ').replace('\u00a0', ' ')
        assertEquals("59 km", plain(UnitsBook.distance(59.3, fr)))
        assertEquals("59 km", plain(UnitsBook.distance(59.3, gb)))
        assertEquals("37 mi", plain(UnitsBook.distance(59.3, us)))
        assertEquals("1 km", plain(UnitsBook.distance(0.1, fr)))
        assertEquals("the user's own measurement system", "59 km", plain(UnitsBook.distance(59.3, Locale.forLanguageTag("en-US-u-ms-metric"))))
    }

    /** The ring's Air figure follows the units; Wind stays in knots and Pressure in hectopascals for everyone. */
    @Test fun theRingPrintsTheAirInTheUnits() {
        fun texts(u: TempUnit): Map<String, String?> {
            val r = Readings()
            r.wx = Readings.Wx(1016.0, null, 250.0, 12.0, 8.5, 60.0)
            r.units = u.units
            val i = Instruments(); i.read(r, 1000)
            return listOf("baro", "wind", "temp").associateWith { id -> i.live.firstOrNull { it.g.id == id }?.text }
        }
        val c = texts(TempUnit.c); val f = texts(TempUnit.f)
        assertEquals("9°", c["temp"]); assertEquals("47°", f["temp"])
        assertEquals("12 kt", c["wind"]); assertEquals("12 kt", f["wind"])
        assertEquals("1016", c["baro"]); assertEquals("1016", f["baro"])
        assertFalse(c == f)
    }
}
