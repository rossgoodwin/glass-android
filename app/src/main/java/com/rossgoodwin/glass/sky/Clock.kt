package com.rossgoodwin.glass.sky

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor

/*
 * The clock, the time aloft and the hour ring (hourDraw in the page's ui.js), with their places under the
 * you-rune (youLay). Step 5 of the port's map.
 *
 * The clock is the place's time (hm: en-GB, 24 hours, the place's own zone, S.loc.tz), in Sofia Sans Extra Condensed at
 * 250 (.ws .val.big: 26px, 36 on a phone held upright, 0.02em). The time aloft (T+HH:MM) is a label (.ws .lab: DM Mono,
 * 11px and 0.12em, 21px and 0.06em). Both come and go with the labels, as every .val and .lab on the glass does, and a
 * new minute fades from the old figures to the new over FADE_MS, the two layers added (plus-lighter), so a digit that
 * stays holds its strength. The hour ring (#ws-hour, .acc) shows always: one circle at DR + 10 from twelve o'clock,
 * drawn out clockwise by the share of the hour gone, leaning with the card and never turning with it; at the top of the
 * hour the full ring fades out over six seconds and the new hour's fades in over four where it has got to. Between, it
 * sweeps on over a second each time it is behind (SWEEP_MS), as the page's moves second by second.
 *
 * They stand under the rune at its largest (a body's glyph), so they never move as it grows: a gap of half a glyph, then
 * the clock, then the time aloft. Their boxes are what fitLabels keeps clear and what the signs and houses give way to
 * (zrPlace's z.box), measured from the text as the page measures it (getBBox).
 *
 * The take-off time comes from the record (S.session.takeoff). As on the page, with no flight up nothing here
 * draws, though the clock's place stays reserved.
 */
class Clock {
    companion object {
        const val FADE_MS = 1800L      // fadeText
        const val OUT_MS = 6000L       // the top of the hour: the full ring fades out
        const val WRAP_MS = 6500L      // and, after this, the new hour's ring comes in
        const val IN_MS = 4000L
        const val SWEEP_MS = 1000L     // the ring sweeps on to where it should be over a second, linearly (stroke-dashoffset 1s linear)
        private const val HOUR = 3_600_000L
    }

    /** S.session.takeoff, while no landing follows it; a new one starts the ring over. */
    var takeoff: Long? = null
        set(v) { if (v != field) { field = v; hourN = -1; text = ""; was = ""; aloft = ""; aloftWas = "" } }
    @JvmField var tz: TimeZone? = null      // S.loc.tz; the phone's own zone without one

    private var text = ""; private var was = ""; private var textAt = 0L       // the clock's figures, and the ones fading out
    private var aloft = ""; private var aloftWas = ""
    private var hourN = -1L; private var wrapAt = 0L; private var r0 = 0.0
    private var aFrom = 1f; private var aTo = 1f; private var aAt = 0L; private var aDur = 0L
    @JvmField var deg = 0.0                 // the ring's sweep, 0 to 360, as the hour stands
    /* What the ring shows: on the page the ring moves every second with a one-second linear transition, so it sweeps
       on and never steps. Here the glass draws only now and then (every SKY_MS awake, a minute's moment asleep), so the
       ring eases from where it was drawn to where it should be over SWEEP_MS each time it is behind, and a new ease starts
       only once the last has finished (otherwise every frame would restart it, and it would never come to rest). */
    private var sFrom = 0.0; private var sTo = 0.0; private var sAt = 0L
    internal fun shown(now: Long) = if (now - sAt >= SWEEP_MS) sTo else sFrom + (sTo - sFrom) * (now - sAt).toDouble() / SWEEP_MS
    private fun snap(d: Double) { sFrom = d; sTo = d; sAt = 0L }

