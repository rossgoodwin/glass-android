package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.Affine
import com.rossgoodwin.glass.core.draw.Align
import com.rossgoodwin.glass.core.draw.Cap
import com.rossgoodwin.glass.core.draw.Face
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Join
import com.rossgoodwin.glass.core.draw.Pen
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.advances
import com.rossgoodwin.glass.core.draw.letters
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneDrawing
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.RuneMark
import com.rossgoodwin.glass.core.runes.drawing
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import com.rossgoodwin.glass.core.draw.Words as Line

/*
 * The certificate's sheet: US Letter as a Pict, laid out back to front the way a banknote is printed. Faint wavy
 * lines under everything, a band of fine print round all four sides, then the words, the route, the table of figures
 * and the seal. From TransitCertificatePage.swift (and, for the rune in the seal, RunePicture in RuneCorner.swift).
 *
 * The title is in blackletter, the words in a serif with its italic, the witness's name in a formal script. The
 * serial numbers, the fine print and the band stay in the mono face. The proportional faces are measured from their
 * tables (draw/Advances.kt), so a line breaks at the same word on every machine.
 *
 * The sheet keeps to what a PDF holds as plain vector art: every color is opaque (a faint ink is mixed with the paper
 * here, never laid down at an alpha), nothing is drawn in a layer or with a blend, there is no gradient and no clip.
 * A microtext row is cut to whole letters instead of being clipped.
 *
 * `Line` here is draw's `Words`, one line of text as it is set; `Certificate.Words` is what the sheet says.
 */

internal object CertInk {
    val paper = RGBA.rgb(251, 251, 248)
    val blue = RGBA.rgb(35, 64, 168)
    val text = RGBA.rgb(21, 23, 31)
    val label = RGBA.rgb(90, 95, 110)
    val rule = RGBA.rgb(222, 225, 230)
    val gold = RGBA.rgb(217, 154, 43)
    val red = RGBA.rgb(158, 42, 43)
    /** An ink thinned with paper: the opaque color a share `t` of the ink would leave on the sheet. */
    fun thin(c: RGBA, t: Double): RGBA = RGBA(paper.r + (c.r - paper.r) * t, paper.g + (c.g - paper.g) * t, paper.b + (c.b - paper.b) * t)
}

/** The sheet's measures, points. The band of fine print lies between `edge` and `edge + band` from each side. */
internal object CertPage {
    const val edge = 20.0
    const val band = 36.0
    const val inner = edge + band
    /** The words keep this far inside the band. */
    const val left = 80.0
    const val right = Certificate.width - 80.0
    const val middle = Certificate.width / 2
    /** The mono face's advance, as a share of its size. */
    const val mono = 0.6
    /** The table of figures: its top rule and the height of a row. */
    const val table = 491.0
    const val row = 22.0
    /** The route's frame, top and bottom. */
    const val routeTop = 226.0
    const val routeBottom = 402.0
}

/** A line's width in a face at a size: from the face's table, or for the mono face its one advance. */
internal fun Certificate.measure(s: String, face: Face, size: Double, spacing: Double = 0.0): Double =
    face.advances?.width(s, size, spacing) ?: (s.letters() * (CertPage.mono + spacing) * size)

/**
 * Text broken at its spaces (never at a figure's own) into lines no wider than `width` in a face at a size, each
 * line as its words.
 */
fun Certificate.wrapped(text: String, face: Face, size: Double, width: Double): List<List<String>> {
    val space = measure(" ", face, size)
    val lines = ArrayList<List<String>>(); var line = ArrayList<String>(); var used = 0.0
    for (part in text.split(' ')) {
        if (part.isEmpty()) continue
        val word = part.replace(" ", " "); val w = measure(word, face, size)
        if (line.isNotEmpty() && used + space + w > width) { lines.add(line); line = ArrayList(); used = 0.0 }
        used += (if (line.isEmpty()) 0.0 else space) + w
        line.add(word)
    }
    if (line.isNotEmpty()) lines.add(line)
    return lines
}

