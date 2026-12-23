package com.rossgoodwin.glass.core.lines

import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import kotlin.math.min

// Lines' tree as a widget, ported from the iOS app's GlassCore: the tree the walks have grown, still, on the home
// screen. A widget draws no motion, so this is one picture, drawn by the same code that draws the tree in Lines
// (LinesTreePicture) with its clock held at 0, and drawn again only when the app says the walks changed.
//
// The widget draws from a copy the app keeps for it: only what the picture needs, the ways walked and the walk in
// progress, never the count of walks or when the tree began.
//
// Covered until found: the app writes the copy only once Lines has come up (`from(met, ...)`), and the widget draws
// nothing with no copy.

/**
 * The copy of Lines' record the tree's widget draws from. None until Lines has come up.
 * paths: the ways walked, as the record keeps them (the longest of each run); cur: the walk in progress ("" for none).
 */
data class WidgetLines(var paths: List<String> = emptyList(), var cur: String = "") {
    /**
     * The record the picture is drawn from: the copy read as the record itself is, anything that isn't a way through
     * this tree left out (the copy sits where another hand could have written it).
     */
    fun record(tree: LinesTree): LinesRecord =
        LinesRecord(paths = paths.filter { tree.clean(it) }.take(300), cur = if (tree.clean(cur)) cur else "", t0 = 0.0)

    /**
     * The copy as text, as the iOS app's encoder writes it: {"paths":["abab","ba"],"cur":"abb"}, the two keys in that
     * order, no spaces. (The Swift type is Codable; this and `read` stand for its encoder and decoder.)
     */
    val json: String
        get() = "{\"paths\":[" + paths.joinToString(",") { quoted(it) } + "],\"cur\":" + quoted(cur) + "}"

    companion object {
        /**
         * The copy for the app's records now. The covered rule: nothing until Lines has come up (`met`), whatever the
         * record holds. Come up with no record yet, the copy is an empty one: the trunk and its two buds, as Lines'
         * own screen draws a tree nobody has walked.
         */
        fun from(met: Boolean, raw: String?, tree: LinesTree): WidgetLines? {
            if (!met) return null
            val r = LinesRecord.load(raw, tree, now = 0.0) ?: return WidgetLines()
            r.tidy()
            return WidgetLines(paths = r.paths, cur = r.cur)
        }

        /**
         * The copy read back from its text, or null for text that isn't one: both keys must be there, `paths` a list
         * of strings and `cur` a string, as the Swift's decoder asks. Other keys are passed over.
         */
        fun read(text: String?): WidgetLines? {
            if (text == null) return null
            val o = try { LinesJSON.parse(text) } catch (e: Exception) { return null }
            if (o !is LinesJSON.Obj) return null
            val ps = o["paths"]?.array ?: return null
            val cur = o["cur"]?.string ?: return null
            val paths = ArrayList<String>()
            for (p in ps) paths.add(p.string ?: return null)
            return WidgetLines(paths = paths, cur = cur)
        }

        // A JSON string. A way is only a's and b's, so nothing is ever escaped in a copy the app wrote; the rest is
        // here so that any copy still reads back as it was.
        private fun quoted(s: String): String {
            val out = StringBuilder("\"")
            for (c in s) when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c.code < 0x20 -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> out.append(c)
            }
            return out.append('"').toString()
        }
    }
}

object LinesWidgetTree {
    /** The widget's kind for the tree, shared by the app and the widget. */
    const val kind = "lines"

    /**
     * What the widget hands the app when it is tapped: nothing but that Lines' widget was the one. Only a widget
     * showing a tree carries it; a covered one opens Glass as its icon does.
     */
    const val url = "glass-widget://lines"
    fun taps(url: String): Boolean = url == LinesWidgetTree.url

    /**
     * Whether the picture shows the ring at the fork the walk stands at: while a walk has forks left, as the tree in
     * Lines does when its screen comes up.
     */
    fun walking(r: LinesRecord, depth: Int): Boolean = r.cur.length < depth

    /** How far LinesTreePicture's 240 x 244 box is scaled to fit w x h. */
    fun scale(w: Double, h: Double): Double = min(w / LinesTreePicture.W, h / LinesTreePicture.H)

    /**
     * The widget's picture, the tree's box scaled to fit w x h and centred, in `ink`; null while covered (no copy),
     * when the widget draws nothing. Still: the tree's clock at 0, no hand on it, no song, the ring steady. No ground.
     */
    fun draw(copy: WidgetLines?, tree: LinesTree, tags: String, w: Double, h: Double, ink: RGBA): Pict? {
        if (copy == null || !(w > 0) || !(h > 0)) return null
        val r = copy.record(tree); val k = scale(w, h)
        val g = Pict(w, h)
        g.save()
        g.transform(Affine.translate((w - LinesTreePicture.W * k) / 2, (h - LinesTreePicture.H * k) / 2).after(Affine.scale(k)))
        val t = LinesTreePicture.draw(record = r, tree = tree, tags = tags, t = 0.0, push = listOf(0.0, 0.0, 0.0, 0.0),
                                      walking = walking(r, tree.DEPTH), ms = 0.0, still = true, ink = ink)
        for (op in t.ops) g.add(op)
        g.restore()
        return g
    }
}
