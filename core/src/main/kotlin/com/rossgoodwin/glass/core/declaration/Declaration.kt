package com.rossgoodwin.glass.core.declaration

/*
 * The declaration: the screen that lists everything Glass keeps on the phone, what each record drives, its size, and
 * its delete. The app draws it; what's here is the list itself and its rules, so a test on any JVM can hold the app
 * to it.
 *
 * The rule: a new record anywhere in the app needs its row here. A row names the keys it keeps in the app's
 * preferences (the constants in the app's Book), and the app's DeclarationTest fails on a key with no row and on a row
 * naming a key nobody knows.
 *
 * To add a row, add one line to `Declaration.rows`:
 *
 *     DeclarationRow("widget", Kind.KEPT, listOf("widget.sky")),
 *
 * Its words are string resources named after its id unless the line says otherwise: `declaration_<id>` (the title),
 * `declaration_<id>_drives` (what it drives) and, for a kept row, `declaration_<id>_after` (what comes back after its
 * delete, shown in the confirmation). The app's DeclarationBookTest fails on a row with a word missing.
 *
 * Four kinds of row: records kept on the phone (each with a size and a delete); what the app reads from the phone and
 * keeps nowhere (the motion, the hinge, the barometer, the place, the microphone, the camera: no size, nothing to
 * delete); what the app sends off the phone and keeps nothing of (the weather's request, the board's, an address
 * typed for the place); and the
 * purchase history, which Google keeps and the app only reads (shown as Google's; the app can't delete it).
 *
 * Hidden things stay covered until found: a covered row still shows that it exists, its size and its delete, and
 * nothing that would spoil what it hides.
 */

enum class Kind {
    /** Kept on the phone, in the app's own preferences: has a size and a delete. */
    KEPT,
    /** Read on the phone while the app runs, kept nowhere. */
    READ,
    /** Sent off the phone, to whom and when; nothing of it kept, so nothing to delete. */
    SENT,
    /** Kept by Google, read by the app. */
    GOOGLES,
}

/** What hides a row until the user has found it. */
enum class Cover { CORE, RUNE, LINES, TRIP }

/** What the user has found, for the covered rows: read from the records themselves, never kept on its own. */
data class Found(
    /** The apple is down to its core. */
    val core: Boolean = false,
    /** The user has met their rune. */
    val rune: Boolean = false,
    /** Lines has come up (its `met`). */
    val lines: Boolean = false,
    /** Trip has come up (its `met`). */
    val trip: Boolean = false,
) {
    companion object {
        /** Everything in plain view. */
        val all = Found(core = true, rune = true, lines = true, trip = true)
    }
}

/** One value as the app's preferences hold it, for its size. */
sealed interface StoredValue {
    /** Bytes: the text's length in UTF-8, eight for a number or a flag (what the value itself takes). */
    val bytes: Int

    data class Text(val text: String) : StoredValue { override val bytes get() = text.toByteArray(Charsets.UTF_8).size }
    data class Data(override val bytes: Int) : StoredValue
    data object Number : StoredValue { override val bytes get() = 8 }
}

data class DeclarationRow(
    val id: String,
    val kind: Kind,
    /** The keys it keeps in the app's preferences; none for a row the app keeps nothing for. */
    val keys: List<String> = emptyList(),
    /** String resource names: the row's title, what it drives, and what comes back after its delete. */
    val title: String = "declaration_$id",
    val drives: String = "declaration_${id}_drives",
    val after: String? = if (kind == Kind.KEPT) "declaration_${id}_after" else null,
    /** Covered until found; null for a row in plain view. */
    val cover: Cover? = null,
    /** A row of the tuning panel's: listed only in a build that has the panel (Debug and Beta). The production build
     *  can't write its record, so it has nothing to list. */
    val panel: Boolean = false,
) {
    /** Only what the app keeps itself can be deleted from it. */
    val deletable: Boolean get() = kind == Kind.KEPT

    fun covered(f: Found): Boolean = when (cover) {
        null -> false
        Cover.CORE -> !f.core
        Cover.RUNE -> !f.rune
        Cover.LINES -> !f.lines
        Cover.TRIP -> !f.trip
    }

    fun titleKey(f: Found): String = if (covered(f)) Declaration.COVERED else title
    fun drivesKey(f: Found): String = if (covered(f)) Declaration.COVERED_DRIVES else drives
    /** What comes back after the delete. A covered row says nothing of what it hides. */
    fun afterKey(f: Found): String? = if (!deletable) null else if (covered(f)) Declaration.COVERED_AFTER else after
}

