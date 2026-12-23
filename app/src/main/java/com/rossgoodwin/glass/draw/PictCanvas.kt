package com.rossgoodwin.glass.draw

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.Align
import com.rossgoodwin.glass.core.draw.Blend
import com.rossgoodwin.glass.core.draw.Cap
import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.Face
import com.rossgoodwin.glass.core.draw.Fill
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Join
import com.rossgoodwin.glass.core.draw.PathEl
import com.rossgoodwin.glass.core.draw.Pen
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.Stop
import com.rossgoodwin.glass.core.draw.Words
import com.rossgoodwin.glass.core.draw.advances
import com.rossgoodwin.glass.sky.Picture
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Core's drawing operations (core/draw's Pict) on an Android canvas: a picture written in core comes as a Pict and is
 * drawn here, on a screen's canvas, a bitmap's or a PDF page's. Paths fill by the winding rule; a layer is drawn on
 * its own and laid down at its alpha; Save and Restore keep the transform, the clip and the blend.
 *
 * Words are set with their baseline at y. Letter spacing goes after every letter, and a centered or right-aligned
 * line counts the spacing after its last letter, as core lays its pictures out (Pict.kt): Android puts half of each
 * letter's spacing before it, so a line is drawn half a spacing to the left of where Android would start it. A face
 * that core measures by a table (the certificate's four) keeps its own kerning when it is set with no letter spacing;
 * every other line is set without kerning, as the glass's faces have always been.
 *
 * A frame of the flight is thousands of dots in a few paths. A path that is only circles is drawn as circles (or as
 * round points where they are one size), and nothing is allocated for it, so a frame makes little for the collector.
 */

/** The faces a picture's words are set in. The glass's three come from its own picture; the certificate's four are
 *  read from the app's assets when one is first asked for, and the system's serif stands in where a file is missing. */
class PictFaces(
    val mono: Typeface = Picture.mono, val clock: Typeface = Picture.cond, val figure: Typeface = Picture.cond300,
    val glyph: Typeface = Typeface.DEFAULT, private val assets: android.content.res.AssetManager? = null,
) {
    private val diploma = HashMap<Face, Typeface>()

    private fun load(face: Face, file: String, or: Typeface): Typeface = diploma.getOrPut(face) {
        try { assets?.let { Typeface.createFromAsset(it, "fonts/$file.ttf") } ?: or } catch (e: RuntimeException) { or }
    }

    @Synchronized fun of(f: Face): Typeface = when (f) {
        Face.MONO -> mono
        Face.CLOCK -> clock
        Face.FIGURE -> figure
        Face.GLYPH -> glyph
        Face.BLACKLETTER -> load(f, BLACKLETTER, Typeface.create(Typeface.SERIF, Typeface.BOLD))
        Face.SERIF -> load(f, SERIF, Typeface.SERIF)
        Face.SERIF_ITALIC -> load(f, SERIF_ITALIC, Typeface.create(Typeface.SERIF, Typeface.ITALIC))
        Face.SCRIPT -> load(f, SCRIPT, Typeface.create(Typeface.SERIF, Typeface.ITALIC))
    }

    companion object {
        const val BLACKLETTER = "manufacturing-consent-400"
        const val SERIF = "eb-garamond-400"
        const val SERIF_ITALIC = "eb-garamond-400-italic"
        const val SCRIPT = "pinyon-script-400"
        /** The file each certificate face is read from, without its ending. */
        val files: Map<Face, String> = mapOf(Face.BLACKLETTER to BLACKLETTER, Face.SERIF to SERIF, Face.SERIF_ITALIC to SERIF_ITALIC, Face.SCRIPT to SCRIPT)

        @Volatile private var one: PictFaces? = null
        /** The app's faces, the certificate's among them. */
        fun of(c: Context): PictFaces = one ?: synchronized(this) { one ?: PictFaces(assets = c.applicationContext.assets).also { one = it } }
    }
}

object PictCanvas {
    fun color(c: RGBA): Int = Color.argb(c.a.toFloat().coerceIn(0f, 1f), c.r.toFloat().coerceIn(0f, 1f), c.g.toFloat().coerceIn(0f, 1f), c.b.toFloat().coerceIn(0f, 1f))

    /** An Android color as the pictures take one. */
    fun rgba(argb: Int): RGBA = RGBA(Color.red(argb) / 255.0, Color.green(argb) / 255.0, Color.blue(argb) / 255.0, Color.alpha(argb) / 255.0)

    fun path(p: GPath, out: Path = Path()): Path {
        out.rewind()
        for (e in p.els) when (e) {
            is PathEl.Move -> out.moveTo(e.x.toFloat(), e.y.toFloat())
            is PathEl.Line -> out.lineTo(e.x.toFloat(), e.y.toFloat())
            is PathEl.Curve -> out.cubicTo(e.c1x.toFloat(), e.c1y.toFloat(), e.c2x.toFloat(), e.c2y.toFloat(), e.x.toFloat(), e.y.toFloat())
            is PathEl.Circle -> out.addCircle(e.x.toFloat(), e.y.toFloat(), e.r.toFloat(), Path.Direction.CW)
            PathEl.Close -> out.close()
        }
        return out
    }

    fun matrix(m: Affine): Matrix = Matrix().apply {
        setValues(floatArrayOf(m.a.toFloat(), m.c.toFloat(), m.tx.toFloat(), m.b.toFloat(), m.d.toFloat(), m.ty.toFloat(), 0f, 0f, 1f))
    }

    /** The picture drawn at the canvas's origin, one unit to the canvas's unit. */
    fun draw(c: Canvas, p: Pict, faces: PictFaces = PictFaces()) { Player(faces).draw(c, p.ops) }

    /** The same with the glass's mono face named, as the first of these was called. */
    fun draw(c: Canvas, p: Pict, mono: Typeface) { draw(c, p, PictFaces(mono = mono)) }

    /** The picture as a bitmap, `scale` pixels to its unit, clear where nothing is drawn. */
    fun bitmap(p: Pict, scale: Double = 1.0, faces: PictFaces = PictFaces()): Bitmap {
        val b = Bitmap.createBitmap(max(1, (p.w * scale).roundToInt()), max(1, (p.h * scale).roundToInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(scale.toFloat(), scale.toFloat())
        draw(c, p, faces)
        return b
    }

    fun bitmap(p: Pict, scale: Double, mono: Typeface): Bitmap = bitmap(p, scale, PictFaces(mono = mono))

    /** Where a line's first letter starts and how wide the line is, as core counts it: `paint` set for the line. */
    fun start(w: Words, paint: Paint): Float {
        val width = paint.measureText(w.text)
        return when (w.align) { Align.LEFT -> w.x.toFloat(); Align.CENTER -> w.x.toFloat() - width / 2; Align.RIGHT -> w.x.toFloat() - width }
    }

    /** The paint set for a line of words: its face, size, spacing and kerning rule. Color and style are the caller's. */
    fun set(paint: Paint, w: Words, faces: PictFaces) {
        paint.typeface = faces.of(w.face); paint.textSize = w.size.toFloat(); paint.letterSpacing = w.spacing.toFloat()
        paint.textAlign = Paint.Align.LEFT
        paint.fontFeatureSettings = if (w.spacing != 0.0 || w.face.advances == null) "'kern' 0, 'liga' 0, 'clig' 0" else null
    }

    /** One player keeps its paint, its path and its buffers between pictures: a screen that draws every frame holds
     *  one. Not for two threads at once. */
    class Player(val faces: PictFaces = PictFaces()) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val scratch = Path()
        private var points = FloatArray(1024)
        private var blend = Blend.NORMAL
        private val blends = ArrayList<Blend>()
        private val add = PorterDuffXfermode(PorterDuff.Mode.ADD)
        private val out = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        private val into = PorterDuffXfermode(PorterDuff.Mode.DST_IN)

        fun draw(c: Canvas, ops: List<DrawOp>) {
            blend = Blend.NORMAL; blends.clear()
            val n = c.save()
            ops(c, ops)
            c.restoreToCount(n)
        }

        private fun fresh(style: Paint.Style) {
            paint.reset(); paint.isAntiAlias = true; paint.style = style
            paint.xfermode = when (blend) {
                Blend.NORMAL -> null
                Blend.PLUS_LIGHTER -> add
                Blend.DESTINATION_OUT -> out
                Blend.DESTINATION_IN -> into
            }
        }

        private fun shader(f: Fill): Shader? {
            fun colors(s: List<Stop>) = IntArray(s.size) { color(s[it].color) }
            fun places(s: List<Stop>) = FloatArray(s.size) { s[it].at.toFloat() }
            return when (f) {
                is Fill.Solid -> null
                is Fill.Radial -> if (f.stops.size < 2 || f.r <= 0) null else
                    RadialGradient(f.cx.toFloat(), f.cy.toFloat(), f.r.toFloat(), colors(f.stops), places(f.stops), Shader.TileMode.CLAMP)
                        .also { s -> f.space?.let { s.setLocalMatrix(matrix(it)) } }
                is Fill.Linear -> if (f.stops.size < 2) null else
                    LinearGradient(f.x0.toFloat(), f.y0.toFloat(), f.x1.toFloat(), f.y1.toFloat(), colors(f.stops), places(f.stops), Shader.TileMode.CLAMP)
                        .also { s -> f.space?.let { s.setLocalMatrix(matrix(it)) } }
            }
        }

        /** A path that is only circles, drawn as circles: one call where they are one size. True if it was. */
        private fun dots(c: Canvas, p: GPath): Boolean {
            val els = p.els; val n = els.size
            if (n == 0) return true
            val first = els[0] as? PathEl.Circle ?: return false
            var same = true
            for (i in 1 until n) { val e = els[i] as? PathEl.Circle ?: return false; if (same && abs(e.r - first.r) > 1e-9) same = false }
            if (same && n > 1) {
                if (points.size < n * 2) points = FloatArray(n * 2)
                for (i in 0 until n) { val e = els[i] as PathEl.Circle; points[i * 2] = e.x.toFloat(); points[i * 2 + 1] = e.y.toFloat() }
                paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND; paint.strokeWidth = (first.r * 2).toFloat()
                c.drawPoints(points, 0, n * 2, paint)
            } else {
                for (i in 0 until n) { val e = els[i] as PathEl.Circle; c.drawCircle(e.x.toFloat(), e.y.toFloat(), e.r.toFloat(), paint) }
            }
            return true
        }

        private fun ops(c: Canvas, list: List<DrawOp>) {
            for (o in list) when (o) {
                DrawOp.Save -> { c.save(); blends.add(blend) }
                DrawOp.Restore -> { if (blends.isNotEmpty()) { c.restore(); blend = blends.removeAt(blends.size - 1) } }
                is DrawOp.Transform -> c.concat(matrix(o.m))
                is DrawOp.Clip -> if (o.inverse) c.clipOutPath(path(o.path)) else c.clipPath(path(o.path))
                is DrawOp.SetBlend -> blend = o.blend
                is DrawOp.FillPath -> {
                    fresh(Paint.Style.FILL)
                    val f = o.fill
                    if (f is Fill.Solid) {
                        paint.color = color(f.color)
                        if (!dots(c, o.path)) c.drawPath(path(o.path, scratch), paint)
                    } else {
                        val s = shader(f)
                        if (s != null) { paint.color = Color.BLACK; paint.shader = s }
                        else paint.color = color((f as? Fill.Radial)?.stops?.lastOrNull()?.color ?: (f as? Fill.Linear)?.stops?.lastOrNull()?.color ?: RGBA(0.0, 0.0, 0.0, 0.0))
                        c.drawPath(path(o.path, scratch), paint)
                    }
                }
                is DrawOp.StrokePath -> {
                    fresh(Paint.Style.STROKE)
                    stroke(o.pen)
                    c.drawPath(path(o.path, scratch), paint)
                }
                is DrawOp.Text -> {
                    val w = o.words
                    fresh(Paint.Style.FILL)
                    set(paint, w, faces)
                    // Android leads each letter with half its spacing: taken back, so the first letter starts the line
                    val x = start(w, paint) - (w.spacing * w.size / 2).toFloat(); val y = w.y.toFloat()
                    w.fill?.let { paint.style = Paint.Style.FILL; paint.color = color(it); c.drawText(w.text, x, y, paint) }
                    w.stroke?.let { paint.style = Paint.Style.STROKE; stroke(it); c.drawText(w.text, x, y, paint) }
                }
                is DrawOp.Layer -> {
                    val n = c.saveLayerAlpha(null, (o.alpha.coerceIn(0.0, 1.0) * 255).roundToInt())
                    val was = blend; val held = ArrayList(blends); blend = Blend.NORMAL; blends.clear()
                    ops(c, o.ops)
                    blend = was; blends.clear(); blends.addAll(held)
                    c.restoreToCount(n)
                }
            }
        }

        private fun stroke(pen: Pen) {
            paint.color = color(pen.color); paint.strokeWidth = pen.w.toFloat()
            paint.strokeCap = when (pen.cap) { Cap.ROUND -> Paint.Cap.ROUND; Cap.SQUARE -> Paint.Cap.SQUARE; Cap.BUTT -> Paint.Cap.BUTT }
            paint.strokeJoin = if (pen.join == Join.ROUND) Paint.Join.ROUND else Paint.Join.MITER
            val d = pen.dash
            paint.pathEffect = if (d != null && d.size >= 2 && d.size % 2 == 0 && d.any { it > 0 }) DashPathEffect(FloatArray(d.size) { d[it].toFloat() }, 0f) else null
        }
    }
}
