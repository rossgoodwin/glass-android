package com.rossgoodwin.glass.lines

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.draw.Pict
import com.rossgoodwin.glass.draw.PictCanvas
import java.io.ByteArrayOutputStream
import java.io.File

/*
 * Lines' shutter (the page's take() and give()): when the walk ends with four whole lines and the user presses the
 * shutter, the frame as it stands is drawn off screen, about 1,600 pixels across, on its ground, with "LINES" and the
 * milestone along its foot (core's LinesShutter), and "Keep the picture" hands that PNG to Android's share sheet,
 * where the user chooses where it goes. Nothing else goes with it (the declaration's `linesShared` row).
 *
 * The file is written to a folder of its own in the app's cache (lines-share) and lent to the app the user picks
 * through a FileProvider that can reach that folder and nothing else, for reading only. The copy is deleted the next
 * time a picture is shared.
 */
class LinesShot(val png: ByteArray, val name: String) {
    companion object {
        const val DIR = "lines-share"

        fun make(pict: Pict, name: String): LinesShot? = try {
            val b = PictCanvas.bitmap(pict)
            val out = ByteArrayOutputStream()
            if (b.compress(Bitmap.CompressFormat.PNG, 100, out)) LinesShot(out.toByteArray(), name) else null
        } catch (e: RuntimeException) { null } catch (e: OutOfMemoryError) { null }

        fun authority(c: Context): String = c.packageName + ".lines"

        /** The picture written afresh, alone in the share folder. */
        fun file(c: Context, s: LinesShot): File {
            val dir = File(c.cacheDir, DIR).apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            return File(dir, s.name).apply { writeBytes(s.png) }
        }

        /** What the share sheet is handed: the picture, to read, and nothing else. */
        fun intent(c: Context, s: LinesShot): Intent {
            val uri = FileProvider.getUriForFile(c, authority(c), file(c, s))
            return Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, c.getString(R.string.lines_share_title))
                clipData = ClipData.newRawUri(c.getString(R.string.lines_share_title), uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        fun share(c: Context, s: LinesShot) {
            val chooser = Intent.createChooser(intent(c, s), c.getString(R.string.lines_share_title))
            if (c !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { c.startActivity(chooser) } catch (e: RuntimeException) { /* nothing on the phone takes a picture: nothing happens */ }
        }
    }
}

/** Lines' own FileProvider (a class of its own, so its entry in the manifest stands beside the runes'). */
class LinesFiles : FileProvider()