/**
 * The same, with no stub of a last line: where the last line would come to under two fifths of the measure, the lines
 * are broken a little short of it instead, as many as before, until the last has its share.
 */
internal fun Certificate.balanced(text: String, face: Face, size: Double, width: Double): List<List<String>> {
    val full = wrapped(text, face, size, width)
    if (full.size <= 1) return full
    var narrow = width
    while (narrow > width * 0.8) {
        val lines = wrapped(text, face, size, narrow)
        if (lines.size != full.size) break
        if (measure(lines[lines.size - 1].joinToString(" "), face, size) >= width * 0.4) return lines
        narrow -= 2
    }
    return full
}

/**
 * A paragraph set as a diploma sets one: every line but the last spread to both margins, the last centered. A line
 * too short to spread without gaps (more than about two and a half spaces wide) is centered too.
 */
internal fun Certificate.paragraph(g: Pict, lines: List<List<String>>, face: Face, size: Double, y: Double, lead: Double, color: RGBA) {
    val l = CertPage.left; val r = CertPage.right; val space = measure(" ", face, size)
    for ((i, words) in lines.withIndex()) {
        val base = y + i.toDouble() * lead; val widths = words.map { measure(it, face, size) }
        val gap = if (words.size > 1) (r - l - widths.fold(0.0) { a, b -> a + b }) / (words.size - 1).toDouble() else Double.POSITIVE_INFINITY
        if (i == lines.size - 1 || gap > space * 2.4) {
            g.text(Line(words.joinToString(" "), CertPage.middle, base, face, size, align = Align.CENTER, fill = color))
            continue
        }
        var x = l
        for (k in words.indices) {
            g.text(Line(words[k], x, base, face, size, align = Align.LEFT, fill = color))
            x += widths[k] + gap
        }
    }
}

/**
 * A label in the serif's capitals, letter-spaced, as an engraved form sets one. Set to the right, it starts one
 * spacing further right, since letter spacing follows the last letter too.
 */
internal fun Certificate.caps(
    g: Pict, s: String, x: Double, y: Double, size: Double, align: Align = Align.LEFT, color: RGBA = CertInk.label, spacing: Double = 0.14,
) {
    val at = if (align == Align.RIGHT) x + spacing * size else if (align == Align.CENTER) x + spacing * size / 2 else x
    g.text(Line(s.uppercase(), at, y, Face.SERIF, size, spacing, align, color))
}

/**
 * The certificate for a trip. `sky` places the bodies for the route and the light time. The rune goes in the seal
 * when the app passes one; without it the seal is a plain ring.
 */
fun Certificate.picture(
    trip: Trip, sky: TransitSky, words: Certificate.Words = Certificate.Words.draft, rune: Rune? = null, ends: RuneEnds = RuneEnds.ANGLED,
): Pict {
    val g = Pict(Certificate.width, Certificate.height)
    val f = Certificate.Figures.of(trip, sky, words)
    val fine = if (words.fine.isEmpty()) listOf(words.title) else words.fine
    // The serial turns the ornaments a little, so two sheets differ in their lines as well as their figures.
    val turn = (trip.serial % 360).toDouble() * Math.PI / 180

    g.fill(GPath.rect(0.0, 0.0, Certificate.width, Certificate.height), CertInk.paper)
    waves(g, fine, turn)
    border(g, row = fine.joinToString(". ") + ". ", figures = filled(words.figures, f.keys(sentence = false)) + " ", turn = turn)
    heading(g, f, words)
    route(g, trip, sky, words, CertPage.routeTop, CertPage.routeBottom)
    body(g, trip, f, sky, words)
    signatures(g, f, words, rune, ends, turn)
    return g
}

// Fine print

/**
 * A row of microtext: the phrase in capitals, repeated from x along the baseline y and cut to the whole letters that
 * fit in `length`. `from` starts the row that many letters into the phrase, so stacked rows do not line up.
 */
