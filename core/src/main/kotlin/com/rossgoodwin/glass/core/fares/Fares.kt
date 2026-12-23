package com.rossgoodwin.glass.core.fares

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/*
 * The fares. No server: the app reads the Google account's purchases on the device (Play Billing, in the app's
 * fares/Store.kt) and works out here, from that list alone, what the user holds right now. Nothing here touches Play,
 * so it tests on any JVM. Ported from Glass for iOS (Fares.swift). A moment is milliseconds since 1970; a length of
 * use (the bank, a clock's count) is seconds, as on iOS, so the two apps' figures can be held side by side.
 *
 * Two kinds of pass:
 * - The six-hour and day passes buy hours of use (6 and 24), spent over any stretch of days. They go into a bank
 *   (Meter), which the app runs down only while it is open and showing. The bank lives on the phone alone.
 * - A week, a month and a year run on the calendar from the moment they are bought, stacking among themselves. While
 *   one runs the bank isn't touched; when it ends the bank is still there.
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

    /** The time of use a pass puts in the bank, in seconds: six hours, or 24. Null for a pass on the calendar and forever. */
    val useSeconds: Double? get() = when (this) {
        HOURS -> 6 * 3600.0
        DAY -> 24 * 3600.0
        else -> null
    }
    /** Runs on hours of use (the six-hour and day passes). */
    val metered: Boolean get() = useSeconds != null
    /** Runs on the calendar from the moment it's bought (a week, a month, a year). */
    val dated: Boolean get() = this == WEEK || this == MONTH || this == YEAR

    /** Whether the pass is timed glass (every pass) or untimed (forever). */
    val timed: Boolean get() = this != FOREVER

    /** The words' key for its name on the fare screen. */
    val nameKey: String get() = "fares.pass.$raw"

    companion object {
        fun ofRaw(raw: String): Pass? = entries.firstOrNull { it.raw == raw }
        fun ofProductId(id: String): Pass? = if (id.startsWith(Fares.PREFIX)) ofRaw(id.removePrefix(Fares.PREFIX)) else null
    }
}

/**
 * A purchase as the store reports it: which pass, when, whether it has since been refunded, and the store's own number
 * for it where it gives one (the meter banks each purchase once by it). Google Play gives no such number the app
 * keeps, so there a purchase is known by its pass and the millisecond it was bought; `copy` tells apart several bought
 * at once on Play's sheet (the second is 1).
 */
data class Purchase(val pass: Pass, val date: Long, val revoked: Boolean = false, val id: Long? = null, val copy: Int = 0) {
    /** What the meter knows the purchase by. */
    val key: String get() = (id?.toString() ?: pass.raw) + "@" + date + (if (copy > 0) "#$copy" else "")
}

/** What the user holds at a moment. */
sealed interface Access {
    /** Never boarded. */
    data object None : Access
    /** Timed glass by the hour: seconds of use left in the bank, no pass on the calendar running. */
    data class Hours(val left: Double) : Access
    /** Timed glass: inside a week, a month or a year (or several, stacked). */
    data class Timed(val until: Long) : Access
    /** Untimed glass. */
    data object Forever : Access
    /** Nothing left. `lastUntil`: when the last pass on the calendar ran out; null if only hours were ever held. */
    data class Expired(val lastUntil: Long?) : Access

    /** Whether the gates open: a pass opens every gate in the terminal. */
    val boarded: Boolean get() = this is Hours || this is Timed || this is Forever
}

/** What the clock in the middle of the sphere shows of the pass (Fares.clock). */
sealed interface PassClock {
    data object None : PassClock
    /** Hours of use left, in seconds, counting down (the six-hour and day passes). */
    data class Down(val left: Double) : PassClock
    /** A week, a month or a year (or several stacked): counting up from `since`; `until` is one tap away. */
    data class Up(val since: Long, override val until: Long) : PassClock
    /** Forever: the rune underlined. */
    data object Supporter : PassClock

    /**
     * The figures, in the time aloft's own manner ("T+01:15"): "P-05:42" for hours and minutes of use left, the last
     * minute held as 00:01 so it never reads empty while the gates are open; "P+04:15" for a pass on the calendar's
     * first day and "P+3d 04:15" after it. Null for none and for the supporter's mark, which is drawn.
     */
    fun figures(now: Long): String? {
        fun pad(n: Long) = if (n < 10) "0$n" else "$n"
        return when (this) {
            None, Supporter -> null
            is Down -> { val m = ceil(max(0.0, left) / 60).toLong(); "P-" + pad(m / 60) + ":" + pad(m % 60) }
            is Up -> {
                val m = max(0L, now - since) / 60_000; val d = m / 1440; val r = m % 1440
                "P+" + (if (d > 0) "${d}d " else "") + pad(r / 60) + ":" + pad(r % 60)
            }
        }
    }

