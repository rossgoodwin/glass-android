package com.rossgoodwin.glass.apple

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.apple.Apple
import com.rossgoodwin.glass.core.apple.AppleShape
import com.rossgoodwin.glass.sky.Picture
import kotlin.math.max

/*
 * The apple, drawn in the glass's own lines on any canvas: the glass's (GlassFruit), the introduction's, a bitmap in a
 * test. Ported from Glass for iOS (GlassCore's ApplePicture); the shapes and what each stage shows are core's
 * AppleShape, and this paints them.
 *
 * Android's canvas has path arithmetic, so each stage's regions are worked out once as paths and kept:
 *   - what's left of the fruit: the fruit less the far rims' scoops, and the core whatever crosses it;
 *   - its skin: that, outside the near rims; its flesh: that, inside them, in the accent, lit toward each near rim
 *     with two rings hollowing it;
 *   - the outline, round what's left; the near rims, where the flesh meets the skin.
 * The core: skin at its two ends, flesh between, two seeds. The stem and its leaf stay on throughout.
 *
 * Main thread only: it keeps its paints and paths between draws.
 */
object ApplePicture : Fruit {
    override val bites: Int get() = Apple.bites

    override fun describe(res: Resources, taken: Int): String = when {
        taken <= 0 -> res.getString(R.string.apple_intro_whole)
        taken >= Apple.bites -> res.getString(R.string.apple_intro_core)
        else -> res.getQuantityString(R.plurals.apple_intro_bitten, taken, taken)
    }

    // ---------------------------------------------------------------- the shapes as paths
    fun path(els: List<AppleShape.El>): Path {
        val p = Path()
        for (e in els) when (e) {
            is AppleShape.El.Move -> p.moveTo(e.x.toFloat(), e.y.toFloat())
            is AppleShape.El.Line -> p.lineTo(e.x.toFloat(), e.y.toFloat())
            is AppleShape.El.Curve -> p.cubicTo(e.c1x.toFloat(), e.c1y.toFloat(), e.c2x.toFloat(), e.c2y.toFloat(), e.x.toFloat(), e.y.toFloat())
            is AppleShape.El.Circle -> p.addCircle(e.cx.toFloat(), e.cy.toFloat(), e.r.toFloat(), Path.Direction.CW)
            AppleShape.El.Close -> p.close()
        }
        return p
    }

    private val body = path(AppleShape.body)
    private val core = path(AppleShape.core)

    /** The first n bites' scoops and teeth as one outline. */
    private fun union(n: Int, shift: Double): Path {
        val u = Path()
        for (i in 0 until n) for (c in AppleShape.scoop(i, shift)) {
            val one = Path().apply { addCircle(c.cx.toFloat(), c.cy.toFloat(), c.r.toFloat(), Path.Direction.CW) }
            if (!u.op(one, Path.Op.UNION)) u.addPath(one)   // every circle turns the same way, so it still fills as their union
        }
        return u
    }

    /** One stage's regions. */
    private class Stage(val near: Path, val far: Path, val left: Path, val skin: Path, val flesh: Path)
    private val stages = arrayOfNulls<Stage>(Apple.bites)
    private fun stage(n: Int): Stage = stages[n] ?: run {
        val near = union(n, 0.0); val far = union(n, AppleShape.FAR)
        val left = Path(body).apply { op(far, Path.Op.DIFFERENCE); op(core, Path.Op.UNION) }
        val skin = Path(left).apply { op(near, Path.Op.DIFFERENCE) }
        val flesh = Path(left).apply { op(near, Path.Op.INTERSECT) }
        Stage(near, far, left, skin, flesh).also { stages[n] = it }
    }

    private val stem = Path().apply { moveTo(97f, 58f); quadTo(94f, 32f, 112f, 14f) }
    private val leaf = Path().apply { moveTo(99f, 38f); quadTo(86f, 16f, 62f, 24f); quadTo(72f, 44f, 99f, 38f); close() }
    private val vein = Path().apply { moveTo(97f, 36f); quadTo(82f, 30f, 68f, 26f) }
    private val glint = Path().apply { moveTo(44f, 84f); quadTo(48f, 64f, 66f, 58f) }
    private val lines: List<Path> = listOf(42f, 70f, 128f, 158f).map { mx ->
        Path().apply { moveTo(96f, 54f); cubicTo(96 + (mx - 96) * 1.35f, 60f, 96 + (mx - 96) * 1.35f, 165f, 95f, 178f) }
    } + listOf(92f, 132f).map { ey -> Path().apply { moveTo(10f, ey); quadTo(100f, ey + 34, 190f, ey) } }

    // ---------------------------------------------------------------- the paints
    private val st = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fl = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun pen(w: Float, color: Int, cap: Paint.Cap = Paint.Cap.BUTT, join: Paint.Join = Paint.Join.MITER): Paint {
        st.reset(); st.isAntiAlias = true; st.style = Paint.Style.STROKE; st.strokeWidth = w; st.color = color; st.strokeCap = cap; st.strokeJoin = join
        return st
    }
    private fun fill(color: Int): Paint { fl.reset(); fl.isAntiAlias = true; fl.style = Paint.Style.FILL; fl.color = color; return fl }
    private fun fill(sh: Shader): Paint { fl.reset(); fl.isAntiAlias = true; fl.style = Paint.Style.FILL; fl.shader = sh; return fl }
    private fun at(c: Int, a: Double) = Picture.col(c, a.toFloat())

