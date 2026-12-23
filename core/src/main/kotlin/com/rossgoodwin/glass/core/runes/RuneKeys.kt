package com.rossgoodwin.glass.core.runes

/*
 * The rune keyboard's rules (GlassCore's RuneKeys.swift): its settings, what it has kept, the sheet on its keys, and
 * where the keys stand. Plain Kotlin, tested on any JVM; the app draws the keys, presses and bounces them.
 *
 *   - A key press keeps its rune at once, so the rune at the middle of the glass moves as the user types; return
 *     closes the keyboard. Nothing is typed into a line first.
 *   - The runes kept go into the box (RuneBox), where two old ones squeezed into one can't come apart again, so
 *     nothing kept is taken back, with one exception: delete takes back the last rune typed while it is still whole,
 *     and only that one. The keyboard holds the box as it was before that rune, in memory only, so even a rune that
 *     squeezed two old ones comes back out. Once it's gone, or the keyboard is made afresh (Glass opened again, the
 *     record read again), delete does nothing. The user types forever, with no cap.
 *   - Until the user changes a control, the keyboard draws with the settings their starting rune was drawn with
 *     (RuneSelf.baseSettings). Ends and weight are kept apart from those, since they also draw the user's rune in the
 *     glass.
 *   - "More like these" breeds a sheet from the last six runes kept, or from the user's own rune before any.
 *   - A sheet never offers a rune that was kept when it was drawn, and holds still while the user types: a key keeps
 *     its rune after it's kept (pressing it again keeps nothing), so no key moves under a finger.
 */

/** The keyboard's settings. builder null means the starting rune's own. */
data class RuneKeysSettings(
    val builder: Builder? = null,
    val ends: RuneEnds = RuneEnds.ANGLED,
    /** The line weight, 3 to 10; 6 is the page's. */
    val weight: Double = 6.0,
    /** Whether the keys dance while Listen hears sound. On until the user turns it off. */
    val dance: Boolean = true,
    /** Whether the dance's card has been seen: it comes with the first dance, once. */
    val danceSeen: Boolean = false,
) {
    /** The builder's controls, as RuneSettings holds them, in a form that can be kept. */
    data class Builder(
        val min: Int, val max: Int, val grid: RuneGrid, val angles: RuneAngles, val joined: Boolean,
        val curves: Double, val rings: Boolean, val dots: Boolean, val mirror: Boolean,
    ) {
        constructor(s: RuneSettings) : this(s.min, s.max, s.grid, s.angles, s.joined, s.curves, s.rings, s.dots, s.mirror)

        /** As the engine takes them, with the lines held to 1...6, fewest never above most, curves to 0...1. */
        val settings: RuneSettings
            get() {
                val lo = maxOf(1, minOf(Rune.MAX_LINES, min)); val hi = maxOf(lo, minOf(Rune.MAX_LINES, max))
                return RuneSettings(lo, hi, grid, angles, joined, if (curves.isFinite()) maxOf(0.0, minOf(1.0, curves)) else 0.0, rings, dots, mirror)
            }
    }

    /** What the keyboard draws with. */
    val draws: RuneSettings get() = builder?.settings ?: RuneSelf.baseSettings

    /** The weight as the glass reads it: 3 to 10, and 6 for anything that isn't a number. */
    val lineWeight: Double get() = if (weight.isFinite()) maxOf(3.0, minOf(10.0, weight)) else 6.0
}

/** The runes kept on the keyboard: a RuneBox, the 300 newest whole, and remnants of the older ones back to the first. */
data class RuneKept(val box: RuneBox = RuneBox()) {
    /** The whole runes' codes, oldest first. */
    val codes: List<String> get() = box.whole.map { it.code }

    /** With a rune kept. */
    fun push(r: Rune) = RuneKept(box.push(r))

    /** What the glass reads to make the user's rune: the code of every whole rune and of every remnant that still has
     *  a line, oldest first (a dot has no line to give). The record's "kept" list. */
    val lines: List<String> get() = box.cells.filter { it.rune.strokes.isNotEmpty() }.map { it.rune.code }

    /** As the user's rune reads them: each once, at RuneSelf.KEPT_WEIGHT, as the glass gathers them. */
    val entries: List<RuneSelf.Entry> get() = RuneSelf.gather(listOf(RuneSelf.Source("runes", RuneSelf.KEPT_WEIGHT, lines)))

    companion object {
        /** A box with these runes pushed in, oldest first (codes that don't read are left out): a record from before
         *  the box, a plain list of codes. */
        fun of(codes: List<String>): RuneKept {
            var b = RuneBox()
            for (c in codes) { val r = Rune.decode(c); if (r != null && r.strokes.isNotEmpty()) b = b.push(r) }
            return RuneKept(b)
        }
    }
}

/** The keyboard's state between presses: what it draws with, what it has kept, and the sheet on its keys.
 *  seed: the user's own (32 bits), which the starting rune is drawn from. roll: which sheet. */
