package com.rossgoodwin.glass.sky

import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min

/*
 * What the native glass shows and how it stands, kept between frames: the place (from the page's record), the compass
 * card and its balls (Glass), the sky for this minute and the next (skyAt and skyLerp in ui.js), which side each body
 * is on, and the glyphs (Labels). Picture draws from it; NativeGlass feeds it the phone's readings and the touches.
 */
class Scene(@JvmField var lat: Double?, @JvmField var lon: Double?) {
    @JvmField val glass = Glass()
    @JvmField val labels = Labels()
    @JvmField val cal = Cal()
    @JvmField val buttons = Buttons()
    @JvmField val zodiac = Zodiac()
    @JvmField val galaxy = Galaxy()
    @JvmField val you = You()
    @JvmField val clock = Clock()
    @JvmField val instruments = Instruments()
    /** Mirror and AR (Camera.kt): the mode and the glass's fades, and the camera's picture to draw. Null in the picture
     *  test, which draws no camera. */
    @JvmField var lens: Lens? = null
    @JvmField var picture: Shown? = null
    /** What the glass draws besides the sky (Extra: the hypercube), or null in the picture test. */
    @JvmField var extra: Extra? = null
    /** All an Extra is ever handed of this glass (Stage.kt, the firewall: voice ruling FC 52). The door stands at the
     *  foot of this file. */
    @JvmField val stage: Stage = Door(this)
    /** The refresh of the screen this frame was drawn for, in nanoseconds (Choreographer's own time), or 0 where no
     *  frame loop runs. The hypercube's pen moves by it, so its steps match what the screen shows. */
    @JvmField var vsync = 0L
    /** The screen this frame is drawn on, in device pixels, and device pixels to a CSS pixel (Picture.draw sets them),
     *  for anything in the glass's square that has to stand by the screen's own edges (Hyper's notice). */
    @JvmField var scrW = 0; @JvmField var scrH = 0; @JvmField var dens = 1f
    /** WS.DR: the sphere's radius on the 1000-unit glass. The traditional chart's ring goes round the outside of the
     *  dome, so the dome narrows to 232 to give it room; the hoop stays inside (buildWS). */
    @JvmField var DR = 272.0
    /** How much sky the glass shows, as the sky test sized it (core's GoatTier, by its place in the list): 0 the card
     *  alone, 1 the Sun and the Moon, 2 the planets and the zodiac, 3 the galaxy, 4 the nearest galaxies, 5 everything
     *  (the default: a scene nobody sized draws it all). Picture and Galaxy skip the layers past it. */
    @JvmField var tier = 5

    /** The zodiac's settings from the page's record (S.birth.date, S.zodiac, S.wheel, S.houses). */
    fun chart(birth: Boolean, zodiac: String?, wheel: String?, houses: String?) {
        if (this.zodiac.set(birth, zodiac, wheel, houses)) { labels.placed = false; named = -1 }
        setDR()
    }
    private fun setDR() {
        val d = if (zodiac.zod && !zodiac.ztrue(lat != null && lon != null)) 232.0 else 272.0
        if (d != DR) { DR = d; labels.placed = false; A = null; B = null }
    }

    private val n = Sky.PL.size
    @JvmField val far = BooleanArray(n)
    @JvmField val farAt = LongArray(n)
    @JvmField val farSet = BooleanArray(n)   // false until a body's side is first known: then it takes its look at once
    @JvmField val ux = DoubleArray(n); @JvmField val uy = DoubleArray(n); @JvmField val hasU = BooleanArray(n); @JvmField val side = IntArray(n)

    private var A: SkyAt? = null
    private var B: SkyAt? = null
    private var key = ""

    companion object {
        const val SKY_STEP = 60000L
        const val FAR_MS = 2500L     // .ws .sb: a body goes hollow or solid over 2.5 seconds
        const val NAME_MS = 7000L    // a body's name shows this long in place of its glyph (NAME_MS)
        const val SIGN = 100         // named: a sign's segment, past this
    }

