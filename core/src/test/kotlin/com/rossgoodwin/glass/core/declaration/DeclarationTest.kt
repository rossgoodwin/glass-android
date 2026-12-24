package com.rossgoodwin.glass.core.declaration

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/* The declaration's list held to its own rules. The app's DeclarationTest holds the app's code and its store to it. */
class DeclarationTest {
    private fun row(id: String) = Declaration.row(id)!!

    // ---------------------------------------------------------------- the list itself
    @Test fun everyKeyHasExactlyOneRow() {
        val keys = Declaration.rows.flatMap { it.keys }
        assertEquals(keys.size, keys.toSet().size, "a key sits on two rows: $keys")
        val ids = Declaration.rows.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "two rows share an id: $ids")
    }

    @Test fun onlyRecordsTheAppKeepsHaveKeysAndDeletes() {
        for (r in Declaration.rows) when (r.kind) {
            Kind.KEPT -> { assertTrue(r.keys.isNotEmpty(), "${r.id} keeps something"); assertTrue(r.deletable); assertNotNull(r.after) }
            Kind.READ, Kind.SENT, Kind.GOOGLES -> {
                assertTrue(r.keys.isEmpty(), "${r.id} is kept nowhere on the phone"); assertFalse(r.deletable)
                assertNull(r.after, "${r.id} has nothing to delete"); assertNull(r.afterKey(Found.all))
            }
        }
        assertEquals(listOf("purchases"), Declaration.rows(Kind.GOOGLES).map { it.id }, "Google's: the purchase history")
        assertEquals(setOf("motion", "hinge", "barometer", "location", "microphone", "camera"), Declaration.rows(Kind.READ).map { it.id }.toSet())
        assertEquals(listOf("weather", "board", "geocode", "linesShared", "tripShared"), Declaration.rows(Kind.SENT).map { it.id }, "what's sent off the phone besides Google's purchases")
    }

    @Test fun theRowsAreInTheScreensOrder() {
        val order = listOf(Kind.KEPT, Kind.READ, Kind.SENT, Kind.GOOGLES)
        assertEquals(Declaration.rows.map { it.kind }, Declaration.rows.map { it.kind }.sortedBy { order.indexOf(it) })
    }

    @Test fun theRowsHoldWhatThePlanSays() {
        assertEquals(setOf("risk"), Declaration.keys(listOf(row("risk"))))
        assertEquals(setOf("place", "place.asked"), Declaration.keys(listOf(row("place"))), "the place, rounded before it is kept, and that its card was seen")
        assertEquals(setOf("live.gone", "live.card"), Declaration.keys(listOf(row("live"))))
        assertEquals(setOf("first", "apple.felt"), Declaration.keys(listOf(row("apple"))))
        assertEquals(setOf("rune.seed", "rune.met", "glass.runes"), Declaration.keys(listOf(row("runeSeed"), row("runes"))))
        assertEquals(setOf("mode"), Declaration.keys(listOf(row("mode"))))
        assertEquals(setOf("pressure"), Declaration.keys(listOf(row("pressure"))))
        assertEquals(setOf("sky"), Declaration.keys(listOf(row("sky"))))
        assertEquals(setOf("altitude.typed"), Declaration.keys(listOf(row("altitude"))))
        assertEquals(setOf("place.typed"), Declaration.keys(listOf(row("typedPlace"))), "apart from the place itself, so clearing it hands the place back to the phone")
        assertEquals(setOf("units.temp"), Declaration.keys(listOf(row("units"))))
        assertEquals(setOf("fares.meter"), Declaration.keys(listOf(row("meter"))))
        assertEquals(setOf("fares.review"), Declaration.keys(listOf(row("review"))))
        assertEquals(setOf("glass.funnel"), Declaration.keys(listOf(row("funnel"))))
        assertEquals(setOf("tuning.values"), Declaration.keys(listOf(row("tuning"))))
        assertTrue(Declaration.keys(Declaration.rows(Kind.READ) + Declaration.rows(Kind.SENT) + Declaration.rows(Kind.GOOGLES)).isEmpty())
        assertNull(Declaration.row("nothing"))
    }

    @Test fun aRowsWordsAreNamedAfterItUnlessItSaysOtherwise() {
        val r = DeclarationRow("widget", Kind.KEPT, listOf("widget.sky"))
        assertEquals(listOf("declaration_widget", "declaration_widget_drives", "declaration_widget_after"), listOf(r.title, r.drives, r.after))
        assertNull(DeclarationRow("compass", Kind.READ).after)
        val named = DeclarationRow("a", Kind.KEPT, listOf("a"), title = "t", drives = "d", after = "x")
        assertEquals(listOf("t", "d", "x"), listOf(named.titleKey(Found()), named.drivesKey(Found()), named.afterKey(Found())))
    }

    @Test fun theTuningPanelsRowIsListedOnlyWhereThePanelIs() {
        assertEquals(listOf("tuning"), Declaration.rows.filter { it.panel }.map { it.id })
        assertTrue(Declaration.shown(Kind.KEPT, panel = true).any { it.id == "tuning" })
        assertFalse(Declaration.shown(Kind.KEPT, panel = false).any { it.id == "tuning" }, "the production build has no panel and lists no record for one")
        assertEquals(Declaration.rows(Kind.KEPT), Declaration.shown(Kind.KEPT, panel = true))
        assertEquals(Declaration.rows(Kind.KEPT) - row("tuning"), Declaration.shown(Kind.KEPT, panel = false))
        for (k in listOf(Kind.READ, Kind.SENT, Kind.GOOGLES)) assertEquals(Declaration.rows(k), Declaration.shown(k, panel = false))
    }

    // ---------------------------------------------------------------- covered until found
    @Test fun hiddenThingsStayCoveredUntilFound() {
        val none = Found()
        assertTrue(row("apple").covered(none))
        for (id in listOf("runeSeed", "runes")) assertTrue(row(id).covered(none), id)
        for (id in listOf("risk", "sky", "place", "mode", "pressure", "motion", "hinge", "barometer", "location", "weather", "board", "purchases"))
            assertFalse(row(id).covered(none), "$id is in plain view")

        assertFalse(row("apple").covered(Found(core = true)))
        assertTrue(row("apple").covered(Found(rune = true)), "only the core uncovers the apple")
        for (id in listOf("runeSeed", "runes")) { assertFalse(row(id).covered(Found(rune = true))); assertTrue(row(id).covered(Found(core = true))) }
        for (r in Declaration.rows) assertFalse(r.covered(Found.all))
    }

    /** Lines' rows and Trip's stay covered until each has come up, as on iOS: neither uncovers the other's. */
    @Test fun theGatesRowsStayCoveredUntilEachHasComeUp() {
        val lines = listOf("linesMet", "lines", "linesWidget", "linesShared")
        val trip = listOf("tripMet", "trip", "tripNotices", "tripSound", "tripShared")
        assertEquals(lines.toSet(), Declaration.rows.filter { it.cover == Cover.LINES }.map { it.id }.toSet())
        assertEquals(trip.toSet(), Declaration.rows.filter { it.cover == Cover.TRIP }.map { it.id }.toSet())
        for (id in lines) { assertTrue(row(id).covered(Found(core = true, rune = true, trip = true)), id); assertFalse(row(id).covered(Found(lines = true)), id) }
        for (id in trip) { assertTrue(row(id).covered(Found(core = true, rune = true, lines = true)), id); assertFalse(row(id).covered(Found(trip = true)), id) }
        assertEquals(setOf("lines.met", "lines.record", "widget.lines"), Declaration.keys(lines.map { row(it) }))
    }

    /** A build made without the story has no Lines, and lists none of its rows; every other row is listed as ever. */
    @Test fun aBuildWithoutLinesListsNoneOfItsRows() {
        for (k in Kind.entries) {
            val with = Declaration.shown(k, panel = true); val without = Declaration.shown(k, panel = true, lines = false)
            assertEquals(Declaration.rows(k), with)
            assertEquals(with.filter { it.cover != Cover.LINES }, without)
            assertTrue(without.none { it.id.startsWith("lines") })
        }
        assertTrue(Declaration.shown(Kind.KEPT, panel = true, lines = false).any { it.id == "tripMet" })
    }

    @Test fun aCoveredRowSaysNothingOfWhatItHides() {
        val none = Found()
        val covered = Declaration.rows.filter { it.covered(none) }
        assertTrue(covered.isNotEmpty())
        for (r in covered) {
            assertEquals("declaration_covered", r.titleKey(none))
            assertEquals("declaration_covered_drives", r.drivesKey(none))
            // a covered row still has its delete, where it keeps anything: what is only handed on has none to cover
            assertEquals(r.kind == Kind.KEPT, r.deletable)
            assertEquals(if (r.deletable) "declaration_covered_after" else null, r.afterKey(none))
        }
        val apple = row("apple")
        assertEquals(listOf("declaration_apple", "declaration_apple_drives", "declaration_apple_after"),
            listOf(apple.titleKey(Found.all), apple.drivesKey(Found.all), apple.afterKey(Found.all)))
    }

    // ---------------------------------------------------------------- sizes
    @Test fun sizes() {
        val v = mapOf("a" to StoredValue.Text("solarSystem"), "b" to StoredValue.Text("score"), "c" to StoredValue.Number, "d" to StoredValue.Data(42))
        val three = DeclarationRow("three", Kind.KEPT, listOf("a", "b", "c"))
        assertEquals(11 + 5 + 8, Declaration.size(three, v))
        assertEquals(42, Declaration.size(DeclarationRow("d", Kind.KEPT, listOf("d")), v))
        assertEquals(0, Declaration.size(row("risk"), v))
        assertTrue(Declaration.holds(three, v))
        assertFalse(Declaration.holds(row("apple"), v))
        assertEquals(0, Declaration.size(row("motion"), v))
        assertEquals(2, StoredValue.Text("é").bytes, "bytes, not letters")
    }

    // ---------------------------------------------------------------- what goes out
    @Test fun theCallsAreTheWeatherAndTheBoardsTwo() {
        assertEquals(listOf(
            "https://api.met.no/weatherapi/locationforecast/2.0/compact",
            "https://board.rossgoodwin.com/board",
            "https://board.rossgoodwin.com/sea",
        ), Declaration.calls)
        for (c in Declaration.calls) assertTrue(c.startsWith("https://"), "$c goes encrypted")
    }

    @Test fun onlyTheCallsAreAllowed() {
        for (c in Declaration.calls) assertTrue(Declaration.allows(c))
        assertTrue(Declaration.allows("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=40.71&lon=-74.01"))
        for (a in listOf(
            "https://board.rossgoodwin.com/", "https://board.rossgoodwin.com/boards", "https://board.rossgoodwin.com/sea/1",
            "http://board.rossgoodwin.com/board", "https://api.met.no/weatherapi/locationforecast/2.0/complete",
            "https://api.met.no", "https://example.com", "https://", "",
        )) assertFalse(Declaration.allows(a), a)
    }

    @Test fun theOneAddressHandedOnIsGooglePlaysCodeScreen() {
        assertEquals(listOf("https://play.google.com/redeem", "https://rossgoodwin.com/glass/android/privacy"), Declaration.opens)
        assertTrue(Declaration.allows(Declaration.REDEEM), "it may be written in the app's code")
        assertFalse(Declaration.asks(Declaration.REDEEM), "and the app never asks it anything itself")
        assertTrue(Declaration.opens.none { it in Declaration.calls })
        for (c in Declaration.calls) assertTrue(Declaration.asks(c))
        // exactly as written: no code, no query, no other page of the store
        for (a in listOf("https://play.google.com/redeem?code=ABC", "https://play.google.com/redeem/x", "https://play.google.com/", "https://play.google.com/store", "http://play.google.com/redeem"))
            assertFalse(Declaration.allows(a), a)
    }
}
