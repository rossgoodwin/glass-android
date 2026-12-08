package com.rossgoodwin.glass.sky

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * The instruments round the sphere, drawn from given readings (Readings), with their age. Step 4a of
 * side by side with the page's ui.js; the names are the page's:
 *   GAUGES             the eight, clockwise from upper right, each with its kind
 *   haveGauge          only what has a reading is drawn; past AGE_GONE it leaves
 *   lay (buildWS)      what is left spreads round the ring: the j-th of n at (j + 0.5) / n of a turn, 400 out (410 under 3)
 *   refit (wsRefit)    a gain, or a loss by ageing out, fades the instruments out over five seconds, places them again
 *                      and fades them back in; a source that only stopped answering holds its last reading
 *   apply (updateWS)   setNeedle, setArc, setCap, the wind's arrow and the sea's line, with each figure (.val, fadeText)
 *   ageDraw            from AGE_DOT the drawing breaks into dots under a screen of round holes fixed to its window,
 *                      shrinking until AGE_GONE (ageDefs); the figure dims instead; a reading with no time counts as fresh
 *   miniDraw           Wind, Cloud and Kp are small spheres on the small ball's lean (sphLines, SKM), behind their windows
 *                      (skWindow); Pressure, Air, Sea, News tone and Chatter keep their own drawings
 * The figures and names (.val, .lab) come and go with the labels, as every label on the glass does.
 *
 * What moves, and how, follows styles.css: a needle, an arc and the wind's arrow over nine seconds
 * (cubic-bezier(.45, 0, .25, 1)), the sea's line over nine (waveTo's cubic in and out) and its dot over nine (ease), a
 * small sphere's ring easing as capStep does, an instrument's first reading lifting it from 0.35 to full over eight
 * (.gz), the holes over six (.gad), a figure crossing to a new one over FADE_MS. All slow, so the glass draws them at ten
 * frames a second (NativeGlass), never a vsync. A finger moves none of it (voice ruling FC 44).
 *
 * One difference from the page, on purpose: when the ring is placed again (refit) the page fades its whole panel, sphere
 * and all, since it builds the glass again from nothing; here only the instruments fade, so the sphere never blinks for
 * an instrument's sake. Nothing jumps either way.
 *
 * A second difference, on the wallpaper only (whole; the author, 2026-11-28): all eight places always stand, so the ring
 * never gets placed again and the hypercube's outer corners always have their eight spheres. A place with no reading, or
 * one whose reading has aged past AGE_GONE, stands empty: its window's rim alone, dashed, at the strength an instrument
 * has before its first reading (0.35), with its name. A reading draws it whole again, crossing over PANEL_MS. The page
 * still lets such an instrument leave and the rest spread out.
 */
class Instruments {
    enum class Kind { NEEDLE, WIND, ARC, WAVE, CAP }
    class G(@JvmField val id: String, @JvmField val lab: String, @JvmField val kind: Kind, @JvmField val soft: Boolean = false)

