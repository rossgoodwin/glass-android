package com.rossgoodwin.glass.live

import com.rossgoodwin.glass.senses.SensesBook
import com.rossgoodwin.glass.core.senses.Senses
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.fares.Access
import com.rossgoodwin.glass.core.live.Live
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.moonPhase

/*
 * The boarding pass in the phone's notifications (core's Live): the twin of the iOS app's Live Activity. Posted,
 * moved and cleared by the app alone, on the phone: no push, no server.
 *
 * When: `sync(access, banked)` whenever the app comes to the front or what the user holds changes.
 * - A pass on the calendar with eight hours or less to run gets its notification (Live.plan). Android counts the time
 *   left down by itself (a countdown chronometer) and clears the notification at the pass's end (a timeout), even if
 *   Glass isn't running. On Android 16 and later it asks to be a Live Update with a progress bar over the pass's last
 *   eight hours.
 * - Hours of use (the six-hour and day passes) get theirs whenever the bank holds the gates open: the hours and
 *   minutes of use left, as they stood when Glass last showed. Only the app's own meter moves them, so nothing counts
 *   down and nothing times out; each sync, about once a minute while Glass is in front, sets the figure again.
 * - Anything else clears one standing.
 * Its channel is low importance: no sound, no buzz, no pop-up.
 *
 * The card: the first time a notification would start, `asking` is set and the boarding pass card comes first
 * (BoardingPassHost), before Android's own prompt. Continue keeps that it was seen (`live.card`) and starts it.
 *
 * A swipe: if the user swipes the notification away, the app keeps that pass's end, or for hours of use how many
 * passes stood banked (`live.gone`, the one key for both), so the next open doesn't bring it back; a pass bought on
 * top moves the end or the count and brings it back. `forget` is the declaration's delete.
 */
