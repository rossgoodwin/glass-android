package com.rossgoodwin.glass.fares

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.fares.PassClock
import com.rossgoodwin.glass.core.fares.PassLine
import com.rossgoodwin.glass.sky.Picture
import com.rossgoodwin.glass.sky.Scene
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/*
 * The pass's clock in the middle of the sphere, the app's half (core's PassLine holds where it stands): drawn over the
 * glass after the glass's own picture, in the glass's 1000-unit square, so nothing in sky/ knows of it. Hours of use
 * count down ("P-05:42"); a week, a month or a year counts up ("P+3d 04:15") with its end one tap away; forever is the
 * rune underlined, with nothing to tap.
 *
 * It reads the glass's scene for three things only: where the clock's place under the rune is (Clock's own figures),
 * how far a touch has the names up, and the rune's stroke for the supporter's mark. It changes nothing there.
 *
 * The glass owns one (`PassClockDrawer(view, scene)`), calls `draw` at the end of its own draw and `tap` before it
 * takes a tap for the rune. PassClockHost hands it what the store holds and speaks for it to TalkBack.
 */
class PassClockDrawer(private val view: View, private val scene: Scene) {
    val line = PassLine()

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val again = Runnable { view.invalidate() }
    /** Moves when the view is laid out or what it shows changes, so PassClockHost's element follows the count. */
    private var laid by mutableStateOf(0)

    init { view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> laid++ } }

    /** What the user holds (Store.passClock), and the end in words for a pass on the calendar ("UNTIL DEC 18, 2027"). */
    fun set(clock: PassClock, endText: String?) {
        if (line.clock == clock && line.endText == endText) return
        line.clock = clock; line.endText = endText
        laid++; view.invalidate()
    }

    private fun dens() = view.resources.displayMetrics.density
    private fun phone() = Picture.phone(view.width, view.height, dens())

    /** The line laid against the glass's clock as it stands now. */
    private fun lay(phone: Boolean) {
        val c = scene.clock; val r = c.reserve()
        line.lay(PassLine.Places(c.takeoff != null, c.y, c.ey, c.cf, c.lf, r[0], r[2]), if (phone) 30.0 else 19.0)
    }

    /** The row the glass's clock keeps clear for the count (Clock.under), in the glass's units: PassLine's own figure,
     *  0 with nothing to count or with no flight up, where the count stands in the clock's own first row. */
    fun under(): Double {
        if (view.width == 0 || view.height == 0) return 0.0
        lay(phone())
        return line.under
    }

    /** At the end of the glass's draw. `apple`: the apple stands in the rune's place, so the supporter's mark goes under it. */
    fun draw(c: Canvas, now: Long, apple: Boolean = false) {
        val w = view.width; val h = view.height
        if (w == 0 || h == 0 || line.clock == PassClock.None) return
        val phone = phone(); lay(phone)
        val s = min(w, h) / 1000f
        c.save(); c.translate((w - 1000 * s) / 2, (h - 1000 * s) / 2); c.scale(s, s)
        try {
            mark(c, apple)
            count(c, phone, now)
        } finally { c.restore() }
        if (line.moving(now)) view.postInvalidateOnAnimation()
    }

    /** The count, or the end crossing over it after a tap. */
    private fun count(c: Canvas, phone: Boolean, now: Long) {
        val figures = line.figures ?: return
        val a = line.alpha(scene.labelAlpha(now).toDouble()); val k = line.endMix(now)
        text.typeface = Picture.mono; text.textSize = line.size.toFloat(); text.letterSpacing = if (phone) 0.06f else 0.12f
        val x = (500 - text.letterSpacing * text.textSize / 2)   // the spacing after the last letter is no part of the middle
        fun put(t: String, a: Double) {
            if (a < 0.003) return
            text.color = Picture.col(Picture.CUR, (Picture.TEXT_A * a).toFloat())
            c.drawText(t, x, line.y.toFloat(), text)
        }
        val end = line.endText
        if (k > 0 && end != null) { put(figures, a * (1 - k)); put(end, a * k) } else put(figures, a)
    }

    /** The supporter's mark under the rune (or the apple, while it stands in the rune's place). */
    private fun mark(c: Canvas, apple: Boolean) {
        val you = scene.you.you
        if (you == null && !apple) return
        val m = line.mark(you?.sw ?: 1.2) ?: return
        stroke.strokeWidth = m.weight.toFloat(); stroke.color = Picture.col(Picture.CUR, Picture.LINE_A.toFloat())
        c.drawLine(m.x0.toFloat(), m.y.toFloat(), m.x1.toFloat(), m.y.toFloat(), stroke)
    }

    /**
     * Where the count stands in the view, in pixels [left, top, right, bottom], grown downward to a finger's size (its
     * top stays where it is, so the rune above keeps its own taps). Null with nothing to count.
     */
    fun frame(): IntArray? {
        val w = view.width; val h = view.height
        if (laid < 0 || w == 0 || h == 0) return null
        lay(phone())
        val b = line.box() ?: return null
        val s = min(w, h) / 1000f; val ox = (w - 1000 * s) / 2; val oy = (h - 1000 * s) / 2
        val top = oy + b[1].toFloat() * s
        val bottom = max(oy + b[3].toFloat() * s, top + FINGER_DP * dens())
        return intArrayOf((ox + b[0].toFloat() * s).toInt(), top.toInt(), ceil(ox + b[2].toFloat() * s).toInt(), ceil(bottom).toInt())
    }

    /**
     * A tap at (x, y) in the view. On the count: the names come up, as for a tap anywhere on the sky, and a pass's end
     * shows in the count's place for a while. True if the tap was the count's, so the glass takes it for nothing else.
     */
    fun tap(x: Float, y: Float, now: Long): Boolean {
        val f = frame() ?: return false
        if (x < f[0] || x > f[2] || y < f[1] || y > f[3]) return false
        flip(now)
        return true
    }

    /** The end shown in the count's place, if there is one (TalkBack's action, and a tap). */
    fun flip(now: Long): Boolean {
        scene.touched(now)
        val shown = line.flip(now)
        if (shown) { view.removeCallbacks(again); view.postDelayed(again, PassLine.SHOW_MS - PassLine.FADE_MS) }
        view.invalidate()
        return shown
    }

    companion object {
        const val FINGER_DP = 48f
    }
}