internal fun Certificate.micro(
    g: Pict, phrase: String, x: Double, y: Double, length: Double, size: Double, color: RGBA, spacing: Double = 0.1, from: Int = 0,
) {
    val letters = phrase.uppercase().codePoints().toArray()
    val count = floor(length / ((CertPage.mono + spacing) * size)).toInt()
    if (letters.isEmpty() || count <= 0) return
    val s = StringBuilder()
    for (i in 0 until count) s.appendCodePoint(letters[(i + from) % letters.size])
    g.text(Line(s.toString(), x, y, Face.MONO, size, spacing, Align.LEFT, color))
}

/** One side of a rectangle as a strip to draw along. */
internal class Side(val map: Affine, val length: Double)

/**
 * The four sides of a rectangle as strips to draw along: each a map from the strip's own space (x along the side
 * clockwise, y inward from the edge) and its length, with `corner` left clear at both ends.
 */
internal fun Certificate.sides(x0: Double, y0: Double, x1: Double, y1: Double, corner: Double): List<Side> {
    val w = x1 - x0 - 2 * corner; val h = y1 - y0 - 2 * corner
    return listOf(
        Side(Affine.translate(x0 + corner, y0), w),
        Side(Affine.translate(x1, y0 + corner).after(Affine.rotate(90.0)), h),
        Side(Affine.translate(x1 - corner, y1).after(Affine.rotate(180.0)), w),
        Side(Affine.translate(x0, y1 - corner).after(Affine.rotate(270.0)), h),
    )
}

/**
 * Faint wavy lines under the whole sheet, every sixth one a row of microtext. Six lines fill one row of the table of
 * figures, and the rows of microtext fall just under its rules, clear of the title, the statement and the figures.
 */
internal fun Certificate.waves(g: Pict, fine: List<String>, turn: Double) {
    val x0 = CertPage.inner + 3; val x1 = Certificate.width - CertPage.inner - 3
    val line = Pen(0.3, CertInk.thin(CertInk.blue, 0.12)); val step = CertPage.row / 6
    var k = 0; var y = CertPage.table + 2.7 - CertPage.row * 20
    while (y < Certificate.height - CertPage.inner - 3) {
        if (y > CertPage.inner + 6) {
            if (k % 6 == 0) {
                micro(g, fine[(k / 6) % fine.size] + ". ", x0, y, x1 - x0, 2.4, CertInk.thin(CertInk.blue, 0.22), from = k * 7)
            } else {
                val p = GPath(); var x = x0
                while (x <= x1 + 0.01) {
                    val v = y - 0.8 + 1.2 * sin(x / 46 * 2 * Math.PI + k.toDouble() * 0.7 + turn)
                    if (p.isEmpty) p.move(x, v) else p.line(x, v)
                    x += 2
                }
                g.stroke(p, line)
            }
        }
        k += 1; y += step
    }
}

/**
 * The band round all four sides: a row of fine print, a woven ribbon, the Koch border, a second ribbon and the row of
 * this trip's own figures, between two hairlines, with a rosette at each corner.
 */
internal fun Certificate.border(g: Pict, row: String, figures: String, turn: Double) {
    val e = CertPage.edge; val b = CertPage.band
    val width = Certificate.width; val height = Certificate.height
    g.stroke(GPath.rect(e, e, width - e, height - e), Pen(0.5, CertInk.blue))
    g.stroke(GPath.rect(e + b, e + b, width - e - b, height - e - b), Pen(0.5, CertInk.blue))
    for ((i, side) in sides(e, e, width - e, height - e, corner = b).withIndex()) {
        val length = side.length
        g.save(); g.transform(side.map)
        micro(g, row, 0.5, 4.9, length - 1, 2.6, CertInk.blue, from = i * 53)
        ribbon(g, length, y = 10.6, height = 3.5, turn = turn)
        koch(g, length, y = 18.0)
        ribbon(g, length, y = 25.4, height = 3.5, turn = turn + Math.PI)
        micro(g, figures, 0.5, 33.4, length - 1, 2.6, CertInk.red, from = 0)
        g.restore()
    }
    // the heavier bar across the top, inside the band
    g.fill(GPath.rect(e + b, e + b, width - e - b, e + b + 3), CertInk.blue)
    val near = e + b / 2; val farX = width - e - b / 2; val farY = height - e - b / 2
    val corners = listOf(doubleArrayOf(near, near), doubleArrayOf(farX, near), doubleArrayOf(farX, farY), doubleArrayOf(near, farY))
    for (c in corners) {
        val x = c[0]; val y = c[1]
        for (k in 0 until 5) g.stroke(rosette(x, y, r = 16.5 - k.toDouble() * 2.6, lobes = 8, phase = turn + k.toDouble() * 0.5), Pen(0.3, CertInk.blue))
        for (k in 0 until 4) g.stroke(rosette(x, y, r = 15 - k.toDouble() * 2.9, lobes = 5, phase = -turn + k.toDouble() * 0.8), Pen(0.3, CertInk.gold))
        g.fill(GPath.circle(x, y, 1.1), CertInk.red)
    }
}