object Declaration {
    const val COVERED = "declaration_covered"
    const val COVERED_DRIVES = "declaration_covered_drives"
    const val COVERED_AFTER = "declaration_covered_after"

    /**
     * The rows in the order the screen lists them: what's kept, then what's read and kept nowhere, then what's sent,
     * then Google's. The keys are the app's Book constants, by value.
     */
    val rows: List<DeclarationRow> = listOf(
        // kept on the phone
        DeclarationRow("risk", Kind.KEPT, listOf("risk")),
        DeclarationRow("sky", Kind.KEPT, listOf("sky")),
        DeclarationRow("place", Kind.KEPT, listOf("place", "place.asked")),
        DeclarationRow("apple", Kind.KEPT, listOf("first", "apple.felt"), cover = Cover.CORE),
        DeclarationRow("runeSeed", Kind.KEPT, listOf("rune.seed", "rune.met"), cover = Cover.RUNE),
        DeclarationRow("runes", Kind.KEPT, listOf("glass.runes"), cover = Cover.RUNE),
        DeclarationRow("mode", Kind.KEPT, listOf("mode")),
        DeclarationRow("pressure", Kind.KEPT, listOf("pressure")),
        DeclarationRow("altitude", Kind.KEPT, listOf("altitude.typed")),
        DeclarationRow("typedPlace", Kind.KEPT, listOf("place.typed")),
        DeclarationRow("units", Kind.KEPT, listOf("units.temp")),
        DeclarationRow("listen", Kind.KEPT, listOf("listen")),
        DeclarationRow("meter", Kind.KEPT, listOf("fares.meter")),
        DeclarationRow("review", Kind.KEPT, listOf("fares.review")),
        DeclarationRow("live", Kind.KEPT, listOf("live.gone", "live.card")),
        DeclarationRow("astrology", Kind.KEPT, listOf("glass.astrology")),
        DeclarationRow("cameraAsked", Kind.KEPT, listOf("camera.asked")),
        DeclarationRow("funnel", Kind.KEPT, listOf("glass.funnel")),
        DeclarationRow("tuning", Kind.KEPT, listOf("tuning.values"), panel = true),
        // Lines: whether it has come up, and the walks; covered until it has come up
        DeclarationRow("linesMet", Kind.KEPT, listOf("lines.met"), cover = Cover.LINES),
        DeclarationRow("lines", Kind.KEPT, listOf("lines.record"), cover = Cover.LINES),
        // Trip: covered until it has come up
        DeclarationRow("tripMet", Kind.KEPT, listOf("transit.met"), cover = Cover.TRIP),
        DeclarationRow("trip", Kind.KEPT, listOf("transit.flight", "transit.warning"), cover = Cover.TRIP),
        DeclarationRow("tripNotices", Kind.KEPT, listOf("transit.warned", "transit.asked"), cover = Cover.TRIP),
        DeclarationRow("tripSound", Kind.KEPT, listOf("transit.radio", "transit.hum"), cover = Cover.TRIP),
        // the copy of the walks the Tree widget draws from
        DeclarationRow("linesWidget", Kind.KEPT, listOf("widget.lines"), cover = Cover.LINES),
        // read on the phone, kept nowhere
        DeclarationRow("motion", Kind.READ),
        DeclarationRow("hinge", Kind.READ),
        DeclarationRow("barometer", Kind.READ),
        DeclarationRow("location", Kind.READ),
        DeclarationRow("microphone", Kind.READ),
        DeclarationRow("camera", Kind.READ),
        // sent off the phone and kept by nobody: the place, rounded, to the weather service; a request that carries
        // nothing, to the board; an address typed for the place, to the phone's own address service
        DeclarationRow("weather", Kind.SENT),
        DeclarationRow("board", Kind.SENT),
        DeclarationRow("geocode", Kind.SENT),
        // handed to Android's share sheet and kept by nobody: Lines' picture when the shutter fires and the user keeps
        // it, and Trip's certificate when the user shares it
        DeclarationRow("linesShared", Kind.SENT, cover = Cover.LINES),
        DeclarationRow("tripShared", Kind.SENT, cover = Cover.TRIP),
        // kept by Google, read by the app
        DeclarationRow("purchases", Kind.GOOGLES),
    )