class RuneKeyboard(settings: RuneKeysSettings = RuneKeysSettings(), kept: RuneKept = RuneKept(), val seed: Long, roll: Long) {
    var settings: RuneKeysSettings = settings
    /** Set from outside (the record read again), it leaves delete nothing to take back. */
    var kept: RuneKept = kept
        set(v) { field = v; last = null }
    /** Which sheet: a new one with each shuffle. */
    var roll: Long = roll and 0xffffffffL
        private set
    /** "More like these": the runes the sheet is bred from; empty for a fresh sheet. */
    var like: List<Rune> = emptyList()
        private set
    /** What was kept when this sheet was drawn: the sheet leaves those out, and nothing kept since moves it. */
    var avoid: Set<String> = kept.codes.toSet()
        private set
    /** What delete can take back to: the box as it was before the last rune typed. In memory only. */
    private var last: RuneKept? = null

    val starting: Rune get() = RuneSelf.base(seed)
    /** The rune that stands for the user: the starting rune moved by everything kept. */
    val user: Rune get() = RuneSelf.make(kept.entries, seed)
    val drawsWith: RuneSettings get() = settings.draws

    /** The runes on the keys: count of them, none kept before the sheet was drawn, the same until a new sheet. */
    fun sheet(count: Int): List<Rune> {
        if (like.isEmpty()) return Rune.sheet(drawsWith, roll, count, avoid)
        val bred = Rune.breed(like, drawsWith, roll, count + avoid.size)
        val out = ArrayList<Rune>(); val seen = HashSet(avoid)
        for (r in bred) {
            if (out.size >= count) break
            if (!seen.add(r.tidied().code)) continue
            out.add(r)
        }
        if (out.size < count) out.addAll(Rune.sheet(drawsWith, (roll + 1) and 0xffffffffL, count - out.size, seen))
        return out
    }

    /** A key pressed: its rune kept. True if it was new. */
    fun keep(r: Rune): Boolean {
        val c = r.tidied().code
        val k = Rune.decode(c) ?: return false
        if (r.strokes.isEmpty() || c in kept.codes) return false
        val before = kept
        kept = kept.push(k)
        last = before
        return true
    }

    /** Delete has something to take back: the last rune typed, still whole, and nothing kept since by any other way. */
    val canTakeBack: Boolean get() = last != null

    /** Delete: the last rune typed taken back, and nothing else. The box goes back to just as it was before that rune,
     *  so a squeeze it made comes undone with it; anything worn before then stays worn. A second press does nothing.
     *  True if there was a rune to take back. */
    fun takeBack(): Boolean {
        val l = last ?: return false
        kept = l      // and the setter lets last go: a second press does nothing
        return true
    }

    private fun next() { roll = (roll * 1_664_525L + 1_013_904_223L) and 0xffffffffL }

    /** A fresh sheet. */
    fun shuffle() { like = emptyList(); next(); avoid = kept.codes.toSet() }

    /** A sheet bred from the last six kept, or from the user's own rune before any. */
    fun moreLike() {
        val recent = kept.codes.takeLast(6).mapNotNull { Rune.decode(it) }
        like = recent.ifEmpty { listOf(user) }
        next()
        avoid = kept.codes.toSet()
    }

    /** A control changed: a fresh sheet drawn with it. */
    fun builder(b: RuneKeysSettings.Builder?) {
        settings = settings.copy(builder = b)
        like = emptyList()
        avoid = kept.codes.toSet()
    }

    /** The keyboard as it stands, apart from this one (what delete can take back included). */
    fun copy(): RuneKeyboard = RuneKeyboard(settings, kept, seed, roll).also { it.like = like; it.avoid = avoid; it.last = last }
}

/** A box on the screen, in the keyboard's own units. */
data class Region(val x: Double, val y: Double, val w: Double, val h: Double) {
    val maxX: Double get() = x + w
    val maxY: Double get() = y + h
    val midX: Double get() = x + w / 2
    val midY: Double get() = y + h / 2
    /** Lying across the screen rather than down it. */
    val across: Boolean get() = w > h
}

/**
 * The keys' places on a keyboard w units wide: three rows of runes, the last ending in delete, and a bottom row of
 * settings, a new sheet, "more like these" (the space bar's place) and return. Rows of runes as many as fit at about
 * 56 units, from 6 to 12.
 *
 * Split: with a crease running down the keyboard (a foldable part open), half the columns stand left of it and half
 * right, each half held to its own edge, and nothing on the crease: no key, and no touch lands there. The same number
 * of columns where they fit, so the sheet keeps its runes. The bottom row: settings, a new sheet and "more like these"
 * on the left; return across the right.
 *
 * crease: in the keyboard's own units (its x from the keyboard's left edge); a crease across the screen, or one too
 * near an edge to leave three keys a side, leaves the keyboard whole.
 */
class RuneKeyLayout(val w: Double, crease: Region? = null) {
    sealed class Key {
        data class Rune(val i: Int) : Key()
        object Delete : Key() { override fun toString() = "delete" }
        object Settings : Key() { override fun toString() = "settings" }
        object Shuffle : Key() { override fun toString() = "shuffle" }
        object Like : Key() { override fun toString() = "like" }
        object Done : Key() { override fun toString() = "done" }
    }