/** A rosette: r = R(0.72 + 0.2 cos(n t + p) + 0.08 cos(2 n t - p)), once round. */
internal fun Certificate.rosette(cx: Double, cy: Double, r: Double, lobes: Int, phase: Double): GPath {
    val p = GPath()
    val steps = 240; val n = lobes.toDouble()
    for (i in 0 until steps) {
        val t = i.toDouble() / steps.toDouble() * 2 * Math.PI
        val rr = r * (0.72 + 0.2 * cos(n * t + phase) + 0.08 * cos(2 * n * t - phase))
        if (i == 0) p.move(cx + rr * cos(t), cy + rr * sin(t)) else p.line(cx + rr * cos(t), cy + rr * sin(t))
    }
    p.close()
    return p
}

/**
 * A guilloche ribbon along a strip: sine strands a part of a wave apart, blue ones woven with shorter gold ones, each
 * a whole number of waves long so that the ends meet the corners alike.
 */
internal fun Certificate.ribbon(g: Pict, length: Double, y: Double, height: Double, turn: Double) {
    val blueWaves = max(1.0, roundAway(length / 26)); val goldWaves = max(1.0, roundAway(length / 17))
    fun strand(waves: Double, phase: Double, amp: Double): GPath {
        val p = GPath()
        val steps = max(8, (length / 0.7).toInt())
        for (i in 0..steps) {
            val u = i.toDouble() / steps.toDouble()
            val swell = 0.78 + 0.22 * cos(u * waves * Math.PI + turn)
            val v = y + amp * swell * sin(u * waves * 2 * Math.PI + phase)
            if (i == 0) p.move(u * length, v) else p.line(u * length, v)
        }
        return p
    }
    for (k in 0 until 3) g.stroke(strand(goldWaves, k.toDouble() * 2 * Math.PI / 3, height * 0.62), Pen(0.28, CertInk.gold))
    for (k in 0 until 4) g.stroke(strand(blueWaves, k.toDouble() * Math.PI / 2, height), Pen(0.28, CertInk.blue))
}

/** The fractal border: Koch curves end to end along a strip, one row pointing out and one in from the same line. */
internal fun Certificate.koch(g: Pict, length: Double, y: Double) {
    val cells = max(1, roundAway(length / 11.5).toInt()); val w = length / cells.toDouble()
    fun curve(a: DoubleArray, b: DoubleArray, depth: Int, out: MutableList<DoubleArray>) {
        if (depth == 0) { out.add(b); return }
        val dx = (b[0] - a[0]) / 3; val dy = (b[1] - a[1]) / 3
        val p = doubleArrayOf(a[0] + dx, a[1] + dy); val q = doubleArrayOf(a[0] + 2 * dx, a[1] + 2 * dy)
        // the peak: the middle third turned sixty degrees
        val s = sqrt(3.0) / 2
        val m = doubleArrayOf(p[0] + dx / 2 + dy * s, p[1] + dy / 2 - dx * s)
        curve(a, p, depth - 1, out); curve(p, m, depth - 1, out); curve(m, q, depth - 1, out); curve(q, b, depth - 1, out)
    }
    val up = arrayListOf(doubleArrayOf(0.0, y)); val down = arrayListOf(doubleArrayOf(length, y))
    for (i in 0 until cells) {
        curve(doubleArrayOf(i.toDouble() * w, y), doubleArrayOf((i + 1).toDouble() * w, y), 3, up)
        curve(doubleArrayOf(length - i.toDouble() * w, y), doubleArrayOf(length - (i + 1).toDouble() * w, y), 3, down)
    }
    g.stroke(GPath.poly(up), Pen(0.3, CertInk.blue, join = Join.ROUND))
    g.stroke(GPath.poly(down), Pen(0.3, CertInk.thin(CertInk.blue, 0.55), join = Join.ROUND))
}

