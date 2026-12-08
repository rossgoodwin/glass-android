package com.rossgoodwin.glass.runes

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.runes.RuneShare
import com.rossgoodwin.glass.core.runes.RuneShareText
import com.rossgoodwin.glass.core.runes.RuneTallyTable
import java.io.File

/*
 * Runes passed on (core's RuneShare and RuneShareText): Share in Your runes hands Android's share sheet one small text
 * file, Runes.txt: the user's rune's code, what their runes share, and the code of every rune they keep whole, oldest
 * first. Android sends it wherever the user picks; Glass sends nothing itself. No picture leaves: every rune is a
 * short code.
 *
 * The file is written to a folder of its own in the app's cache (runes-share) and lent to the app the user picks
 * through a FileProvider that can reach that folder and nothing else, for reading only. The copy is deleted the next
 * time the ledger opens or runes are shared (sweep); Android may clear the cache sooner.
 */
object RuneShareKit {
    const val DIR = "runes-share"
    const val FILE = "Runes.txt"
    fun authority(c: Context) = c.packageName + ".runes"

    /** The runes as words, in the app's strings. */
    fun text(c: Context, s: RuneShare): String = RuneShareText.write(s, RuneShareText.Words(
        head = c.getString(R.string.rune_share_text_head),
        rune = { c.getString(R.string.rune_share_text_rune, it) },
        tally = c.getString(R.string.rune_share_text_tally),
        row = { c.getString(rowName(it)) },
        noisy = { c.getString(R.string.rune_tally_noisy, it) },
        codes = c.getString(R.string.rune_share_text_codes)))

    /** The tally's row names, as the ledger's. */
    fun rowName(row: RuneTallyTable.Row): Int = when (row) {
        RuneTallyTable.Row.LINES -> R.string.rune_tally_lines
        RuneTallyTable.Row.DIAGONAL -> R.string.rune_tally_diagonal
        RuneTallyTable.Row.JOINED -> R.string.rune_tally_joined
        RuneTallyTable.Row.RING -> R.string.rune_tally_ring
        RuneTallyTable.Row.DOT -> R.string.rune_tally_dot
        RuneTallyTable.Row.CURVE -> R.string.rune_tally_curve
    }

    /** Any copy left from an earlier share, deleted. */
    fun sweep(c: Context) { File(c.cacheDir, DIR).listFiles()?.forEach { it.delete() } }

    /** The file written afresh, in the share folder. */
    fun file(c: Context, s: RuneShare): File {
        sweep(c)
        val dir = File(c.cacheDir, DIR).apply { mkdirs() }
        return File(dir, FILE).apply { writeText(text(c, s) + "\n") }
    }

    /** What the share sheet is handed: the file, to read, and nothing else. */
    fun intent(c: Context, s: RuneShare): Intent {
        val uri = FileProvider.getUriForFile(c, authority(c), file(c, s))
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, c.getString(R.string.rune_share_title))
            clipData = ClipData.newRawUri(c.getString(R.string.rune_share_title), uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun share(c: Context, s: RuneShare) {
        val chooser = Intent.createChooser(intent(c, s), c.getString(R.string.rune_ledger_share))
        if (c !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        c.startActivity(chooser)
    }
}
