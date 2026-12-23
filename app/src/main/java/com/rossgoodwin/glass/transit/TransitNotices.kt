package com.rossgoodwin.glass.transit

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.transit.Ephemeris
import com.rossgoodwin.glass.core.transit.Posting
import com.rossgoodwin.glass.core.transit.PostingWords
import com.rossgoodwin.glass.core.transit.Postings
import com.rossgoodwin.glass.core.transit.TransitSky
import com.rossgoodwin.glass.core.transit.Wreck

/*
 * What the craft tells while Glass is closed: local notifications only, from the flight's own fate. No server, no
 * push, no work scheduled in the background but the alarms themselves.
 *
 * `refresh` replaces Trip's waiting notices with the ones true of the flight as kept, flown by the autopilot from now
 * (core's Postings.plan): when Glass comes to the front and when it leaves, and whenever the kept flight changes (a
 * plan filed or cleared, the controls taken or given back, the warning changed, a start again). The fate takes a
 * tenth or two of a second, so it is worked out off the main thread; asks that come while one is under way are
 * answered by one more pass at the end.
 *
 * How a notice waits: as an alarm with Android (AlarmManager, inexact, allowed while the phone idles; no exact-alarm
 * permission is asked). The alarm carries the notice's words; when it comes due Android wakes Glass's receiver
 * (`Due`), which posts the notification and does nothing else. In a deep sleep Android may hold an alarm back some
 * minutes. A restart of the phone drops the alarms; the next open of Glass leaves them again.
 *
 * What the user gets: one warning before a crash if they chose one (5, 15 or 30 minutes), one notice at the crash,
 * one at each hold a plan reaches. The channel's own sound, never a song. While Trip's screen is up and in front the
 * notices are not shown: the screen itself says it.
 *
 * Android's prompt (Android 13 and later) comes after a card (TransitNoticeCard), once, after the plan closes the
 * first time a plan is filed or a warning is chosen. If notifications are already allowed there is no card and no
 * prompt. Refused, Trip works without notices and the plan says so; the flight recorder tells everything on opening.
 *
 * What it keeps (the declaration's `tripNotices` row): the warning last left with Android (`transit.warned`) and that
 * the card was seen (`transit.asked`); Android holds the alarms. The row's delete takes all of it back.
 */

/** Android's notifications and alarms as Trip uses them, so a test can stand in for them. */
interface TransitNoticeCenter {
    /** Android will show what is left with it. */
    fun granted(): Boolean
    /** Android's own prompt is still to come: Android 13 and later, and Glass may not post yet. */
    fun prompts(): Boolean
    /** The names of Trip's notices waiting. */
    fun pending(): List<String>
    fun add(p: Posting, after: Double)
    fun remove(ids: List<String>)
    /** Trip's own notices already shown go from the shade. */
    fun clearShown()
}

/** Android's own. */
class TransitSystemCenter(context: Context) : TransitNoticeCenter {
    private val c = context.applicationContext
    private val nm: NotificationManager get() = c.getSystemService(NotificationManager::class.java)
    private val am: AlarmManager? get() = c.getSystemService(AlarmManager::class.java)

    override fun prompts(): Boolean =
        Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    override fun granted(): Boolean = !prompts() && nm.areNotificationsEnabled()

    private fun alarm(id: String, p: Posting?, create: Boolean): PendingIntent? {
        val i = Intent(c, TransitNotices.Due::class.java).setData(Uri.parse("$SCHEME:$id"))
        if (p != null) i.putExtra(ID, p.id).putExtra(TITLE, p.title).putExtra(BODY, p.body).putExtra(KIND, p.tap.key).putExtra(PLACE, p.place)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT or (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)
        return PendingIntent.getBroadcast(c, 0, i, flags)
    }

    override fun pending(): List<String> = names.filter { alarm(it, null, create = false) != null }

