package com.rossgoodwin.glass.sky

import android.graphics.Paint
import android.graphics.RectF

/*
 * The wallpaper's own buttons along the top (Web.WALL, the author, 2026-11-25 and 2026-11-26): Recenter first, then
 * Mirror and AR. A home screen keeps the bottom edge for its dock and gestures, so the row sits 64px from the top
 * (.ws-ctl in Web.WALL's style), 16px in from the left. They come and go with the labels (.ws.labels .ws-ctl) and a
 * double tap presses them (Web.TAP), as on the web wallpaper; a single touch only brings them up.
 *
 *   Recenter  Senses.recenter, through NativeGlass.recenter. It reads "Hold still" until Senses says how it went
 *             (Sink.recentered), then "Level" or "Restarted" for four seconds, as __fcwRe does.
 *   Mirror    the front camera behind the glass, and the rear one (Lens and Camera, step 6). One at a time; a press on
 *   AR        the one that's on turns the camera off. The one on keeps its border at --w-line (aria-pressed).
 *   Music off at the other end of the row, only while a song plays (the songs), as #ws-song shows in
 *             the web wallpaper's right-hand group once Land is hidden.
 *
 * How they look (the author, 2026-11-28, after three pill sizes looked wrong and then one width still read as app
 * chrome): plain words, left aligned, a faint middle dot between each, in the glass's own label type (11px DM Mono,
 * uppercase, 0.12em). Each word carries a dotted underline, the site's mark for something to press (the Lines
 * figures' buttons have the same), and the one that's on (aria-pressed) a solid one, brighter. "Hold still" shows
 * dimmer while it waits. A press anywhere in a word's 44px-tall box, or in half the gap either side of it, counts.
 * Web.WALL draws the same row for the web view.
 *
 * Even spacing (the author, 2026-11-28: the row didn't look balanced). Every word takes its own letters' width and
 * the same GAP follows it, so each dot stands GAP/2 from the letters on both sides. Recenter used to keep a slot as
 * wide as "HOLD STILL", which left two letters of empty space before the first dot at rest. Now, when Recenter's
 * words change ("Hold still", "Level", "Restarted"), Mirror and AR glide to their new places over GLIDE ms (eased,
 * moving() keeps the frames coming), so the spacing stays even and nothing jumps.
 */
class Buttons {
    class Btn(@JvmField val id: String, @JvmField val label: String) {
        @JvmField var text = label
        @JvmField val box = RectF()                 // in device pixels, worked out at each draw
        @JvmField var pressed = false               // aria-pressed
        @JvmField var shown = true                  // #ws-song is hidden until a song plays
        @JvmField var right = false                 // in the right-hand group
        var from = Float.NaN; var to = Float.NaN; var since = 0L   // the glide: device pixels, and when it began
    }
    @JvmField val row = listOf(Btn(RECENTER, "Recenter"), Btn(MIRROR, "Mirror"), Btn(AR, "AR"),
        Btn(MUSIC, "Music off").apply { shown = false; right = true })
    @JvmField var busy = false                      // Recenter is holding still (the button is disabled on the page)
    @JvmField var resetAt = 0L                      // when "Level" or "Restarted" goes back to "Recenter"

    companion object {
        const val RECENTER = "recenter"; const val MIRROR = "mirror"; const val AR = "ar"; const val MUSIC = "music"
        const val TOP = 64f; const val LEFT = 16f; const val GAP = 26f; const val H = 44f; const val FONT = 11f; const val LS = 0.12f
        const val UNDER = 5f    // the underline's drop below the words' baseline, CSS px (text-underline-offset)
        const val SAID_MS = 4000L
        const val GLIDE = 450L  // ms for Mirror and AR to slide when Recenter's words change width
    }

    operator fun get(id: String) = row.first { it.id == id }

    /** Where each button stands on a screen w device pixels wide, with paint p set to their type (text size, spacing). */
    fun lay(w: Int, dens: Float, p: Paint, now: Long) {
        p.textSize = FONT * dens; p.letterSpacing = LS
        var x = LEFT * dens; val y = TOP * dens; var xr = w - LEFT * dens
        for (b in row) {
            if (!b.shown) { b.box.setEmpty(); b.to = Float.NaN; continue }
            // the letters' own width: measureText counts the spacing after the last letter too, so take it off
            val bw = p.measureText(b.text.uppercase()) - LS * FONT * dens
            if (b.right) { b.box.set(xr - bw, y, xr, y + (H + 2) * dens); xr -= bw + GAP * dens; continue }
            val l = glide(b, x, now)
            b.box.set(l, y, l + bw, y + (H + 2) * dens)
            x += bw + GAP * dens
        }
    }

    /** Where a word's left edge stands at now, easing from where it was toward t (device pixels). */
    private fun glide(b: Btn, t: Float, now: Long): Float {
        if (b.to.isNaN()) { b.from = t; b.to = t; return t }
        if (t != b.to) { b.from = pos(b, now); b.to = t; b.since = now }
        return pos(b, now)
    }
    private fun pos(b: Btn, now: Long): Float {
        val k = ((now - b.since).toFloat() / GLIDE).coerceIn(0f, 1f)
        val e = k * k * (3 - 2 * k)   // smoothstep: eases in and out
        return b.from + (b.to - b.from) * e
    }

    /** True while a word is still gliding to its place (NativeGlass keeps the frames coming). */
    fun moving(now: Long) = row.any { it.shown && !it.to.isNaN() && it.from != it.to && now - it.since < GLIDE }

    /** The word under a press at x, y (device pixels), with half the gap either side for a finger, or null. */
    fun at(x: Float, y: Float, dens: Float): Btn? {
        val m = GAP / 2 * dens
        return row.firstOrNull { it.shown && x >= it.box.left - m && x <= it.box.right + m && y >= it.box.top - m && y <= it.box.bottom + m && it.box.width() > 0 }
    }

    /** Recenter pressed: "Hold still" until Senses answers. */
    fun recentering() { busy = true; resetAt = 0L; get(RECENTER).text = "Hold still" }

    /** Senses' answer ("level", "tipped" or "moved"), shown for four seconds. */
    fun recentered(how: String, now: Long) { busy = false; get(RECENTER).text = if (how == "level") "Level" else "Restarted"; resetAt = now + SAID_MS }

    /** The four seconds are up: true if the words changed. */
    fun settle(now: Long): Boolean {
        if (resetAt == 0L || now < resetAt) return false
        resetAt = 0L; get(RECENTER).text = "Recenter"; return true
    }
}