// The words

/**
 * The title as a diploma breaks it: the first word alone and large, the rest under it. A title with no " of " in it
 * stays on one line.
 */
fun Certificate.titleLines(title: String): List<String> {
    val cut = title.indexOf(" of ")
    if (cut < 0) return listOf(title)
    return listOf(title.substring(0, cut), title.substring(cut + 1))
}

internal fun Certificate.heading(g: Pict, f: Certificate.Figures, words: Certificate.Words) {
    val l = CertPage.left; val r = CertPage.right; val m = CertPage.middle
    caps(g, words.issuer, l, 74.0, 7.4, spacing = 0.22)
    caps(g, words.kicker, r, 74.0, 7.4, align = Align.RIGHT, spacing = 0.22)
    g.stroke(GPath.line(l, 80.0, r, 80.0), Pen(0.6, CertInk.rule))
    val number = filled(words.number, mapOf("serial" to f.serial))
    // letter spacing follows the last letter too, so a line set to the right starts that much further right
    g.text(Line(number, l, 91.0, Face.MONO, 7.0, 0.06, Align.LEFT, CertInk.red))
    g.text(Line(number, r + 0.06 * 7, 91.0, Face.MONO, 7.0, 0.06, Align.RIGHT, CertInk.red))

    // The title in blackletter, each line as large as its row allows and no wider than the words below it.
    val title = titleLines(words.title)
    for ((i, line) in title.withIndex()) {
        val large = if (title.size == 1) 34.0 else if (i == 0) 50.0 else 27.0
        val size = min(large, large * (r - l) / max(1.0, measure(line, Face.BLACKLETTER, large)))
        val y = if (title.size == 1) 146.0 else if (i == 0) 133.0 else 133 + i.toDouble() * 29
        g.text(Line(line, m, y, Face.BLACKLETTER, size, align = Align.CENTER, fill = CertInk.text))
    }
    // a gold rule with a lozenge at its middle
    g.stroke(GPath.line(m - 78, 174.0, m - 7, 174.0), Pen(0.7, CertInk.gold)); g.stroke(GPath.line(m + 7, 174.0, m + 78, 174.0), Pen(0.7, CertInk.gold))
    g.fill(GPath.poly(listOf(doubleArrayOf(m - 4, 174.0), doubleArrayOf(m, 171.4), doubleArrayOf(m + 4, 174.0), doubleArrayOf(m, 176.6)), closed = true), CertInk.gold)
    g.text(Line(words.lead, m, 190.0, Face.SERIF_ITALIC, 12.5, align = Align.CENTER, fill = CertInk.label))
    // the line to write the name on, itself a row of microtext
    micro(g, words.nameLine + ". ", m - 140, 211.0, 280.0, 2.4, CertInk.blue)
    g.text(Line(words.nameNote, m, 219.0, Face.SERIF_ITALIC, 6.4, align = Align.CENTER, fill = CertInk.label))
}