/** The pass's clock in words, for TalkBack and for the end the glass letters. */
object PassWords {
    private fun wide() = MeasureFormat.getInstance(Locale.getDefault(), MeasureFormat.FormatWidth.WIDE)

    /** Hours and minutes in words, the last minute rounded up as the glass's figures are: "5 hours, 42 minutes". */
    fun span(seconds: Double): String {
        val m = ceil(max(0.0, seconds) / 60).toLong()
        return if (m < 60) wide().formatMeasures(Measure(m, MeasureUnit.MINUTE))
        else wide().formatMeasures(Measure(m / 60, MeasureUnit.HOUR), Measure(m % 60, MeasureUnit.MINUTE))
    }

    /** A pass's running time in words: days and hours from the second day, hours and minutes before. */
    fun run(ms: Long): String {
        val m = max(0L, ms) / 60_000
        return if (m >= 1440) wide().formatMeasures(Measure(m / 1440, MeasureUnit.DAY), Measure(m % 1440 / 60, MeasureUnit.HOUR))
        else wide().formatMeasures(Measure(m / 60, MeasureUnit.HOUR), Measure(m % 60, MeasureUnit.MINUTE))
    }

    fun day(ms: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

    /** The end as the glass letters it, in capitals as its names are. */
    fun until(c: Context, ms: Long): String = c.getString(R.string.pass_until, day(ms)).uppercase()
}

/**
 * Hands the glass's drawer what the store holds, and speaks for the count to TalkBack, which can't see the glass's
 * drawing: an element over the count with its reading, and for a pass on the calendar an action that shows its end.
 * Lay it over the glass, the same size as the glass.
 */
@Composable
fun PassClockHost(store: Store, drawer: PassClockDrawer) {
    val context = LocalContext.current
    val clock = store.passClock
    val end = clock.until?.let { PassWords.until(context, it) }
    LaunchedEffect(clock, end) { drawer.set(clock, end) }
    if (clock !is PassClock.Down && clock !is PassClock.Up) return
    val f = drawer.frame() ?: return
    val d = LocalDensity.current
    val label = stringResource(R.string.pass_voice)
    val value = when (clock) {
        is PassClock.Down -> stringResource(R.string.pass_voice_down, PassWords.span(clock.left))
        is PassClock.Up -> stringResource(R.string.pass_voice_up, PassWords.run(System.currentTimeMillis() - clock.since), PassWords.day(clock.until))
        else -> ""
    }
    val hint = stringResource(R.string.pass_voice_hint)
    Box(
        Modifier
            .offset { IntOffset(f[0], f[1]) }
            .size(with(d) { (f[2] - f[0]).toDp() }, with(d) { (f[3] - f[1]).toDp() })
            .semantics {
                contentDescription = label; stateDescription = value
                if (clock is PassClock.Up) onClick(hint) { drawer.flip(System.currentTimeMillis()); true }
            }
    )
}
