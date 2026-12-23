package com.rossgoodwin.glass.transit

import android.content.Context
import android.content.Intent
import android.util.Log
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.BuildConfig
import com.rossgoodwin.glass.core.transit.Body
import com.rossgoodwin.glass.core.transit.Ephemeris
import com.rossgoodwin.glass.core.transit.Event
import com.rossgoodwin.glass.core.transit.Flight
import com.rossgoodwin.glass.core.transit.Leg
import com.rossgoodwin.glass.core.transit.Plan
import com.rossgoodwin.glass.core.transit.Status
import com.rossgoodwin.glass.core.transit.Transit
import com.rossgoodwin.glass.core.transit.Warning
import com.rossgoodwin.glass.core.transit.lookAhead
import com.rossgoodwin.glass.core.transit.place
import java.io.File
import kotlin.math.max

/*
 * A debug build only: Trip's screen without a hand on the emulator, by extras on the launch intent
 * (adb shell am start -n <package>/.MainActivity --ez transit.screen true --es transit.plan mars ...).
 *
 *   --ez transit.screen true     Trip's view ahead up at launch
 *   --es transit.from earth      the body the craft starts holding over: a planet's, a moon's or a charted asteroid's
 *                                name (titan, io, ceres, vesta); earth if not given
 *   --ef transit.hold 35786      how high it holds there, km
 *   --es transit.plan "mars"     the plan filed as the screen comes up: names apart by commas, each flown to and held
 *                                over at 10,000 km; a name with a ! after it is flown past at 100,000 km
 *                                ("jupiter!,neptune"); "sun" for a course into the Sun
 *   --ef transit.warp 60         the Solar System's seconds to one of the wall's, to watch hours in minutes
 *   --ez transit.frametime true  the frame's time every 240 frames, in the log
 *   --ez transit.log true        each event as it happens, in the log
 *   --es transit.crash moon      the craft starts on a line into this body at the limit, nobody steering, 30 s from
 *                                its surface (--ef transit.crash.in 10 for another count), so the recorder can be seen
 *   --ez transit.crash.hand true the same with the hand on the controls from the start
 *   --ef transit.crash.ago 3600  the same craft started that many seconds ago and kept, so Trip opens on a flight
 *                                that ended while nobody was looking
 *   --ez transit.notices.card true  the card before Android's notification prompt, up over the view at once
 *   --ei transit.warning 5       the crash warning chosen
 *   --es transit.arrive ceres    the craft starts on a filed plan to this body, timed to take up its hold there 8 s
 *                                in (--ef transit.arrive.in 20 for another count), so the certificate can be seen
 *   --ef transit.arrive.ago 60   the same plan timed to have ended that many seconds ago, kept as it was filed
 *   --ez transit.certificate.write true  the certificate's file written to the app's cache as "certificate.pdf"
 *
 * The door's two (transit.door, transit.come) are read by TransitDoorGate.debug. Numbers may also be given as text.
 */
object TransitFlags {
    @Volatile var log = false; private set
    @Volatile var frametime = false; private set
    @Volatile private var write = false

    fun flag(i: Intent, key: String): Boolean = i.getBooleanExtra(key, false) || i.getStringExtra(key).let { it == "true" || it == "YES" }

    private fun number(i: Intent, key: String): Double? {
        if (!i.hasExtra(key)) return null
        val e = i.extras ?: return null
        @Suppress("DEPRECATION")
        return when (val v = e.get(key)) { is Number -> v.toDouble(); is String -> v.toDoubleOrNull(); else -> null }
    }

    private fun body(s: String?): Body? = s?.trim()?.takeIf { it.isNotEmpty() }?.let { Body.named(it) }

