package com.rossgoodwin.glass.core.lines

import kotlin.math.abs
import kotlin.math.floor

// Lines: the pictures' own movements, as data, ported from the iOS app's GlassCore. The page hands them to the
// browser as CSS; there is no CSS here, so `pose` works out what a browser's animation engine shows at a moment, and
// `css()` writes the table back out as the page's CSS text, character for character, which the icons twin holds to
// the page's own: change a motion on the page and the twin fails until this table follows.
//
// What a browser does with it (CSS Animations 1, Web Animations 1, CSS Transforms 1):
//   - each keyframe interval is eased by the animation's timing function, a cubic Bezier;
//   - a property missing from a keyframe is interpolated between the keyframes that name it, with the property's
//     own value standing in at 0% and 100% where those don't;
//   - direction picks the iteration's way through (normal, reverse, alternate, alternate-reverse);
//   - transforms turn and scale about transform-origin, in shares of the part's own bounding box
//     (transform-box: fill-box), so `pose` gives the origin as shares and the caller supplies the box.
//
// The delay. The page means each picture to have its own (a custom property, --d), "so no two keep time". But in the
// page's cascade the delay never lands: the rule that reads --d (one class and one tag) is outranked by each motion's
// own rule (two classes), whose `animation` shorthand sets the delay back to 0s. In a browser every picture's parts
// keep time with each other. `pose` takes a delay; `pageDelay` is what the page's cascade gives it (none).
object LinesMotion {
    data class Anim(
        val cls: String, val origin: String?, val dash: String?, val name: String, val dur: Double, val timing: String, val dir: String,
    )

    /** A keyframe as the page writes it: its selector ("from", "to", "0%,86%,100%") and its declarations (Pairs). */
    data class Frame(val sel: String, val props: List<Pair<String, String>>) {
        val at: List<Double>
            get() = sel.split(",").filter { it.isNotEmpty() }.map { s -> if (s == "from") 0.0 else if (s == "to") 100.0 else s.dropLast(1).toDouble() }
    }

    val ANIMS: List<Anim> = listOf(
        Anim(cls = "swL", origin = "0% 0%", dash = null, name = "li-sw", dur = 1.1, timing = "ease-in-out", dir = "alternate"),
        Anim(cls = "swR", origin = "100% 0%", dash = null, name = "li-sw", dur = 1.1, timing = "ease-in-out", dir = "alternate-reverse"),
        Anim(cls = "sway", origin = "50% 100%", dash = null, name = "li-sway", dur = 3.4, timing = "ease-in-out", dir = "alternate"),
        Anim(cls = "flick", origin = "50% 100%", dash = null, name = "li-flick", dur = 0.9, timing = "ease-in-out", dir = "alternate"),
        Anim(cls = "flow", origin = null, dash = "3.2 2.6", name = "li-flow", dur = 1.6, timing = "linear", dir = ""),
        Anim(cls = "fall", origin = null, dash = "2.4 2.8", name = "li-flow", dur = 0.9, timing = "linear", dir = "reverse"),
        Anim(cls = "rise", origin = null, dash = null, name = "li-rise", dur = 2.6, timing = "ease-in", dir = ""),
        Anim(cls = "blink", origin = "50% 50%", dash = null, name = "li-blink", dur = 3.8, timing = "ease-in-out", dir = ""),
        Anim(cls = "spin", origin = "50% 50%", dash = null, name = "li-spin", dur = 2.8, timing = "linear", dir = ""),
        Anim(cls = "pulse", origin = "50% 50%", dash = null, name = "li-pulse", dur = 2.2, timing = "ease-in-out", dir = "alternate"),
        Anim(cls = "drift", origin = null, dash = null, name = "li-drift", dur = 3.0, timing = "ease-in-out", dir = "alternate"),
        Anim(cls = "bob", origin = null, dash = null, name = "li-bob", dur = 2.4, timing = "ease-in-out", dir = "alternate"),
    )

    private fun t(v: String) = "transform" to v
    private fun o(v: String) = "opacity" to v

    /** Each animation's keyframes, by its name, in the page's order (Pairs). */
    val KEYS: List<Pair<String, List<Frame>>> = listOf(
        "li-sw" to listOf(Frame("from", listOf(t("rotate(-24deg)"))), Frame("to", listOf(t("rotate(24deg)")))),
        "li-sway" to listOf(Frame("from", listOf(t("rotate(-5deg)"))), Frame("to", listOf(t("rotate(5deg)")))),
        "li-flick" to listOf(
            Frame("0%", listOf(t("scale(1,1)"), o("1"))), Frame("40%", listOf(t("scale(0.92,1.1)"), o("0.75"))),
            Frame("100%", listOf(t("scale(1.06,0.9)"), o("1"))),
        ),
        "li-flow" to listOf(Frame("to", listOf("stroke-dashoffset" to "-5.8"))),
        "li-rise" to listOf(
            Frame("0%", listOf(t("translateY(1.5px)"), o("0"))), Frame("30%", listOf(o("1"))),
            Frame("100%", listOf(t("translateY(-2.5px)"), o("0"))),
        ),
        "li-blink" to listOf(Frame("0%,86%,100%", listOf(t("scaleY(1)"), o("1"))), Frame("92%", listOf(t("scaleY(0.1)"), o("0.4")))),
        "li-spin" to listOf(Frame("to", listOf(t("rotate(360deg)")))),
        "li-pulse" to listOf(Frame("from", listOf(t("scale(0.9)"))), Frame("to", listOf(t("scale(1.08)")))),
        "li-drift" to listOf(Frame("from", listOf(t("translateX(-1.4px)"))), Frame("to", listOf(t("translateX(1.4px)")))),
        "li-bob" to listOf(Frame("from", listOf(t("translateY(0.7px)"))), Frame("to", listOf(t("translateY(-0.7px)")))),
    )
    internal val byClass: Map<String, Anim> = ANIMS.associateBy { it.cls }
    internal val keysByName: Map<String, List<Frame>> = KEYS.toMap()

