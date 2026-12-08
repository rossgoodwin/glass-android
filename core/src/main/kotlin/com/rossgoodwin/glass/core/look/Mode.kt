package com.rossgoodwin.glass.core.look

/*
 * The glass's two looks. Darkly is the night look and the default; Brightly is the day look, paper and ink. The mode
 * is one word kept on the phone; the glass eases from one look into the other over a second, every color together
 * (ModeFade), and Palette is the one place a color on the glass comes from.
 */

/** The two modes. */
enum class Mode(val key: String) {
    DARKLY("darkly"), BRIGHTLY("brightly");

    val other: Mode get() = if (this == DARKLY) BRIGHTLY else DARKLY
    /** The glass's share of Brightly's look (Palette.brightly). */
    val bright: Double get() = if (this == BRIGHTLY) 1.0 else 0.0

    companion object {
        val START = DARKLY
        /** From the kept word; anything unreadable, or nothing kept, is Darkly. */
        fun read(s: String?): Mode = entries.firstOrNull { it.key == s } ?: START
    }
}

/** A smooth step from 0 to 1, clamped. */
fun ease(x0: Double): Double { val x = if (x0 < 0) 0.0 else if (x0 > 1) 1.0 else x0; return x * x * (3 - 2 * x) }

/** The glass's look easing from one mode into the other: every color together, over FADE_MS. */
class ModeFade(m: Mode) {
    var from = m.bright; private set
    var to = m.bright; private set
    var start = 0L; private set

    /** Brightly's share at `now` (ms, any steady clock). */
    fun bright(now: Long): Double = from + (to - from) * ease((now - start).toDouble() / FADE_MS)

    /** Turn toward `m` from wherever the fade stands now. calm (animations removed): at once. */
    fun go(m: Mode, now: Long, calm: Boolean = false) {
        from = if (calm) m.bright else bright(now); to = m.bright; start = now
    }
    fun done(now: Long): Boolean = now - start >= FADE_MS || from == to

    companion object { const val FADE_MS = 1000L }
}

/**
 * Every color and strength on the glass, for a share of Brightly from 0 (Darkly) to 1 (Brightly). At 0 each answer is
 * Darkly's own figure exactly, so the night picture never changes by a pixel. Colors are 0xAARRGGBB.
 *
 * Brightly: the paper ground, and one ink for every line, letter and accent (so the bodies and their halos turn ink
 * too); the lines a little stronger and the faint ones a little fainter; the glass's rim lighter. The mirror keeps the
 * night look even by day.
 */
class Palette(var dark: Int = NIGHT, var mirror: Boolean = false, var brightly: Double = 0.0) {
    /** Brightly's share as drawn: none in the mirror. */
    val day: Double get() = if (mirror) 0.0 else if (brightly < 0) 0.0 else if (brightly > 1) 1.0 else brightly

    /** The ground. */
    val ground: Int get() = mix(dark, PAPER, day)
    /** Every line and letter. */
    val cur: Int get() = mix(CUR, INK, day)
    /** The accent: the bodies, the hour ring, the instruments' needles. */
    val acc: Int get() = mix(ACC, INK, day)
    /** The words' strength. */
    val textA: Float get() = if (mirror) 0.78f else mix(TEXT_A, 0.7f, day)
    val lineA: Float get() = mix(LINE_A, 0.5f, day)
    val faintA: Float get() = mix(FAINT_A, 0.14f, day)
    /** The glass over the sphere's edge, every instrument and the Moon. */
    val skg: Float get() = if (mirror) 0.55f else 1f
    /** The glass thickening at its rim. */
    val limbA: Float get() = mix(LIMB_A, 0.07f, day)
    /** The Sun on the sphere. Darkly: a glow where it stands, at this share. */
    val glow: Double get() = 1 - day
    /** Brightly: a shade that deepens away from the Sun, at this share (SHADE_A at its edge, twice the sphere's
     *  radius out; clear to SHADE_FROM of the way). */
    val shade: Double get() = day

    companion object {
        const val NIGHT = 0xFF0D0C0B.toInt()
        const val BLUE = 0xFF0A0E30.toInt()
        const val CUR = 0xFFD9CDB8.toInt()
        const val ACC = 0xFFD9A066.toInt()
        const val PAPER = 0xFFFBFBF8.toInt()
        const val INK = 0xFF15171F.toInt()
        const val TEXT_A = 0.72f
        const val LINE_A = 0.46f
        const val FAINT_A = 0.16f
        const val LIMB_A = 0.1f
        const val GLOW_A = 0.12
        const val SHADE_A = 0.08
        const val SHADE_FROM = 0.12f

        fun mix(a: Float, b: Float, k: Double): Float = if (k <= 0) a else if (k >= 1) b else (a + (b - a) * k).toFloat()
        /** Two colors mixed channel by channel; exactly a at 0 and b at 1. */
        fun mix(a: Int, b: Int, k: Double): Int {
            if (k <= 0) return a
            if (k >= 1) return b
            fun ch(s: Int): Int { val x = (a ushr s) and 0xFF; val y = (b ushr s) and 0xFF; return Math.round(x + (y - x) * k).toInt() and 0xFF }
            return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