    // the gradients, made again only when the ink changes
    private var inkCur = 0; private var inkAcc = 0; private var made = false
    private var skinFill: Shader? = null
    private var leafFill: Shader? = null
    private val scoopFill = arrayOfNulls<Shader>(Apple.bites)
    private fun shaders(cur: Int, acc: Int) {
        if (made && cur == inkCur && acc == inkAcc) return
        made = true; inkCur = cur; inkAcc = acc
        skinFill = RadialGradient(92f, 108f, 100f, at(cur, 0.03), at(cur, 0.2), Shader.TileMode.CLAMP)
        leafFill = LinearGradient(99f, 38f, 62f, 24f, at(cur, 0.06), at(cur, 0.24), Shader.TileMode.CLAMP)
        for ((i, b) in AppleShape.bites.withIndex()) {
            scoopFill[i] = RadialGradient((b.x + b.out * AppleShape.FAR).toFloat(), b.y.toFloat(), (b.r + 26).toFloat(),
                intArrayOf(at(acc, 0.6), at(acc, 0.6), at(acc, 0.06)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        }
    }

    // ---------------------------------------------------------------- the drawing
    override fun draw(c: Canvas, taken: Int, x: Float, y: Float, size: Float, cur: Int, acc: Int, upX: Float, upY: Float, ppu: Float) {
        val k = size / AppleShape.TALL.toFloat(); val pt = ppu * k   // density-independent pixels to a unit of the box
        if (!(pt > 0f) || !pt.isFinite()) return
        val n = max(0, minOf(Apple.bites, taken))
        val fine = 200 * pt > 60            // the meridians, rings, glint and vein, only where there's room
        val thin = max(0.5f / pt, 1.2f); val thick = max(0.8f / pt, 2.4f); val stemW = max(1f / pt, 5f)
        shaders(cur, acc)
        c.save()
        c.translate(x, y); c.rotate(AppleShape.turn(upX.toDouble(), upY.toDouble()).toFloat()); c.scale(k, k); c.translate(-100f, -100f)

        fun markings() { for (m in lines) c.drawPath(m, pen(thin, at(cur, 0.22))); c.drawPath(glint, pen(thick, at(cur, 0.6), Paint.Cap.ROUND)) }

        if (n == 0) {
            c.drawPath(body, fill(skinFill!!))
            if (fine) { c.save(); c.clipPath(body); markings(); c.restore() }
            c.drawPath(body, pen(thick, at(cur, 0.8)))
        } else if (n >= Apple.bites) {
            // the core: skin at its ends, flesh between, its seeds
            val top = AppleShape.CAP_TOP.toFloat(); val foot = AppleShape.CAP_FOOT.toFloat()
            c.save(); c.clipPath(core)
            c.drawRect(0f, 0f, 200f, top, fill(skinFill!!)); c.drawRect(0f, foot, 200f, 200f, fill(skinFill!!))
            c.drawRect(0f, top, 200f, foot, fill(at(acc, 0.28)))
            c.drawLine(0f, top, 200f, top, pen(thin, at(acc, 0.75))); c.drawLine(0f, foot, 200f, foot, pen(thin, at(acc, 0.75)))
            c.restore()
            c.drawPath(core, pen(thick, at(cur, 0.8)))
            for (d in floatArrayOf(-1f, 1f)) { val sx = 98.5f + d * 4.2f; c.drawOval(sx - 1.9f, 107.5f - 5.5f, sx + 1.9f, 107.5f + 5.5f, fill(at(cur, 0.8))) }
        } else {
            val s = stage(n)
            // the skin: what's left outside the near rims; its markings only on the fruit, not on the core's crescents
            c.drawPath(s.skin, fill(skinFill!!))
            if (fine) { c.save(); c.clipPath(s.skin); c.clipOutPath(s.far); markings(); c.restore() }
            // the flesh: inside the near rims, lit toward each, with the scoops' rings
            c.drawPath(s.flesh, fill(at(acc, 0.28)))
            c.save(); c.clipPath(s.flesh)
            for (i in 0 until n) {
                val b = AppleShape.bites[i]
                for (q in AppleShape.scoop(i, 0.0)) c.drawCircle(q.cx.toFloat(), q.cy.toFloat(), q.r.toFloat(), fill(scoopFill[i]!!))
                if (fine) for (d in doubleArrayOf(4.5, 9.0)) c.drawCircle((b.x + b.out * d).toFloat(), b.y.toFloat(), b.r.toFloat(), pen(thin, at(acc, 0.45)))
            }
            c.restore()
            // the near rims, where the flesh meets the skin
            c.save(); c.clipPath(s.left); c.drawPath(s.near, pen(thin, at(acc, 0.75))); c.restore()
            // the outline: the fruit's edge, the far rims, and the core's edge where the far rims cross it
            c.drawPath(s.left, pen(thick, at(cur, 0.8)))
        }

        // the stem, and the leaf on it: small, leaning left, with its vein
        c.drawPath(stem, pen(stemW, at(cur, 0.8), Paint.Cap.ROUND))
        c.drawPath(leaf, fill(leafFill!!))
        c.drawPath(leaf, pen(thick * 0.8f, at(cur, 0.8), join = Paint.Join.ROUND))
        if (fine) c.drawPath(vein, pen(thin, at(cur, 0.4)))
        c.restore()
    }
}