    /** The table as the page's CSS text. */
    fun css(): String {
        val b = StringBuilder(".li path{transform-box:fill-box;animation-delay:var(--d,0s)}")
        for (a in ANIMS) {
            b.append(".li .").append(a.cls).append("{")
            if (a.origin != null) b.append("transform-origin:").append(a.origin).append(";")
            if (a.dash != null) b.append("stroke-dasharray:").append(a.dash).append(";")
            b.append("animation:").append(a.name).append(" ").append(LinesJs.string(a.dur)).append("s ").append(a.timing).append(" infinite")
            if (a.dir.isNotEmpty()) b.append(" ").append(a.dir)
            b.append("}")
        }
        for ((name, frames) in KEYS) {
            b.append("@keyframes ").append(name).append("{")
            for (f in frames) b.append(f.sel).append("{").append(f.props.joinToString(";") { it.first + ":" + it.second }).append("}")
            b.append("}")
        }
        return b.append("@media (prefers-reduced-motion:reduce){.li path{animation:none!important}}").toString()
    }

    /** The delay the page's cascade gives a part whose picture carries `--d` (see the note at the top): none. */
    @Suppress("UNUSED_PARAMETER")
    fun pageDelay(d: Double): Double = 0.0

    // ---- what the browser shows at a moment

    /**
     * A pose: a turn (degrees), a scale, a shift (in the picture's 24-unit grid), an opacity and the dash's offset,
     * with the origin of the turn and scale in shares of the part's own bounding box, and the dash pattern.
     */
    data class Pose(
        var rot: Double = 0.0, var sx: Double = 1.0, var sy: Double = 1.0, var tx: Double = 0.0, var ty: Double = 0.0,
        var opacity: Double = 1.0, var dash: Double = 0.0, var ox: Double = 0.0, var oy: Double = 0.0,
        var dashes: List<Double>? = null,
    ) {
        /**
         * The pose as an affine map in the part's own units, given its bounding box: the turn and scale about the
         * origin, then the shift, as CSS composes `transform` with transform-origin.
         */
        fun affine(box: LinesPath.Box): com.rossgoodwin.glass.core.draw.Affine {
            val px = box.x0 + ox * (box.x1 - box.x0)
            val py = box.y0 + oy * (box.y1 - box.y0)
            val r = rot * Math.PI / 180
            val c = LinesJs.cos(r)
            val s = LinesJs.sin(r)
            val a = c * sx
            val b = s * sx
            val cc = -s * sy
            val d = c * sy
            return com.rossgoodwin.glass.core.draw.Affine(a, b, cc, d, px + tx - (a * px + cc * py), py + ty - (b * px + d * py))
        }
    }

    fun anim(cls: String): Anim? = byClass[cls]

    /**
     * CSS's cubic-bezier(x1, y1, x2, y2) at input progress p: x(s) = p solved for s, then y(s). Newton's method,
     * then bisection where it stalls, to within 1e-9 in x.
     */
    fun bezier(x1: Double, y1: Double, x2: Double, y2: Double, p: Double): Double {
        if (p <= 0) return 0.0
        if (p >= 1) return 1.0
        val ax = 1 - 3 * x2 + 3 * x1
        val bx = 3 * x2 - 6 * x1
        val cx = 3 * x1
        val ay = 1 - 3 * y2 + 3 * y1
        val by = 3 * y2 - 6 * y1
        val cy = 3 * y1
        fun X(s: Double) = ((ax * s + bx) * s + cx) * s
        fun Y(s: Double) = ((ay * s + by) * s + cy) * s
        fun dX(s: Double) = (3 * ax * s + 2 * bx) * s + cx
        var s = p
        for (n in 0 until 8) {
            val e = X(s) - p
            if (abs(e) < 1e-9) return Y(s)
            val d = dX(s)
            if (abs(d) < 1e-6) break
            s -= e / d
        }
        var lo = 0.0
        var hi = 1.0
        s = p
        for (n in 0 until 64) {
            val x = X(s)
            if (abs(x - p) < 1e-9) break
            if (x < p) lo = s else hi = s
            s = (lo + hi) / 2
        }
        return Y(s)
    }

