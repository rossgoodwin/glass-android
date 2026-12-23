package com.rossgoodwin.glass.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.RemoteViews
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.MainActivity
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.lines.LinesStory
import com.rossgoodwin.glass.core.lines.LinesWidgetTree
import com.rossgoodwin.glass.core.lines.WidgetLines
import com.rossgoodwin.glass.core.look.Mode
import com.rossgoodwin.glass.core.look.Palette
import com.rossgoodwin.glass.lines.LinesBook
import com.rossgoodwin.glass.lines.LinesWidgetBook
import com.rossgoodwin.glass.draw.PictCanvas
import com.rossgoodwin.glass.look.Look
import kotlin.math.max
import kotlin.math.min

/*
 * Lines' tree as a home-screen widget: the tree the walks have grown, as Lines draws it, still. One picture, drawn
 * from the app's copy of the walks (WidgetLines, under `widget.lines`), and drawn again when the app says the walks
 * changed (LinesWidgetBook.onChanged) or the look turns: nothing in it depends on the hour.
 *
 * Covered until found: with no copy (Lines hasn't come up on this phone) the widget draws nothing on its ground, says
 * "Not found yet" to TalkBack as the declaration's covered rows do, and its tap opens Glass as the icon does. With a
 * tree, the tap opens Lines.
 *
 * What it reads: the copy, the story the app carries (for the tree's shape and the letters on its branches), and
 * whether Brightly is on (its ground and ink). It reads no location, writes nothing and reaches no network.
 */
class LinesTreeWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { hook(); draw(c, m, ids) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) { draw(c, m, intArrayOf(id)) }

    companion object {
        const val MAX_PX = 400   // as the glass's still: a bitmap crosses to the launcher in one call of a megabyte at most
        private val main = Handler(Looper.getMainLooper())

        /** Once in the app's life: from here on a change to the copy draws the widgets again. */
        @JvmStatic fun hook() { if (LinesWidgetBook.onChanged == null) LinesWidgetBook.onChanged = { refresh(it) } }

        /** Draw every Tree widget again. From any thread. */
        @JvmStatic fun refresh(c: Context) {
            val app = c.applicationContext
            main.post {
                val m = AppWidgetManager.getInstance(app) ?: return@post
                val ids = try { m.getAppWidgetIds(ComponentName(app, LinesTreeWidget::class.java)) } catch (e: RuntimeException) { return@post }
                if (ids.isNotEmpty()) draw(app, m, ids)
            }
        }

        /** The picture's sides in pixels for a widget of these least sizes: never under one cell, never more than the
         *  launcher can be handed. */
        internal fun sides(minWdp: Int, minHdp: Int, dens: Float): Pair<Int, Int> {
            val w = max(40, minWdp) * dens; val h = max(40, minHdp) * dens
            val k = min(1f, MAX_PX / max(w, h))
            return max(1, (w * k).toInt()) to max(1, (h * k).toInt())
        }

        /** The tree in the look's ink, w by h pixels, clear around it; null while covered (no copy) or with no story. */
        fun bitmap(copy: WidgetLines?, story: LinesStory?, w: Int, h: Int, ink: Int): Bitmap? {
            val s = story ?: return null
            val pict = LinesWidgetTree.draw(copy, s.tree, s.tags, w.toDouble(), h.toDouble(), PictCanvas.rgba(ink)) ?: return null
            return PictCanvas.bitmap(pict)
        }

        private fun draw(c: Context, m: AppWidgetManager, ids: IntArray) {
            val book = Book.of(c); val dens = c.resources.displayMetrics.density
            val copy = LinesWidgetBook.copy(book); val story = LinesBook.story(c)
            val bright = Look.read(book) == Mode.BRIGHTLY
            val palette = Palette(brightly = if (bright) 1.0 else 0.0)
            for (id in ids) {
                try {
                    val o = m.getAppWidgetOptions(id)
                    val (w, h) = sides(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110), dens)
                    val tree = bitmap(copy, story, w, h, palette.cur)
                    val rv = RemoteViews(c.packageName, R.layout.lines_widget)
                    rv.setInt(R.id.lines_ground, "setBackgroundResource", if (bright) R.drawable.lines_widget_bright else R.drawable.lines_widget_dark)
                    if (tree != null) rv.setImageViewBitmap(R.id.lines_tree, tree) else rv.setImageViewBitmap(R.id.lines_tree, null)
                    rv.setContentDescription(R.id.lines_tree, c.getString(if (tree != null) R.string.lines_tree_label else R.string.declaration_covered))
                    // with a tree the tap opens Lines; covered, it opens Glass as the icon does
                    // (the Glass already up takes the tap, in its onNewIntent; a second one is never stacked on it)
                    val open = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (tree != null) {
                        open.action = Intent.ACTION_VIEW; open.data = Uri.parse(LinesWidgetTree.url)
                        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    } else open.setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    rv.setOnClickPendingIntent(R.id.lines_ground, PendingIntent.getActivity(c, if (tree != null) 2 else 1, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                    m.updateAppWidget(id, rv)
                } catch (e: RuntimeException) { Log.w("Glass", "tree widget: no picture", e) }
            }
        }
    }
}
