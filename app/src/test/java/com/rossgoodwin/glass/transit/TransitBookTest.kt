package com.rossgoodwin.glass.transit

import android.content.SharedPreferences
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.declaration.Declaration
import com.rossgoodwin.glass.core.declaration.Kind
import com.rossgoodwin.glass.core.layers.Layer
import com.rossgoodwin.glass.core.layers.Layers
import com.rossgoodwin.glass.core.transit.Legends
import com.rossgoodwin.glass.core.transit.PostingWords
import com.rossgoodwin.glass.core.transit.Warned
import com.rossgoodwin.glass.core.transit.Warning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Trip's records: each read back as kept, each row's delete taking its own keys and no other's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransitBookTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var p: SharedPreferences

    @Before fun setUp() { p = Book.of(app).prefs; p.edit().clear().commit() }

    @Test fun nothingIsKeptAtFirst() {
        assertFalse(TransitBook.met(p)); assertNull(TransitBook.flight(p)); assertEquals(Warning.OFF, TransitBook.warning(p))
        assertNull(TransitBook.warned(p)); assertFalse(TransitBook.asked(p)); assertEquals(0, TransitBook.radio(p))
        assertTrue("the hum is on until switched off", TransitBook.hum(p))
        for (keys in TransitBook.rows.values) for (k in keys) assertFalse(k, p.contains(k))
    }

    @Test fun eachRecordReadsBackAsKept() {
        TransitBook.meet(p); assertTrue(TransitBook.met(p))
        val f = TransitFixtures.planned()
        TransitBook.keep(p, f)
        assertEquals(f.toJson(), TransitBook.flight(p)!!.toJson())
        TransitBook.warn(p, Warning.FIFTEEN); assertEquals(Warning.FIFTEEN, TransitBook.warning(p))
        TransitBook.radio(p, 2); assertEquals(2, TransitBook.radio(p))
        TransitBook.hum(p, false); assertFalse(TransitBook.hum(p))
        TransitBook.ask(p); assertTrue(TransitBook.asked(p))
    }

    @Test fun aFlightThatNoLongerReadsIsNoFlight() {
        p.edit().putString(TransitBook.FLIGHT, "{\"not\":\"a flight\"}").commit()
        assertNull(TransitBook.flight(p))
        p.edit().putString(TransitBook.FLIGHT, "nonsense").commit()
        assertNull(TransitBook.flight(p))
        p.edit().putInt(TransitBook.WARNING, 7).commit()
        assertEquals("a count that is no choice is off", Warning.OFF, TransitBook.warning(p))
    }

    @Test fun eachRowsDeleteTakesItsOwnKeysOnly() {
        fun fill() {
            TransitBook.meet(p); TransitBook.keep(p, TransitFixtures.holding()); TransitBook.warn(p, Warning.FIVE)
            p.edit().putString(TransitBook.WARNED, "{}").commit(); TransitBook.ask(p); TransitBook.radio(p, 1); TransitBook.hum(p, false)
        }
        val deletes = mapOf<String, (SharedPreferences) -> Unit>("tripMet" to TransitBook::forgetMet, "trip" to TransitBook::forgetFlight,
            "tripNotices" to TransitBook::forgetNotices, "tripSound" to TransitBook::forgetSound)
        assertEquals(TransitBook.rows.keys, deletes.keys)
        for ((row, delete) in deletes) {
            fill(); delete(p)
            for ((r, keys) in TransitBook.rows) for (k in keys) assertEquals("$k after deleting $row", r != row, p.contains(k))
        }
    }

    @Test fun everyKeyIsTripsOwnAndInOneRow() {
        val keys = TransitBook.rows.values.flatten()
        assertEquals(keys.size, keys.toSet().size)
        assertEquals(setOf(TransitBook.MET, TransitBook.FLIGHT, TransitBook.WARNING, TransitBook.WARNED, TransitBook.ASKED, TransitBook.RADIO, TransitBook.HUM), keys.toSet())
        for (k in keys) assertTrue(k, k.startsWith("transit."))
    }

    /** The declaration's words for Trip's rows are all there, so the rows can be added without a missing word. */
    @Test fun everyRowHasItsWords() {
        val res = app.resources
        fun has(name: String) = res.getIdentifier(name, "string", app.packageName) != 0
        for (row in TransitBook.rows.keys) { assertTrue(row, has("declaration_$row")); assertTrue(row, has("declaration_${row}_drives")); assertTrue(row, has("declaration_${row}_after")) }
        assertTrue(has("declaration_tripShared")); assertTrue(has("declaration_tripShared_drives"))
        assertFalse("nothing is kept for a shared certificate, so there is nothing to delete", has("declaration_tripShared_after"))
    }

    /** From the iOS app's testTheRadioAndTheHumHaveTheirRow. Waits for the rows to go into core's declaration
     *  (docs/port/transit-wiring.patch): this branch leaves the shared file alone. */
    @Ignore("needs the declaration's Trip rows, which the wiring adds")
    @Test fun theRadioAndTheHumHaveTheirRow() {
        val row = Declaration.row("tripSound")
        assertNotNull(row)
        assertEquals(Kind.KEPT, row!!.kind)
        assertEquals(listOf(TransitBook.RADIO, TransitBook.HUM), row.keys)
        assertEquals(TransitBook.rows["trip"], Declaration.row("trip")!!.keys)
        assertEquals(TransitBook.rows["tripNotices"], Declaration.row("tripNotices")!!.keys)
        assertEquals(TransitBook.rows["tripMet"], Declaration.row("tripMet")!!.keys)
        assertEquals(Kind.SENT, Declaration.row("tripShared")!!.kind)
    }

    /** From the iOS app's testTripsCardTakesItsTurnUnderLinesAndOverTheBoardingPass. */
    @Test fun tripsCardTakesItsTurnUnderLinesAndOverTheBoardingPass() {
        assertTrue(Layer.TRIP_CARD.isCard); assertTrue(Layer.TRIP_CARD.comesByItself)
        assertEquals(Layer.LINES_CARD, Layers.card(setOf(Layer.TRIP_CARD, Layer.LINES_CARD, Layer.LIVE_CARD)))
        assertEquals(Layer.TRIP_CARD, Layers.card(setOf(Layer.TRIP_CARD, Layer.LIVE_CARD)))
        assertTrue("the screen stands over every card", Layers.z(Layer.SCREEN) > Layers.z(Layer.TRIP_CARD))
        assertTrue("the door stands on the glass under the cards", Layers.z(Layer.DOOR) < Layers.z(Layer.TRIP_CARD))
    }

    /** Core is handed the app's words, and none is left empty. */
    @Test fun theWordsHandedToCoreAreAllThere() {
        val l = TransitWords.legends(app)
        assertEquals(Legends.draft.names.keys, l.names.keys)
        for (s in l.names.values + listOf(l.c, l.kmPerSecond, l.km, l.thousandKm, l.millionKm, l.au, l.seconds, l.minutes, l.hours, l.days, l.ago, l.toGo, l.ahead, l.system, l.own, l.behind)) assertTrue(s.isNotBlank())
        // the iOS app flies with core's own English: the strings say the same until the author changes one
        assertEquals(Legends.draft, l)
        assertEquals(PostingWords(), TransitWords.postings(app))
        assertEquals(app.getString(R.string.transit_certificate_title), TransitWords.certificate(app).title)
        assertNotNull(Warned::class)
    }
}