    /** The named timing functions the table uses. */
    fun ease(timing: String, p: Double): Double = when (timing) {
        "linear" -> p
        "ease-in" -> bezier(0.42, 0.0, 1.0, 1.0, p)
        "ease-in-out" -> bezier(0.42, 0.0, 0.58, 1.0, p)
        "ease-out" -> bezier(0.0, 0.0, 0.58, 1.0, p)
        "ease" -> bezier(0.25, 0.1, 0.25, 1.0, p)
        else -> error("a timing the table doesn't hold: $timing")
    }

    internal data class Val(var fn: String, var a: Double, var b: Double)

    internal fun parse(v: String): Val {
        val o = v.indexOf('(')
        if (o < 0) return Val("", v.toDouble(), 0.0)
        val fn = v.substring(0, o)
        val args = v.substring(o + 1, v.length - 1).split(",").filter { it.isNotEmpty() }.map { s ->
            var t = s.trim { it == ' ' || it == '\t' }
            for (u in listOf("deg", "px")) if (t.endsWith(u)) t = t.dropLast(u.length)
            t.toDouble()
        }
        return Val(fn, args[0], if (args.size > 1) args[1] else if (fn == "scale") args[0] else 0.0)
    }

    /** What a property is when no keyframe names it at an end (null: no transform). */
    internal val NONE: Map<String, String?> = mapOf("transform" to null, "opacity" to "1", "stroke-dashoffset" to "0")

    /** One property's value at directed progress p, from the keyframes that name it, each interval eased. */
    internal fun value(frames: List<Frame>, prop: String, p: Double, timing: String): Val? {
        val stops = ArrayList<Pair<Double, String?>>()
        for (f in frames) for (at in f.at) {
            val v = f.props.firstOrNull { it.first == prop }
            if (v != null) stops.add(at / 100 to v.second)
        }
        if (stops.isEmpty()) return null
        stops.sortBy { it.first }
        fun none(): String? = if (NONE.containsKey(prop)) NONE[prop] else error("a property the table doesn't hold: $prop")
        if (stops.first().first > 0) stops.add(0, 0.0 to none())
        if (stops.last().first < 1) stops.add(1.0 to none())
        var i = 0
        while (i < stops.size - 2 && p >= stops[i + 1].first) i++
        val (p0, v0) = stops[i]
        val (p1, v1) = stops[i + 1]
        val e = ease(timing, if (p1 > p0) (p - p0) / (p1 - p0) else 1.0)
        val a = v0?.let(::parse)
        val b = v1?.let(::parse)
        val fn = a?.fn ?: b!!.fn
        val ident = if (fn.startsWith("scale")) 1.0 else 0.0
        val a0 = a?.a ?: ident
        val a1 = a?.b ?: ident
        val b0 = b?.a ?: ident
        val b1 = b?.b ?: ident
        return Val(fn, a0 + (b0 - a0) * e, a1 + (b1 - a1) * e)
    }

    /**
     * The directed progress through one iteration, `t` seconds into the page's clock with `delay` (negative, as the
     * page's --d is): which iteration it is, how far into it, and which way this one runs.
     */
    fun progress(a: Anim, t: Double, delay: Double): Double {
        val el = (t - delay) / a.dur
        val iter = floor(el)
        val frac = el - iter
        val even = iter % 2 == 0.0
        return when (a.dir) {
            "reverse" -> 1 - frac
            "alternate" -> if (even) frac else 1 - frac
            "alternate-reverse" -> if (even) 1 - frac else frac
            else -> frac
        }
    }

    /**
     * pose(cls, t, delay): a part's pose t seconds into the page's clock. null for a part with no motion. Before
     * the delay has run out (t < delay, a positive delay) the part stands as it is, as with fill-mode none.
     */
    fun pose(cls: String, t: Double, delay: Double = 0.0): Pose? {
        val a = byClass[cls] ?: return null
        val into = Pose()
        val o = a.origin?.split(" ")?.filter { it.isNotEmpty() }?.map { it.dropLast(1).toDouble() / 100 }
        into.ox = o?.get(0) ?: 0.0
        into.oy = o?.get(1) ?: 0.0
        into.dashes = a.dash?.split(" ")?.filter { it.isNotEmpty() }?.map { it.toDouble() }
        if (t < delay) return into
        val p = progress(a, t, delay)
        val frames = keysByName[a.name]!!
        value(frames, "transform", p, a.timing)?.let { v ->
            when (v.fn) {
                "rotate" -> into.rot = v.a
                "scale" -> { into.sx = v.a; into.sy = v.b }
                "scaleY" -> into.sy = v.a
                "translateX" -> into.tx = v.a
                "translateY" -> into.ty = v.a
                else -> error("a transform the table doesn't hold: ${v.fn}")
            }
        }
        value(frames, "opacity", p, a.timing)?.let { v -> into.opacity = v.a }
        value(frames, "stroke-dashoffset", p, a.timing)?.let { v -> into.dash = v.a }
        return into
    }
}
