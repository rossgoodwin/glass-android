package com.rossgoodwin.glass.lines

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.Align
import com.rossgoodwin.glass.core.draw.Cap
import com.rossgoodwin.glass.core.draw.Face
import com.rossgoodwin.glass.core.draw.Join
import com.rossgoodwin.glass.core.draw.Pen
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.Words
import com.rossgoodwin.glass.core.lines.LinesMotion
import com.rossgoodwin.glass.core.lines.LinesPath
import com.rossgoodwin.glass.core.lines.LinesPrint
import com.rossgoodwin.glass.core.lines.LinesTreePicture
import com.rossgoodwin.glass.draw.PictCanvas
import kotlin.math.max
import kotlin.math.min

/** A clock for a picture that moves: bumps every frame while `running`, and stands still otherwise. */
@Composable
private fun frames(running: Boolean): Long {
    var at by remember { mutableLongStateOf(0L) }
    LaunchedEffect(running) { if (running) while (true) withFrameNanos { at = it } }
    return at
}

fun Color.rgba(): RGBA = PictCanvas.rgba(toArgb())

/** The corners' fade: when they last changed their showing, and from what. */
private class Readouts { var on = false; var from = 0.0; var at = -10_000.0 }

/*
 * Lines' frame on screen: the print's picture (LinesPicture: the field, the walk so far, the four lines, the
 * pictures) drawn every frame the page's clock runs (LinesPrint.frame), in Glass's look: the glass's ground and its
 * ink. The four readouts sit in the frame's corners as the page's do (the count of forks always; the rest with a
 * whole frame, fading in over 1.6 s), in the glass's mono face. With animations removed the print is still and draws
 * only when something changes. Off the screen, Compose asks for no frames, and nothing moves.
 */
@Composable
fun LinesPrintView(host: LinesWalkHost, ground: Color, ink: Color, modifier: Modifier = Modifier) {
    val tick = frames(!host.still)
    val ro = remember { Readouts() }
    val says = stringResource(R.string.lines_frame, host.print.roFork).also { host.turns }
    Canvas(modifier.aspectRatio(1f).semantics { contentDescription = says; role = Role.Image }) {
        tick; host.turns; host.shot
        val d = density
        val w = (size.width / d).toDouble(); val h = (size.height / d).toDouble()
        if (w <= 0 || h <= 0) return@Canvas
        val P = host.print; val pic = host.picture
        P.resize(w, h)
        val ms = System.currentTimeMillis().toDouble()
        P.frame(ms)
        val cur = ink.rgba()
        pic.ground = ground.rgba(); pic.ink = cur; pic.grey = cur.at(cur.a * 0.55)
        val g = pic.draw(ms)
        corners(g, P, ro, ms, w, cur, host.still)
        drawRect(ground)
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            n.save(); n.scale(d, d)
            PictCanvas.draw(n, g)
            n.restore()
        }
    }
}

private fun roOp(ro: Readouts, ms: Double, still: Boolean): Double {
    val p = if (still) 1.0 else min(1.0, max(0.0, (ms - ro.at) / 1600))
    val e = LinesMotion.ease("ease", p)
    return ro.from + ((if (ro.on) 1.0 else 0.0) - ro.from) * e
}

/** The page's four readouts: the count of forks top left (always), the walk's last answers top right, its clock
 *  bottom left and the milestone bottom right, once the frame is whole. */
private fun corners(g: Pict, P: LinesPrint, ro: Readouts, ms: Double, w: Double, ink: RGBA, still: Boolean) {
    val on = P.readoutsOn
    if (on != ro.on) { val now = roOp(ro, ms, still); ro.on = on; ro.from = now; ro.at = ms }
    val size = max(7.0, w * 0.029); val inset = w * 0.022 * 1.6
    fun put(s: String, x: Double, y: Double, align: Align, a: Double) {
        if (a <= 0.001 || s.isEmpty()) return
        g.text(Words(s, x, y, Face.MONO, size, spacing = 0.12, align = align, fill = ink.at(ink.a * a)))
    }
    val a = roOp(ro, ms, still) * 0.85; val H = P.H
    put(P.roFork, inset, inset + size * 0.8, Align.LEFT, 0.85)
    put(P.roPath, P.W - inset, inset + size * 0.8, Align.RIGHT, a)
    put(P.roClock(), inset, H - inset, Align.LEFT, a)
    put(P.roWays, P.W - inset, H - inset, Align.RIGHT, a)
}