    data class Place(val key: Key, val frame: Region)

    val cols: Int
    val keyW: Double
    val keyH: Double
    val places: List<Place>
    /** The keyboard's height, padding included. */
    val h: Double
    /** The crease the keys split around (x only), when they do. */
    val crease: Region?
    /** How many runes the sheet needs. */
    val runes: Int get() = 3 * cols - 1

    init {
        val room = maxOf(0.0, w - 2 * PAD)
        fun fit(r: Double) = ((r + GAP) / (TARGET + GAP)).toInt()
        val whole = maxOf(MINCOLS, minOf(MAXCOLS, fit(room)))
        // split: each half from its screen edge to PAD short of the crease
        var halfRoom = 0.0; var per = 0
        if (crease != null && !crease.across) {
            val r = minOf(crease.x - 2 * PAD, w - crease.maxX - 2 * PAD)
            val p = minOf(fit(r), maxOf(MINCOLS, whole) / 2)
            if (p >= MINCOLS / 2 && r > 0) { halfRoom = r; per = p }
        }
        val split = per > 0
        this.crease = if (split) crease else null
        val c = if (split) 2 * per else whole
        val kw = if (split) (halfRoom - (per - 1) * GAP) / per else (room - (c - 1) * GAP) / c
        // a wide screen's keys grow taller with a whole keyboard's key width; split, the height is the whole one's
        val kh = height((room - (whole - 1) * GAP) / whole)
        val out = ArrayList<Place>()
        fun y(row: Int) = PAD + row * (kh + ROWGAP)
        fun x(col: Int): Double {
            if (!split) return PAD + col * (kw + GAP)
            return if (col < per) PAD + col * (kw + GAP) else w - PAD - halfRoom + (col - per) * (kw + GAP)
        }
        var i = 0
        for (row in 0 until 3) for (col in 0 until c) {
            if (row == 2 && col == c - 1) { out.add(Place(Key.Delete, Region(x(col), y(row), kw, kh))); continue }
            out.add(Place(Key.Rune(i), Region(x(col), y(row), kw, kh)))
            i++
        }
        // the bottom row: settings and a new sheet each a key wide, return two, "more like these" the rest; split,
        // "more like these" to the crease and return across the right half
        val r3 = y(3); val wide = 2 * kw + GAP
        out.add(Place(Key.Settings, Region(x(0), r3, kw, kh)))
        out.add(Place(Key.Shuffle, Region(x(1), r3, kw, kh)))
        val likeX = x(2)
        if (split) {
            out.add(Place(Key.Like, Region(likeX, r3, PAD + halfRoom - likeX, kh)))
            out.add(Place(Key.Done, Region(w - PAD - halfRoom, r3, halfRoom, kh)))
        } else {
            val doneX = PAD + room - wide
            out.add(Place(Key.Like, Region(likeX, r3, doneX - GAP - likeX, kh)))
            out.add(Place(Key.Done, Region(doneX, r3, wide, kh)))
        }
        cols = c; keyW = kw; keyH = kh; places = out
        h = y(4) - ROWGAP + PAD
    }

    fun frame(k: Key): Region? = places.firstOrNull { it.key == k }?.frame

    /** The key under a finger at x, y: the gaps between keys belong to the nearest key, so a touch anywhere on the
     *  keyboard lands on a key; null outside it. */
    fun key(x: Double, y: Double): Key? {
        if (x < 0 || x > w || y < 0 || y > h) return null
        val k = crease
        if (k != null && x > k.x && x < k.maxX) return null   // nothing on the crease takes a touch
        var best: Key? = null; var bd = Double.POSITIVE_INFINITY
        for (p in places) {
            val f = p.frame
            val dx = maxOf(f.x - x, 0.0, x - (f.x + f.w)); val dy = maxOf(f.y - y, 0.0, y - (f.y + f.h))
            val d = dx * dx + dy * dy
            if (d < bd) { bd = d; best = p.key }
        }
        return best
    }

    override fun equals(other: Any?) = other is RuneKeyLayout && w == other.w && places == other.places && crease == other.crease
    override fun hashCode() = places.hashCode()

    companion object {
        const val PAD = 6.0; const val GAP = 6.0; const val ROWGAP = 10.0; const val TARGET = 56.0; const val KEYH = 50.0
        const val MINCOLS = 6; const val MAXCOLS = 12
        /** A tablet: past twelve columns the keys only widen, so on a wide screen they grow taller too, at two-thirds
         *  of their width, up to MAXKEYH. A phone's keys and an open foldable's (at most about 73 wide) stay KEYH; so
         *  does a split keyboard, whose height is the whole one's. */
        const val MAXKEYH = 72.0; const val TALL = 2.0 / 3
        /** A key's height for a whole keyboard's key width. */
        fun height(keyW: Double): Double = minOf(MAXKEYH, maxOf(KEYH, keyW * TALL))
        /** The share of the key's shorter side the rune's 100-unit box fills. */
        const val FILL = 0.92
    }
}
