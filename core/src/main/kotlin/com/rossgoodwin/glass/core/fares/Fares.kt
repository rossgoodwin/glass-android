package com.rossgoodwin.glass.core.fares

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneOffset

/*
 * The fares. No server: the app reads the Google account's purchases on the device (Play Billing, in the app's
 * fares/Store.kt) and works out here, from that list alone, what the user holds right now. Nothing here touches Play,
 * so it tests on any JVM. Ported from Glass for iOS (Fares.swift); every moment is milliseconds since 1970.
 */

/** One boarding pass, by its store product. The product ID is `Fares.PREFIX` + `raw`: the same six IDs as on iOS. */
enum class Pass(val raw: String) {
    HOURS("hours6"),    // six hours: the cheapest way in
    DAY("day"),
    WEEK("week"),
    MONTH("month"),
    YEAR("year"),
    FOREVER("forever"); // bought once: everything this app ever adds

    val productId: String get() = Fares.PREFIX + raw

    /** The days a pass runs, for the per-day figure (a month as 30 days, a year as 365). Forever has none. */
    val days: BigDecimal? get() = when (this) {
        HOURS -> BigDecimal("0.25")
        DAY -> BigDecimal.ONE
        WEEK -> BigDecimal(7)
        MONTH -> BigDecimal(30)
        YEAR -> BigDecimal(365)
        FOREVER -> null
    }

    /** Whether the pass is timed glass (every pass) or untimed (forever). */
    val timed: Boolean get() = this != FOREVER

    /** The words' key for its name on the fare screen. */
    val nameKey: String get() = "fares.pass.$raw"

    companion object {
        fun ofRaw(raw: String): Pass? = entries.firstOrNull { it.raw == raw }
        fun ofProductId(id: String): Pass? = if (id.startsWith(Fares.PREFIX)) ofRaw(id.removePrefix(Fares.PREFIX)) else null
    }
}

/** A purchase as the store reports it: which pass, when, and whether it has since been refunded. */
data class Purchase(val pass: Pass, val date: Long, val revoked: Boolean = false)

/** What the user holds at a moment. */
sealed interface Access {
    /** Never boarded. */
    data object None : Access
    /** Timed glass: inside a pass (or several, stacked). */
    data class Timed(val until: Long) : Access
    /** Untimed glass. */
    data object Forever : Access
    /** The last pass ran out. */
    data class Expired(val lastUntil: Long) : Access

    /** Whether the gates open: a pass opens every gate in the terminal. */
    val boarded: Boolean get() = this is Timed || this is Forever
}

object Fares {
    /** Product IDs are this plus a pass's raw value ("glass.day"). A product ID can never be reused in a store. */
    const val PREFIX = "glass."

    private const val HOUR = 3_600_000L

    /**
     * When a pass bought at `from` runs out. Six hours, a day and a week run in hours; a month and a year by the
     * calendar, in UTC, so the answer doesn't move with the phone's time zone.
     */
    fun end(pass: Pass, from: Long): Long = when (pass) {
        Pass.HOURS -> from + 6 * HOUR
        Pass.DAY -> from + 24 * HOUR
        Pass.WEEK -> from + 7 * 24 * HOUR
        Pass.MONTH -> Instant.ofEpochMilli(from).atZone(ZoneOffset.UTC).plusMonths(1).toInstant().toEpochMilli()
        Pass.YEAR -> Instant.ofEpochMilli(from).atZone(ZoneOffset.UTC).plusYears(1).toInstant().toEpochMilli()
        Pass.FOREVER -> Long.MAX_VALUE
    }

    /**
     * What the user holds at `now`, from every purchase the store reports.
     * - Refunded purchases count for nothing.
     * - Forever wins outright.
     * - Paid passes stack in the order bought: one bought while another runs starts when that one ends.
     */
    fun access(now: Long, purchases: List<Purchase>): Access {
        val held = purchases.filter { !it.revoked && it.date <= now }
        if (held.any { it.pass == Pass.FOREVER }) return Access.Forever

        // Each paid pass covers one window; a pass bought inside another's window starts at its end.
        val windows = ArrayList<LongArray>()
        for (p in held.sortedBy { it.date }) {
            val start = maxOf(windows.lastOrNull()?.get(1) ?: p.date, p.date)
            windows.add(longArrayOf(start, end(p.pass, start)))
        }
        val i = windows.indexOfFirst { it[0] <= now && now < it[1] }
        if (i >= 0) {
            var until = windows[i][1]
            for (w in windows.drop(i + 1)) if (w[0] <= until) until = maxOf(until, w[1])
            return Access.Timed(until)
        }
        return windows.lastOrNull()?.let { Access.Expired(it[1]) } ?: Access.None
    }

    /** What a pass costs a day at `price`, to the cent (rounded half up). Null for forever, which has no days. */
    fun perDay(pass: Pass, price: BigDecimal): BigDecimal? {
        val d = pass.days ?: return null
        return price.divide(d, 2, RoundingMode.HALF_UP)
    }

    /** The timed passes, then untimed: the fare screen's order. */
    val timed: List<Pass> = Pass.entries.filter { it.timed }
    val untimed: List<Pass> = Pass.entries.filter { !it.timed }
}

/**
 * What the app shows for what the user holds: the fare screen until a pass is held, after the risk screen and before
 * the rest; the glass while one runs; the fare screen again, over the glass, the moment the last pass ends. Nothing
 * about it is kept: it's worked out from the store's list each time.
 */
sealed interface FareGate {
    /** Never boarded: the fare screen alone. */
    data object Unboarded : FareGate
    /** A pass ran out: the fare screen over the glass, every record where it was. */
    data object Ended : FareGate
    /** Boarded. `until` is when the last pass stacked runs out, null for forever. */
    data class Open(val until: Long?) : FareGate

    val boarded: Boolean get() = this is Open

    companion object {
        fun of(access: Access): FareGate = when (access) {
            Access.None -> Unboarded
            is Access.Expired -> Ended
            is Access.Timed -> Open(access.until)
            Access.Forever -> Open(null)
        }
    }
}

/** The order of the first screens: the risk screen, then the fares, then the rest. Nothing is for sale before the risk screen. */
enum class Step {
    RISK, FARES, REST;

    companion object {
        fun now(riskAccepted: Boolean, gate: FareGate): Step = when {
            !riskAccepted -> RISK
            !gate.boarded -> FARES
            else -> REST
        }
    }
}
