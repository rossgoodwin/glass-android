package com.rossgoodwin.glass.place

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.place.Place
import com.rossgoodwin.glass.core.place.TypedPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/*
 * The typed place: figures read on the phone, an address handed to the phone's address service once, the place kept
 * rounded and the address never; a typed place standing in for the phone's location; Refresh; and a stale fix never
 * placing anything.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaceFieldTest {
    private lateinit var app: Application
    private lateinit var book: Book
    private lateinit var lm: LocationManager

    @Before fun fresh() {
        app = RuntimeEnvironment.getApplication()
        book = Book(app); book.prefs.edit().clear().commit()
        lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun allow() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(lm).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
    }
    private fun fix(lat: Double, lon: Double, age: Long = 0, accuracy: Float = 2000f) = Location(LocationManager.NETWORK_PROVIDER).apply {
        latitude = lat; longitude = lon; this.accuracy = accuracy; time = System.currentTimeMillis() - age
    }

    // ---------------------------------------------------------------- finding
    @Test fun figuresNeverReachTheAddressService() {
        var asked = 0
        val finder = AddressFinder { asked++; 1.0 to 1.0 }
        assertEquals(TypedPlace.Point(40.71, -74.01), TypedPlaceBook.find(" 40.7128° N, 74.0060° W ", finder))
        assertEquals(TypedPlace.Point(-33.87, 151.21), TypedPlaceBook.find("-33.8688, 151.2093", null))
        assertNull(TypedPlaceBook.find("   ", finder))
        assertEquals(0, asked)
    }

    @Test fun anAddressGoesOnceAndOnlyItsPlaceComesBackRounded() {
        val asked = ArrayList<String>()
        val finder = AddressFinder { asked.add(it); 51.503_363 to -0.127_625 }
        assertEquals(TypedPlace.Point(51.5, -0.13), TypedPlaceBook.find(" 10 Downing Street ", finder))
        assertEquals("the words typed, trimmed, once", listOf("10 Downing Street"), asked)
        assertNull("nothing found", TypedPlaceBook.find("nowhere at all", AddressFinder { null }))
        assertNull("the service failed", TypedPlaceBook.find("Boston", AddressFinder { throw IllegalStateException() }))
        assertNull("an answer off the Earth", TypedPlaceBook.find("Boston", AddressFinder { 95.0 to 0.0 }))
        assertNull("a phone with no address service takes figures only", TypedPlaceBook.find("Boston", null))
    }

    // ---------------------------------------------------------------- keeping
    @Test fun theTypedPlaceIsKeptRoundedAndIsThePlace() {
        assertNull(TypedPlaceBook.typed(book))
        TypedPlaceBook.keep(book, TypedPlace.Point(51.503_363, -0.127_625), 7)
        assertEquals("{\"lat\":51.50,\"lon\":-0.13}", book.prefs.getString("place.typed", null))
        assertEquals(TypedPlace.Point(51.5, -0.13), TypedPlaceBook.typed(book))
        assertEquals("the sky, the weather and the Sea read it from the book", 51.5 to -0.13, book.place())
        assertFalse("already seated", TypedPlaceBook.seat(book, 8))
        // the declaration deleted the book's place: the typed one is seated again
        book.delete(Book.PLACE); assertNull(book.place())
        assertTrue(TypedPlaceBook.seat(book, 9)); assertEquals(51.5 to -0.13, book.place())
        // forgotten: the record goes; the book's place waits for the phone's next fix
        TypedPlaceBook.forget(book)
        assertFalse(book.prefs.contains("place.typed")); assertNull(TypedPlaceBook.typed(book)); assertFalse(TypedPlaceBook.seat(book, 10))
        assertEquals(setOf("place.typed"), TypedPlaceBook.keys)
    }

    @Test fun aKeptValueThatIsNoPlaceIsNone() {
        book.prefs.edit().putString(TypedPlaceBook.TYPED, "{\"lat\":95,\"lon\":0}").commit(); assertNull(TypedPlaceBook.typed(book))
        book.prefs.edit().putInt(TypedPlaceBook.TYPED, 4).commit(); assertNull(TypedPlaceBook.typed(book))
        TypedPlaceBook.keep(book, TypedPlace.Point(Double.NaN, 0.0), 1); assertNull(TypedPlaceBook.typed(book))
    }

    // ---------------------------------------------------------------- the phone's location
    @Test fun whileATypedPlaceStandsThePhonesLocationIsNotTaken() {
        allow(); shadowOf(lm).setLastKnownLocation(LocationManager.NETWORK_PROVIDER, fix(59.913_868, 10.752_245))
        TypedPlaceBook.keep(book, TypedPlace.Point(40.71, -74.01), 1)
        val src = PlaceSource(app, book)
        var said: Boolean? = null
        src.fix { said = it }; idle()
        assertEquals(false, said); assertEquals(40.71 to -74.01, book.place())
        book.delete(Book.PLACE)
        said = null; src.fix { said = it }; idle()
        assertEquals("seated again, from the typed place", true, said); assertEquals(40.71 to -74.01, book.place())
        said = null; src.refresh { said = it }; idle()
        assertEquals(false, said); assertEquals(40.71 to -74.01, book.place())
    }

    @Test fun aStaleFixIsNeverTaken() {
        allow()
        val old = (Place.AGE * 1000).toLong() + 60_000
        shadowOf(lm).setLastKnownLocation(LocationManager.NETWORK_PROVIDER, fix(59.913_868, 10.752_245, age = old))
        val src = PlaceSource(app, book)
        var said: Boolean? = null
        src.fix { said = it }; idle()
        assertNull("the phone's memory of where it was", book.place())
        // nothing new comes: nothing is taken, the old fix least of all
        shadowOf(Looper.getMainLooper()).idleFor(PlaceSource.WAIT_MS + 1000, TimeUnit.MILLISECONDS)
        assertEquals(false, said); assertNull(book.place())
        assertFalse(PlaceSource.fresh(fix(0.0, 0.0, age = old), System.currentTimeMillis()))
        assertTrue(PlaceSource.fresh(fix(0.0, 0.0, age = 90_000), System.currentTimeMillis()))
    }

    @Test fun aFreshFixAskedForPlacesTheSky() {
        allow()
        val src = PlaceSource(app, book)
        var said: Boolean? = null
        src.fix { said = it }; idle()
        shadowOf(lm).simulateLocation(fix(59.913_868, 10.752_245)); idle()
        assertEquals(true, said); assertEquals(59.91 to 10.75, book.place())
    }

    @Test fun refreshTakesTheNextGoodFixHoweverNear() {
        allow()
        book.place(40.7, -74.0, 1)
        // 2.3 km off: the sky's own rule leaves it, Refresh takes it
        val src = PlaceSource(app, book)
        var said: Boolean? = null
        src.refresh { said = it }; idle()
        assertNull("it waits for Android to look again", said); assertEquals(40.7 to -74.0, book.place())
        shadowOf(lm).simulateLocation(fix(40.72, -74.01)); idle()
        assertEquals(true, said); assertEquals(40.72 to -74.01, book.place())
        // the same place again: nothing moved
        said = null; src.refresh { said = it }; idle()
        assertEquals(false, said); assertEquals(40.72 to -74.01, book.place())
        // a fix too rough is not taken, even on Refresh
        assertFalse(PlaceSource.retake(book, fix(41.0, -75.0, accuracy = 5000f), 5)); assertEquals(40.72 to -74.01, book.place())
        assertTrue(PlaceSource.retake(book, fix(41.0, -75.0), 5)); assertEquals(41.0 to -75.0, book.place())
    }

    @Test fun clearedWithTheLocationOnThePlaceWaitsForThePhonesNextFix() {
        allow()
        TypedPlaceBook.keep(book, TypedPlace.Point(40.71, -74.01), 1)
        val src = PlaceSource(app, book)
        var placed = 0
        TypedPlaceBook.cleared(book, src) { placed++ }; idle()
        assertEquals("still typed: nothing happens", 40.71 to -74.01, book.place()); assertEquals(0, placed)
        TypedPlaceBook.forget(book)
        TypedPlaceBook.cleared(book, src) { placed++ }; idle()
        assertEquals("held until the phone answers", 40.71 to -74.01, book.place()); assertEquals(0, placed)
        shadowOf(lm).simulateLocation(fix(40.72, -74.0)); idle()
        assertEquals("a kilometer off, and taken", 40.72 to -74.0, book.place()); assertEquals(1, placed)
    }

    @Test fun refreshNeedsAndroidsYes() {
        val src = PlaceSource(app, book)
        var said: Boolean? = null
        src.refresh { said = it }; idle()
        assertEquals(false, said); assertNull(book.place())
    }

    // ---------------------------------------------------------------- one file asks, and only one way
    private fun sources() = listOf("src/main/java", "../core/src/main/kotlin").map { File(it) }.flatMap { r -> r.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }

    @Test fun onlyThisFieldsFileNamesTheAddressService() {
        val all = sources(); assertTrue("run from the app module", all.size > 50)
        val naming = all.filter { Regex("""\bGeocoder\b""").containsMatchIn(it.readText()) }.map { it.name }
        assertEquals(listOf("PlaceField.kt"), naming)
        // a place is never turned into an address, and no other maps or places service is named
        for (f in all) {
            val code = f.readText()
            for (never in listOf("getFromLocation(", "com.google.android.gms", "com.google.android.libraries.places", "PlacesClient", "FusedLocationProviderClient"))
                assertFalse("${f.name} names $never", code.contains(never))
        }
    }

    @Test fun theRowsWordsAreThere() {
        for (name in listOf("declaration_altitude", "declaration_altitude_drives", "declaration_altitude_after", "declaration_typedPlace",
            "declaration_typedPlace_drives", "declaration_typedPlace_after", "declaration_geocode", "declaration_geocode_drives")) {
            assertTrue(name, app.resources.getIdentifier(name, "string", app.packageName) != 0)
        }
    }
}