    // ---------------------------------------------------------------- the two loops: the card's breath, the needle's sway
    /* On the page both run for ever (styles.css, ws-breath and ws-sway). Here they run on the glass's own running time,
       which passes only while the wallpaper is awake (NativeGlass.draw), so asleep they hold where they are and carry on
       from there on waking, with nothing jumping; the web wallpaper did the same, its page paused while asleep. Under
       reduced motion ("Remove animations") neither runs: the breath stands at its full size and strength, as the page's
       does with no animation, and the needle at no turn (the author's go, 2026-11-27). */
    @JvmField var loopT = 0.0
    private var loopLast = 0L
    fun loop(now: Long, run: Boolean) {
        if (run && loopLast != 0L) loopT += min(250L, max(0L, now - loopLast)).toDouble()
        loopLast = if (run) now else 0L
    }
    /** CSS's ease-in-out, cubic-bezier(0.42, 0, 0.58, 1), as each keyframe's span runs. */
    private fun easeIO(x0: Double): Double {
        val x = max(0.0, min(1.0, x0)); var t = x
        for (i in 0 until 8) {   // the curve's own time for x, by Newton's method
            val u = 1 - t; val bx = 3 * u * u * t * 0.42 + 3 * u * t * t * 0.58 + t * t * t
            val d = 3 * u * u * 0.42 + 6 * u * t * (0.58 - 0.42) + 3 * t * t * (1 - 0.58)
            if (d < 1e-6) break; t = max(0.0, min(1.0, t - (bx - x) / d))
        }
        return 3 * (1 - t) * t * t + t * t * t
    }
    /** ws-breath, 0 at scale 0.9 and opacity 0.5, 1 at full: up to 45% of 11 seconds, down for the rest. */
    fun breath(): Double {
        if (glass.calm) return 1.0
        val p = (loopT % 11000.0) / 11000.0
        return if (p < 0.45) easeIO(p / 0.45) else 1 - easeIO((p - 0.45) / 0.55)
    }
    /** ws-sway, in degrees: -16 to 14 over 28 seconds, then back (alternate). */
    fun sway(): Double {
        if (glass.calm) return 0.0
        val u = loopT / 28000.0; val n = kotlin.math.floor(u); var k = u - n
        if (n.toLong() % 2 == 1L) k = 1 - k
        return -16 + 30 * easeIO(k)
    }
    /** Whether the loops want frames: awake, and not under reduced motion. */
    fun looping(awake: Boolean) = awake && !glass.calm

    // ---------------------------------------------------------------- a body's name in place of its glyph (bodyName, nameSet)
    /** Whose name shows in place of its glyph, or -1: a body on the sphere (0 to 9), a mark on the traditional chart's
     *  ring (10 to 19), or a sign (SIGN + its segment). One at a time, so the glass never fills with words. */
    @JvmField var named = -1
    @JvmField var namedUntil = 0L

    /**
     * bodyName: a finger at x, y in the page's 1000 units, within reach of a body, a ring mark or either's glyph, or of a
     * sign's glyph, puts that one's name there for NAME_MS; failing both, one of the intergalactic structures the finger
     * lies on (Galaxy.igHit), whose name stands by it (igName). ppu: CSS pixels to a unit (the SVG's scale), so a finger gets
     * 22 CSS pixels of room as on the page. Only the name changes: nothing moves, nothing is laid out again (VOICE.md
     * ruling 44). True if one was hit.
     */
    fun bodyName(x: Double, y: Double, ppu: Double, now: Long): Boolean {
        val reach = 22 / (if (ppu > 0) ppu else 1.0)
        var best = -1; var bd = Double.MAX_VALUE
        for (m in labels.marks) {
            if (!m.on || m.word != null) continue   // the galaxy's two names are words already
            val at = arrayOf(doubleArrayOf(m.X, m.Y, m.r + reach), doubleArrayOf(m.X + m.ox, m.Y + m.oy - m.f * 0.35, m.w / 2 + reach))
            for (a in at) { val d = kotlin.math.hypot(x - a[0], y - a[1]); if (d < a[2] && d < bd) { bd = d; best = m.id } }
        }
        val s = zodiac.signAt(x, y, reach, true)
        if (s != null && s.second < bd) { bd = s.second; best = SIGN + s.first }
        if (best < 0) {   // no body and no sign: one of the intergalactic structures, named on a touch on itself (igName)
            val ig = galaxy.igHit(x, y, reach) ?: return false
            best = Galaxy.IGN + ig.i
        }
        named = best; namedUntil = now + NAME_MS
        return true
    }
    fun nameShows(id: Int, now: Long) = id == named && now < namedUntil
    /** The sign whose name shows, or -1. */
    fun signNamed(now: Long) = if (named >= SIGN && named < Galaxy.IGN && now < namedUntil) named - SIGN else -1
    /** The intergalactic structure whose name shows (Galaxy.IG), or -1. */
    fun igNamed(now: Long) = if (named >= Galaxy.IGN && now < namedUntil) named - Galaxy.IGN else -1

