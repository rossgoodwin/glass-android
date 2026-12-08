package com.rossgoodwin.glass.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.RemoteViews
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.MainActivity
import com.rossgoodwin.glass.R
import kotlin.math.max
import kotlin.math.min

/*
 * The glass as a home-screen widget: a circle of any size from one cell up, holding a still of the glass (Still.bitmap):
 * the sky for the moment it was drawn, the rune, and the eight instruments with the readings the app last took. A tap
 * opens the app.
 *
 * It draws again on Android's own update, every 30 minutes (the least Android allows), which carries the sky on and
 * ages the readings; when the app takes new readings (Still.readings); and when the place or the rune changes
 * (refresh, a second's wait gathering a burst into one). It asks for nothing from outside and keeps nothing.
 */
class GlassWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { watch(c); draw(c, m, ids) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) { draw(c, m, intArrayOf(id)) }

    companion object {
        private const val WAIT_MS = 1000L
        private val main = Handler(Looper.getMainLooper())
        private var due: Context? = null
        private val run = Runnable { val c = due ?: return@Runnable; due = null; now(c) }
        private var watcher: SharedPreferences.OnSharedPreferenceChangeListener? = null   // held here: the preferences keep only a weak hold

        /** Draw every widget again, a second from the last ask. From any thread. */
        @JvmStatic fun refresh(c: Context) {
            val app = c.applicationContext
            main.post { due = app; main.removeCallbacks(run); main.postDelayed(run, WAIT_MS) }
        }

        /** Once in the app's life, on the main thread: from here on a change to the place or the rune draws the
         *  widgets again. */
        @JvmStatic fun watch(c: Context) {
            if (watcher != null) return
            val app = c.applicationContext
            val w = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (Still.shows(key)) refresh(app) }
            watcher = w; Book.of(app).prefs.registerOnSharedPreferenceChangeListener(w)
        }

        private fun now(c: Context) {
            val m = AppWidgetManager.getInstance(c) ?: return
            val ids = try { m.getAppWidgetIds(ComponentName(c, GlassWidgetProvider::class.java)) } catch (e: RuntimeException) { return }
            if (ids.isNotEmpty()) draw(c, m, ids)
        }

        /** The still's side for a widget of these least sizes, in pixels: the shorter side, never under one cell, and
         *  never more than the launcher can be handed. */
        internal fun side(minWdp: Int, minHdp: Int, dens: Float): Int = min(Still.MAX_PX, (max(40, min(minWdp, minHdp)) * dens).toInt())

        private fun draw(c: Context, m: AppWidgetManager, ids: IntArray) {
            val dens = c.resources.displayMetrics.density; val t = System.currentTimeMillis()
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            for (id in ids) {
                try {
                    val o = m.getAppWidgetOptions(id)
                    val side = side(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110), dens)
                    val rv = RemoteViews(c.packageName, R.layout.glass_widget)
                    rv.setImageViewBitmap(R.id.glass, Still.bitmap(c, side, dens, t))
                    rv.setOnClickPendingIntent(R.id.glass, open)
                    m.updateAppWidget(id, rv)
                } catch (e: RuntimeException) { Log.w("Glass", "widget: no still", e) }
            }
        }
    }
}