    companion object {
        @JvmField val GAUGES = listOf(G("baro", "Pressure", Kind.NEEDLE), G("wind", "Wind", Kind.WIND), G("temp", "Air", Kind.ARC), G("tide", "Sea", Kind.WAVE),
            G("kp", "Kp", Kind.CAP), G("tone", "News tone", Kind.NEEDLE, true), G("hush", "Chatter", Kind.ARC, true), G("cloud", "Cloud", Kind.CAP))
        @JvmField val GAUGE_SRC = mapOf("baro" to "wx", "wind" to "wx", "temp" to "wx", "cloud" to "wx", "tide" to "gnd", "kp" to "spc", "tone" to "tone", "hush" to "hush")
        const val AGE_DOT = 30 * 60000L
        const val AGE_GONE = 120 * 60000L
        const val AGE_CELL = 3.2
        const val AGE_FILL = 6000L       // .gad: the holes ease over six seconds
        const val R = 58.0               // each instrument's radius, and MINI_R
        const val MOVE_MS = 9000L        // .nd, .fillarc, .wvd, waveTo
        const val LIVE_MS = 8000L        // .gz: 0.35 until a reading, then full
        const val PANEL_MS = 5000L       // #ws-panel's fade
        const val SWAP_MS = 5200L        // wsRefit: the new ring goes in this long after the fade out begins
        const val FADE_MS = 1800L        // fadeText
        const val CAP_TAU = 2600.0       // capStep: 1 - exp(-dt / 2.6)
        /** SKM: a small sphere's lines, a floor and two ribs, ten degrees a step. */
        @JvmField val SKM = listOf(Picture.Line(false, 1.0, true, false, Picture.skRing(0.0, 10.0)),
            Picture.Line(false, 1.0, false, true, Picture.skRib(0.0, 10.0)), Picture.Line(false, 1.0, false, true, Picture.skRib(90.0, 10.0)))

        /** A CSS cubic-bezier timing function at t. */
        fun bez(x1: Double, y1: Double, x2: Double, y2: Double, t: Double): Double {
            if (t <= 0) return 0.0; if (t >= 1) return 1.0
            fun cub(a: Double, b: Double, s: Double) = 3 * a * s * (1 - s) * (1 - s) + 3 * b * s * s * (1 - s) + s * s * s
            var lo = 0.0; var hi = 1.0; var s = t
            repeat(32) { if (cub(x1, x2, s) < t) lo = s else hi = s; s = (lo + hi) / 2 }
            return cub(y1, y2, s)
        }
        fun swing(t: Double) = bez(0.45, 0.0, 0.25, 1.0, t)         // .nd and .fillarc
        fun easeCss(t: Double) = bez(0.25, 0.1, 0.25, 1.0, t)        // CSS's ease
        fun inOut(t: Double) = bez(0.42, 0.0, 0.58, 1.0, t)           // CSS's ease-in-out (fadeText)
        fun cubicInOut(x: Double) = if (x < 0.5) 4 * x * x * x else 1 - Math.pow(-2 * x + 2, 3.0) / 2   // waveTo's

        /** Number.prototype.toFixed(1). */
        fun fixed1(x: Double): String {
            val s = BigDecimal(x).setScale(1, RoundingMode.HALF_UP).toPlainString()
            return if (x < 0 && !s.startsWith("-")) "-$s" else s
        }
        /** A number as JavaScript prints it, for the whole figures the readings carry. */
        fun js(x: Double): String = if (x == floor(x) && abs(x) < 1e15) x.toLong().toString() else x.toString()
        fun jsRound(x: Double) = floor(x + 0.5)                       // Math.round
    }

    /** A value easing from where it is to a new one over ms, by curve (a CSS transition). */
    class Tween(v: Double, private val ms: Long, private val curve: (Double) -> Double) {
        var from = v; var to = v; var t0 = 0L
        fun at(now: Long): Double = if (ms <= 0 || now - t0 >= ms) to else from + (to - from) * curve((now - t0).toDouble() / ms)
        fun go(v: Double, now: Long, snap: Boolean) { if (snap) { from = v; to = v; t0 = 0L } else if (v != to) { from = at(now); to = v; t0 = now } }
        fun moving(now: Long) = from != to && now - t0 < ms
    }

    /** One instrument on the glass: its place and everything the page keeps on its elements. */
    class St(@JvmField val g: G) {
        @JvmField var x = 0.0; @JvmField var y = 0.0
        @JvmField var live = false
        @JvmField val liveA = Tween(0.35, LIVE_MS) { easeCss(it) }
        @JvmField val v = Tween(0.0, MOVE_MS) { swing(it) }           // a needle's degrees, an arc's share, the wind's degrees
        @JvmField var cap: Double? = null; @JvmField var capTo: Double? = null; var capFrom = 0.0; var capAt = 0L
        @JvmField var wave: Array<DoubleArray>? = null; var waveFrom: Array<DoubleArray>? = null; var waveAt = 0L
        @JvmField val dx = Tween(0.0, MOVE_MS) { easeCss(it) }; @JvmField val dy = Tween(0.0, MOVE_MS) { easeCss(it) }
        @JvmField var text = ""; var was = ""; var textAt = 0L
        @JvmField var lab = g.lab; var labWas = ""; var labAt = 0L
        @JvmField var k = 0.0                                     // gaugeOld: 0 solid, 1 all dots
        @JvmField val dotR = Tween(AGE_CELL / 2 * 1.5, AGE_FILL) { easeCss(it) }
        @JvmField var mask = false; var maskOff = 0L
        @JvmField var ring: List<DoubleArray>? = null             // a small sphere's ring as last drawn (for the test)
        var fresh = true                                          // just built: everything takes its first figures at once
        @JvmField val have = Tween(0.0, PANEL_MS) { easeCss(it) }  // whole: 1 with a reading to draw, 0 standing empty