    /** hm() */
    fun hm(ms: Long): String { val f = SimpleDateFormat("HH:mm", Locale.UK); f.timeZone = tz ?: TimeZone.getDefault(); return f.format(Date(ms)) }
    private fun pad(n: Long) = if (n < 10) "0$n" else n.toString()

    private fun ringAlpha(now: Long): Float = if (aDur <= 0) aTo else aFrom + (aTo - aFrom) * Picture.ease((now - aAt).toDouble() / aDur).toFloat()
    private fun fadeTo(a: Float, now: Long, dur: Long) { aFrom = ringAlpha(now); aTo = a; aAt = now; aDur = dur }

    /**
     * hourDraw, once a draw: the figures and the ring for now. r: the ring's radius (WS.DR + 10). Returns true if
     * nothing shows (no flight).
     */
    fun tick(now: Long, r: Double): Boolean {
        val up = takeoff ?: run { hourN = -1; return true }
        val ms = maxOf(0L, now - up); val n = ms / HOUR; val mins = ms / 60000
        deg = (ms % HOUR).toDouble() / HOUR * 360
        val t = hm(now); val a = "T+" + pad(mins / 60) + ":" + pad(mins % 60)
        if (t != text || a != aloft) { if (text.isNotEmpty()) { was = text; aloftWas = aloft; textAt = now }; text = t; aloft = a }
        if (hourN < 0 || r != r0) {                // the first time: where it has got to, no fade (or none at all on the hour)
            r0 = r; hourN = n; wrapAt = 0L; aDur = 0; aTo = if (deg < 0.05) 0f else 1f; snap(deg)
            return false
        }
        if (n != hourN) { hourN = n; wrapAt = now; fadeTo(0f, now, OUT_MS); return false }   // the top of the hour: the full ring fades out
        if (wrapAt != 0L) { if (now - wrapAt < WRAP_MS) return false; wrapAt = 0L; aFrom = 0f; aTo = 0f; aDur = 0; fadeTo(1f, now, IN_MS); snap(deg); return false }   // the new hour's ring comes in where it has got to
        if (aTo != 1f) fadeTo(1f, now, IN_MS)
        if (deg < sTo) snap(deg)                    // behind where it was shown (a clock set back): no sweeping backwards
        else if (now - sAt >= SWEEP_MS && deg - sTo > 0.001) { sFrom = sTo; sTo = deg; sAt = now }
        return false
    }

    /** Fading: a new minute's figures, or the ring at the top of the hour. */
    fun moving(now: Long, labels: Boolean) = takeoff != null && ((labels && now - textAt < FADE_MS) || (aDur > 0 && now - aAt < aDur) || wrapAt != 0L || now - sAt < SWEEP_MS)

    // ---------------------------------------------------------------- the places (youLay) and the boxes (getBBox)
    @JvmField var y = 551.64; @JvmField var ey = 584.49   // the clock's baseline and the time aloft's
    @JvmField var cf = 36.0; @JvmField var lf = 21.0       // their sizes

    /** youLay's places: under the rune at its largest (fg, a body's glyph), a gap of half a sign's glyph (f). */
    fun lay(phone: Boolean, f: Double, fg: Double) {
        cf = if (phone) 36.0 else 26.0; lf = if (phone) 21.0 else 11.0
        y = 500 + fg * 0.5 + f * 0.5 + cf * 0.74; ey = y + cf * 0.3 + lf * 1.05
    }

    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private fun fonts(phone: Boolean) {
        big.typeface = Picture.cond; big.textSize = cf.toFloat(); big.letterSpacing = 0.02f
        small.typeface = Picture.mono; small.textSize = lf.toFloat(); small.letterSpacing = if (phone) 0.06f else 0.12f
    }

