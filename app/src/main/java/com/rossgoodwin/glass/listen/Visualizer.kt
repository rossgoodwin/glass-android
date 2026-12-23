package com.rossgoodwin.glass.listen

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.util.LongSparseArray
import android.util.SparseArray
import com.rossgoodwin.glass.core.listen.Hyper
import com.rossgoodwin.glass.core.tuning.Tuning
import com.rossgoodwin.glass.core.listen.Q4
import com.rossgoodwin.glass.core.listen.Sound
import com.rossgoodwin.glass.sky.Extra
import com.rossgoodwin.glass.sky.Stage
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The visualizer: the hypercube drawing itself over the glass to what the microphone hears. core's Hyper has the pen
 * (when it shows, how fast it draws, where each corner stands); this file puts it on the canvas.
 *
 *   behind     all of it lies behind the spheres: it is drawn before the sphere and the instruments, on a layer of its
 *              own, and where it passes behind a sphere's glass it shows through dimmer, more so toward the rim, where
 *              a glass ball is thickest to look through (veil).
 *   edges      near, solid and heavier; further, thinner and dashed, the gaps opening with distance until the dashes
 *              are dots. Each swells with its direction's band. The one being drawn (or taken back) is in the accent
 *              with an open arrowhead at the pen's tip, narrower as the pen gathers speed; going back it is turned
 *              round, pointing at the corner it grew from.
 *   corners    a dot where the pen has reached: filled toward the eye, hollow further off, in the accent just after.
 *   labels     a corner's four bits type themselves out when the pen first reaches it, hold a few seconds and fade; a
 *              touch brings them back with every other label on the glass.
 *
 * The firewall: this file, Ear.kt, Listen.kt and core's listen package are the sound's side of the glass. All they
 * know of the glass comes through a Stage: where the windows stand, how the phone is held, the screen, and the rune's
 * dance. Nothing here names the sky, the zodiac, the houses, the compass card, the clock, the instruments or their
 * readings, and nothing here changes how any of them is drawn. Nothing heard moves a body, its size or an
 * instrument's reading. FirewallTest stops the build otherwise. Even the colours are handed in as plain numbers.
 */
class Visualizer(ear: Sound) : Extra {
    companion object {
        const val VEIL_IN = 0.45      // how much a sphere's glass takes from a line behind its middle
        const val VEIL_RIM = 0.72     // and behind its rim
        const val TYPE_MS = 110L      // a label's letters, one each
        const val LAB_HOLD = 4200L; const val LAB_OUT = 1800L
        const val FLASH_MS = 700L     // a corner just reached shows in the accent this long
        /** A phone's glass unit is under half a CSS pixel, so its lines go a little heavier: 1.5 (the tuning panel's). */
        val WEIGHT: Double get() = Tuning.now["listen.weight"]
        /** The pen's arrowhead on a phone, glass units: 15 (the tuning panel's). */
        val ARROW: Double get() = Tuning.now["listen.arrow"]
        /** How much of the spheres' dimming is drawn: 1 (the tuning panel's). */
        val VEIL: Double get() = Tuning.now["listen.veil"]
    }

    @JvmField val hyper = Hyper(ear)
    /** The glass's ink, its accent, the strength its letters take and its typeface: plain values the glass's side
     *  hands over when it sets this up, and again when its look changes. */
    @JvmField var ink: Int = Color.rgb(217, 205, 184)
    @JvmField var accent: Int = Color.rgb(0xD9, 0xA0, 0x66)
    @JvmField var textA: Float = 0.72f
    @JvmField var mono: Typeface = Typeface.MONOSPACE
    private var have8 = false

    // ---------------------------------------------------------------- Extra
    override fun shown(on: Boolean) { if (!on) hyper.away() }
    override fun moving(now: Long): Boolean = hyper.moving()
    override fun every(now: Long): Long = hyper.every()
    override fun sensed(lin: FloatArray?, gyro: DoubleArray?) {
        hyper.sensed(if (gyro != null && gyro.isNotEmpty()) Math.toRadians(gyro[0]) else null,   // about the screen's own axis
            if (lin != null && lin.size > 2) lin[2].toDouble() else null)                         // toward or away from the user
    }
    override fun close() {}