/*
 * The tree beside the frame (the page's drawTree): a branch for every fork answered, from every walk, swaying on its
 * own clock, the ring pulsing at the fork the walk stands at, in the page's 240 x 244 box, scaled to fit, in the
 * glass's ink. The hand on the tree: a finger dragged across it, and the screen's scroll, are the page's pointer and
 * scroll (LinesHand): their speed turns the lowest forks, their acceleration the next, their jerk the ones above.
 * With animations removed it holds still.
 */
@Composable
fun LinesTreeView(host: LinesWalkHost, ink: Color, scrolled: () -> Double, modifier: Modifier = Modifier) {
    val tick = frames(!host.still)
    val last = remember { longArrayOf(0L) }
    val says = stringResource(R.string.lines_tree_label)
    Canvas(
        modifier.aspectRatio((LinesTreePicture.W / LinesTreePicture.H).toFloat())
            .semantics { contentDescription = says; role = Role.Image }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    host.hand.x = (down.position.x / max(1f, size.width.toFloat())).toDouble().coerceIn(0.0, 1.0)
                    while (true) {
                        val e = awaitPointerEvent()
                        val p = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!p.pressed) break
                        host.hand.x = (p.position.x / max(1f, size.width.toFloat())).toDouble().coerceIn(0.0, 1.0)
                    }
                    host.hand.x = 0.5
                }
            },
    ) {
        host.turns
        val d = density
        val w = (size.width / d).toDouble(); val h = (size.height / d).toDouble()
        if (w <= 0 || h <= 0) return@Canvas
        val dt = if (last[0] == 0L || tick == 0L) 0.0 else min(0.1, max(0.0, (tick - last[0]) / 1e9))
        last[0] = tick
        // the song the print drew to this frame: the tree's clock and sway run on it too, and the hand gives way to it
        val song = host.print.song; val sg = song?.g ?: 0.0
        host.hand.scrolled = scrolled()
        if (dt > 0) host.hand.step(dt, sg)
        host.tTree += dt * ((1 - sg) + (song?.let { LinesPrint.LEAD * (it.b + 0.5 * it.m) } ?: 0.0))
        val k = min(w / LinesTreePicture.W, h / LinesTreePicture.H)
        val t = LinesTreePicture.draw(host.record, host.story.tree, host.tags, host.tTree, host.hand.push, host.walking,
            System.currentTimeMillis().toDouble(), host.still, ink.rgba(), song?.b ?: 0.0)
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            n.save(); n.scale(d, d)
            n.concat(PictCanvas.matrix(Affine.translate((w - LinesTreePicture.W * k) / 2, (h - LinesTreePicture.H * k) / 2).after(Affine.scale(k))))
            PictCanvas.draw(n, t)
            n.restore()
        }
    }
}

/** One of the page's small pictures, for an answer's button: still, in the glass's ink. */
@Composable
fun LinesSmallPicture(k: String, ink: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = min(size.width, size.height) / 24.0
        val cur = ink.rgba()
        val g = Pict(24.0, 24.0)
        for (q in LinesPrint.partsOf(k)) {
            if (q.fill) g.fill(LinesPath.read(q.d), cur)
            else g.stroke(LinesPath.read(q.d), Pen(1.75, cur, cap = Cap.ROUND, join = Join.ROUND))
        }
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            n.save(); n.scale(s.toFloat(), s.toFloat())
            PictCanvas.draw(n, g)
            n.restore()
        }
    }
}
