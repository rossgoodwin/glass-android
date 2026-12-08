package com.rossgoodwin.glass.live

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
 * moved and cleared by the app alone, on the phone: no push, no server. Android counts the time left down by itself
 * (a countdown chronometer) and clears the notification at the pass's end (a timeout), even if Glass isn't running.
 *
 * When: `sync(access)` whenever the app comes to the front or what the user holds changes. A timed pass with eight
 * hours or less to run gets its notification (Live.plan); anything else clears one standing. On Android 16 and later
 * it asks to be a Live Update with a progress bar over the pass's last eight hours; before that, a plain ongoing
 * notification. Its channel is low importance: no sound, no buzz, no pop-up.
 *
 * The card: the first time a notification would start, `asking` is set and the boarding pass card comes first
 * (BoardingPassHost), before Android's own prompt. Continue keeps that it was seen (`live.card`) and starts it.
 *
 * A swipe: if the user swipes the notification away, the app keeps that pass's end (`live.gone`) so the next open
 * doesn't bring it back; a pass bought on top moves the end and brings it back. `forget` is the declaration's delete.
 */
class BoardingPass(context: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val c = context.applicationContext
    private val prefs: SharedPreferences get() = Book.of(c).prefs
    private val nm: NotificationManager get() = c.getSystemService(NotificationManager::class.java)

    /** A pass whose first notification waits on the card: its end, or null. The glass shows the card while it's set. */
    var asking: Long? by mutableStateOf(null); private set

    private fun gone(): Long? = if (prefs.contains(GONE)) prefs.getLong(GONE, 0L) else null
    private fun seen(): Boolean = prefs.getBoolean(CARD, false)

    /** Whether Android's own prompt is still to come: Android 13 and later, and Glass may not post yet. */
    fun needsPrompt(): Boolean =
        Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** Whether a notification could show: allowed, or not yet asked. Off in the phone's settings: nothing starts and no card shows. */
    private fun enabled(): Boolean {
        if (needsPrompt()) return !seen()
        if (!nm.areNotificationsEnabled()) return false
        return nm.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun standing(): Boolean = nm.activeNotifications.any { it.id == ID }

    /** The notification brought in line with what the user holds. */
    fun sync(access: Access) {
        val plan = Live.plan(access, now(), gone())
        if (plan !is Live.Plan.Show) { stop(); return }
        if (standing()) { asking = null; start(plan.until); return }   // a pass bought on top moves the end
        when (val s = Live.start(plan, standing = false, enabled = enabled(), seen = seen())) {
            Live.Start.Nothing -> asking = null
            is Live.Start.Card -> asking = s.until
            is Live.Start.Go -> start(s.until)
        }
    }

    /** The card's Continue, after Android's own prompt if one was due: seen, kept, and the notification started if allowed. */
    fun answered(allowed: Boolean) {
        prefs.edit().putBoolean(CARD, true).apply()
        val until = asking
        asking = null
        if (allowed && until != null && until > now()) start(until)
    }

    /** Posts the boarding pass for a pass ending at `until`, or moves the one standing. */
    fun start(until: Long) {
        asking = null
        val left = until - now()
        if (left <= 0 || needsPrompt()) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.live_channel), NotificationManager.IMPORTANCE_LOW).apply {
            description = c.getString(R.string.live_channel_about)
            setShowBadge(false)
        })
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
            PendingIntent.getActivity(c, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val swiped = PendingIntent.getBroadcast(c, 0, Intent(c, Swiped::class.java).putExtra(UNTIL, until),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.glass_mono)
            .setContentTitle(c.getString(R.string.live_pass))
            .setContentText(c.getString(moonWords(now())))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            // Android counts down to the pass's end by itself, and clears the notification when it comes
            .setShowWhen(true).setWhen(until).setUsesChronometer(true).setChronometerCountDown(true)
            .setTimeoutAfter(left)
            .setContentIntent(open)
            .setDeleteIntent(swiped)
        if (Build.VERSION.SDK_INT >= 36) {
            // Android 16: a Live Update, with how far through its last eight hours the pass is (set again at each open)
            b.setStyle(Notification.ProgressStyle()
                .addProgressSegment(Notification.ProgressStyle.Segment(1000))
                .setProgress(Live.progress(until, now())))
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

    /** The user swiped a pass's notification away: its end is kept, so the next open leaves it gone. */
    class Swiped : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val until = intent.getLongExtra(UNTIL, 0L)
            // Android may also send this when the pass's own end clears it; that is no swipe
            if (until > System.currentTimeMillis()) Book.of(context).prefs.edit().putLong(GONE, until).apply()
        }
    }

    companion object {
        /** Kept on the phone: the end (ms since 1970) of a pass whose notification was swiped away. */
        const val GONE = "live.gone"
        /** Kept on the phone: that the boarding pass card was seen. */
        const val CARD = "live.card"
        const val CHANNEL = "live"
        const val ID = 5
        private const val UNTIL = "until"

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