        fun capNow(now: Long): Double? {
            val to = capTo ?: return cap; val c0 = cap ?: return null
            if (capAt == 0L) return c0
            val c = to + (capFrom - to) * exp(-(now - capAt) / CAP_TAU)
            return if (abs(to - c) <= 0.02) to else c
        }
        fun waveNow(now: Long): Array<DoubleArray>? {
            val to = wave ?: return null; val fr = waveFrom ?: return to
            val t = (now - waveAt).toDouble() / MOVE_MS; if (t >= 1) return to
            val e = cubicInOut(max(0.0, t)); return Array(to.size) { doubleArrayOf(to[it][0], fr[it][1] + (to[it][1] - fr[it][1]) * e) }
        }
    }

    @JvmField var calm = false                // reduced motion: no easing where styles.css takes it away
    @JvmField var whole = false               // the wallpaper: all eight places always stand (see the note above)
    private var r: Readings? = null
    @JvmField var live: List<St> = emptyList()
    private var sig: List<String>? = null
    private var wa: Double? = null           // WS.wa: the wind's angle, carried round the short way
    private var outAt = 0L                   // a refit's fade out began here
    private var swapped = false
    private var ageMin = Long.MIN_VALUE

    // ---------------------------------------------------------------- age (gaugeAge, gaugeOld, haveGauge)
    fun gaugeAge(id: String, now: Long): Long { val src = GAUGE_SRC[id] ?: return 0L; val t = r?.got?.get(src) ?: return 0L; return now - t }
    fun gaugeOld(id: String, now: Long) = max(0.0, min(1.0, (gaugeAge(id, now) - AGE_DOT).toDouble() / (AGE_GONE - AGE_DOT)))
    fun haveGauge(id: String, now: Long): Boolean {
        val r = r ?: return false
        if (gaugeAge(id, now) > AGE_GONE) return false
        return when (id) {
            "tide" -> r.sea != null
            "kp" -> r.kp != null
            "tone" -> r.tone != null
            "hush" -> r.hush != null
            else -> r.wx != null
        }
    }
    private fun wsSig(now: Long) = if (whole) GAUGES.map { it.id } else GAUGES.filter { haveGauge(it.id, now) }.map { it.id }

    /** whole: which places have a reading to draw. One that lost its reading goes back to the strength it had before any. */
    private fun stand(now: Long) {
        if (!whole) return
        for (s in live) {
            val h = haveGauge(s.g.id, now)
            s.have.go(if (h) 1.0 else 0.0, now, s.fresh || calm)
            if (!h && s.live) { s.live = false; s.liveA.go(0.35, now, calm) }
        }
    }

    /** New readings (step 4b, and the test): place the ring again if need be, set every instrument, show their age. */
    fun read(readings: Readings, now: Long) { r = readings; if (whole && sig == null) fill(now); refit(now); apply(now); ageDraw(now); built() }
    /** whole: the eight places, before any reading has come. */
    private fun fill(now: Long) { val all = wsSig(now); sig = all; lay(all) }
    private fun built() { for (s in live) s.fresh = false }

    /** buildWS's ring: the j-th of n instruments at (j + 0.5) / n of a turn from the top, clockwise. */
    private fun lay(ids: List<String>) {
        val n = ids.size; val ring = if (n < 3) 410.0 else 400.0
        live = ids.mapIndexed { j, id ->
            val st = St(GAUGES.first { it.id == id }); val a = (j + 0.5) * 360 / n * RAD
            st.x = 500 + ring * sin(a); st.y = 500 - ring * cos(a); st
        }
    }

    /** wsRefit: placed again for a gain, or for an instrument whose reading has aged out (AGE_GONE). */
    private fun refit(now: Long) {
        val next = wsSig(now); val was = sig
        if (was == null) { sig = next; lay(next); return }        // nothing on the glass yet: at once
        if (next == was || outAt != 0L) return
        if (!was.all { it in next || gaugeAge(it, now) > AGE_GONE }) return
        if (calm) { sig = next; lay(next); apply(now); ageDraw(now); built(); return }
        outAt = now; swapped = false
    }