/** The statement and the table of figures. */
internal fun Certificate.body(g: Pict, trip: Trip, f: Certificate.Figures, sky: TransitSky, words: Certificate.Words) {
    val l = CertPage.left; val r = CertPage.right
    // The statement fills the room between the route and the table: five lines at the most, a longer one (more
    // bodies passed) set smaller until it fits, and a shorter one moved down to sit in the middle of the room.
    val said = statement(trip, sky, words); val lead = CertPage.row / 2
    var size = 10.0; var lines = balanced(said, Face.SERIF, size, r - l)
    while (lines.size > 5 && size > 5) { size -= 0.25; lines = balanced(said, Face.SERIF, size, r - l) }
    val last = CertPage.table - 14; val first = last - 4 * lead
    paragraph(g, lines, Face.SERIF, size, y = first + (5 - min(5, lines.size)).toDouble() * lead / 2, lead = lead, color = CertInk.text)

    val rows: List<List<String>> = listOf(
        listOf(words.from, f.from, words.to, f.to),
        listOf(words.departed, f.departed, words.arrived, f.arrived),
        listOf(words.elapsed, f.elapsed, words.own, f.own),
        listOf(words.flown, f.km, words.flownAU, f.au),
        listOf(words.mean, f.mean, words.lag, f.lag),
        listOf(words.light, f.light, words.passed, f.passed),
    )
    val top = CertPage.table; val step = CertPage.row; val gap = 20.0; val half = (r - l - gap) / 2
    g.stroke(GPath.line(l, top, r, top), Pen(0.8, CertInk.blue))
    for ((i, row) in rows.withIndex()) {
        val y0 = top + i.toDouble() * step
        for (k in 0..1) {
            val x = if (k == 0) l else l + half + gap; val name = row[k * 2]; val value = row[k * 2 + 1]
            caps(g, name, x, y0 + 7.4, 4.9)
            g.text(Line(value, x, y0 + 18.2, Face.SERIF, 11.5, align = Align.LEFT, fill = CertInk.text))
            g.stroke(GPath.line(x, y0 + step, x + half, y0 + step), Pen(0.5, CertInk.rule))
        }
    }
}

/** Two lines to sign on, the seal between them, and the foot of the sheet. */
internal fun Certificate.signatures(g: Pict, f: Certificate.Figures, words: Certificate.Words, rune: Rune?, ends: RuneEnds, turn: Double) {
    val l = CertPage.left; val r = CertPage.right; val m = CertPage.middle; val y = 694.0; val cy = 673.0; val long = 150.0
    // the guilloche rosette behind the seal
    for (k in 0 until 9) g.stroke(rosette(m, cy, r = 39.0, lobes = 12, phase = turn + k.toDouble() * 2 * Math.PI / 9), Pen(0.25, CertInk.thin(CertInk.blue, 0.42)))
    for (k in 0 until 6) g.stroke(rosette(m, cy, r = 31.0, lobes = 7, phase = -turn + k.toDouble() * 2 * Math.PI / 6), Pen(0.25, CertInk.thin(CertInk.gold, 0.7)))
    g.fill(GPath.circle(m, cy, 25.5), CertInk.paper)
    g.stroke(GPath.circle(m, cy, 25.5), Pen(0.9, CertInk.blue))
    g.stroke(GPath.circle(m, cy, 19.0), Pen(0.4, CertInk.blue))
    circled(g, words.seal, m, cy, r = 20.4, size = 4.1, color = CertInk.blue)
    if (rune != null) {
        drawRune(g, rune, ends, x = m, y = cy, size = 26.0, color = CertInk.blue)
    } else {
        g.stroke(GPath.circle(m, cy, 11.0), Pen(1.2, CertInk.gold))
        g.stroke(GPath.circle(m, cy, 7.5), Pen(0.4, CertInk.blue))
    }
    g.text(Line(filled(words.number, mapOf("serial" to f.serial)), m, cy + 46, Face.MONO, 4.6, 0.06, Align.CENTER, CertInk.red))

    for (k in 0..1) {
        val x = if (k == 0) l else r - long; val name = if (k == 0) words.signer else words.witness
        micro(g, "$name. ", x, y, long, 2.4, CertInk.blue)
        caps(g, name, x, y + 9, 4.9)
    }
    // the witness has signed already, in a formal hand
    g.text(Line(words.witnessName, r - long / 2, y - 5, Face.SCRIPT, 21.0, align = Align.CENTER, fill = CertInk.blue))
    g.text(Line(words.foot, m, 730.5, Face.SERIF_ITALIC, 6.4, align = Align.CENTER, fill = CertInk.label))
}