    /** fitLabels' fixed box for the clock and the time aloft, kept clear whether or not their figures have come in. */
    fun reserve() = doubleArrayOf(500 - cf * 0.95, y - cf * 0.8, 500 + cf * 0.95, ey + 4 + under)
    /** A row the box grows by under the time aloft: the pass's line while a pass runs. 0 otherwise, the page's box
     *  exactly. */
    @JvmField var under = 0.0
    /** The clock's place as the plane's spokes stop short of it (Galaxy.spoke's box): the page's box, without that row. */
    fun spokeBox() = doubleArrayOf(500 - cf * 0.95, y - cf * 0.8, 500 + cf * 0.95, ey + 4)

    /** zrPlace's z.box: each text's box as getBBox gives it (its advance across, the font's ascent and descent up and
     *  down), for whichever has figures in it. */
    fun boxes(phone: Boolean): List<DoubleArray> {
        fonts(phone); val out = ArrayList<DoubleArray>()
        fun box(p: Paint, s: String, base: Double) {
            if (s.isEmpty()) return
            val ls = p.letterSpacing; p.letterSpacing = 0f   // Chrome's advance: the letters, plus the spacing after each one
            val w = p.measureText(s).toDouble() + s.length * ls * p.textSize; p.letterSpacing = ls; val fm = p.fontMetrics
            out.add(doubleArrayOf(500 - w / 2, base + fm.ascent, 500 + w / 2, base + fm.descent))
        }
        if (takeoff != null) { box(big, text, y); box(small, aloft, ey) }
        return out
    }

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; strokeCap = Paint.Cap.ROUND }

    /** The hour ring, leaning with the card (cpsMat's p) and never turning with it. Under the card and the sphere. */
    fun ringDraw(c: Canvas, M: Mat, now: Long) {
        if (takeoff == null || hourN < 0) return
        val a = ringAlpha(now); if (a < 0.003f) return
        val sweep = if (wrapAt != 0L) 360.0 else shown(now)
        if (sweep < 0.001) return
        c.save()
        c.concat(android.graphics.Matrix().apply { setValues(floatArrayOf(M.p[0].toFloat(), M.p[1].toFloat(), (500 - M.p[0] * 500 - M.p[1] * 500).toFloat(), M.p[1].toFloat(), M.p[2].toFloat(), (500 - M.p[1] * 500 - M.p[2] * 500).toFloat(), 0f, 0f, 1f)) })
        ring.color = Picture.col(Picture.ACC, a)
        val r = r0.toFloat()
        c.drawArc(RectF(500 - r, 500 - r, 500 + r, 500 + r), -90f, sweep.toFloat(), false, ring)
        c.restore()
    }

    private val add = PorterDuffXfermode(PorterDuff.Mode.ADD)

    /** The clock and the time aloft at the labels' strength lab, a new minute fading in over the old, the two added. */
    fun textDraw(c: Canvas, phone: Boolean, lab: Float, now: Long) {
        if (takeoff == null || lab < 0.003f) return
        fonts(phone)
        val k = Picture.ease((now - textAt).toDouble() / FADE_MS).toFloat()
        val fading = k < 1f && was.isNotEmpty()
        if (fading) c.saveLayer(0f, 0f, 1000f, 1000f, null)
        fun put(s: String, s0: String, p: Paint, base: Double) {
            val x = (500 - p.letterSpacing * p.textSize / 2).toFloat()   // the page's text-anchor counts the spacing after the last letter
            if (fading && s0 != s) {
                p.xfermode = add
                p.color = Picture.col(Picture.CUR, Picture.TEXT_A * lab * (1 - k)); c.drawText(s0, x, base.toFloat(), p)
                p.color = Picture.col(Picture.CUR, Picture.TEXT_A * lab * k); c.drawText(s, x, base.toFloat(), p)
                p.xfermode = null
            } else { p.color = Picture.col(Picture.CUR, Picture.TEXT_A * lab); c.drawText(s, x, base.toFloat(), p) }
        }
        put(text, was, big, y); put(aloft, aloftWas, small, ey)
        if (fading) c.restore()
    }

    /** For the picture test: what the page would print. */
    fun figures() = listOf(text, aloft)
}