    override fun add(p: Posting, after: Double) {
        val pi = alarm(p.id, p, create = true) ?: return
        val at = System.currentTimeMillis() + (maxOf(Postings.soonest, after) * 1000).toLong()
        try { am?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) } catch (e: RuntimeException) { pi.cancel() }
    }

    override fun remove(ids: List<String>) {
        for (id in ids) alarm(id, null, create = false)?.let { try { am?.cancel(it) } catch (e: RuntimeException) {}; it.cancel() }
    }

    override fun clearShown() {
        try { for (n in nm.activeNotifications) if (n.id == NOTE && n.tag != null && Postings.own(n.tag)) nm.cancel(n.tag, NOTE) } catch (e: RuntimeException) {}
    }

    companion object {
        const val CHANNEL = "transit"
        /** Every notice of Trip's is posted under this number, each with its own name as the tag. */
        const val NOTE = 6
        const val SCHEME = "glass-transit"
        const val ID = "transit.id"
        const val TITLE = "transit.title"
        const val BODY = "transit.body"
        const val KIND = "transit.kind"
        const val PLACE = "transit.place"
        /** The most holds on a plan that get a notice each. */
        const val STOPS = 64
        /** Every name a notice of Trip's can have (core's Postings.plan). */
        val names: List<String> = listOf(Postings.prefix + "warning", Postings.prefix + "crash") + (0 until STOPS).map { Postings.prefix + "arrival.$it" }

        /** One notice shown: the channel's default sound, Trip's group, and what a tap needs. */
        fun post(c: Context, id: String, title: String, body: String, kind: String, place: String) {
            val nm = c.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            nm.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.transit_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = c.getString(R.string.transit_channel_about)
            })
            // the activity already up takes the tap (its onNewIntent); a new one is started only where none is
            val open = PendingIntent.getActivity(c, id.hashCode(),
                Intent(c, com.rossgoodwin.glass.MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(KIND, kind).putExtra(PLACE, place),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.glass_mono)
                .setContentTitle(title).setContentText(body).setStyle(Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true).setGroup(Postings.thread)
                .setCategory(Notification.CATEGORY_STATUS)
                .setContentIntent(open)
                .build()
            try { nm.notify(id, NOTE, n) } catch (e: RuntimeException) { /* refused since: nothing shown */ }
        }
    }
}