    private fun col(c: Int, a: Double) = Color.argb((max(0.0, min(1.0, a)) * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    private val st by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }
    private val fl by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }
    private val word by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }
    private val out by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) } }

    override fun draw(c: Canvas, stage: Stage, now: Long, phone: Boolean, over: Boolean) {
        if (over) return
        val h = hyper
        h.step(now, stage.calm(), stage.refresh())
        // the one thing sound moves outside its own layer: the rune's dance
        stage.rune(h.runeTrace(), h.runeSwell(), h.runeHeavy())
        if (h.a <= 0.003) return
        val wins = stage.windows(); val DR = stage.sphereR()
        have8 = wins == 8
        h.place(stage.leanX(), stage.leanY(), stage.leanMax(), stage.heading(), DR)
        // On a layer of its own, so the spheres' glass can take from the hypercube alone, never from the ground under it.
        c.saveLayer(-20f, -20f, 1020f, 1020f, null)
        edgesDraw(c, phone)
        for (v in 0 until Q4.N) dot(c, v, now, phone)
        labels(c, stage, now, phone)
        veil(c, 500.0, 500.0, DR)
        for (i in 0 until wins) veil(c, stage.windowX(i), stage.windowY(i), Stage.WINDOW_R)
        c.restore()
    }

    /** A sphere's glass in front of the hypercube: what lies behind it shows through dimmer, most of all at the rim. */
    private fun veil(c: Canvas, x: Double, y: Double, r: Double) {
        // one gradient to a sphere, kept: nine made again at every frame give the collector work, and its pauses show
        // as a hitch in a line that moves this fast
        val veil = VEIL
        if (veil != veiled) { veils.clear(); veiled = veil }   // the panel moved it: the kept gradients are the old ones
        val key = ((x * 4).toLong() shl 40) xor ((y * 4).toLong() shl 20) xor (r * 4).toLong()
        var g = veils.get(key)
        if (g == null) {
            val k = { v: Double -> Color.argb((Hyper.clamp(v * veil, 0.0, 1.0) * 255).toInt(), 0, 0, 0) }
            g = RadialGradient(x.toFloat(), y.toFloat(), r.toFloat(), intArrayOf(k(VEIL_IN), k(VEIL_IN + 0.06), k(VEIL_RIM)),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
            if (veils.size() > 64) veils.clear()
            veils.put(key, g)
        }
        out.shader = g
        c.drawCircle(x.toFloat(), y.toFloat(), r.toFloat(), out)
        out.shader = null
    }
    private val veils by lazy { LongSparseArray<RadialGradient>() }
    private var veiled = 1.0

    /** A dash pattern, to a quarter of a glass unit (far under a pixel), kept for the same reason as the veils. */
    private fun dashed(dash: Double, gap: Double): DashPathEffect {
        val d = max(1, (dash * 4).roundToInt()); val g = max(1, (gap * 4).roundToInt())
        val key = (d shl 12) or g
        var e = dashes.get(key)
        if (e == null) { e = DashPathEffect(floatArrayOf(d / 4f, g / 4f), 0f); if (dashes.size() > 4096) dashes.clear(); dashes.put(key, e) }
        return e
    }
    private val dashes by lazy { SparseArray<DashPathEffect>() }

    private fun edgesDraw(c: Canvas, phone: Boolean) {
        val h = hyper; val a = h.a; val X = h.X; val Y = h.Y; val D = h.D
        val f = if (phone) WEIGHT else 1.0
        val trim = if (phone) 7.0 else 5.0   // an edge stops just short of its corner's dot
        val arrow = if (phone) ARROW else 9.0
        for (i in h.edges.indices) {
            val s = h.share(i); if (s <= 0.0) continue
            val u = h.edges[i][0]; val w = h.edges[i][1]; val bit = h.edges[i][2]
            val dx = X[w] - X[u]; val dy = Y[w] - Y[u]; val len = hypot(dx, dy)
            if (len <= 2 * trim + 1) continue
            val ux = dx / len; val uy = dy / len
            val ax = X[u] + ux * trim; val ay = Y[u] + uy * trim
            val run = (len - 2 * trim) * s
            val bx = ax + ux * run; val by = ay + uy * run
            val d = (D[u] + D[w]) / 2; val near = max(0.0, d); val far = max(0.0, -d)
            val band = h.lv[bit]
            val pen = s < 1.0 && h.phase == 0
            val back = h.phase == 2 && i == h.e - 1   // the one edge going back now
            st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE
            st.strokeWidth = (f * (1.1 + 0.9 * near - 0.35 * far) * (1 + 0.5 * band)).toFloat()
            val al = a * Hyper.clamp(0.5 + 0.3 * near - 0.18 * far + 0.2 * band, 0.0, 1.0)
            st.color = if (pen || back) col(accent, a * (0.75 + 0.25 * near)) else col(ink, al)
            // further off: gaps open in the line, and past half way back the dashes shorten to dots
            val gap = 9.0 * Hyper.ease(far / 0.5)
            if (gap > 0.4) {
                val dash = 6.0 - 4.5 * Hyper.ease((far - 0.5) / 0.4)
                st.pathEffect = dashed(dash * f, gap * f)
                st.strokeCap = if (dash < 3.0) Paint.Cap.ROUND else Paint.Cap.BUTT
            } else st.strokeCap = Paint.Cap.ROUND
            c.drawLine(ax.toFloat(), ay.toFloat(), bx.toFloat(), by.toFloat(), st)
            if ((pen || back) && s > 0.02) {
                // the open chevron at the pen's tip, pointing the way it travels (narrower as it gathers speed); going
                // back, turned round, its point at the receding end, toward the corner it came from
                val hh = arrow * min(1.0, run / 12.0 + 0.3)
                val ang = if (pen) h.head else Hyper.HEAD; val ca = cos(ang); val sa = sin(ang); val sg = if (pen) -1.0 else 1.0
                st.pathEffect = null; st.strokeCap = Paint.Cap.ROUND; st.strokeWidth = (f * 1.5).toFloat()
                st.color = col(accent, a)
                c.drawLine(bx.toFloat(), by.toFloat(), (bx + sg * hh * (ux * ca - uy * sa)).toFloat(), (by + sg * hh * (uy * ca + ux * sa)).toFloat(), st)
                c.drawLine(bx.toFloat(), by.toFloat(), (bx + sg * hh * (ux * ca + uy * sa)).toFloat(), (by + sg * hh * (uy * ca - ux * sa)).toFloat(), st)
            }
        }
        st.pathEffect = null
    }

    /** A corner the pen has reached: filled toward the eye, hollow further off, in the accent just after it's reached. */
    private fun dot(c: Canvas, v: Int, now: Long, phone: Boolean) {
        val h = hyper
        val t = h.lit[v]; if (t == 0L) return
        val age = now - t
        val r = ((if (phone) 4.6 else 3.2) * (1 + 0.5 * h.kick)).toFloat()
        val paint = col(if (age < FLASH_MS) accent else ink, h.a * (if (age < FLASH_MS) 1.0 else 0.8))
        if (h.D[v] >= -0.15) {
            fl.reset(); fl.isAntiAlias = true; fl.color = paint
            c.drawCircle(h.X[v].toFloat(), h.Y[v].toFloat(), r, fl)
        } else {
            st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE; st.strokeWidth = if (phone) 1.5f else 1f
            st.color = paint
            c.drawCircle(h.X[v].toFloat(), h.Y[v].toFloat(), r, st)
        }
    }

    /**
     * The four bits by each corner the pen has reached, typed a letter at a time. Outside an instrument's window, past
     * its own name where that sits below it; outward from an inner corner. Set from the left of where the whole label
     * will sit, so the letters already typed never shift.
     */
    private fun labels(c: Canvas, stage: Stage, now: Long, phone: Boolean) {
        val h = hyper
        val touch = stage.labelsUp(now)
        word.reset(); word.isAntiAlias = true; word.typeface = mono
        word.textSize = if (phone) 21f else 11f; word.letterSpacing = if (phone) 0.06f else 0.12f
        word.textAlign = Paint.Align.LEFT
        val fm = word.fontMetrics; val mid = (fm.ascent + fm.descent) / 2
        val full = word.measureText("0000")
        for (v in 0 until Q4.N) {
            val t = h.lit[v]; if (t == 0L) continue
            val age = now - t
            val typed = 4 * TYPE_MS
            val own = if (age < typed + LAB_HOLD) 1.0 else Hyper.ease(1 - (age - typed - LAB_HOLD).toDouble() / LAB_OUT)
            val la = max(own, touch.toDouble()) * h.a; if (la < 0.003) continue
            val n = Hyper.clamp(floor(age.toDouble() / TYPE_MS), 0.0, 4.0).toInt()
            val text = Q4.label(v).substring(0, n) + (if (n < 4) "_" else "")
            // where it sits: along the line from the glass's middle through the corner
            val rx = h.X[v] - 500; val ry = h.Y[v] - 500; val rl = max(1.0, hypot(rx, ry))
            val away = if (Q4.outer[v] && have8) {
                val below = Q4.slot[v] == 3 || Q4.slot[v] == 4   // the two at the foot: past the window's own name
                if (below) Stage.WINDOW_R + 22 + (if (phone) 34 else 22) else Stage.WINDOW_R + (if (phone) 26 else 16)
            } else (if (phone) 26.0 else 16.0)
            val lx = h.X[v] + rx / rl * away; val ly = h.Y[v] + ry / rl * away
            if (h.D[v] >= -0.15) word.style = Paint.Style.FILL
            else { word.style = Paint.Style.STROKE; word.strokeWidth = if (phone) 1.4f else 0.7f }   // further off: an outline
            word.color = col(ink, textA * la)
            c.drawText(text, (lx - full / 2).toFloat(), (ly - mid).toFloat(), word)
        }
        word.style = Paint.Style.FILL
    }
}