    /** The fade's turn: past SWAP_MS the ring goes in as it now stands, every instrument at its figures at once. */
    private fun swap(now: Long) {
        if (outAt == 0L || swapped || now < outAt + SWAP_MS) return
        swapped = true
        val next = wsSig(now); sig = next; lay(next); apply(now); ageDraw(now); built()
    }
    private fun panelA(now: Long): Double {
        if (outAt == 0L) return 1.0
        val inAt = outAt + SWAP_MS
        if (now < inAt) return 1 - easeCss(min(1.0, (now - outAt).toDouble() / PANEL_MS))
        if (now - inAt >= PANEL_MS) { outAt = 0L; return 1.0 }
        return easeCss((now - inAt).toDouble() / PANEL_MS)
    }

    private fun fadeText(st: St, t: String, now: Long) {
        if (st.text == t) return
        if (st.text.isEmpty() || st.fresh) { st.text = t; st.was = ""; return }
        st.was = st.text; st.text = t; st.textAt = now
    }
    private fun fadeLab(st: St, t: String, now: Long) {
        if (st.lab == t) return
        st.labWas = st.lab; st.lab = t; st.labAt = now   // the name was there from the start, so it always crosses
    }
    private fun lit(st: St, now: Long) { if (whole && !haveGauge(st.g.id, now)) return; if (!st.live) { st.live = true; st.liveA.go(1.0, now, st.fresh) } }

    /** updateWS's instruments: setNeedle, setArc, setCap, the wind's arrow and the sea, each with its figure. */
    private fun apply(now: Long) {
        val r = r ?: return
        fun gz(id: String) = live.firstOrNull { it.g.id == id }
        fun needle(id: String, frac: Double, text: String) { val s = gz(id) ?: return; lit(s, now); s.v.go(max(-1.0, min(1.0, frac)) * 120, now, s.fresh || calm); fadeText(s, text, now) }
        fun arc(id: String, frac: Double, text: String) { val s = gz(id) ?: return; lit(s, now); s.v.go(max(0.0, min(1.0, frac)), now, s.fresh || calm); fadeText(s, text, now) }
        fun cap(id: String, alt: Double, text: String) {
            val s = gz(id) ?: return; lit(s, now); val to = max(0.0, min(89.0, alt))
            if (s.cap == null) { s.cap = to; s.capTo = to; s.capAt = 0L } else if (to != s.capTo) { s.capFrom = s.capNow(now) ?: to; s.cap = s.capFrom; s.capTo = to; s.capAt = now }
            fadeText(s, text, now)
        }
        val w = r.wx
        if (w != null) {
            if (w.baro != null) needle("baro", (w.baro - 1013) / 30, js(w.baro) + when (w.trend) { "rising" -> " ↑"; "falling" -> " ↓"; else -> "" })
            val g = gz("wind")
            if (g != null && w.windDir != null && w.windKt != null) {
                lit(g, now); val a = wa; wa = if (a == null) w.windDir else a + Glass.diff(w.windDir, a)
                g.v.go(wa!!, now, g.fresh || calm); fadeText(g, js(w.windKt) + " kt", now)
            }
            if (w.tempC != null) arc("temp", (w.tempC + 10) / 50, js(jsRound(if (r.units == "f") w.tempC * 9 / 5 + 32 else w.tempC)) + "°")
            if (w.cloud != null) cap("cloud", asin(1 - max(0.0, min(1.0, w.cloud / 100))) / RAD, js(w.cloud) + "%")
        }
        r.kp?.let { cap("kp", 66.5 - 2.05 * it, fixed1(it)) }
        r.tone?.let { needle("tone", it / 3, (if (it > 0) "+" else "") + fixed1(it)) }
        r.hush?.let { arc("hush", it / 80, js(jsRound(it)) + "/s") }
        val tg = gz("tide"); val sea = r.sea
        if (tg != null && sea != null) {
            val i0 = max(0, sea.i - 12); val seg = sea.sl.subList(min(i0, sea.sl.size), min(i0 + 25, sea.sl.size)).filterNotNull()
            if (seg.size > 4) {
                val lo = seg.minOrNull()!!; val hi = seg.maxOrNull()!!; val sp = if (hi - lo != 0.0) hi - lo else 1.0
                fun X(k: Int) = -46 + k.toDouble() / (seg.size - 1) * 92
                fun Y(v: Double) = 22 - (v - lo) / sp * 44
                val pts = Array(seg.size) { doubleArrayOf(X(it), Y(seg[it])) }
                val was = tg.waveNow(now)                       // waveTo: from its last shape into the new one
                if (was == null || was.size != pts.size || tg.fresh) { tg.wave = pts; tg.waveFrom = null } else { tg.waveFrom = was; tg.wave = pts; tg.waveAt = now }
                val ni = min(seg.size - 1, sea.i - i0)
                tg.dx.go(X(ni), now, tg.fresh || calm); tg.dy.go(Y(seg[ni]), now, tg.fresh || calm)
                lit(tg, now); fadeText(tg, "", now); fadeLab(tg, "Sea " + sea.state, now)
            }
        }
    }