    /** The end that is one tap away; only a pass on the calendar has one. */
    val until: Long? get() = null
}

object Fares {
    /** Product IDs are this plus a pass's raw value ("glass.day"). A product ID can never be reused in a store. */
    const val PREFIX = "glass."

    private const val HOUR = 3_600_000L

    /**
     * When a pass on the calendar bought at `from` runs out. A week runs in hours; a month and a year by the calendar,
     * in UTC, so the answer doesn't move with the phone's time zone. The six-hour and day passes have no end on the
     * calendar (hours of use, Pass.useSeconds): asked anyway, the hours from `from`, which is the longest such a pass
     * could last if the app never left the screen.
     */
    fun end(pass: Pass, from: Long): Long = when (pass) {
        Pass.HOURS -> from + 6 * HOUR
        Pass.DAY -> from + 24 * HOUR
        Pass.WEEK -> from + 7 * 24 * HOUR
        Pass.MONTH -> Instant.ofEpochMilli(from).atZone(ZoneOffset.UTC).plusMonths(1).toInstant().toEpochMilli()
        Pass.YEAR -> Instant.ofEpochMilli(from).atZone(ZoneOffset.UTC).plusYears(1).toInstant().toEpochMilli()
        Pass.FOREVER -> Long.MAX_VALUE
    }

    /** The stretch of passes on the calendar running now (`since`, `until`), and the end of the last one that ran. */
    internal class Stretch(val since: Long?, val until: Long?, val last: Long?)

    /**
     * Passes on the calendar stack in the order bought: one bought while another runs starts when that one ends.
     * Windows that touch are one stretch.
     */
    internal fun stretch(now: Long, purchases: List<Purchase>): Stretch {
        val windows = ArrayList<LongArray>()
        for (p in purchases.filter { !it.revoked && it.date <= now && it.pass.dated }.sortedBy { it.date }) {
            val start = maxOf(windows.lastOrNull()?.get(1) ?: p.date, p.date)
            windows.add(longArrayOf(start, end(p.pass, start)))
        }
        val last = windows.lastOrNull()?.get(1)
        val i = windows.indexOfFirst { it[0] <= now && now < it[1] }
        if (i < 0) return Stretch(null, null, last)
        var j = i; while (j > 0 && windows[j - 1][1] >= windows[j][0]) j--
        var until = windows[i][1]
        for (w in windows.drop(i + 1)) if (w[0] <= until) until = maxOf(until, w[1])
        return Stretch(windows[j][0], until, last)
    }

    /**
     * What the user holds at `now`, from every purchase the store reports and the hours of use left in the bank
     * (Meter.left, in seconds).
     * - Refunded purchases count for nothing.
     * - Forever wins outright.
     * - A week, a month and a year stack in the order bought, and start the moment they are bought.
     * - The bank's hours hold the gates open only while no pass on the calendar runs; under one, they wait.
     */
    fun access(now: Long, purchases: List<Purchase>, bank: Double = 0.0): Access {
        val held = purchases.filter { !it.revoked }
        if (held.any { it.pass == Pass.FOREVER && it.date <= now }) return Access.Forever
        val s = stretch(now, purchases)
        if (s.until != null) return Access.Timed(s.until)
        if (bank > 0) return Access.Hours(bank)
        if (s.last != null) return Access.Expired(s.last)
        if (held.any { it.pass.metered }) return Access.Expired(null)
        return Access.None
    }