class BoardingPass(context: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val c = context.applicationContext
    private val prefs: SharedPreferences get() = Book.of(c).prefs
    private val nm: NotificationManager get() = c.getSystemService(NotificationManager::class.java)

    /** A plan whose first notification waits on the card, or null. The glass shows the card while it's set. */
    var asking: Live.Plan? by mutableStateOf(null); private set

    /** How many six-hour and day passes stand banked (Store.banked), as last told: a swipe on the hours holds until more are bought. */
    private var banked = 0

    private fun goneValue(): Long? = if (prefs.contains(GONE)) prefs.getLong(GONE, 0L) else null
    private fun seen(): Boolean = prefs.getBoolean(CARD, false)

    /** Whether Android's own prompt is still to come: Android 13 and later, and Glass may not post yet. */
    fun needsPrompt(): Boolean =
        Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** Whether a notification could show: allowed, or not yet asked. Off in the phone's settings: nothing starts and no card shows. */
    private fun enabled(): Boolean {
        if (!Senses.live(SensesBook.report(c))) return false   // a device that can show none: no card, no prompt (core's Senses)
        if (needsPrompt()) return !seen()
        if (!nm.areNotificationsEnabled()) return false
        return nm.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun standing(): Boolean = nm.activeNotifications.any { it.id == ID }

    /** The notification brought in line with what the user holds. `banked`: Store.banked; left out, it stays as last told. */
    fun sync(access: Access, banked: Int? = null) {
        if (banked != null) this.banked = banked
        val gone = goneValue()
        val plan = Live.plan(access, now(), Live.gone(gone), this.banked, Live.goneBank(gone))
        if (plan == Live.Plan.None) { stop(); return }
        if (standing()) { asking = null; post(plan); return }   // a pass bought on top moves the end; the hours left move as they are used
        when (val s = Live.start(plan, standing = false, enabled = enabled(), seen = seen())) {
            Live.Start.Nothing -> asking = null
            is Live.Start.Card -> asking = s.plan
            is Live.Start.Go -> post(s.plan)
        }
    }

    /** The card's Continue, after Android's own prompt if one was due: seen, kept, and the notification started if allowed. */
    fun answered(allowed: Boolean) {
        prefs.edit().putBoolean(CARD, true).apply()
        val plan = asking
        asking = null
        if (allowed && plan != null) post(plan)
    }

    private fun post(plan: Live.Plan) {
        when (plan) {
            is Live.Plan.Show -> start(plan.until)
            is Live.Plan.Use -> use(plan.left)
            Live.Plan.None -> {}
        }
    }

    private fun builder(): Notification.Builder {
        nm.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.live_channel), NotificationManager.IMPORTANCE_LOW).apply {
            description = c.getString(R.string.live_channel_about)
            setShowBadge(false)
        })
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
            PendingIntent.getActivity(c, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        return Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.glass_mono)
            .setContentText(c.getString(moonWords(now())))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(open)
    }

    private fun swiped(extra: Intent.() -> Unit): PendingIntent =
        PendingIntent.getBroadcast(c, 0, Intent(c, Swiped::class.java).apply(extra), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Posts the boarding pass for a pass on the calendar ending at `until`, or moves the one standing. */
    fun start(until: Long) {
        asking = null
        val left = until - now()
        if (left <= 0 || needsPrompt()) return
        val b = builder()
            .setContentTitle(c.getString(R.string.live_pass))
            // Android counts down to the pass's end by itself, and clears the notification when it comes
            .setShowWhen(true).setWhen(until).setUsesChronometer(true).setChronometerCountDown(true)
            .setTimeoutAfter(left)
            .setDeleteIntent(swiped { putExtra(UNTIL, until) })
        if (Build.VERSION.SDK_INT >= 36) {
            // Android 16: a Live Update, with how far through its last eight hours the pass is (set again at each open)
            b.setStyle(Notification.ProgressStyle()
                .addProgressSegment(Notification.ProgressStyle.Segment(1000))
                .setProgress(Live.progress(until, now())))
            b.extras.putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true)
        }
        nm.notify(ID, b.build())
    }

    /**
     * Posts the boarding pass for hours of use, or sets the figure on the one standing: `left` seconds of use, printed
     * as hours and minutes ("5:42"). Nothing counts it down and nothing clears it but the app.
     */
    fun use(left: Double) {
        asking = null
        if (left <= 0 || needsPrompt()) return
        val figures = Live.leftFigures(left)
        val b = builder()
            .setContentTitle(c.getString(R.string.live_use))
            .setSubText(figures)
            .setShowWhen(false)
            .setDeleteIntent(swiped { putExtra(BANKED, banked) })
        if (Build.VERSION.SDK_INT >= 36) {
            b.setShortCriticalText(figures)
            b.extras.putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true)
        }
        nm.notify(ID, b.build())
    }

    /** Clears the boarding pass, and the card's question with it. */
    fun stop() {
        asking = null
        nm.cancel(ID)
    }

    /** The declaration's delete: the notification cleared, the swipe and the card's "seen" forgotten. */
    fun forget() {
        stop()
        prefs.edit().remove(GONE).remove(CARD).apply()
    }

    /**
     * The user swiped a pass's notification away: its end is kept, or for hours of use the count of passes banked, so
     * the next open leaves it gone.
     */
    class Swiped : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.hasExtra(BANKED)) {
                Book.of(context).prefs.edit().putLong(GONE, Live.goneValueBanked(intent.getIntExtra(BANKED, 0))).apply()
                return
            }
            val until = intent.getLongExtra(UNTIL, 0L)
            // Android may also send this when the pass's own end clears it; that is no swipe
            if (until > System.currentTimeMillis()) Book.of(context).prefs.edit().putLong(GONE, until).apply()
        }
    }

    companion object {
        /** Kept on the phone: the end (ms since 1970) of a pass whose notification was swiped away, or, for hours of use, how many passes stood banked then. */
        const val GONE = "live.gone"
        /** Kept on the phone: that the boarding pass card was seen. */
        const val CARD = "live.card"
        const val CHANNEL = "live"
        const val ID = 5
        private const val UNTIL = "until"
        private const val BANKED = "banked"

        /** The Moon's phase at a moment, by name: worked out on the phone. */
        fun moonWords(ms: Long): Int {
            val phase = try { ((moonPhase(Time.fromMillisecondsSince1970(ms)) % 360) + 360) % 360 } catch (e: Exception) { 0.0 }
            return when (Live.moonKey(phase).removePrefix("live.moon.")) {
                "waxingCrescent" -> R.string.live_moon_waxingCrescent
                "firstQuarter" -> R.string.live_moon_firstQuarter
                "waxingGibbous" -> R.string.live_moon_waxingGibbous
                "full" -> R.string.live_moon_full
                "waningGibbous" -> R.string.live_moon_waningGibbous
                "lastQuarter" -> R.string.live_moon_lastQuarter
                "waningCrescent" -> R.string.live_moon_waningCrescent
                else -> R.string.live_moon_new
            }
        }
    }
}