    /** ageDraw: each instrument's age as holes in a screen over its drawing, and its figure dimmed by as much. */
    private fun ageDraw(now: Long) {
        ageMin = now / 60000
        for (s in live) {
            val k = gaugeOld(s.g.id, now); s.k = k
            s.dotR.go(AGE_CELL / 2 * (1.5 - 1.05 * k), now, s.fresh || calm || !s.mask && k == 0.0)
            if (k > 0) { s.mask = true; s.maskOff = 0L } else if (s.mask && s.maskOff == 0L) s.maskOff = now + AGE_FILL + 500
        }
        stand(now)
    }

    /** Before each draw: the minute's ageing and refit (updateWS runs each minute on the page), a refit's turn, a mask
     *  that has filled back in. */
    fun settle(now: Long) {
        if (r == null) return
        if (now / 60000 != ageMin) { refit(now); ageDraw(now) }
        swap(now)
        for (s in live) if (s.maskOff != 0L && now >= s.maskOff) { s.maskOff = 0L; if (s.k == 0.0) s.mask = false }
    }

    /** Anything still easing, for the glass's ten frames a second. */
    fun moving(now: Long): Boolean {
        if (outAt != 0L) return true
        for (s in live) {
            if (s.have.moving(now) || s.liveA.moving(now) || s.v.moving(now) || s.dx.moving(now) || s.dy.moving(now) || s.dotR.moving(now) || s.maskOff != 0L) return true
            if (s.capAt != 0L && s.capTo != null && s.capNow(now) != s.capTo) return true
            if (s.waveFrom != null && now - s.waveAt < MOVE_MS) return true
            if ((s.was.isNotEmpty() && now - s.textAt < FADE_MS) || (s.labWas.isNotEmpty() && now - s.labAt < FADE_MS)) return true
        }
        return false
    }

    // ---------------------------------------------------------------- drawing
    private val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fl = Paint(Paint.ANTI_ALIAS_FLAG)
    private val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val labP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val add = PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val dstIn = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val box = RectF(-R.toFloat(), -R.toFloat(), R.toFloat(), R.toFloat())
    private var holePath: Path? = null; private var holesR = -1.0

    private fun pen(c: Int, a: Double, w: Double): Paint { st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE; st.color = Picture.col(c, a.toFloat()); st.strokeWidth = w.toFloat(); return st }
    private fun line(a: Double) = pen(Picture.CUR, Picture.LINE_A * a, 1.2)
    private fun faint(a: Double) = pen(Picture.CUR, Picture.FAINT_A * a, 1.0)
    private fun dash(a: Double) = line(a).apply { pathEffect = android.graphics.DashPathEffect(floatArrayOf(5f, 5f), 0f) }
    private fun acc(soft: Boolean) = pen(Picture.ACC, 1.0, if (soft) 1.4 else 2.0).apply { strokeCap = Paint.Cap.ROUND }

    /** The ring of instruments, after the sphere and the clock, as the page's SVG has them last. lab: the labels' strength;
     *  css: glass units to a CSS pixel, for the strokes the page measures on the screen. */
    /** The widget's still only (Held.still): the CSS pixel the wallpaper's glass has on this screen, in glass units. A still
     *  is the glass shrunk to a widget, so the wind's arrow and tick, the one drawing here stroked in CSS pixels, shrink
     *  with it; measured on the widget's own few pixels they swelled to a blot (1.3). Null everywhere else. */
    @JvmField var held: Double? = null