/**
 * Words set round a circle in the serif's capitals, a letter at a time, each standing on the circle with its head
 * outward and taking its own width of the arc. The phrase repeats a whole number of times, spaced to close the circle
 * exactly.
 */
internal fun Certificate.circled(g: Pict, phrase: String, cx: Double, cy: Double, r: Double, size: Double, color: RGBA) {
    val one = ("$phrase ").uppercase().codePoints().toArray().map { String(Character.toChars(it)) }
    val round = 2 * Math.PI * r
    val widths = one.map { measure(it, Face.SERIF, size, spacing = 0.16) }; val once = widths.fold(0.0) { a, b -> a + b }
    if (!(one.size > 1 && r > 0 && once > 0)) return
    val times = max(1, floor(round / once).toInt())
    var along = 0.0
    for (i in 0 until times * one.size) {
        val letter = one[i % one.size]; val w = widths[i % one.size]
        if (letter != " ") {
            g.save()
            g.transform(Affine.translate(cx, cy).after(Affine.rotate(360 * (along + w / 2) / (once * times.toDouble()))).after(Affine.translate(0.0, -r)))
            g.text(Line(letter, 0.0, 0.0, Face.SERIF, size, align = Align.CENTER, fill = color))
            g.restore()
        }
        along += w
    }
}

// The rune in the seal

/** A rune drawn flat: its 100-unit box with its middle at x, y, `size` points across. */
private fun drawRune(g: Pict, rune: Rune, ends: RuneEnds, weight: Double = 6.0, x: Double, y: Double, size: Double, color: RGBA) {
    if (!(size > 0 && size.isFinite())) return
    val d = rune.drawing(weight = weight, ends = ends)
    g.save()
    g.transform(Affine.translate(x, y).after(Affine.scale(size / 100)).after(Affine.translate(-50.0, -50.0)))
    layRune(g, d, color)
    g.restore()
}

/** A rune drawing's shapes in the rune's own 100-unit box: outlines and joints filled, round strokes stroked. */
private fun layRune(g: Pict, d: RuneDrawing, color: RGBA) {
    fun shapes(list: List<List<com.rossgoodwin.glass.core.runes.RunePoint>>): GPath {
        val p = GPath()
        for (o in list) if (o.size > 2) p.poly(o.map { doubleArrayOf(it.x, it.y) }, closed = true)
        return p
    }
    // the strokes and the joints apart: the two can wind opposite ways and would cancel in one path
    g.fill(shapes(d.outlines), color)
    g.fill(shapes(d.joints), color)
    if (d.segments.isNotEmpty()) {
        val p = GPath()
        for (s in d.segments) {
            p.move(s.start.x, s.start.y)
            val c = s.control
            if (c != null) {
                p.curve(s.start.x + 2.0 / 3 * (c.x - s.start.x), s.start.y + 2.0 / 3 * (c.y - s.start.y),
                    s.end.x + 2.0 / 3 * (c.x - s.end.x), s.end.y + 2.0 / 3 * (c.y - s.end.y), s.end.x, s.end.y)
            } else p.line(s.end.x, s.end.y)
        }
        g.stroke(p, Pen(d.width, color, cap = Cap.ROUND, join = Join.ROUND))
    }
    d.ring?.let { g.stroke(GPath.circle(it.centre.x, it.centre.y, it.radius), Pen(d.width, color)) }
    when (val mark = d.mark) {
        is RuneMark.Disc -> g.fill(GPath.circle(mark.centre.x, mark.centre.y, mark.radius), color)
        is RuneMark.Square -> g.fill(GPath.rect(mark.origin.x, mark.origin.y, mark.origin.x + mark.side, mark.origin.y + mark.side), color)
        null -> {}
    }
}