    fun place(la: Double?, lo: Double?, now: Long) {
        if (la == lat && lo == lon) return
        lat = la; lon = lo; A = null; B = null; labels.placed = false; farSet.fill(false); zodiac.reset(); galaxy.reset(); setDR()
        glass.dec = if (la != null && lo != null) try { Wmm.declination(la, lo, now).takeIf { it.isFinite() } ?: 0.0 } catch (e: Exception) { 0.0 } else 0.0
    }

    /**
     * The sky at ms (skyTick): where everything stands is worked out for this minute and the next, and each body sits
     * that fraction of the way between, so its own slow turning goes in steps too small to see (the author, 2026-11-24).
     * Its drawing is the minute's. A new screen size or a new place works it out again.
     */
    fun sky(ms: Long, k: Double, ppu: Double): SkyAt? {
        val la = lat ?: return null; val lo = lon ?: return null
        val kk = "$k:$ppu"
        try {
            var a = A; var b = B
            if (a == null || b == null || kk != key) { key = kk; a = Sky.at(ms, la, lo, k, ppu); b = Sky.at(ms + SKY_STEP, la, lo, k, ppu); labels.placed = false }
            else if (ms > b.t) { a = if (ms - b.t < 5 * SKY_STEP) b else Sky.at(ms, la, lo, k, ppu); b = Sky.at(max(ms, a.t) + SKY_STEP, la, lo, k, ppu); labels.due = true }
            A = a; B = b
            val t = max(0.0, min(1.0, (ms - a.t).toDouble() / ((b.t - a.t).takeIf { it != 0L } ?: 1L)))
            val v = Array(n) { Sky.lerpV(a.v[it], b.v[it], t) }
            val fr = Array(n) { val f = a.fr[it]; val g = b.fr[it]; Art(f.ops, Sky.lerpV(f.up, g.up, t), Sky.lerpV(f.rt, g.rt, t), f.ext, f.r) }
            return SkyAt(ms, a.sunAlt, v, fr)
        } catch (e: Exception) {
            android.util.Log.w("Glass", "native glass: no sky", e); A = null; B = null; return null
        }
    }

    /** How far each body has gone to its far-side look, 0 near, 1 far, eased over FAR_MS. */
    fun farK(j: Int, now: Long): Float {
        val k = Picture.ease((now - farAt[j]).toDouble() / FAR_MS).toFloat()
        return if (far[j]) k else 1 - k
    }
    fun farMoving(now: Long) = farAt.any { now - it < FAR_MS }

    // ---------------------------------------------------------------- the glyphs' showing (showLabels, the .lab fades)
    private var labFrom = 0L          // when they last began to show
    private var labUntil = 0L         // when they begin to fade
    private var labGone = 0L          // when they have faded (labHidden)

    /** A touch: the glyphs come back for seven seconds, or stay that much longer if they show. */
    fun touched(now: Long) {
        if (now >= labUntil) labFrom = now - (labelAlpha(now) * Labels.IN_MS).toLong()   // fading out, or gone: come back from where they are
        labUntil = now + Labels.SHOW_MS; labGone = labUntil + Labels.OUT_MS
    }
    fun labelAlpha(now: Long): Float = when {
        labFrom == 0L -> 0f
        now < labUntil -> Picture.ease((now - labFrom).toDouble() / Labels.IN_MS).toFloat()
        else -> Picture.ease(1 - (now - labUntil).toDouble() / Labels.OUT_MS).toFloat()
    }
    /** The page's .labels class: on from a touch until the fade begins. */
    fun labClass(now: Long) = labFrom != 0L && now >= labFrom && now < labUntil
    fun labShowing(now: Long) = labFrom != 0L && now < labGone
    fun labMoving(now: Long) = labFrom != 0L && (now < labFrom + Labels.IN_MS || (now >= labUntil && now < labGone))
    fun labHideAt() = labUntil

    /**
     * fitLabels' half that needs the screen: each glyph's size and width, and the boxes that don't move (the compass
     * letters, the calibration square's place, the clock's place under the middle, the rune at the middle). Runs when
     * nothing is placed yet, when a search waited for the glyphs to fade, or when the card has turned or leaned far.
     */
    /**
     * The you-rune and the clock from the page's records (youRead, hourDraw): get gives a record parsed, or null; seed is
     * the page's (glass.you), or the app's own until the page has written one. takeoff: S.session.takeoff with
     * no landing after it, or null; tz: S.loc.tz. True if the rune changed.
     */
    fun records(get: (String) -> org.json.JSONObject?, seed: Long, takeoff: Long?, tz: String?, now: Long): Boolean {
        clock.takeoff = takeoff
        clock.tz = if (tz.isNullOrEmpty()) null else java.util.TimeZone.getTimeZone(tz)
        val changed = you.set(get, seed, now, glass.calm)
        if (changed) labels.due = true   // the rune's real size goes into fitLabels' boxes the next time they are hidden (ruling 44)
        return changed
    }