    /**
     * What the clock in the middle of the sphere shows for what the user holds: hours of use counting down; a pass on
     * the calendar counting up from when its stretch began, the end one tap away; the supporter's mark for forever.
     */
    fun clock(now: Long, purchases: List<Purchase>, bank: Double = 0.0): PassClock = when (val a = access(now, purchases, bank)) {
        Access.Forever -> PassClock.Supporter
        is Access.Hours -> PassClock.Down(a.left)
        is Access.Timed -> stretch(now, purchases).let { s -> if (s.since != null && s.until != null) PassClock.Up(s.since, s.until) else PassClock.None }
        Access.None, is Access.Expired -> PassClock.None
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

/*
 * The usage clock: the bank of hours the six-hour and day passes buy, kept on the phone and nowhere else.
 *
 * - Each purchase is banked once, by its key, at the hours its pass gave when it was banked. So hours bought stack,
 *   and a later change to what a pass gives or costs leaves banked hours alone.
 * - A phone with no record (a new phone, a reinstall, the declaration's delete) banks every such pass the store has
 *   on record at full: the meter lives on the phone only.
 * - A refund counts for nothing, as everywhere in the fares: a pass refunded before it was banked is never banked,
 *   and one refunded after has its hours taken out again, once, the bank stopping at empty.
 * - The bank only goes down by `spend`, and only by time the app counted while it showed (MeterRun).
 *
 * Google Play's part (`listed`, `use`), which iOS has no need of: Play keeps no history. It lists the purchases the
 * account holds now, a refunded one simply drops off the list, and so does one the app itself uses up so the same
 * pass can be bought again. So the meter notes which banked purchases the app used up (`used`); any other banked
 * purchase missing from Play's list is taken for a refund. Should it come back on the list (Play answered short, or
 * another account was signed in for a while), exactly what was taken out goes back in, never more.
 */
class Meter {
    /** Seconds of use left in the bank. */
    var left: Double = 0.0; private set
    private val seenKeys = ArrayList<String>()
    private val backKeys = ArrayList<String>()
    private val gaveBy = LinkedHashMap<String, Double>()
    private val tookBy = LinkedHashMap<String, Double>()
    private val usedKeys = ArrayList<String>()

    /** The purchases already banked (Purchase.key). */
    val seen: List<String> get() = seenKeys
    /** Banked purchases since refunded, their hours taken out again. */
    val back: List<String> get() = backKeys
    /** The seconds each banked purchase gave when it was banked. */
    val gave: Map<String, Double> get() = gaveBy
    /** The seconds taken out for a purchase that dropped off Play's list: what goes back in if it comes back. */
    val took: Map<String, Double> get() = tookBy
    /** Banked purchases the app itself used up in Play, so their absence from Play's list is no refund. */
    val used: List<String> get() = usedKeys

    /**
     * The store's purchases read into the bank: every unrefunded six-hour or day pass not yet banked goes in at full;
     * a banked one marked refunded comes out. True if the record changed (and so wants keeping). Reading the same
     * purchases twice changes nothing, and a list that comes back short takes nothing out.
     */
    fun read(purchases: List<Purchase>): Boolean {
        val was = copy()
        for (p in purchases) {
            val s = p.pass.useSeconds ?: continue
            val k = p.key
            if (p.revoked) {
                if (k in seenKeys && k !in backKeys) { backKeys.add(k); left = max(0.0, left - s) }
            } else if (k !in seenKeys) {
                seenKeys.add(k); gaveBy[k] = s; left += s
            }
        }
        return this != was
    }

    /**
     * Google Play's whole list, as it answered just now: read as above, and then any banked purchase that is not on
     * the list and that the app did not use up itself is taken for a refund, its hours out once. One that was taken
     * out this way and is listed again gets back what was taken. True if the record changed.
     */
    fun listed(purchases: List<Purchase>): Boolean {
        val was = copy()
        val here = purchases.filter { !it.revoked && it.pass.metered }.map { it.key }.toSet()
        for (k in backKeys.toList()) if (k in here && k in tookBy) { backKeys.remove(k); left += tookBy.remove(k) ?: 0.0 }
        read(purchases)
        for (k in seenKeys) if (k !in here && k !in usedKeys && k !in backKeys) {
            backKeys.add(k)
            val t = min(left, gaveBy[k] ?: 0.0)
            tookBy[k] = t; left -= t
        }
        return this != was
    }

    /** The app is about to use this banked purchase up in Play: from now on its absence there is no refund. True if the record changed. */
    fun use(key: String): Boolean {
        if (key !in seenKeys || key in usedKeys) return false
        usedKeys.add(key); return true
    }

    /** Time of use taken out of the bank; never more than is there, never a negative amount. Returns what was taken. */
    fun spend(seconds: Double): Double {
        if (!seconds.isFinite() || seconds <= 0) return 0.0
        val d = min(left, seconds)
        left -= d
        return d
    }

    /** How many purchases stand banked: a pass bought on top moves it (the boarding pass comes back by it). */
    val banked: Int get() = seenKeys.size - backKeys.size

    fun copy(): Meter = Meter().also {
        it.left = left; it.seenKeys.addAll(seenKeys); it.backKeys.addAll(backKeys); it.gaveBy.putAll(gaveBy); it.tookBy.putAll(tookBy); it.usedKeys.addAll(usedKeys)
    }
    override fun equals(other: Any?): Boolean = other is Meter && left == other.left && seenKeys == other.seenKeys && backKeys == other.backKeys &&
        gaveBy == other.gaveBy && tookBy == other.tookBy && usedKeys == other.usedKeys
    override fun hashCode(): Int = listOf(left, seenKeys, backKeys, gaveBy, tookBy, usedKeys).hashCode()
    override fun toString(): String = "Meter(left=$left, seen=$seenKeys, back=$backKeys, used=$usedKeys)"

    companion object {
        /** A record read back from where the app keeps it; null for anything that isn't one (a bank below nothing, or not a number). */
        fun of(left: Double, seen: List<String>, back: List<String>, gave: Map<String, Double> = emptyMap(),
               took: Map<String, Double> = emptyMap(), used: List<String> = emptyList()): Meter? {
            if (!left.isFinite() || left < 0) return null
            if (gave.values.any { !it.isFinite() || it < 0 } || took.values.any { !it.isFinite() || it < 0 }) return null
            return Meter().also {
                it.left = left; it.seenKeys.addAll(seen); it.backKeys.addAll(back); it.gaveBy.putAll(gave); it.tookBy.putAll(took); it.usedKeys.addAll(used)
            }
        }
    }
}

/*
 * The meter's running: how much time of use to take from the bank, counted on the phone's steady clock (the time since
 * it started, which a change to the date or the time zone can't move and which stops while the phone sleeps), never
 * from the difference between two dates.
 *
 * The app tells it, about once a second and at every change, whether the meter should run now (the app in front and
 * showing, the gates held open by the bank alone) and what the steady clock reads. It answers with the seconds to spend:
 * - nothing for the first reading of a run, and nothing across a stop: time hidden is never counted;
 * - nothing if the steady clock reads earlier than last time (the phone restarted): the run starts over;
 * - never more than GAP for one reading: if the app stalled or was frozen without a word, the bank loses at most
 *   that, so no stretch is counted twice or made up.
 * It keeps nothing: after the app is killed a new run starts from the kept bank, and what was counted before the last
 * keeping (KEEP seconds at most) is the user's.
 */
class MeterRun {
    private var at: Double? = null

    val running: Boolean get() = at != null

    /** One reading: `uptime` the steady clock in seconds, `running` whether the meter should run now. The seconds of use since the last reading, to spend. */
    fun read(uptime: Double, running: Boolean): Double {
        if (!running || !uptime.isFinite()) { at = null; return 0.0 }
        val was = at
        at = uptime
        if (was == null || uptime <= was) return 0.0
        return min(uptime - was, GAP)
    }

    /** The run stopped (the app hidden): the next reading starts a new one. */
    fun stop() { at = null }

    companion object {
        /** The most one reading may count, in seconds. */
        const val GAP = 10.0
        /** The bank is kept each time this much has been spent since the last keeping, and at every stop. */
        const val KEEP = 5.0
    }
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
    /** Boarded. `until` is when the last pass stacked on the calendar runs out; null for forever and for hours of use. */
    data class Open(val until: Long?) : FareGate

    val boarded: Boolean get() = this is Open

    /**
     * A Beta build's testers go past the fare screen without buying: in a Beta build only (the production build has no
     * such switch), with the tester pass on, a gate that isn't open opens, with no date and no hours. What the user
     * holds (Access) doesn't change: no pass clock, no boarding pass, nothing kept.
     */
    fun tester(on: Boolean): FareGate = if (on && !boarded) Open(null) else this

    /**
     * The tuning panel's "Act as", in a build that has the panel: the fare screen again on an account that holds a
     * pass, as no pass (1) or as one just ended (2); 0, and any other figure, is the truth. A gate that isn't open
     * is never changed, and nothing the user holds is.
     */
    fun acting(act: Int): FareGate = if (!boarded) this else when (act) { 1 -> Unboarded; 2 -> Ended; else -> this }

    companion object {
        fun of(access: Access): FareGate = when (access) {
            Access.None -> Unboarded
            is Access.Expired -> Ended
            // hours of use have no end on the calendar: open, as forever is, with no date to show
            is Access.Hours -> Open(null)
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
