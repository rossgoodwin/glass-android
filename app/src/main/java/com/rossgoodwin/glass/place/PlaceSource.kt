package com.rossgoodwin.glass.place

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.core.place.Place
import com.rossgoodwin.glass.core.place.TypedPlace

/*
 * The place the sky is drawn for: one approximate fix from Android's own location service (no Google Play services
 * library), taken when asked and never watched.
 *
 * What it reads, and what it keeps: the app holds the approximate-location permission only, so Android itself blurs
 * the fix to a couple of kilometers before the app sees it. A fix good enough (core's Place.takes: the first, or one
 * 5 km from the place kept) goes to the book, which rounds it to two decimals, about a kilometer, before it is kept
 * (Book's `place`). Nothing finer is ever written down, and nothing here sends it anywhere: the one use that leaves
 * the phone is the weather's, which reads the rounded place from the book.
 *
 * A fix older than two minutes (core's Place.AGE) is never taken: Android hands back the last fix it had, which can
 * be hours old and kilometers off. While the user has typed a place (TypedPlaceBook) the location isn't read at all.
 * Refresh asks Android to look again and takes its next good, recent fix, however near the place held.
 */
class PlaceSource(context: Context, private val book: Book) {
    private val app = context.applicationContext
    private val lm = app.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val main = Handler(Looper.getMainLooper())
    private var out: CancellationSignal? = null

    /** Whether Android lets Glass read the location (approximate is all it asks for). */
    fun allowed(): Boolean = allowed(app)

    /** One fix, if allowed. `done` is called on the main thread, once, with whether the place kept changed. While a
     *  typed place stands (TypedPlaceBook) nothing of the phone's location is read: the typed place is the place. */
    fun fix(done: (moved: Boolean) -> Unit) {
        if (TypedPlaceBook.typed(book) != null) { main.post { done(TypedPlaceBook.seat(book, System.currentTimeMillis())) }; return }
        if (out != null) { main.post { done(false) }; return }
        ask(last = true, done = done) { l, now -> take(book, l, now) }
    }

    /** Refresh: the phone looks again, and its next good, recent fix places the sky however near the place held.
     *  Nothing while a typed place stands. `done` as for `fix`. */
    fun refresh(done: (moved: Boolean) -> Unit) {
        if (TypedPlaceBook.typed(book) != null) { main.post { done(false) }; return }
        cancel()
        ask(last = false, done = done) { l, now -> retake(book, l, now) }
    }

    /** Asks Android for where the phone is. `last`: the fix Android already has will do, if it is recent. A fix older
     *  than Place.AGE is the phone's memory of where it was, and is never taken. */
    @SuppressLint("MissingPermission")
    private fun ask(last: Boolean, done: (moved: Boolean) -> Unit, take: (Location, Long) -> Boolean) {
        val m = lm
        if (m == null || !allowed()) { main.post { done(false) }; return }
        val now = System.currentTimeMillis()
        val providers = try { m.getProviders(true) } catch (e: RuntimeException) { emptyList<String>() }
        if (last) {
            val had = providers.mapNotNull { try { m.getLastKnownLocation(it) } catch (e: RuntimeException) { null } }.maxByOrNull { it.time }
            if (had != null && fresh(had, now)) { main.post { done(take(had, now)) }; return }
        }
        val provider = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER).firstOrNull { it in providers }
        if (provider == null) { main.post { done(false) }; return }
        val signal = CancellationSignal(); out = signal
        var told = false
        fun end(l: Location?) {
            if (told) return
            told = true; if (out === signal) out = null
            val at = System.currentTimeMillis()
            done(l != null && fresh(l, at) && take(l, at))   // nothing new came: nothing is taken
        }
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                m.getCurrentLocation(provider, signal, { r -> main.post(r) }) { l -> end(l) }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(l: Location) { m.removeUpdates(this); end(l) }
                    @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
                    override fun onProviderEnabled(p: String) {}
                    override fun onProviderDisabled(p: String) {}
                }
                signal.setOnCancelListener { m.removeUpdates(listener) }
                @Suppress("DEPRECATION") m.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
            main.postDelayed({ if (!told) { signal.cancel(); end(null) } }, WAIT_MS)
        } catch (e: RuntimeException) { main.post { end(null) } }
    }

    /** Stops waiting for a fix (the glass left the screen). */
    fun cancel() { out?.cancel(); out = null }

    companion object {
        const val WAIT_MS = 35_000L

        fun allowed(c: Context): Boolean =
            c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** A fix into the book, if it should place the sky. A fix with no accuracy counts as Android's approximate one. */
        fun take(book: Book, l: Location, now: Long): Boolean =
            take(book, l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy.toDouble() else 2000.0, now)

        /** Whether a fix is recent enough to place anything (core's Place.fresh), by the fix's own time. */
        fun fresh(l: Location, now: Long): Boolean = Place.fresh((now - l.time) / 1000.0)

        /** A fix after Refresh: any good one places the sky, however near the place held. True when the place kept
         *  changed. */
        fun retake(book: Book, l: Location, now: Long): Boolean {
            val accuracy = if (l.hasAccuracy()) l.accuracy.toDouble() else 2000.0
            if (!Place.good(accuracy) || TypedPlace.rounded(l.latitude, l.longitude) == null) return false
            val before = book.place()
            book.place(l.latitude, l.longitude, now)
            return book.place() != before
        }

        /** The rule and the keeping: the book rounds the place to two decimals before it is kept. True when it moved. */
        fun take(book: Book, lat: Double, lon: Double, accuracy: Double, now: Long): Boolean {
            if (!Place.takes(lat, lon, accuracy, book.place())) return false
            book.place(lat, lon, now)
            return true
        }
    }
}
