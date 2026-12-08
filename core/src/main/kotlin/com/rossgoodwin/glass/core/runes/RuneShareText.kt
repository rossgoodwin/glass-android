package com.rossgoodwin.glass.core.runes

/*
 * Runes shared as words (GlassCore's RuneShare.swift and RuneShareText.swift): what the share sheet carries. Nothing
 * goes through a network of Glass's: the user shares a small text file through Android's share sheet, wherever they
 * pick. No picture leaves: every rune is a short code.
 *
 * What goes in: the sender's own rune and the runes their box holds whole (the 300 newest at most); no remnant, no
 * count, nothing about the phone or when anything was kept.
 *
 * The text, for a person to read and paste anywhere: the sender's rune's code, what their runes share (the ledger's
 * tally, the kept column alone, with the ledger's noise line under twenty), and every rune by its code, oldest first.
 * The words come from the app's strings, so core holds only the layout.
 */
data class RuneShare(
    /** The sender's own rune, if any. */
    val rune: Rune?,
    /** The runes, oldest first. */
    val runes: List<Rune>,
) {
    /** What a phone shares: its user's rune and the whole runes its box holds. */
    constructor(user: Rune, kept: RuneKept) : this(user, kept.box.whole.takeLast(MAXRUNES))

    companion object {
        const val MAXRUNES = 300
    }
}

object RuneShareText {
    /** The words, as the app has them. */
    class Words(
        val head: String,
        /** "My rune: %s", with the rune's code. */
        val rune: (String) -> String,
        /** The tally's heading. */
        val tally: String,
        /** Each tally row's name, as the ledger's. */
        val row: (RuneTallyTable.Row) -> String,
        /** The ledger's line under twenty kept, with how many. */
        val noisy: (Int) -> String,
        /** The heading over the codes. */
        val codes: String,
        /** A last line, if the app has one. */
        val foot: String? = null,
    )

    /** Codes on a line: short enough for a phone's message bubble to wrap between lines rather than inside them. */
    const val PER_LINE = 6

    fun write(s: RuneShare, w: Words): String {
        val out = arrayListOf(w.head)
        s.rune?.let { out += ""; out += w.rune(it.code) }
        if (s.runes.isNotEmpty()) {
            val t = RuneTallyTable(s.runes, emptyList())
            out += ""; out += w.tally
            for (row in RuneTallyTable.Row.entries) out += "${w.row(row)} ${figure(t.figures(row).first)}"
            if (t.noisy) out += w.noisy(s.runes.size)
            out += ""; out += w.codes
            out += s.runes.map { it.code }.chunked(PER_LINE).map { it.joinToString(" ") }
        }
        if (w.foot != null) { out += ""; out += w.foot }
        return out.joinToString("\n")
    }

    /** A figure as the ledger shows it in English: lines to one decimal, the rest a whole percent. */
    fun figure(f: RuneTallyTable.Figure): String = when (f) {
        is RuneTallyTable.Figure.Tenths -> "${f.n / 10}.${f.n % 10}"
        is RuneTallyTable.Figure.Percent -> "${f.p}%"
        RuneTallyTable.Figure.None -> "–"
    }
}
