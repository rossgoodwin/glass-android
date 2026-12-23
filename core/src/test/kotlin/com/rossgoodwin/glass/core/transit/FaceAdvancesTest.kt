package com.rossgoodwin.glass.core.transit

import com.rossgoodwin.glass.core.draw.Advances
import com.rossgoodwin.glass.core.draw.ApproxType
import com.rossgoodwin.glass.core.draw.Face
import com.rossgoodwin.glass.core.draw.advances
import java.io.File
import org.junit.jupiter.api.Assumptions.assumeTrue
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

// The certificate's faces (draw/Advances.kt): the tables core measures them by, against the font files where they are
// at hand, and against the certificate's own words. From FaceAdvancesTests.swift.
class FaceAdvancesTest {
    private val files: List<Pair<Face, String>> = listOf(
        Face.BLACKLETTER to "manufacturing-consent-400", Face.SERIF to "eb-garamond-400", Face.SERIF_ITALIC to "eb-garamond-400-italic",
        Face.SCRIPT to "pinyon-script-400",
    )

    /**
     * What a TrueType file says of its letters: the units to an em, the ascent and descent, and each letter's advance,
     * read from its head, hhea, hmtx and cmap tables (the cmap's format 4, which covers every letter kept).
     */
    private class FontFile(val em: Int, val ascent: Int, val descent: Int, val advances: Map<Int, Int>) {
        companion object {
            fun read(d: ByteArray): FontFile? {
                fun u16(at: Int): Int = (d[at].toInt() and 0xFF) shl 8 or (d[at + 1].toInt() and 0xFF)
                fun s16(at: Int): Int { val v = u16(at); return if (v > 32_767) v - 65_536 else v }
                fun u32(at: Int): Int = u16(at) shl 16 or u16(at + 2)
                if (d.size <= 12) return null
                val tables = HashMap<String, Int>()
                for (i in 0 until u16(4)) {
                    val at = 12 + i * 16
                    tables[String(d, at, 4, Charsets.UTF_8)] = u32(at + 8)
                }
                val head = tables["head"] ?: return null; val hhea = tables["hhea"] ?: return null
                val hmtx = tables["hmtx"] ?: return null; val cmap = tables["cmap"] ?: return null
                val em = u16(head + 18); val ascent = s16(hhea + 4); val descent = -s16(hhea + 6)
                val long = u16(hhea + 34)
                fun advance(glyph: Int): Int = u16(hmtx + min(glyph, long - 1) * 4)
                var sub: Int? = null
                for (i in 0 until u16(cmap + 2)) {
                    val at = cmap + 4 + i * 8; val table = cmap + u32(at + 4)
                    if (u16(table) == 4) sub = table
                }
                val t = sub ?: return null
                val n = u16(t + 6) / 2; val ends = t + 14; val starts = ends + n * 2 + 2; val deltas = starts + n * 2; val offsets = deltas + n * 2
                val advances = HashMap<Int, Int>()
                for (k in 0 until n) {
                    val end = u16(ends + k * 2); val start = u16(starts + k * 2); val delta = u16(deltas + k * 2); val offset = u16(offsets + k * 2)
                    if (!(start <= end && start != 0xFFFF)) continue
                    for (c in start..min(end, 0xFFFE)) {
                        val glyph = if (offset == 0) (c + delta) and 0xFFFF else {
                            val g = u16(offsets + k * 2 + offset + (c - start) * 2)
                            if (g == 0) 0 else (g + delta) and 0xFFFF
                        }
                        if (glyph != 0) advances[c] = advance(glyph)
                    }
                }
                return FontFile(em, ascent, descent, advances)
            }
        }
    }

    /** Skipped where the four font files are not at hand: see CertTrips.fonts. */
    @Test fun theTablesAreTheBundledFiles() {
        val fonts = CertTrips.fonts()
        for ((face, name) in files) {
            val at = fonts?.let { File(it, "$name.ttf") }
            assumeTrue(at != null && at.isFile, "no $name.ttf at hand")
            val file = assertNotNull(FontFile.read(at!!.readBytes()), name); val table = assertNotNull(face.advances, name)
            assertEquals(table.em, file.em.toDouble(), name); assertEquals(table.ascent, file.ascent.toDouble(), name); assertEquals(table.descent, file.descent.toDouble(), name)
            assertEquals(95, table.basic.size, name)
            for (u in 0x20..0x7E) {
                assertEquals((file.advances[u] ?: 0).toDouble(), table.units(u), "$name U+${u.toString(16)}")
            }
            assertEquals(file.advances.keys.filter { it > 0x7E }.toSet(), table.more.keys.toSet(), name)
            for ((u, w) in table.more) assertEquals((file.advances[u] ?: -1).toDouble(), w, "$name U+${u.toString(16)}")
            // every letter a certificate prints is in the face, so nothing falls back to another
            val words = CertTrips.draftStrings.joinToString("") + "0123456789ABCDEF-:.,"
            for (u in words.codePoints().toArray()) {
                if (face != Face.BLACKLETTER || Character.isAlphabetic(u) || u == ' '.code) {
                    assertNotNull(file.advances[u], "$name lacks ${String(Character.toChars(u))}")
                }
            }
        }
    }

    /** The same last check with no font file: every letter a certificate prints has its width in each face's table. */
    @Test fun theTablesHoldEveryLetterTheCertificatePrints() {
        val words = CertTrips.draftStrings.joinToString("") + "0123456789ABCDEF-:.,"
        for ((face, name) in files) {
            val table = assertNotNull(face.advances, name)
            for (u in words.codePoints().toArray()) {
                if (face != Face.BLACKLETTER || Character.isAlphabetic(u) || u == ' '.code) {
                    val known = (u >= 0x20 && u - 0x20 < table.basic.size && table.basic[u - 0x20] > 0) || table.more.containsKey(u)
                    assertEquals(true, known, "$name has no width for ${String(Character.toChars(u))}")
                }
            }
        }
    }

    @Test fun measuring() {
        val t = Advances.serif
        assertEquals(2 * t.units('0'.code) / t.em * 10, t.advance("00", 10.0))
        assertEquals(t.advance("ab", 10.0) + 2, t.width("ab", 10.0, 0.1), 1e-9)
        assertEquals(1, "0123456789".map { t.units(it.code) }.toSet().size, "the serif's figures are one width, which the route's columns lean on")
        assertEquals(t.em / 2, t.units(0x4E2D), "a letter the face lacks")
        for (face in listOf(Face.MONO, Face.CLOCK, Face.FIGURE, Face.GLYPH)) assertNull(face.advances)
        // the stand-in measures the certificate's faces by the same tables
        assertEquals(Advances.script.advance("Nobody", 21.0), ApproxType().advance("Nobody", Face.SCRIPT, 21.0))
        assertEquals(-10.07, ApproxType().metrics(Face.SERIF, 10.0).ascent, 1e-9)
    }
}
