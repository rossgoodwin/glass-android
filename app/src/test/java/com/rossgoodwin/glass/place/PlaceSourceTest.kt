package com.rossgoodwin.glass.place

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import com.rossgoodwin.glass.Book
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

/** The place: rounded before it is kept, taken only when good enough and really moved, and never without Android's yes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaceSourceTest {
    private lateinit var app: Application
    private lateinit var book: Book

    @Before fun fresh() {
        app = RuntimeEnvironment.getApplication()
        book = Book(app); book.prefs.edit().clear().commit()
    }

    @Test fun thePlaceIsRoundedBeforeItIsKept() {
        assertTrue(PlaceSource.take(book, 51.477_928, -0.001_545, 2000.0, 5))
        val kept = book.prefs.getString(Book.PLACE, "")!!
        assertFalse("nothing finer than two decimals is written down", kept.contains("51.477") || kept.contains("0.0015"))
        assertEquals(51.48, book.place()!!.first, 0.0); assertEquals(0.0, book.place()!!.second, 0.0)
        assertEquals(setOf("lat", "lon", "at"), book.json(Book.PLACE)!!.keys().asSequence().toSet())
    }

    @Test fun theSkyMovesOnlyForAGoodFixThatReallyMoved() {
        assertFalse("too rough", PlaceSource.take(book, 40.7, -74.0, 5000.0, 1)); assertNull(book.place())
        assertTrue(PlaceSource.take(book, 40.7, -74.0, 2000.0, 1))
        assertFalse("2.3 km: the sky stays", PlaceSource.take(book, 40.72, -74.01, 2000.0, 2))
        assertEquals(40.7 to -74.0, book.place())
        assertTrue("11 km: the sky moves", PlaceSource.take(book, 40.8, -74.0, 2000.0, 3))
        assertEquals(40.8 to -74.0, book.place())
    }

    @Test fun nothingIsReadWithoutAndroidsYes() {
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        shadowOf(lm).setLastKnownLocation(LocationManager.NETWORK_PROVIDER, fix(59.913_868, 10.752_245))
        val src = PlaceSource(app, book)
        assertFalse(src.allowed())
        var said: Boolean? = null
        src.fix { said = it }; shadowOf(Looper.getMainLooper()).idle()
        assertEquals(false, said); assertNull(book.place())
    }

    @Test fun oneFixPlacesTheSkyRounded() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        shadowOf(lm).setLastKnownLocation(LocationManager.NETWORK_PROVIDER, fix(59.913_868, 10.752_245))
        val src = PlaceSource(app, book)
        assertTrue(src.allowed())
        var said: Boolean? = null
        src.fix { said = it }; shadowOf(Looper.getMainLooper()).idle()
        assertEquals(true, said); assertEquals(59.91 to 10.75, book.place())
        said = null; src.fix { said = it }; shadowOf(Looper.getMainLooper()).idle()
        assertEquals("the same place again: the sky stays", false, said)
    }

    @Test fun theCardComesOnceAndNotOnceAllowed() {
        assertTrue(PlaceBook.wants(app, book))
        PlaceBook.ask(book)
        assertFalse(PlaceBook.wants(app, book)); assertTrue(book.prefs.getBoolean("place.asked", false))
        book.prefs.edit().remove(PlaceBook.ASKED).commit()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertFalse("Android already said yes", PlaceBook.wants(app, book))
    }

    private fun fix(lat: Double, lon: Double) = Location(LocationManager.NETWORK_PROVIDER).apply {
        latitude = lat; longitude = lon; accuracy = 2000f; time = System.currentTimeMillis()
    }
}