    fun draw(c: Canvas, G: Glass, now: Long, lab: Float, phone: Boolean, css: Double = 1.0) {
        if (whole && sig == null) fill(now)
        settle(now)
        if (live.isEmpty()) return
        val pa = panelA(now); if (pa < 0.003) return
        val P = G.proj(0.0, 0.0, true); val f = min(1.0, P.sin / 0.3); val M = G.mat(true)
        for (s in live) {
            val a = s.liveA.at(now) * pa; if (a < 0.003) continue
            c.save(); c.translate(s.x.toFloat(), s.y.toFloat())
            c.saveLayerAlpha(-140f, -110f, 140f, 120f, (a * 255).toInt())
            val hv = if (whole) s.have.at(now) else 1.0
            if (hv > 0.003) {
                if (hv < 0.997) c.saveLayerAlpha(-100f, -100f, 100f, 100f, (hv * 255).toInt())
                if (s.mask) c.saveLayer(-100f, -100f, 100f, 100f, null)
                body(c, s, P, f, M, now, held ?: css)
                if (s.mask) { c.drawPath(holes(s.dotR.at(now)), dstIn); c.restore() }
                if (hv < 0.997) c.restore()
            }
            if (hv < 0.997) c.drawCircle(0f, 0f, R.toFloat(), dash(1 - hv))   // standing empty: the rim alone, dashed
            if (lab > 0.003f) texts(c, s, now, lab, phone, hv)
            c.restore(); c.restore()
        }
    }

    /** .gzb: the glass, the window, and the instrument's own drawing. */
    private fun body(c: Canvas, s: St, P: Proj, f: Double, M: Mat, now: Long, css: Double) {
        val r = R.toFloat()
        fl.reset(); fl.isAntiAlias = true
        fl.shader = RadialGradient(0f, 0f, r, intArrayOf(Picture.col(Picture.CUR, 0f), Picture.col(Picture.CUR, 0f), Picture.col(Picture.CUR, Picture.LIMB_A * Picture.skg())), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, r, fl); fl.shader = null
        Picture.window(c, 0.0, 0.0, R)
        when (s.g.kind) {
            Kind.NEEDLE -> {
                c.drawArc(box, -210f, 240f, false, if (s.g.soft) dash(1.0) else line(1.0))
                c.drawLine(0f, -r + 6, 0f, -r - 6, faint(1.0))
                c.save(); c.rotate(s.v.at(now).toFloat()); c.drawLine(0f, 8f, 0f, -r + 8, acc(s.g.soft)); c.restore()
                fl.reset(); fl.isAntiAlias = true; fl.color = Picture.ACC; c.drawCircle(0f, 0f, 2.5f, fl)
            }
            Kind.ARC -> {
                c.drawArc(box, -210f, 240f, false, if (s.g.soft) dash(1.0) else faint(1.0))
                val k = s.v.at(now); if (k > 0.0005) c.drawArc(box, -210f, (240 * k).toFloat(), false, acc(s.g.soft))
            }
            Kind.WIND -> {
                c.drawCircle(0f, 0f, r, line(1.0))
                Picture.sphLines(c, SKM, P, R, f)
                // #ws-wt: the tick and the arrow lie on the small ball's floor; their strokes keep their weight however it
                // squashes them (vector-effect: non-scaling-stroke, which measures a stroke in CSS pixels on the screen), so
                // the paths are carried and stroked as they land, 1 and 2 CSS pixels wide
                val m = android.graphics.Matrix().apply { setValues(floatArrayOf(M.a.toFloat(), M.c.toFloat(), 0f, M.b.toFloat(), M.d.toFloat(), 0f, 0f, 0f, 1f)) }
                c.drawPath(Path().apply { moveTo(0f, -r + 6); lineTo(0f, -r - 6); transform(m) }, faint(1.0).apply { strokeWidth = css.toFloat() })
                m.preRotate(s.v.at(now).toFloat())
                val p = acc(false).apply { strokeWidth = (2 * css).toFloat() }
                c.drawPath(Path().apply { moveTo(0f, -r); lineTo(0f, -r + 16); transform(m) }, p)
                c.drawPath(Path().apply { moveTo(-4f, -r + 8); lineTo(0f, -r + 16); lineTo(4f, -r + 8); transform(m) }, p)
            }
            Kind.CAP -> {
                c.drawCircle(0f, 0f, r, line(1.0))
                Picture.sphLines(c, SKM, P, R, f)
                val cap = s.capNow(now)
                if (cap != null) {
                    val L = Picture.Line(true, 1.6, true, false, Picture.skRing(cap, 10.0))
                    val q = L.pts.map { P.at(it, R) }; s.ring = q
                    val fill = Path(); q.forEachIndexed { k, p -> if (k == 0) fill.moveTo(p[0].toFloat(), p[1].toFloat()) else fill.lineTo(p[0].toFloat(), p[1].toFloat()) }; fill.close()
                    fl.reset(); fl.isAntiAlias = true; fl.color = Picture.col(Picture.ACC, 0.1f); c.drawPath(fill, fl)
                    Picture.sphLines(c, listOf(L), P, R, 1.0, Picture.ACC)
                }
            }
            Kind.WAVE -> {
                c.drawCircle(0f, 0f, r, faint(1.0))
                val pts = s.waveNow(now)
                if (pts != null) {
                    val p = Path(); pts.forEachIndexed { k, q -> if (k == 0) p.moveTo(q[0].toFloat(), q[1].toFloat()) else p.lineTo(q[0].toFloat(), q[1].toFloat()) }
                    c.drawPath(p, line(1.0))
                    fl.reset(); fl.isAntiAlias = true; fl.color = Picture.ACC; c.drawCircle(s.dx.at(now).toFloat(), s.dy.at(now).toFloat(), 3.5f, fl)
                }
            }
        }
    }

