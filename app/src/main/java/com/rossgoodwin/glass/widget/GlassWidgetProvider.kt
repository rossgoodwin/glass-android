package com.rossgoodwin.glass.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Build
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
 * opens the app. Stretched large (a tablet's home screen), the still is drawn at up to 800 pixels a side.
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
         *  never more than the launcher can be handed (`cap`). */
        internal fun side(minWdp: Int, minHdp: Int, dens: Float, cap: Int = Still.MAX_PX): Int = min(cap, (max(40, min(minWdp, minHdp)) * dens).toInt())

        /** The most pixels a still may have on a side. From Android 12 a bitmap can cross as shared memory, outside
         *  the one call's megabyte, so a widget stretched large on a tablet stays sharp; before that, the small cap. */
        internal fun cap(sdk: Int = Build.VERSION.SDK_INT): Int = if (sdk >= 31) Still.BIG_PX else Still.MAX_PX

        /** The still as it is handed over: shared memory for one past the small cap. */
        private fun still(c: Context, side: Int, dens: Float, t: Long): Bitmap {
            val b = Still.bitmap(c, side, dens, t, cap = max(side, Still.MAX_PX))
            return if (side > Still.MAX_PX && Build.VERSION.SDK_INT >= 31) b.asShared() else b
        }

        private fun hand(c: Context, m: AppWidgetManager, id: Int, side: Int, dens: Float, t: Long, open: PendingIntent) {
            val rv = RemoteViews(c.packageName, R.layout.glass_widget)
            rv.setImageViewBitmap(R.id.glass, still(c, side, dens, t))
            rv.setOnClickPendingIntent(R.id.glass, open)
            m.updateAppWidget(id, rv)
        }

        /**
         * What a press on the widget starts: the launcher's own intent for Glass, so an open Glass comes to the front
         * as it is. Any other intent for the same screen stands a second Glass on top of the first.
         */
        internal fun opening(c: Context): Intent =
            c.packageManager.getLaunchIntentForPackage(c.packageName)
                ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        private fun draw(c: Context, m: AppWidgetManager, ids: IntArray) {
            val dens = c.resources.displayMetrics.density; val t = System.currentTimeMillis()
            val open = PendingIntent.getActivity(c, 0, opening(c), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            for (id in ids) {
                try {
                    val o = m.getAppWidgetOptions(id)
                    val wdp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110); val hdp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
                    val side = side(wdp, hdp, dens, cap())
                    try { hand(c, m, id, side, dens, t, open) }
                    catch (e: RuntimeException) {
                        // the large still didn't cross: the small one always has
                        if (side <= Still.MAX_PX) throw e
                        hand(c, m, id, side(wdp, hdp, dens), dens, t, open)
                    }
                } catch (e: RuntimeException) { Log.w("Glass", "widget: no still", e) }
            }
        }
    }
}