    /** The readings from outside (step 4b fills them; the picture test feeds sample-flight.json's): the instruments. */
    fun readings(r: Readings, now: Long) = instruments.read(r, now)

    /** youLay: the rune's size and the clock's places, for the type's size on this screen. */
    fun youLay(phone: Boolean, now: Long) {
        val fz = if (phone) 20.0 else 13.0; val fg = if (phone) 30.0 else 19.0
        you.settle(now); val r = you.r; you.lay(fz, fg); if (you.r != r) labels.due = true
        clock.lay(phone, fz, fg)
        clock.tick(now, DR + 10)
    }

    fun layout(now: Long, phone: Boolean, labSize: Float, letter: Paint, glyph: Paint, DR: Double) {
        val L = labels
        val showing = labShowing(now)
        if (L.placed && !(L.due && !showing) && !L.moved(glass, now)) return
        val fg = if (phone) 30.0 else 19.0
        glyph.textSize = fg.toFloat()
        val ls0 = letter.letterSpacing; letter.textSize = labSize; letter.letterSpacing = if (phone) 0.06f else 0.12f
        for (m in L.marks) {
            val wd = m.word
            if (wd != null) { m.f = labSize.toDouble(); m.w = letter.measureText(wd.uppercase()).toDouble().takeIf { it > 0 } ?: labSize * 0.7 * wd.length; continue }   // a word, measured in the labels' own type
            m.f = fg; m.w = glyph.measureText(Sky.PL[m.j].second + "︎").toDouble().takeIf { it > 0 } ?: fg * 0.7
        }
        letter.letterSpacing = ls0
        val fixed = ArrayList<DoubleArray>()
        letter.textSize = labSize; val fm = letter.fontMetrics
        for ((j, ch) in listOf("N", "E", "S", "W").withIndex()) {
            val a = j * 90 * RAD; val x = 500 + (DR + 16) * kotlin.math.sin(a); val y = 500 - (DR + 16) * kotlin.math.cos(a); val q = glass.rot(x, y); val w = letter.measureText(ch)
            fixed.add(doubleArrayOf(q[0] - w / 2, q[1] + 4 + fm.ascent, q[0] + w / 2, q[1] + 4 + fm.descent))
        }
        fixed.add(doubleArrayOf(480.0, 802.0, 520.0, 842.0))   // the calibration square's place, kept clear whether or not it shows
        fixed.add(clock.reserve())                                                       // the clock's place under the middle, whether or not its figures have come in
        val yr = if (you.you != null) you.r else 18.0                                    // you, at the middle, at your real size (the clearing's radius)
        fixed.add(doubleArrayOf(500 - yr, 500 - yr, 500 + yr, 500 + yr))
        zodiac.boxes(fixed, phone)                                                         // the signs' glyphs and the houses' numbers being drawn
        L.fit(fixed, glass, showing, false, now)
    }
}

/*
 * The door in the firewall, from the glass's side (Stage.kt has the rule; voice ruling FC 52). Each line hands
 * over one plain figure: a place on the glass, how the phone is held, the screen, the labels' showing. Nothing of the
 * sky, the zodiac, the houses, the clock or a reading goes through, and the one thing let in is the rune's dance.
 * tools/wallpaper/firewall_check.py reads these lines; a new one needs the author's word.
 */
private class Door(private val sc: Scene) : Stage {
    override fun sphereR(): Double = sc.DR
    override fun windows(): Int = sc.instruments.live.size
    override fun windowX(i: Int): Double = sc.instruments.live[i].x
    override fun windowY(i: Int): Double = sc.instruments.live[i].y
    override fun leanX(): Double = sc.glass.big.tx
    override fun leanY(): Double = sc.glass.big.ty
    override fun leanMax(): Double = Glass.CPS_MAX
    override fun heading(): Double = sc.glass.big.shown ?: 0.0
    override fun calm(): Boolean = sc.glass.calm
    override fun refresh(): Long = sc.vsync
    override fun screenW(): Int = sc.scrW
    override fun screenH(): Int = sc.scrH
    override fun density(): Float = sc.dens
    override fun labelsUp(now: Long): Float = sc.labelAlpha(now)
    override fun rune(trace: Double, swell: Double, heavy: Double) { sc.you.trace = trace; sc.you.swell = swell; sc.you.heavy = heavy }
}
