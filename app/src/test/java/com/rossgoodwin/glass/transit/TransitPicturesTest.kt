package com.rossgoodwin.glass.transit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.rossgoodwin.glass.core.draw.Align
import com.rossgoodwin.glass.core.draw.DrawOp
import com.rossgoodwin.glass.core.draw.Face
import com.rossgoodwin.glass.core.draw.Fill
import com.rossgoodwin.glass.core.draw.GPath
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.core.draw.RGBA
import com.rossgoodwin.glass.core.draw.Words
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.transit.Certificate
import com.rossgoodwin.glass.core.transit.Picture
import com.rossgoodwin.glass.core.transit.PictureDust
import com.rossgoodwin.glass.core.transit.fileName
import com.rossgoodwin.glass.core.transit.trip
import com.rossgoodwin.glass.draw.PictCanvas
import com.rossgoodwin.glass.draw.PictFaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Core's pictures on Android's canvas: a frame of the flight and the certificate drawn to a bitmap, and the
 *  certificate as a one-page PDF. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransitPicturesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val faces get() = PictFaces.of(app)

    private fun lit(b: Bitmap): Int {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px.count { Color.alpha(it) != 0 }
    }

    @Test fun aFrameOfTheFlightDraws() {
        val f = TransitFixtures.planned()
        f.advance(TransitFixtures.T + 2, TransitFixtures.sky)
        val o = Picture.Options(top = 40.0, bottom = 20.0, began = TransitFixtures.T, dust = PictureDust(TransitFixtures.T), levels = listOf(0.2, 0.5, 0.7, 0.1))
        val g = Picture.draw(f, TransitFixtures.sky, 390.0, 844.0, TransitFixtures.T + 2, TransitWords.legends(app), o)
        assertTrue(g.ops.isNotEmpty())
        val b = PictCanvas.bitmap(g, 1.0, faces)
        assertEquals(390, b.width); assertEquals(844, b.height)
        assertTrue("the stars and the display are there", lit(b) > 500)
        // the same picture again through one player, as the screen draws it each frame
        val player = PictCanvas.Player(faces); val c = Canvas(Bitmap.createBitmap(390, 844, Bitmap.Config.ARGB_8888))
        repeat(3) { player.draw(c, g.ops) }
        assertEquals("saves and restores come out even", 1, c.saveCount)
    }

    @Test fun aFlightThatIsOverAndOneHoldingDrawToo() {
        val over = TransitFixtures.doomed(lead = 20.0).also { it.advance(TransitFixtures.T + 60, TransitFixtures.sky) }
        assertTrue(over.crashed)
        for (f in listOf(over, TransitFixtures.holding(), TransitFixtures.arrived())) {
            val g = Picture.draw(f, TransitFixtures.sky, 844.0, 390.0, f.craft.t, TransitWords.legends(app), Picture.Options())
            assertTrue(lit(PictCanvas.bitmap(g, 0.5, faces)) > 100)
        }
    }

    @Test fun theCertificateDrawsInItsOwnFaces() {
        val trip = TransitFixtures.arrived().trip
        assertNotNull("the plan's last hold is a trip", trip)
        val page = TransitCertificatePdf.page(app, trip!!, TransitDoorGate(app).rune(), RuneEnds.ANGLED)
        assertEquals(Certificate.width, page.w, 0.0); assertEquals(Certificate.height, page.h, 0.0)
        val b = PictCanvas.bitmap(page, 1.0, faces)
        assertEquals(612, b.width); assertEquals(792, b.height)
        assertTrue(lit(b) > 5_000)
        // the four faces are the bundled files, not the system's stand-ins
        for ((face, file) in PictFaces.files) {
            assertTrue(file, app.assets.list("fonts")!!.contains("$file.ttf"))
            assertNotNull(faces.of(face))
        }
        assertFalse(faces.of(Face.SERIF) == android.graphics.Typeface.SERIF)
    }

    @Test fun aLineCountsTheSpacingAfterItsLastLetter() {
        val paint = Paint()
        val plain = Words("TRIP", 100.0, 50.0, Face.MONO, 20.0, 0.0, Align.CENTER, RGBA(1.0, 1.0, 1.0, 1.0), null)
        val spaced = plain.copy(spacing = 0.25)
        PictCanvas.set(paint, plain, faces); val w0 = paint.measureText("TRIP"); val x0 = PictCanvas.start(plain, paint)
        PictCanvas.set(paint, spaced, faces); val w1 = paint.measureText("TRIP"); val x1 = PictCanvas.start(spaced, paint)
        assertEquals("four letters, four spacings of a quarter of the size", w0 + 4 * 0.25f * 20f, w1, 0.5f)
        assertEquals(100f - w1 / 2, x1, 0.01f); assertEquals(100f - w0 / 2, x0, 0.01f)
        PictCanvas.set(paint, spaced.copy(align = Align.RIGHT), faces)
        assertEquals(100f - w1, PictCanvas.start(spaced.copy(align = Align.RIGHT), paint), 0.01f)
        assertEquals(100f, PictCanvas.start(spaced.copy(align = Align.LEFT), paint), 0f)
    }

    /** Whether this JVM can write a PDF at all: Robolectric has stood in for android.graphics.pdf with nothing
     *  behind it, and then the file's own checks are skipped (they run on a phone: docs/port/transit-app.md). */
    private fun writesPdf(): Boolean = try {
        val d = android.graphics.pdf.PdfDocument()
        try { d.finishPage(d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(10, 10, 1).create())); true } finally { d.close() }
    } catch (e: Exception) { false }

    @Test fun theCertificatesPageIsLetterSizedAndPlainVectorArt() {
        val trip = TransitFixtures.arrived().trip!!
        for (rune in listOf(null, TransitDoorGate(app).rune())) {
            val page = TransitCertificatePdf.page(app, trip, rune, RuneEnds.ANGLED)
            val info = TransitCertificatePdf.info(page)
            assertEquals(612, info.pageWidth); assertEquals(792, info.pageHeight); assertEquals(1, info.pageNumber)
            assertTrue("nothing on it would be a bitmap in the file", TransitCertificatePdf.plain(page.ops))
            assertTrue(page.ops.count { it is DrawOp.Text } > 20)
            // the same draw the PDF's page gets
            val c = Canvas(Bitmap.createBitmap(612, 792, Bitmap.Config.ARGB_8888))
            PictCanvas.draw(c, page, faces)
        }
    }

    @Test fun theCertificateIsAOnePagePdfOfItsOwnSize() {
        org.junit.Assume.assumeTrue("this JVM writes no PDF", writesPdf())
        val trip = TransitFixtures.arrived().trip!!
        val pdf = TransitCertificatePdf.file(app, trip, null, RuneEnds.ANGLED)
        assertNotNull(pdf)
        assertTrue("not empty", pdf!!.size > 1_000)
        assertEquals("%PDF-", String(pdf, 0, 5, Charsets.US_ASCII))
        val text = String(pdf, Charsets.ISO_8859_1)
        for (key in listOf("/CreationDate", "/ModDate", "/Producer")) assertFalse("$key is blanked", Regex(Regex.escape(key) + "\\s*[(<][^<]").containsMatchIn(text))
        // read back: one page, 612 by 792 points
        val f = File(app.cacheDir, "read-back.pdf").apply { writeBytes(pdf) }
        PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            assertEquals(1, r.pageCount)
            r.openPage(0).use { p -> assertEquals(612, p.width); assertEquals(792, p.height) }
        }
        val name = TransitCertificatePdf.name(app, trip)
        assertTrue(name, name.endsWith(".pdf")); assertFalse(name.contains("{"))
        assertEquals(name, Certificate.fileName(app.getString(com.rossgoodwin.glass.R.string.transit_certificate_file), trip))
    }

    @Test fun aPageThatIsNotPlainVectorArtMakesNoFile() {
        val box = GPath.rect(0.0, 0.0, 10.0, 10.0)
        fun page(op: DrawOp) = Pict(612.0, 792.0).also { it.ops.add(op) }
        assertTrue(TransitCertificatePdf.plain(page(DrawOp.FillPath(box, Fill.Solid(RGBA(0.0, 0.0, 0.0, 1.0)))).ops))
        if (writesPdf()) assertNotNull(TransitCertificatePdf.data(page(DrawOp.FillPath(box, Fill.Solid(RGBA(0.0, 0.0, 0.0, 1.0)))), faces))
        assertNull("see-through ink", TransitCertificatePdf.data(page(DrawOp.FillPath(box, Fill.Solid(RGBA(0.0, 0.0, 0.0, 0.5)))), faces))
        assertNull("a clip", TransitCertificatePdf.data(page(DrawOp.Clip(box, inverse = true)), faces))
        assertNull("a layer", TransitCertificatePdf.data(page(DrawOp.Layer(emptyList(), 0.5)), faces))
    }

    @Test fun blankingKeepsEveryByteInPlace() {
        val s = "<< /Producer (Skia/PDF m1 \\(x\\)) /CreationDate (D:20261222120000+00'00') /ProducerX (kept) /Title (t) >>"
        val data = s.toByteArray(Charsets.US_ASCII)
        for (k in listOf("/Producer", "/CreationDate")) TransitCertificatePdf.blank(k, data)
        val out = String(data, Charsets.US_ASCII)
        assertEquals(s.length, out.length)
        assertFalse(out.contains("Skia")); assertFalse(out.contains("D:2026"))
        assertTrue(out.contains("/ProducerX (kept)")); assertTrue(out.contains("/Title (t) >>"))
    }

    @Test fun sharingWritesOneFileAndSweepsTheLast() {
        val pdf = "%PDF-1.4 stand-in".toByteArray()
        val a = TransitCertificatePdf.write(app, pdf, "a.pdf"); val b = TransitCertificatePdf.write(app, pdf, "b.pdf")
        assertFalse(a.exists()); assertTrue(b.exists())
        assertEquals(TransitCertificatePdf.DIR, b.parentFile!!.name)
        assertEquals("%PDF-1.4 stand-in", b.readText())
        val send = TransitCertificatePdf.intent(app, pdf, "c.pdf")
        assertEquals("application/pdf", send.type)
        val uri = send.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)!!
        assertEquals(app.packageName + ".transit", uri.authority)
        assertTrue(send.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        TransitCertificatePdf.sweep(app)
        assertFalse(b.exists())
        assertTrue(File(app.cacheDir, TransitCertificatePdf.DIR).listFiles()!!.isEmpty())
    }
}
