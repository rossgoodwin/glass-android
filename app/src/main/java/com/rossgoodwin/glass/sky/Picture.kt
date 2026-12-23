package com.rossgoodwin.glass.sky

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.rossgoodwin.glass.core.look.Palette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The native glass's whole picture, drawn onto any canvas: the wallpaper's surface (NativeGlass) or a bitmap in the
 * picture test (GlassPictureTest). It reads nothing but the Frame it is given, so the test and the phone draw alike.
 *
 * Everything is drawn in the page's own units: a 1000-unit square set in the middle of the screen as the page's SVG is
 * (viewBox 0 0 1000 1000, preserveAspectRatio meet), so a figure in the page's ui.js or styles.css means the same
 * here. The colours come from one palette (core's Palette): Darkly, the night look (--w-* in styles.css), Brightly,
 * the day look (paper and ink), and every share between while one eases into the other. tone() reads it at each draw.
 *
 * Step 2 of the port's map: the central sphere (skyDraw): the glass and its shading, the sun's light on it, the
 * rim and the window, the rings and ribs with the far side dashed (sphLines), the compass card's breath and letters, the
 * bodies as small spheres with their lines down to the card, and the glyphs with their lines. The parts still to come
 * arrive in the map's order (Zodiac, Houses, Instruments, Clock, You, Readings, Camera), each with the web's names.
 * The instruments (step 4a) draw last, from Readings, over everything but the buttons.
 *
 * Mirror and AR (step 6, Camera.kt) put the camera's picture behind it all (glassDraw, the page's #ws-glass), and the
 * glass takes the mirror's look while either is on (.ws.mirror): the text a little stronger (--w-text at 0.78), the
 * sphere's edge and every small glass at 0.55, no sun's light on the sphere, the glints at 0.25 and the Sun's glow at
 * 0.6. Its words, when a camera doesn't come through, are the page's #ws-msg (msgDraw).
 *
 * No words on the glass beyond what the page draws there (the author, 2026-11-27). One exception, at his word
 * (2026-11-28): the hypercube's notice that a low battery has it paused (Hyper.noteDraw). Frame.status stays for a test that
 * wants to print a line; the wallpaper always passes null.
 */
object Picture {
    /**
     * The glass's look: Darkly at `brightly` 0, Brightly at 1, and between while one eases into the other (Look sets
     * it). Its `dark` is the night ground (NIGHT, or BLUE for Pilot blue). Every colour below is read from it at the
     * start of each draw (tone), and at 0 each is the night look's own figure, so Darkly's picture is unchanged.
     */
    @JvmField val palette = Palette()
    /** --w-bg, --w-text, --w-line, --w-faint, --w-acc and currentColor in the page's styles.css, as the palette has them now. */
    @JvmField val NIGHT: Int = Palette.NIGHT
    @JvmField val BLUE: Int = Palette.BLUE
    @JvmField var GROUND: Int = NIGHT
    /**
     * Pilot blue (the author, 2026-11-29; .ws.blue in the page's styles.css): the night ground midnight blue, with a satin
     * sheen over it that slides only as the phone leans, like light on a tuxedo's lapel (the AI's idea, his yes). It
     * follows the large ball's lean (tx, ty), so it moves with the ball's own weight and never on its own. NativeGlass sets
     * both from the record's `blue` (readBlue); a build may start with it on. The picture test draws the page's ground.
     */
    @JvmField var satin = false
    private val satinP = Paint(Paint.ANTI_ALIAS_FLAG).apply { isDither = true }   // dithered: so faint a gradient bands in rings otherwise
    private val satinM = Matrix()
    private var satinW = 0; private var satinH = 0
    private fun satinDraw(c: Canvas, w: Int, h: Int, sc: Scene?) {
        if (w != satinW || h != satinH) {
            satinW = w; satinH = h
            satinP.shader = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(30, 64, 86, 170), Color.argb(12, 64, 86, 170), Color.argb(0, 64, 86, 170)),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        }
        val b = sc?.glass?.big; val tx = (b?.tx ?: 0.0).toFloat(); val ty = (b?.ty ?: 0.0).toFloat()
        satinM.setScale(0.95f * w, 0.55f * h); satinM.postRotate(-24f)
        satinM.postTranslate((0.32f - 0.28f * tx) * w, (0.15f + 0.20f * ty) * h)
        satinP.shader.setLocalMatrix(satinM)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), satinP)
    }
    @JvmField var CUR = Palette.CUR
    @JvmField var ACC = Palette.ACC
    @JvmField var LINE_A = Palette.LINE_A
    @JvmField var FAINT_A = Palette.FAINT_A
    /** --w-text's strength: 0.72 (0.7 in Brightly), or 0.78 in the mirror (.ws.mirror). Set at each draw. */
    @JvmField var TEXT_A = Palette.TEXT_A
    /** .sk-s1's strength: the glass thickening at its rim (0.1; 0.07 in Brightly). */
    @JvmField var LIMB_A = Palette.LIMB_A
    /** The palette's colours as they stand now, for this draw. */
    fun tone() {
        val p = palette
        GROUND = p.ground; CUR = p.cur; ACC = p.acc
        LINE_A = p.lineA; FAINT_A = p.faintA; TEXT_A = p.textA; LIMB_A = p.limbA
    }
    /** The mirror's look is on for this draw (.ws.mirror): Mirror or AR pressed, whether or not a picture has come. */
    @JvmField var mirror = false
    /** .skg's strength: the glass over the sphere's edge, every instrument and the moon. */
    fun skg() = if (mirror) 0.55f else 1f
    private const val Z_LOW = 0.42
    const val SK_MIN = 0.6

    class Frame @JvmOverloads constructor(
        @JvmField val time: Long,        // the clock the sky is worked out for
        @JvmField val dens: Float,       // device pixels to a CSS pixel, so sizes match the page's
        @JvmField val status: String?,   // a test line, or null
        @JvmField val scene: Scene? = null,   // what the glass shows: the place, the balls, the glyphs (null: the ground alone)
    )

    /**
     * The page's --dm: DM Mono, bundled with the app (assets/fonts/dm-mono-400.ttf, the OFL font beside its licence),
     * since Android can't read the site's woff2. NativeGlass and the picture test load it; until then the system's
     * monospace stands in. The glyphs keep the system's symbol font, as the page's do ('Noto Sans Symbols 2' first).
     */
    @JvmStatic var mono: Typeface = Typeface.MONOSPACE
        set(v) { field = v; ink.typeface = v; letter.typeface = v; word.typeface = v }
    const val MONO_ASSET = "fonts/dm-mono-400.ttf"
    /** The page's --cond at the clock's weight (.ws .val.big: Sofia Sans Extra Condensed, 250): the site's variable woff2
     *  set at 250 and cut to the clock's figures (assets/fonts/sofia-250.ttf, beside its OFL licence). */
    @JvmStatic var cond: Typeface = Typeface.create("sans-serif-condensed-light", Typeface.NORMAL)
    const val COND_ASSET = "fonts/sofia-250.ttf"
    /** The instruments' figures (.ws .val: the same face at 300), cut to what they print (assets/fonts/sofia-300.ttf). */
    @JvmStatic var cond300: Typeface = Typeface.create("sans-serif-condensed-light", Typeface.NORMAL)
    const val COND300_ASSET = "fonts/sofia-300.ttf"

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
    private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }   // the names and the buttons
    private val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fl = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }

    fun ease(x0: Double): Double { val x = if (x0 < 0) 0.0 else if (x0 > 1) 1.0 else x0; return x * x * (3 - 2 * x) }
    fun col(c: Int, a: Float) = Color.argb((max(0f, min(1f, a)) * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    /** The page's phone layout: a narrow upright screen (max-width 600px, portrait) gets larger type and bodies. */
    fun phone(w: Int, h: Int, dens: Float) = w / dens <= 600 && h > w

    @JvmStatic fun draw(c: Canvas, w: Int, h: Int, f: Frame) {
        palette.mirror = f.scene?.lens?.on == true; tone()
        c.drawColor(GROUND)
        val sc = f.scene
        if (satin) satinDraw(c, w, h, sc)
        mirror = palette.mirror
        if (sc != null) glassDraw(c, w, h, sc, f.time)
        if (sc != null) {   // with no place yet the glass, its lines and the card still draw, as the page's do; the bodies wait for a place (Scene.sky)
            val s = min(w, h) / 1000f
            c.save(); c.translate((w - 1000 * s) / 2, (h - 1000 * s) / 2); c.scale(s, s)
            val ph = phone(w, h, f.dens)
            sc.scrW = w; sc.scrH = h; sc.dens = f.dens
            try {
                sc.extra?.draw(c, sc.stage, f.time, ph, false)   // the hypercube (Extra), behind every sphere (the author, 2026-11-28); it gets the Stage and never the Scene (the firewall, Stage.kt)
                sphere(c, sc, f, ph, min(w, h) / f.dens.toDouble(), f.dens.toDouble()); calDraw(c, sc, f.time, ph)
                sc.clock.textDraw(c, ph, sc.labelAlpha(f.time), f.time)   // the clock and the time aloft, under the rune, with the labels
                sc.instruments.draw(c, sc.glass, f.time, sc.labelAlpha(f.time), ph, f.dens / s.toDouble())   // the instruments round the ring, last, as the page's SVG has them
            } finally { c.restore() }
            buttonsDraw(c, sc, w, f)
            msgDraw(c, sc, w, h, f)
        }
        val msg = f.status ?: return
        ink.color = col(CUR, TEXT_A)
        ink.textSize = 11f * f.dens
        c.drawText(msg, w / 2f, h - 120f * f.dens, ink)
    }

    // ---------------------------------------------------------------- the sphere's lines (SKL, skRing, skRib, sphLines)
    class Line(val ln: Boolean, val w: Double, val hz: Boolean, val rib: Boolean, val pts: List<DoubleArray>)
    fun skRing(alt: Double, step: Double) = (0..(360 / step).toInt()).map { Sky.skyVec(it * step, alt) }
    fun skRib(az: Double, step: Double): List<DoubleArray> { val n = (90 / step).toInt(); return (0..2 * n).map { if (it <= n) Sky.skyVec(az, it * step) else Sky.skyVec(az + 180, 180 - it * step) } }
    @JvmField val SKL = listOf(Line(true, 1.4, true, false, skRing(0.0, 5.0)), Line(false, 1.0, false, false, skRing(30.0, 5.0)), Line(false, 1.0, false, false, skRing(60.0, 5.0)),
        Line(false, 1.0, false, true, skRib(0.0, 5.0)), Line(false, 1.0, false, true, skRib(90.0, 5.0)))

    /** sphLines: every stroke of these lines through the window P, as the page draws them (pathLength 10 a stroke). tint:
     *  the stroke's own colour at full strength (a small sphere's ring, .acc.skc), in place of the line's or faint ink. */
    fun sphLines(c: Canvas, lines: List<Line>, P: Proj, R: Double, f: Double, tint: Int? = null) {
        val cs = P.cos
        for (L in lines) {
            val q = L.pts.map { P.at(it, R) }
            var k = 0
            while (k + 2 < q.size) {
                val t = q[k + 1][2] - L.pts[k + 1][2] * cs
                val d = q[k + 1][2]; val back = max(0.0, -d); val s = ease(back / 0.1)
                val gap = 5 * (0.4 * s + 0.22 * min(1.0, back / 0.77))
                val wd = max(SK_MIN, L.w * (1 + 0.5 * t) * (if (L.hz) 1.0 else 0.6 + 0.4 * ease(abs(d) / 0.3)) * (1 - 0.15 * s))
                val op = min(1.0, 1 + 0.6 * t) * (if (L.rib) f else 1.0) * (1 - 0.2 * s)
                val path = Path().apply { moveTo(q[k][0].toFloat(), q[k][1].toFloat()); lineTo(q[k + 1][0].toFloat(), q[k + 1][1].toFloat()); lineTo(q[k + 2][0].toFloat(), q[k + 2][1].toFloat()) }
                val len = hyp(q[k], q[k + 1]) + hyp(q[k + 1], q[k + 2]); val u = len / 10   // the page's pathLength="10"
                st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE
                st.color = if (tint != null) col(tint, op.toFloat()) else col(CUR, ((if (L.ln) LINE_A else FAINT_A) * op).toFloat()); st.strokeWidth = wd.toFloat()
                if (tint != null) st.strokeCap = Paint.Cap.ROUND
                if (gap >= 0.02 && len > 0) st.pathEffect = DashPathEffect(floatArrayOf(((5 - gap) * u).toFloat(), (gap * u).toFloat()), 0f)
                if (op > 0.001) c.drawPath(path, st)
                k += 2
            }
        }
    }
    private fun hyp(a: DoubleArray, b: DoubleArray) = sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]))

    private fun plain(): Paint { st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE; return st }

    /** The large sphere, skyDraw and the card's part of cpsDraw. */
    private fun sphere(c: Canvas, sc: Scene, f: Frame, phone: Boolean, cssMin: Double, dpr: Double) {
        val DR = sc.DR; val G = sc.glass
        val sky = sc.sky(f.time, if (phone) 1.5 else 1.0, Sky.detPx(cssMin, dpr))
        val P = G.proj(); val fk = min(1.0, P.sin / 0.45)
        val lab = sc.labelAlpha(f.time)

        val labSize = if (phone) 21f else 11f
        sc.youLay(phone, f.time)                 // the rune's size and the clock's places, which the signs give way to
        zodiacDraw(c, sc, sky, P, f, phone, lab, labSize)

        // the hour ring, leaning with the card and not turning (hourDraw)
        val M = G.mat()
        sc.clock.ringDraw(c, M, f.time)

        // the compass card under the sphere: its breath (ws-breath: scale 0.9 to 1 and opacity 0.5 to 1 over 11 seconds,
        // on the glass's own running time, Scene.breath) and its letters
        c.save()
        c.concat(Matrix().apply { setValues(floatArrayOf(M.a.toFloat(), M.c.toFloat(), (500 - M.a * 500 - M.c * 500).toFloat(), M.b.toFloat(), M.d.toFloat(), (500 - M.b * 500 - M.d * 500).toFloat(), 0f, 0f, 1f)) })
        val bk = sc.breath()
        plain().apply { color = col(CUR, FAINT_A * (0.5f + 0.5f * bk).toFloat()); strokeWidth = 1f }
        c.drawCircle(500f, 500f, ((DR - 12) * (0.9 + 0.1 * bk)).toFloat(), st)
        c.restore()
        if (lab > 0.003f) {
            letter.textSize = labSize; letter.letterSpacing = if (phone) 0.06f else 0.12f; letter.color = col(CUR, TEXT_A * lab)
            for ((j, ch) in listOf("N", "E", "S", "W").withIndex()) {
                val a = j * 90 * RAD; val x = 500 + (DR + 16) * sin(a); val y = 500 - (DR + 16) * cos(a); val q = G.rot(x, y)
                c.drawText(ch, q[0].toFloat(), (q[1] + 4).toFloat(), letter)
            }
        }

        // the glass thickening toward its edge
        fl.reset(); fl.isAntiAlias = true
        fl.shader = RadialGradient(500f, 500f, DR.toFloat(), intArrayOf(col(CUR, 0f), col(CUR, 0f), col(CUR, LIMB_A * skg())), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(500f, 500f, DR.toFloat(), fl); fl.shader = null
        // the sun's light on it, weaker with the sun on the far side; none in the mirror. Darkly a glow where the Sun
        // stands; Brightly a shade that deepens away from it (twice the glass's radius, clear to 0.12 of the way out,
        // 0.08 at its edge); between, each at its share
        val sv = if (mirror || sc.tier < 1) null else sky?.v?.get(0)
        if (sv != null) {
            val sp = P.at(sv, DR); val so = 0.45 + 0.55 * ease((sp[2] + 0.2) / 0.6); val lr = Math.round(DR * 0.62).toFloat()
            c.save(); c.clipPath(Path().apply { addCircle(500f, 500f, DR.toFloat(), Path.Direction.CW) })
            val glow = palette.glow; val shade = palette.shade
            if (glow > 0) {
                fl.shader = RadialGradient(sp[0].toFloat(), sp[1].toFloat(), lr, intArrayOf(col(CUR, (Palette.GLOW_A * so * glow).toFloat()), col(CUR, 0f)), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(sp[0].toFloat(), sp[1].toFloat(), lr, fl); fl.shader = null
            }
            if (shade > 0) {
                val sr = (DR * 2).toFloat()
                fl.shader = RadialGradient(sp[0].toFloat(), sp[1].toFloat(), sr, intArrayOf(col(CUR, 0f), col(CUR, 0f), col(CUR, (Palette.SHADE_A * so * shade).toFloat())), floatArrayOf(0f, Palette.SHADE_FROM, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(sp[0].toFloat(), sp[1].toFloat(), sr, fl); fl.shader = null
            }
            c.restore()
        }
        // the outline, coming up with the lean, and the window it sits behind (skWindow)
        plain().apply { color = col(CUR, (LINE_A * 0.9 * fk).toFloat()); strokeWidth = 2f }
        c.drawCircle(500f, 500f, DR.toFloat(), st)
        window(c, 500.0, 500.0, DR)
        sphLines(c, SKL, P, DR, fk)

        // the galaxy: the Milky Way's dots, the black hole's mark, the anticentre, and the Sun's path where no zodiac draws it (galDraw), under the bodies
        sc.galaxy.draw(c, sc, P, DR, f.time, phone, lab, sc.labShowing(f.time), word)

        // you, at the sphere's middle: the clearing and the rune, standing as the visitor stands (youDraw)
        sc.you.draw(G.big.tx, G.big.ty, G.uzs)
        sc.you.paint(c, f.time)

        if (sky == null) { if (sc.tier >= 3) sc.galaxy.planeNear(c, P, DR, sc.you.r, lab, phone, word); return }
        // each body: where it stands, how deep, which side; the line down to the card; then the body and its glyph
        val marks = sc.labels.marks
        for (j in Sky.PL.indices) {
            if (sc.tier < 2 && (sc.tier < 1 || j > 1)) { marks[j].on = false; continue }   // a body past the tier: the Sun and the Moon come at 1, the planets at 2
            val v = sky.v[j]; val fr = sky.fr[j]; val b = P.at(v, DR); val up = v[2] >= 0; val m = marks[j]
            val deep = 0.66 + 0.34 * ease((b[2] + 1) / 2)
            val op = ((if (up) 1 + 0.3 * min(0.0, b[2] - v[2] * P.cos) else Z_LOW + 0.2) * deep).toFloat()
            val far = if (sc.far[j]) b[2] < 0.03 else b[2] < -0.03   // skFar: some slack, so one on the edge does not come and go
            if (!sc.farSet[j]) { sc.farSet[j] = true; sc.far[j] = far; sc.farAt[j] = 0L }
            else if (far != sc.far[j]) { sc.far[j] = far; sc.farAt[j] = f.time }
            val kf = sc.farK(j, f.time)
            m.X = b[0]; m.Y = b[1]; m.depth = b[2]; m.r = fr.ext; m.far = far; m.on = true
            // the small sphere's own frame: its up where the body's up lands, mirrored on the near half
            val U = P.at(fr.up, 1.0); val W = P.at(fr.rt, 1.0)
            val ux = U[0] - 500; val uy = U[1] - 500; val wx = W[0] - 500; val wy = W[1] - 500; val ul = sqrt(ux * ux + uy * uy)
            if (ul > 0.04) { sc.ux[j] = ux / ul; sc.uy[j] = uy / ul; sc.hasU[j] = true }
            if (sc.hasU[j]) { val side = -sc.uy[j] * wx + sc.ux[j] * wy; if (abs(side) > 0.04 || sc.side[j] == 0) sc.side[j] = if (side < 0) -1 else 1 }
            // the line down to the card
            val g = P.at(doubleArrayOf(v[0], v[1], 0.0), DR); val dx = g[0] - b[0]; val dy = g[1] - b[1]; val len = sqrt(dx * dx + dy * dy); val r0 = fr.r + 2
            if (up && len > r0 + 1) {
                plain().apply { color = col(CUR, (FAINT_A * 0.9 * fk).toFloat()); strokeWidth = 0.8f }
                c.drawLine((b[0] + dx / len * r0).toFloat(), (b[1] + dy / len * r0).toFloat(), g[0].toFloat(), g[1].toFloat(), st)
            }
            c.save(); c.translate(b[0].toFloat(), b[1].toFloat())
            if (sc.hasU[j]) {
                val s = sc.side[j].toDouble(); val ax = sc.ux[j]; val ay = sc.uy[j]
                c.save(); c.concat(Matrix().apply { setValues(floatArrayOf((-ay * s).toFloat(), (-ax).toFloat(), 0f, (ax * s).toFloat(), (-ay).toFloat(), 0f, 0f, 0f, 1f)) })
                body(c, fr, op, kf); c.restore()
            }
            // its glyph, and the line out to it, while the glyphs show
            if (lab > 0.003f) glyphDraw(c, m, j, op, kf, lab, phone, if (sc.nameShows(j, f.time)) Sky.PL[j].first else null)
            c.restore()
        }
        // the galaxy's plane, its near half, over the bodies (#ws-mwn; galPlaneDraw), and its name
        if (sc.tier >= 3) sc.galaxy.planeNear(c, P, DR, sc.you.r, lab, phone, word)
        sc.layout(f.time, phone, labSize, letter, glyph, DR)
    }

    /**
     * The zodiac (Zodiac; zrPlace, zrDraw, zrFlat), drawn first, under the card and the sphere, as the page's ws-zr group
     * comes before them. Its signs give way to the compass letters, the clock's place and each other, and the houses'
     * numbers to the bodies as well, so the bodies are set where they stand first (skyDraw's places, which the page's
     * zrDraw reads from the frame before). The traditional chart's ten marks on its ring go with it.
     */
    private fun zodiacDraw(c: Canvas, sc: Scene, sky: SkyAt?, P: Proj, f: Frame, phone: Boolean, lab: Float, labSize: Float) {
        val Z = sc.zodiac; val marks = sc.labels.marks; val n = Sky.PL.size; val DR = sc.DR
        // the zodiac comes with its chart (the Astrology view's switch and a birth date) at every tier; without one, nothing of it
        fun shown(j: Int) = sc.tier >= 2 || (sc.tier >= 1 && j <= 1)   // a body the sky test's tier shows: the Sun and the Moon come at 1, the planets at 2
        if (!Z.at(f.time, sc.lat, sc.lon)) { for (k in 0 until n) marks[n + k].on = false; return }
        if (sky != null) for (j in 0 until n) { val b = P.at(sky.v[j], DR); val m = marks[j]; m.X = b[0]; m.Y = b[1]; m.r = sky.fr[j].ext; m.on = shown(j) }
        val fz = if (phone) 20.0 else 13.0; val hf = fz * 0.78
        val letters = (0 until 4).map { val a = it * 90 * RAD; sc.glass.rot(500 + (DR + 16) * sin(a), 500 - (DR + 16) * cos(a)) }
        val bods = giveWay().filter { marks[it].on }.map { doubleArrayOf(marks[it].X, marks[it].Y, marks[it].r + hf * 0.7) }   // the bodies, and the black hole's mark as Galaxy last set it
        Z.lay(P, DR, fz, labSize.toDouble(), letters, sc.clock.boxes(phone), bods, f.time, sc.glass.calm, sc.labShowing(f.time))
        Z.drawLines(c, f.time, sc.glass.calm)
        Z.drawLabels(c, lab, phone, f.time, sc.glass.calm, sc.signNamed(f.time), word)
        for (k in 0 until n) {   // the ring's marks: a dot where the body falls in the chart, and its glyph, placed by fitLabels
            val m = marks[n + k]
            if (!Z.flat || k >= Z.ringAt.size || !shown(k)) { m.on = false; continue }   // a body's mark on the ring only where the tier shows the body
            val q = Z.ringAt[k]; m.X = q[0]; m.Y = q[1]; m.r = 2.5; m.far = false; m.depth = 0.0; m.on = true
            val ma = Z.markAlpha(k, f.time, sc.glass.calm)   // in over four seconds when the ring is first drawn
            fl.reset(); fl.isAntiAlias = true; fl.color = col(ACC, ma); c.drawCircle(q[0].toFloat(), q[1].toFloat(), 2.5f, fl)
            if (lab > 0.003f) { c.save(); c.translate(q[0].toFloat(), q[1].toFloat()); glyphDraw(c, m, k, ma, 0f, lab, phone, if (sc.nameShows(m.id, f.time)) Sky.PL[k].first else null); c.restore() }
        }
    }

    /**
     * Which of Labels.marks a house's number gives way to, as to a body (zrDraw's bods, every mark not a seat): the ten
     * bodies, the black hole's mark and the five nearest galaxies. Never a seat: the band's, the plane's and the swarm's
     * names, the supergalactic circle's, nor the Sun's heading (the author, 2026-11-29: a house's number doesn't give
     * way to it; where neither can move, they overlap).
     */
    fun giveWay(): List<Int> = (0 until Sky.PL.size).toList() + Labels.GC + (Labels.NG until Labels.NG + Labels.NG_N).toList()

    /** skWindow: the bezel just outside the glass, and the glint inside its upper left. Both belong to the panel. */
    fun window(c: Canvas, cx: Double, cy: Double, r: Double) {
        val b = max(3.0, r * 0.02); val g = r - max(4.0, r * 0.045)
        plain().apply { color = col(CUR, FAINT_A); strokeWidth = 1f }
        c.drawCircle(cx.toFloat(), cy.toFloat(), (r + b).toFloat(), st)
        plain().apply { color = col(CUR, TEXT_A * (if (mirror) 0.25f else 0.4f)); strokeWidth = 1.4f; strokeCap = Paint.Cap.ROUND }
        c.drawArc(RectF((cx - g).toFloat(), (cy - g).toFloat(), (cx + g).toFloat(), (cy + g).toFloat()), -62f - 90f, 34f, false, st)   // -62 to -28 degrees clockwise from twelve
    }

    private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k

    /** One body's small sphere, from its Ops, at the group's opacity op and kf of the way to its far-side look. */
    private fun body(c: Canvas, fr: Art, op: Float, kf: Float) {
        for (o in fr.ops) {
            if (o.clip != null) { c.save(); if (o.out) c.clipOutPath(o.clip) else c.clipPath(o.clip) }
            when (o.ink) {
                Ink.BH -> { fl.reset(); fl.isAntiAlias = true; val a = op * (if (mirror) 0.6f else lerp(1f, 0.45f, kf))
                    fl.shader = RadialGradient(0f, 0f, max(0.01f, o.r), intArrayOf(col(ACC, 0.85f * a), col(ACC, 0.42f * a), col(ACC, 0f)), floatArrayOf(0f, 0.37f, 1f), Shader.TileMode.CLAMP)
                    c.drawPath(o.path, fl); fl.shader = null }
                Ink.SKG -> { fl.reset(); fl.isAntiAlias = true
                    fl.shader = RadialGradient(0f, 0f, max(0.01f, o.r), intArrayOf(col(CUR, 0f), col(CUR, 0f), col(CUR, LIMB_A * op * skg())), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
                    c.drawPath(o.path, fl); fl.shader = null }
                else -> {
                    val s = STYLE.getValue(o.ink)
                    val fillA = lerp(if (o.ink == Ink.BL) o.bo else s.fill, s.fillFar, kf) * op
                    if (fillA > 0.002f) { fl.reset(); fl.isAntiAlias = true; fl.color = col(if (o.ink == Ink.BK) GROUND else ACC, fillA); c.drawPath(o.path, fl) }
                    val sA = lerp(s.stroke, s.strokeFar, kf) * op
                    if (sA > 0.002f && s.w > 0) {
                        plain().apply { color = col(ACC, sA); strokeWidth = s.w; strokeCap = if (o.ink == Ink.BF || o.ink == Ink.BF_THIN) Paint.Cap.ROUND else Paint.Cap.BUTT; strokeJoin = Paint.Join.ROUND
                            if (s.dash || (o.ink == Ink.BS && kf > 0.5f)) pathEffect = DashPathEffect(floatArrayOf(1.3f, 1.9f), 0f) }
                        c.drawPath(o.path, st)
                    }
                }
            }
            if (o.clip != null) c.restore()
        }
    }

    /** styles.css, "The bodies as small spheres": fill and stroke strength near and far, the stroke's weight, dashed. */
    private class Style(val fill: Float, val fillFar: Float, val w: Float, val stroke: Float, val strokeFar: Float, val dash: Boolean)
    private val STYLE = mapOf(
        Ink.BL to Style(0.3f, 0f, 0.9f, 0f, 0.9f, false), Ink.BG to Style(0.1f, 0.1f, 0.7f, 0.45f, 0.45f, false),
        Ink.BB to Style(0.26f, 0.07f, 0.5f, 0f, 0.75f, true), Ink.BR to Style(0.2f, 0.07f, 0.5f, 0f, 0.75f, true),
        Ink.BB2 to Style(0.14f, 0.04f, 0.5f, 0f, 0.55f, true), Ink.BR2 to Style(0.13f, 0.04f, 0.5f, 0f, 0.55f, true),
        Ink.BR3 to Style(0.06f, 0.04f, 0.5f, 0f, 0.35f, true), Ink.BK to Style(0.5f, 0f, 0.5f, 0f, 0.55f, true),
        Ink.BW to Style(1f, 0f, 0.5f, 0f, 0.75f, true), Ink.BS to Style(0.85f, 0f, 0.6f, 1f, 1f, false),
        Ink.BF to Style(0f, 0f, 0.9f, 0.8f, 0.8f, false), Ink.BF_THIN to Style(0f, 0f, 0.5f, 0.6f, 0.6f, false),
        Ink.BO to Style(0f, 0f, 1.1f, 1f, 1f, false))

    /** A body's glyph and the line out to it: solid in front, dashed and thinner the further back. Near: filled; far: hollow. */
    private fun glyphDraw(c: Canvas, m: Mark, j: Int, op: Float, kf: Float, lab: Float, phone: Boolean, name: String?) {
        val ld = Labels.lead(m)
        val back = max(0.0, -m.depth); val sg = ease(back / 0.1); val gap = 4 * (0.4 * sg + 0.22 * min(1.0, back / 0.77))
        if (ld != null) {
            plain().apply { color = col(CUR, TEXT_A * 0.75f * lab * op); strokeWidth = (0.9 - 0.25 * sg).toFloat(); strokeCap = Paint.Cap.ROUND
                if (gap >= 0.02) pathEffect = DashPathEffect(floatArrayOf((4 - gap).toFloat(), gap.toFloat()), 0f) }
            c.drawLine(ld[0], ld[1], ld[2], ld[3], st)
        }
        glyph.textSize = m.f.toFloat()
        if (name != null) { nameDraw(c, m, name, op, kf, lab, phone); return }
        val t = Sky.PL[j].second + "︎"
        val fillA = lerp(1f, 0f, kf) * TEXT_A * lab * op
        if (fillA > 0.002f) { glyph.style = Paint.Style.FILL; glyph.color = col(CUR, fillA); c.drawText(t, m.ox.toFloat(), m.oy.toFloat(), glyph) }
        glyph.style = Paint.Style.STROKE; glyph.strokeWidth = lerp(if (phone) 0.7f else 0.45f, if (phone) 1.4f else 0.9f, kf); glyph.color = col(CUR, TEXT_A * lab * op)
        c.drawText(t, m.ox.toFloat(), m.oy.toFloat(), glyph)
        glyph.style = Paint.Style.FILL
    }

    /**
     * nameSet and nameAnchor: a body's name in place of its glyph (.lab.nm: 11px DM Mono, uppercase, 0.12em; 21px and
     * 0.06em on a phone). Its middle sits on the glyph's middle, and it grows away from its body: both ways above or
     * below it, from the glyph's near edge beside it. Nothing else moves to make room (voice ruling FC 44); a name may
     * cover a neighbour for its seven seconds. Near, filled; far, hollow, as the glyphs are.
     */
    private fun nameDraw(c: Canvas, m: Mark, name: String, op: Float, kf: Float, lab: Float, phone: Boolean) {
        val gm = glyph.fontMetrics; val cg = (gm.ascent + gm.descent) / 2
        word.textSize = if (phone) 21f else 11f; word.letterSpacing = if (phone) 0.06f else 0.12f
        val nm = word.fontMetrics; val y = (m.oy + cg - (nm.ascent + nm.descent) / 2).toFloat()
        val sx = Labels.SX[m.slot % 8]
        val x: Float
        if (sx == 0) { word.textAlign = Paint.Align.CENTER; x = m.ox.toFloat() }
        else if (sx > 0) { word.textAlign = Paint.Align.LEFT; x = (m.ox - m.w / 2).toFloat() }
        else { word.textAlign = Paint.Align.RIGHT; x = (m.ox + m.w / 2).toFloat() }
        val t = name.uppercase()
        val fillA = lerp(1f, 0f, kf) * TEXT_A * lab * op
        if (fillA > 0.002f) { word.style = Paint.Style.FILL; word.color = col(CUR, fillA); c.drawText(t, x, y, word) }
        val sA = kf * TEXT_A * lab * op
        if (sA > 0.002f) { word.style = Paint.Style.STROKE; word.strokeWidth = if (phone) 1.4f else 0.7f; word.color = col(CUR, sA); c.drawText(t, x, y, word) }
        word.style = Paint.Style.FILL; word.textAlign = Paint.Align.LEFT
    }

    /**
     * The calibration square (#ws-cal, ui.js line "the one square thing on the glass"): under the dial at (500, 822),
     * 1.3 times as large on a phone, unturned by the card. A square, a short line down and a bent needle, which sways as
     * the page's does (ws-sway) on the glass's own running time (Scene.sway). See Cal.
     */
    private fun calDraw(c: Canvas, sc: Scene, now: Long, phone: Boolean) {
        val a = sc.cal.alpha(now, sc.labClass(now)); if (a < 0.003f) return
        c.save(); c.translate(500f, 822f); if (phone) c.scale(1.3f, 1.3f)
        plain().apply { color = col(CUR, LINE_A * a); strokeWidth = 1.2f }
        c.drawRect(-14f, -14f, 14f, 14f, st); c.drawLine(0f, 0f, -1.5f, 9f, st)
        c.save(); c.rotate(sc.sway().toFloat())   // ws-sway: -16 to 14 degrees and back, 28 seconds each way; none under reduced motion
        plain().apply { color = col(ACC, a); strokeWidth = 2f; strokeCap = Paint.Cap.ROUND }
        c.drawLine(0f, 0f, 5.5f, -8.5f, st); c.restore()
        fl.reset(); fl.isAntiAlias = true; fl.color = col(ACC, a); c.drawCircle(0f, 0f, 1.6f, fl)
        c.restore()
    }

    /** The wallpaper's buttons along the top, in screen pixels (Buttons), coming and going with the labels. */
    private fun buttonsDraw(c: Canvas, sc: Scene, w: Int, f: Frame) {
        val B = sc.buttons; B.settle(f.time); B.lay(w, f.dens, word, f.time)
        val a = sc.labelAlpha(f.time); if (a < 0.003f) return
        val d = f.dens; val fm = word.fontMetrics
        word.style = Paint.Style.FILL; word.textAlign = Paint.Align.LEFT
        var lastEnd = -1f   // where the last word's letters end
        for (b in B.row) {
            val x = b.box; if (x.isEmpty) continue
            val base = x.centerY() - (fm.ascent + fm.descent) / 2
            val t = b.text.uppercase(); val tw = word.measureText(t) - word.letterSpacing * word.textSize
            if (lastEnd >= 0 && !b.right) {   // the faint dot between two words, in the middle of the space between their letters
                word.color = col(CUR, FAINT_A * 1.6f * a); word.textAlign = Paint.Align.CENTER
                c.drawText("\u00B7", (lastEnd + x.left) / 2, base, word); word.textAlign = Paint.Align.LEFT
            }
            if (!b.right) lastEnd = x.left + tw
            val wait = B.busy && b.id == Buttons.RECENTER
            word.color = col(CUR, TEXT_A * a * (if (wait) 0.55f else 1f))
            c.drawText(t, x.left, base, word)
            val uy = base + Buttons.UNDER * d   // dotted underline: pressable; solid and brighter: on
            plain().apply { color = col(CUR, (if (b.pressed) LINE_A * 1.4f else LINE_A * 0.8f) * a); strokeWidth = d
                if (!b.pressed) pathEffect = DashPathEffect(floatArrayOf(1f * d, 2f * d), 0f) }
            c.drawLine(x.left, uy, x.left + tw, uy, st)
        }
    }


    // ---------------------------------------------------------------- Mirror and AR
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vignette = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glassW = 0; private var glassH = 0
    @JvmField val GLASS_BG = Color.rgb(5, 5, 5)

    /**
     * #ws-glass: the camera's picture behind the whole glass, filling the screen (object-fit: cover), mirrored for
     * Mirror and not for AR, darkened like obsidian (Camera.cssFilter), on #050505, with its ::after over it: one soft
     * sheen up at the left and the vignette darkening to the edges. It fades in over four seconds from the first picture
     * and out over four once put away (the picture itself goes at once: the camera is let go then).
     */
    private fun glassDraw(c: Canvas, w: Int, h: Int, sc: Scene, now: Long) {
        val L = sc.lens ?: return
        val a = L.glassA(now); if (a < 0.003f) return
        if (w != glassW || h != glassH) {
            glassW = w; glassH = h
            // radial-gradient(ellipse 60% 45% at 30% 22%, rgba(255, 250, 240, 0.05), transparent 70%)
            sheen.shader = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(13, 255, 250, 240), Color.argb(0, 255, 250, 240)), floatArrayOf(0f, 0.7f), Shader.TileMode.CLAMP)
                .apply { setLocalMatrix(Matrix().apply { setScale(0.6f * w, 0.45f * h); postTranslate(0.3f * w, 0.22f * h) }) }
            // radial-gradient(ellipse at center, transparent 45%, rgba(5, 5, 5, 0.75) 100%): the ellipse through the corners
            vignette.shader = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(0, 5, 5, 5), Color.argb(0, 5, 5, 5), Color.argb(191, 5, 5, 5)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
                .apply { setLocalMatrix(Matrix().apply { setScale(w / 2f * sqrt(2f), h / 2f * sqrt(2f)); postTranslate(w / 2f, h / 2f) }) }
        }
        c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (a * 255).toInt())
        c.drawColor(GLASS_BG)
        if (L.showing) sc.picture?.paint(c, w, h, !L.rear, Camera.PAINT)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), sheen)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vignette)
        c.restore()
    }

    private val say = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC) }

    /** #ws-msg: italic serif, 34px (26 on a phone), line height 1.3, in the middle of the screen with 24px all round. */
    private fun msgDraw(c: Canvas, sc: Scene, w: Int, h: Int, f: Frame) {
        val L = sc.lens ?: return; val t = L.msg ?: return
        val a = L.msgA(f.time); if (a < 0.003f) return
        val d = f.dens; say.textSize = (if (phone(w, h, d)) 26f else 34f) * d; say.color = col(CUR, TEXT_A * a)
        val pad = 24 * d; val lw = (w - 2 * pad).toInt(); if (lw <= 0) return
        val fm = say.fontMetrics; val add = 1.3f * say.textSize - (fm.descent - fm.ascent)
        val lay = StaticLayout.Builder.obtain(t, 0, t.length, say, lw).setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(add, 1f).setIncludePad(false).build()
        c.save(); c.translate(pad, (h - lay.height) / 2f); lay.draw(c); c.restore()
    }
}