    fun row(id: String): DeclarationRow? = rows.firstOrNull { it.id == id }
    fun rows(kind: Kind): List<DeclarationRow> = rows.filter { it.kind == kind }
    /**
     * The rows of a kind that a build lists: `panel`, the build has the tuning panel; `lines`, the build carries
     * Lines (its story is kept outside the repository, and a build made without it has no Lines and lists none of its
     * rows, covered or not).
     */
    fun shown(kind: Kind, panel: Boolean, lines: Boolean = true): List<DeclarationRow> =
        rows.filter { it.kind == kind && (panel || !it.panel) && (lines || it.cover != Cover.LINES) }

    /** A row's size in bytes from the values it holds now (absent keys hold nothing). */
    fun size(row: DeclarationRow, values: Map<String, StoredValue>): Int = row.keys.sumOf { values[it]?.bytes ?: 0 }

    /** Whether the row holds anything now. */
    fun holds(row: DeclarationRow, values: Map<String, StoredValue>): Boolean = row.keys.any { values[it] != null }

    /** Every key a set of rows keeps, for their delete. */
    fun keys(rows: Collection<DeclarationRow>): Set<String> = rows.filter { it.deletable }.flatMap { it.keys }.toSet()

    /**
     * Every network address the app may reach, complete. The weather: MET Norway's Locationforecast, asked straight
     * from the phone with the place rounded to about a kilometer and nothing else of the user's. The board's two (Kp,
     * the news tone and the chatter; the sea's copy): each the same for every phone, requests that carry nothing.
     * The app's DeclarationTest fails on any other web address in the app's code.
     */
    const val WEATHER = "https://api.met.no/weatherapi/locationforecast/2.0/compact"
    const val BOARD = "https://board.rossgoodwin.com/board"
    const val SEA = "https://board.rossgoodwin.com/sea"
    val calls: List<String> = listOf(WEATHER, BOARD, SEA)

    /**
     * Addresses the app never asks anything of itself: it hands one to the phone, and another app opens it (the Play
     * Store, or a browser). Complete, like `calls`. Google Play's promo-code screen, opened from "Have a code?" on
     * the fare screen, with no code and nothing else in the address. And the privacy policy, opened from the
     * declaration screen.
     */
    const val REDEEM = "https://play.google.com/redeem"
    const val PRIVACY = "https://rossgoodwin.com/glass/android/privacy"
    val opens: List<String> = listOf(REDEEM, PRIVACY)

    /** Whether a web address found in the app's code is one of `calls` (a query after it is the caller's to add), or
     *  one of `opens`, exactly as written. */
    fun allows(address: String): Boolean = calls.any { address == it || address.startsWith("$it?") } || address in opens

    /** Whether the app itself may ask this address for anything: `calls` only, never an address it only hands on. */
    fun asks(address: String): Boolean = calls.any { address == it || address.startsWith("$it?") }
}
