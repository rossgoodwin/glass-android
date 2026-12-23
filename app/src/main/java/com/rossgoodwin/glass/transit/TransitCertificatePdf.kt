package com.rossgoodwin.glass.transit

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.Fill
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.transit.Certificate
import com.rossgoodwin.glass.core.transit.Ephemeris
import com.rossgoodwin.glass.core.transit.Trip
import com.rossgoodwin.glass.core.transit.fileName
import com.rossgoodwin.glass.core.transit.picture
import com.rossgoodwin.glass.draw.PictCanvas
import com.rossgoodwin.glass.draw.PictFaces
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

/*
 * The certificate of trip completion as a file: a one-page PDF.
 *
 * Core lays the page out (Certificate.picture, 612 by 792 points) and this file puts it into a PDF as vector art
 * (android.graphics.pdf.PdfDocument): every rule, ribbon and rosette a path, every line of words text in the sheet's
 * own four faces and DM Mono, which Android embeds in the file. Nothing on the page is a bitmap. A page that asked
 * for anything a PDF would hold as one (an inverse clip, a layer, a blend, a gradient, a see-through ink) is refused
 * and makes no file.
 *
 * The file says only what the page says: the maker's line and any date Android writes into a PDF on its own are
 * blanked out, so the file carries nothing about the phone and no time but the trip's.
 *
 * "Share certificate" hands the file to Android's share sheet, where the user chooses where it goes. The bytes are
 * made in memory; to hand them over they are written to one folder of the app's cache (transit-share), which a
 * FileProvider of Trip's own lends for reading, and the copy is deleted the next time Trip opens or a certificate is
 * shared. Glass keeps nothing else of it.
 */
/** Trip's own FileProvider: a class of its own, since the manifest can name one provider class once. */
class TransitShareFiles : FileProvider()

object TransitCertificatePdf {
    const val DIR = "transit-share"
    const val TYPE = "application/pdf"
    fun authority(c: Context) = c.packageName + ".transit"

    /** The page for a trip, as core draws it with the app's words. The seal carries the door's rune when there is one. */
    fun page(c: Context, trip: Trip, rune: Rune?, ends: RuneEnds): Pict =
        Certificate.picture(trip, Ephemeris.shared, TransitWords.certificate(c), rune, ends)

    /** The file for a trip, or null if the page holds anything that is not plain vector art. Slow: off the main thread. */
    fun file(c: Context, trip: Trip, rune: Rune?, ends: RuneEnds): ByteArray? = data(page(c, trip, rune, ends), PictFaces.of(c))

    /** The one page's size: the picture's own, in points. */
    fun info(page: Pict): PdfDocument.PageInfo = PdfDocument.PageInfo.Builder(page.w.roundToInt(), page.h.roundToInt(), 1).create()

    /** The page as a one-page PDF of its own size, or null if the page holds anything that is not plain vector art. */
    fun data(page: Pict, faces: PictFaces): ByteArray? {
        if (!plain(page.ops)) return null
        val doc = PdfDocument()
        return try {
            val p = doc.startPage(info(page))
            PictCanvas.draw(p.canvas, page, faces)
            doc.finishPage(p)
            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            out.toByteArray().also { for (key in listOf("/CreationDate", "/ModDate", "/Producer", "/Creator")) blank(key, it) }
        } catch (e: Exception) { null } finally { doc.close() }
    }

    /**
     * Whether a list of operations is plain vector art: opaque solid fills, strokes and words, under saves and
     * transforms and nothing else. Core builds the certificate so; this is the check at the door, so a later change
     * to the page can never put a bitmap into the file unseen.
     */
    fun plain(ops: List<DrawOp>): Boolean {
        for (o in ops) when (o) {
            DrawOp.Save, DrawOp.Restore, is DrawOp.Transform -> {}
            is DrawOp.Clip, is DrawOp.SetBlend, is DrawOp.Layer -> return false
            is DrawOp.FillPath -> { val f = o.fill as? Fill.Solid ?: return false; if (f.color.a < 1) return false }
            is DrawOp.StrokePath -> if (o.pen.color.a < 1) return false
            is DrawOp.Text -> {
                o.words.fill?.let { if (it.a < 1) return false }
                o.words.stroke?.let { if (it.color.a < 1) return false }
            }
        }
        return true
    }

    /**
     * Blanks one entry of the file's information dictionary, name and value, with spaces of the same length, so
     * every offset in the file's table still points where it did.
     */
    fun blank(key: String, data: ByteArray) {
        val name = key.toByteArray(Charsets.US_ASCII)
        var from = 0
        while (true) {
            val at = find(data, name, from); if (at < 0) return
            from = at + name.size
            // a longer name that only begins the same is another entry
            if (from < data.size && (data[from].toInt().toChar().isLetterOrDigit())) continue
            var i = from
            while (i < data.size && data[i] == 0x20.toByte()) i++
            if (i >= data.size) return
            var end = -1
            if (data[i] == '('.code.toByte()) {
                var j = i + 1; var open = 1
                while (j < data.size) {
                    val b = data[j]
                    if (b == '\\'.code.toByte()) { j += 2; continue }
                    if (b == '('.code.toByte()) open++
                    if (b == ')'.code.toByte()) { open--; if (open == 0) { end = j + 1; break } }
                    j++
                }
            } else if (data[i] == '<'.code.toByte() && i + 1 < data.size && data[i + 1] != '<'.code.toByte()) {
                var j = i; while (j < data.size && data[j] != '>'.code.toByte()) j++
                if (j < data.size) end = j + 1
            }
            if (end < 0) continue
            for (k in at until end) data[k] = 0x20
            from = end
        }
    }

    private fun find(data: ByteArray, what: ByteArray, from: Int): Int {
        var i = from
        outer@ while (i <= data.size - what.size) {
            for (k in what.indices) if (data[i + k] != what[k]) { i++; continue@outer }
            return i
        }
        return -1
    }

    // ---------------------------------------------------------------- handing it over
    /** Any copy left from an earlier share, deleted. */
    fun sweep(c: Context) { File(c.cacheDir, DIR).listFiles()?.forEach { it.delete() } }

    /** The file's name for a trip, from the app's words. */
    fun name(c: Context, trip: Trip): String = Certificate.fileName(c.getString(R.string.transit_certificate_file), trip)

    /** The bytes written afresh in the share folder under the certificate's name. */
    fun write(c: Context, pdf: ByteArray, name: String): File {
        sweep(c)
        val dir = File(c.cacheDir, DIR).apply { mkdirs() }
        return File(dir, name).apply { writeBytes(pdf) }
    }

    /** What the share sheet is handed: the file, to read, and nothing else. */
    fun intent(c: Context, pdf: ByteArray, name: String): Intent {
        val uri = FileProvider.getUriForFile(c, authority(c), write(c, pdf, name))
        val title = c.getString(R.string.transit_certificate_share_title)
        return Intent(Intent.ACTION_SEND).apply {
            type = TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, title)
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun share(c: Context, pdf: ByteArray, name: String) {
        val chooser = Intent.createChooser(intent(c, pdf, name), c.getString(R.string.transit_certificate_share))
        if (c !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { c.startActivity(chooser) } catch (e: RuntimeException) { /* nothing on this phone takes a PDF */ }
    }
}