class TransitNotices(
    context: Context, private val center: TransitNoticeCenter = TransitSystemCenter(context),
    private val sky: TransitSky = Ephemeris.shared, private val prefs: SharedPreferences = Book.of(context).prefs,
) {
    enum class Status { NOT_DETERMINED, DENIED, AUTHORIZED }

    private val app = context.applicationContext
    /** Android's notification setting for Glass, as last read. */
    var allowed by mutableStateOf(Status.NOT_DETERMINED); private set
    /** The card before Android's prompt is up (TransitNoticeCard). */
    var card by mutableStateOf(false)
    /** What was last left with Android. */
    var left: List<Posting> = emptyList(); private set
    /** The time, the wall's: a test's own clock otherwise. */
    var clock: () -> Double = { System.currentTimeMillis() / 1000.0 }
    /** The notifications' words and the crash report's: the app's strings. */
    var words: () -> PostingWords = { TransitWords.postings(app) }
    var wreck: () -> Wreck.Words = { TransitWords.wreck(app) }
    private var asked = 0
    private var answered = 0
    private var working = false

    private fun status(): Status =
        if (center.granted()) Status.AUTHORIZED else if (center.prompts() && !TransitBook.asked(prefs)) Status.NOT_DETERMINED else Status.DENIED

    /** Android's own prompt is still to come. */
    val prompts: Boolean get() = center.prompts()

    // ---------------------------------------------------------------- leaving the notices
    /** The kept flight changed, or may have: the waiting notices are made true of it again. Returns at once. */
    fun refresh() {
        synchronized(this) {
            asked += 1
            if (working) return
            working = true
        }
        TransitWork.pool.execute {
            while (true) {
                synchronized(this) { if (answered == asked) { working = false; return@execute }; answered = asked }
                try { leave() } catch (e: RuntimeException) { /* the next change tries again */ }
            }
        }
    }

    /** One pass: Trip's waiting notices replaced by those for the flight as kept, flown by the autopilot from now. */
    fun leave() {
        val status = status()
        allowed = status
        val pending = center.pending()
        val flight = TransitBook.flight(prefs)
        if (status != Status.AUTHORIZED || flight == null) {
            // nothing may be shown, or there is no flight: nothing of Trip's stays with Android
            center.remove(pending.filter { Postings.own(it) })
            left = emptyList()
            return
        }
        val plan = Postings.plan(flight, TransitBook.warning(prefs), clock(), TransitBook.warned(prefs), sky, words(), wreck())
        center.remove(Postings.stale(pending, plan.postings))
        val later = clock()
        for (p in plan.postings) center.add(p, Postings.delay(p, later))
        TransitBook.keepWarned(prefs, plan.warned)
        left = plan.postings
    }

    // ---------------------------------------------------------------- the ask
    fun read() { allowed = status() }

    /** Notices first matter: a plan was filed, or a crash warning chosen. If Android has never been asked, the card
     *  comes up; if the answer is already in, nothing does. */
    fun matters() {
        read()
        if (allowed == Status.NOT_DETERMINED) card = true
    }

    /** The card's Continue, after Android's own prompt where one was due: seen, kept, and the notices left. */
    fun answered() {
        card = false
        TransitBook.ask(prefs)
        read()
        refresh()
    }

    // ---------------------------------------------------------------- arriving and tapped
    /** A notice tapped, if the intent that opened Glass carries one: Trip opens. A flight that is over comes up with
     *  its recorder card, as it always does; with the screen already up and the card put away, a crash's notice
     *  brings the card back. True if the intent was a notice's. */
    fun tapped(intent: Intent?): Boolean {
        val kind = intent?.getStringExtra(TransitSystemCenter.KIND) ?: return false
        intent.removeExtra(TransitSystemCenter.KIND)
        val deck = TransitGate.deck
        if (deck != null) { if (kind == Posting.Tap.CRASH.key && deck.over) deck.recorder = true }
        else TransitGate.open(app)
        return true
    }

    /** The screen came up: Android's setting read again, and Trip's notices already shown go from the shade, since
     *  the screen now says what they said. */
    fun opened() { read(); center.clearShown() }

    // ---------------------------------------------------------------- the declaration's delete
    /** `tripNotices` deleted: everything of Trip's waiting with Android is taken back (the records went with the
     *  row's keys). `trip` deleted: the flight is gone, so the next pass leaves nothing. */
    fun forgot(rows: Set<String>) {
        if ("tripNotices" in rows) {
            center.remove(center.pending().filter { Postings.own(it) })
            center.clearShown()
            left = emptyList()
            read()
        } else if ("trip" in rows) refresh()
    }

    /** A notice come due: shown, unless Trip's screen is up and in front, where it would only repeat the screen. */
    class Due : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getStringExtra(TransitSystemCenter.ID) ?: return
            if (!Postings.own(id)) return
            if (TransitGate.front && TransitGate.deck != null) return
            TransitSystemCenter.post(context, id, intent.getStringExtra(TransitSystemCenter.TITLE) ?: "", intent.getStringExtra(TransitSystemCenter.BODY) ?: "",
                intent.getStringExtra(TransitSystemCenter.KIND) ?: "", intent.getStringExtra(TransitSystemCenter.PLACE) ?: "")
        }
    }

    companion object {
        @Volatile private var one: TransitNotices? = null
        fun of(c: Context): TransitNotices = one ?: synchronized(this) { one ?: TransitNotices(c.applicationContext).also { one = it } }
    }
}