    /** ageDefs' screen: round holes on a 3.2-unit grid fixed to the window, each of radius rr; overlapping, they cover all. */
    private fun holes(rr: Double): Path {
        val q = Math.round(rr * 100) / 100.0
        holePath?.let { if (q == holesR) return it }
        val p = Path(); val c = AGE_CELL / 2
        var x = c - 32 * AGE_CELL
        while (x <= 100 + c) { var y = c - 32 * AGE_CELL; while (y <= 100 + c) { p.addCircle(x.toFloat(), y.toFloat(), q.toFloat(), Path.Direction.CW); y += AGE_CELL }; x += AGE_CELL }
        holePath = p; holesR = q; return p
    }

    /** .val and .lab: the figure (dimmed by its age) and the name, a new one crossing over the old as fadeText does. */
    private fun texts(c: Canvas, s: St, now: Long, lab: Float, phone: Boolean, hv: Double = 1.0) {
        valP.typeface = Picture.cond300; valP.textSize = if (phone) 32f else 24f; valP.letterSpacing = 0.02f
        labP.typeface = Picture.mono; labP.textSize = if (phone) 21f else 11f; labP.letterSpacing = if (phone) 0.06f else 0.12f
        val vy = if (s.g.kind == Kind.WAVE || s.g.kind == Kind.WIND) 5f else 26f
        put(c, valP, s.text, s.was, s.textAt, now, vy, Picture.TEXT_A * lab * ((1 - 0.45 * s.k) * hv).toFloat(), false)
        put(c, labP, s.lab, s.labWas, s.labAt, now, (R + 22).toFloat(), Picture.TEXT_A * lab, true)
    }
    private fun put(c: Canvas, p: Paint, t: String, t0: String, at: Long, now: Long, y: Float, a: Float, upper: Boolean) {
        val x = -p.letterSpacing * p.textSize / 2   // the page's text-anchor counts the spacing after the last letter
        val s = if (upper) t.uppercase() else t; val s0 = if (upper) t0.uppercase() else t0
        val k = if (t0.isEmpty()) 1.0 else inOut((now - at).toDouble() / FADE_MS)
        if (k < 1.0) {
            c.saveLayer(-140f, y - 60f, 140f, y + 30f, null); p.xfermode = add
            p.color = Picture.col(Picture.CUR, a * (1 - k).toFloat()); c.drawText(s0, x, y, p)
            p.color = Picture.col(Picture.CUR, a * k.toFloat()); if (s.isNotEmpty()) c.drawText(s, x, y, p)
            p.xfermode = null; c.restore()
        } else if (s.isNotEmpty()) { p.color = Picture.col(Picture.CUR, a); c.drawText(s, x, y, p) }
    }
}