    /** Reads the launch's extras: the records they stand in for are set, and with transit.screen the view goes up. */
    fun apply(intent: Intent?, context: Context, debug: Boolean = BuildConfig.DEBUG) {
        if (!debug || intent == null) return
        val prefs = Book.of(context).prefs
        log = flag(intent, "transit.log"); frametime = flag(intent, "transit.frametime"); write = flag(intent, "transit.certificate.write")
        number(intent, "transit.warning")?.let { n -> Warning.of(n.toInt())?.let { TransitBook.warn(prefs, it) } }
        if (!flag(intent, "transit.screen")) return
        TransitGate.deck = deck(intent, context)
        if (flag(intent, "transit.notices.card")) TransitNotices.of(context).card = true
    }

    fun deck(i: Intent, context: Context): TransitDeck {
        val prefs = Book.of(context).prefs
        val sky = Ephemeris.shared; val now = System.currentTimeMillis() / 1000.0
        val from = body(i.getStringExtra("transit.from")) ?: Body.earth
        val hold = number(i, "transit.hold") ?: TransitDeck.HOME
        body(i.getStringExtra("transit.crash"))?.let { into ->
            val lead = max(1.0, number(i, "transit.crash.in") ?: 30.0)
            val ago = max(0.0, number(i, "transit.crash.ago") ?: 0.0)
            // a hold as far out as the craft flies in the time, then turned round and let go at the limit
            val f = Flight.over(into, lead * Transit.topSpeed, now - ago, sky)
            // at where the body will be by then: a planet moves tens of km a second, and a long count would miss
            f.craft.nose = (Transit.place(into, f.craft.t + lead, sky) - f.craft.at).unit()
            f.craft.speed = Transit.topSpeed
            f.status = Status.Flying
            if (ago > 0) { TransitBook.keep(prefs, f); f.advance(now, sky) }
            val deck = TransitDeck(context, f)
            if (flag(i, "transit.crash.hand")) deck.take()
            return deck
        }
        body(i.getStringExtra("transit.arrive"))?.let { to ->
            val lead = max(1.0, number(i, "transit.arrive.in") ?: 8.0)
            val ago = max(0.0, number(i, "transit.arrive.ago") ?: 0.0)
            // the start is moved until the plan's hold falls on the moment wanted: the bodies move meanwhile, so a
            // few rounds
            val due = if (ago > 0) now - ago else now + lead
            var start = due - 3_600
            var f = Flight.over(from, hold, start, sky)
            for (round in 0 until 5) {
                f = Flight.over(from, hold, start, sky)
                f.file(Plan(listOf(Leg.To(to, 10_000.0))))
                val t = f.fate(Transit.lookAhead, sky).filterIsInstance<Event.Reached>().lastOrNull()?.t ?: break
                start += due - t
            }
            if (ago > 0) TransitBook.keep(prefs, f)
            f.advance(now, sky)
            return TransitDeck(context, f)
        }
        // with no flag naming a start, the flight kept comes back, flown on to now as if Glass had stayed open
        val fresh = listOf("transit.from", "transit.hold", "transit.plan").any { i.hasExtra(it) }
        if (!fresh) TransitBook.flight(prefs)?.let { kept -> kept.advance(now, sky); return TransitDeck(context, kept) }
        val f = Flight.over(from, hold, now, sky)
        val legs = (i.getStringExtra("transit.plan") ?: "").split(",").mapNotNull { part ->
            val s = part.trim(); val past = s.endsWith("!")
            val o = body(if (past) s.dropLast(1) else s) ?: return@mapNotNull null
            if (past) Leg.Past(o, 100_000.0) else Leg.To(o, 10_000.0)
        }
        if (legs.isNotEmpty()) f.file(Plan(legs))
        val deck = TransitDeck(context, f)
        number(i, "transit.warp")?.let { if (it > 0) deck.warp = it }
        return deck
    }

    /** transit.certificate.write: the certificate's file as the share sheet would get it, left in the cache. */
    fun wrote(context: Context, pdf: ByteArray?) {
        if (!write || pdf == null) return
        val f = File(context.cacheDir, "certificate.pdf")
        try { f.writeBytes(pdf); Log.i("TRANSIT", "TRANSIT-CERTIFICATE ${pdf.size} bytes at ${f.path}") } catch (e: java.io.IOException) {}
    }
}
