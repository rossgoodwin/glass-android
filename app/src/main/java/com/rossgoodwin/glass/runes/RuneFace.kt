package com.rossgoodwin.glass.runes

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneDrawing
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.RuneKeyLayout
import com.rossgoodwin.glass.core.runes.RuneMark
import com.rossgoodwin.glass.core.runes.RuneMorph
import com.rossgoodwin.glass.core.runes.RunePoint
import com.rossgoodwin.glass.core.runes.drawing
import kotlin.math.min

/*
 * Runes on a Compose canvas, from the engine's own shapes (core's RuneDrawing and RuneMorph.Frame).
 *
 * RuneInk gathers any number of runes into a handful of paths: every stroke's outline in one, every joint in another
 * (the two can wind opposite ways and would cancel in one path), the dots in a third, and the stroked lines (round
 * ends, and every ring) one path per line width. So a whole ledger of runes is a few draw calls, built once.
 */
class RuneInk {
    private val outlines = Path()
    private val joints = Path()
    private val marks = Path()
    private val strokes = HashMap<Float, Path>()
    private val rings = HashMap<Float, Path>()

    /** A rune's drawing laid with its 100-unit box's top left at (left, top), size across. */
    fun add(d: RuneDrawing, left: Float, top: Float, size: Float): RuneInk {
        val k = size / 100f
        fun x(p: RunePoint) = left + p.x.toFloat() * k
        fun y(p: RunePoint) = top + p.y.toFloat() * k
        fun poly(path: Path, pts: List<RunePoint>) {
            if (pts.isEmpty()) return
            path.moveTo(x(pts[0]), y(pts[0]))
            for (i in 1 until pts.size) path.lineTo(x(pts[i]), y(pts[i]))
            path.close()
        }
        for (o in d.outlines) poly(outlines, o)
        for (j in d.joints) poly(joints, j)
        val w = d.width.toFloat() * k
        if (d.segments.isNotEmpty()) {
            val p = strokes.getOrPut(w) { Path() }
            for (s in d.segments) {
                p.moveTo(x(s.start), y(s.start))
                val c = s.control
                if (c != null) p.quadraticTo(x(c), y(c), x(s.end), y(s.end)) else p.lineTo(x(s.end), y(s.end))
            }
        }
        d.ring?.let { r ->
            val rad = r.radius.toFloat() * k
            rings.getOrPut(w) { Path() }.addOval(Rect(x(r.centre) - rad, y(r.centre) - rad, x(r.centre) + rad, y(r.centre) + rad))
        }
        when (val m = d.mark) {
            is RuneMark.Disc -> { val rad = m.radius.toFloat() * k; marks.addOval(Rect(x(m.centre) - rad, y(m.centre) - rad, x(m.centre) + rad, y(m.centre) + rad)) }
            is RuneMark.Square -> { val s = m.side.toFloat() * k; marks.addRect(Rect(x(m.origin), y(m.origin), x(m.origin) + s, y(m.origin) + s)) }
            null -> {}
        }
        return this
    }

    fun draw(scope: DrawScope, color: Color) = with(scope) {
        if (!outlines.isEmpty) drawPath(outlines, color)
        if (!joints.isEmpty) drawPath(joints, color)
        if (!marks.isEmpty) drawPath(marks, color)
        for ((w, p) in strokes) drawPath(p, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        for ((w, p) in rings) drawPath(p, color, style = Stroke(w))
    }
}

/** One frame of a rune on the move (the dance), its 100-unit box centred at centre, size across. */
fun DrawScope.drawRuneFrame(f: RuneMorph.Frame, centre: Offset, size: Float, color: Color) {
    if (size <= 0f) return
    val k = size / 100f; val left = centre.x - size / 2; val top = centre.y - size / 2
    fun x(p: RunePoint) = left + p.x.toFloat() * k
    fun y(p: RunePoint) = top + p.y.toFloat() * k
    val w = f.width.toFloat() * k
    f.ghost?.let { g ->
        // the faint copy in a layer of its own, so where its shapes overlap it stays one strength
        drawIntoCanvas { c ->
            c.saveLayer(Rect(left, top, left + size, top + size), Paint().apply { alpha = RuneMorph.Frame.GHOST_ALPHA.toFloat() })
            RuneInk().add(g, left, top, size).draw(this, color)
            c.restore()
        }
    }
    if (f.strokes.isNotEmpty()) {
        val p = Path()
        for (s in f.strokes) {
            val q = s.control ?: s.start
            p.moveTo(x(s.start), y(s.start)); p.quadraticTo(x(q), y(q), x(s.end), y(s.end))
        }
        drawPath(p, color, style = Stroke(w, cap = if (f.round) StrokeCap.Round else StrokeCap.Butt, join = if (f.round) StrokeJoin.Round else StrokeJoin.Miter))
    }
    for (a in f.corners) drawRect(color, Offset(x(a) - w / 2, y(a) - w / 2), Size(w, w))
    f.ring?.let { drawCircle(color, it.radius.toFloat() * k, Offset(x(it.centre), y(it.centre)), style = Stroke(w)) }
    when (val m = f.mark) {
        is RuneMark.Disc -> drawCircle(color, m.radius.toFloat() * k, Offset(x(m.centre), y(m.centre)))
        is RuneMark.Square -> drawRect(color, Offset(x(m.origin), y(m.origin)), Size(m.side.toFloat() * k, m.side.toFloat() * k))
        null -> {}
    }
}

/** A rune standing still, filling the space it is given (FILL of its shorter side), in the content colour. */
@Composable
fun RuneFace(rune: Rune, ends: RuneEnds, weight: Double, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    Spacer(modifier.drawWithCache {
        val s = min(size.width, size.height) * RuneKeyLayout.FILL.toFloat()
        val ink = RuneInk().add(rune.drawing(weight = weight, ends = ends), (size.width - s) / 2, (size.height - s) / 2, s)
        onDrawBehind { ink.draw(this, color) }
    })
}
