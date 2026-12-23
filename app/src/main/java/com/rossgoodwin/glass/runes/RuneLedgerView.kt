package com.rossgoodwin.glass.runes

import androidx.compose.foundation.layout.widthIn
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.RuneLedgerFigures
import com.rossgoodwin.glass.core.runes.RuneShare
import com.rossgoodwin.glass.core.runes.RuneTallyTable
import com.rossgoodwin.glass.core.runes.drawing
import java.text.NumberFormat

/*
 * Your runes (Glass for iOS's RuneLedgerView): the user's rune large, a way to the keyboard, Share (RuneShareKit),
 * what their runes share (the tally, core's RuneTallyTable, over the runes kept whole, against the keys' sheet, with
 * how many are kept verbatim, and that older ones are kept in part back to the first), and every rune the box holds,
 * the newest first: whole, then in part with how many each stands for. Nothing here can be taken back.
 *
 * A full screen, inside GlassTheme. onKeyboard: close this and open the keyboard. onDone: close.
 */
@Composable
fun RuneLedgerScreen(onKeyboard: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier, model: RuneKeys = RuneKeys.of(LocalContext.current)) {
    val context = LocalContext.current
    BackHandler(onBack = onDone)
    LaunchedEffect(Unit) { RuneShareKit.sweep(context) }
    model.version
    val k = model.keyboard
    val user = model.user
    val box = k.kept.box
    val f = remember(box) { RuneLedgerFigures(box) }
    val ends = k.settings.ends; val weight = k.settings.lineWeight
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.rune_ledger_title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                TextButton(onDone) { Text(stringResource(R.string.rune_ledger_done)) }
            }
            // a column in the middle of a wide screen
            LazyColumn(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 640.dp).fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item("rune") {
                    val name = stringResource(R.string.rune_corner)
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        RuneFace(user, ends, weight, Modifier.size(120.dp).semantics { contentDescription = name })
                        OutlinedButton(onKeyboard) { Text(stringResource(R.string.rune_ledger_keyboard)) }
                        OutlinedButton({ RuneShareKit.share(context, RuneShare(user, k.kept)) }) { Text(stringResource(R.string.rune_ledger_share)) }
                    }
                }
                if (f.typed > 0) {
                    item("tally") {
                        val whole = box.whole
                        val table = remember(box, model.sheetVersion) { RuneTallyTable(whole, k.sheet(36)) }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Head(R.string.rune_tally_title)
                            Tally(table)
                            val small = MaterialTheme.typography.bodySmall; val faint = MaterialTheme.colorScheme.onSurfaceVariant
                            Text(if (table.noisy) stringResource(R.string.rune_tally_noisy, f.whole) else stringResource(R.string.rune_tally_note), style = small, color = faint)
                            Text(stringResource(R.string.rune_tally_whole, f.whole), style = small, color = faint)
                            Text(if (f.partialOf > 0) stringResource(R.string.rune_tally_partial, f.partialOf) else stringResource(R.string.rune_tally_room), style = small, color = faint)
                        }
                    }
                    item("whole") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Head(R.string.rune_ledger_whole)
                            RuneTiles(remember(box) { box.whole.asReversed() }, ends, weight)
                        }
                    }
                    if (f.partial > 0) item("part") {
                        val part = remember(box) { box.remnants.asReversed() }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Head(R.string.rune_ledger_part)
                            RuneTiles(remember(part) { part.map { it.rune } }, ends, weight, remember(part) { part.map { it.of } })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Head(id: Int) = Text(stringResource(id), Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)

/** The tally: each row's name, its figure among the runes kept, and among the keys. */
@Composable
private fun Tally(t: RuneTallyTable) {
    val col = 84.dp
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.rune_tally_kept), Modifier.width(col), textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.rune_tally_keys), Modifier.width(col), textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
        for (row in RuneTallyTable.Row.entries) {
            val (kept, sheet) = t.figures(row)
            Row(Modifier.semantics(mergeDescendants = true) { }) {
                Text(stringResource(RuneShareKit.rowName(row)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Figure(kept, col); Figure(sheet, col)
            }
        }
    }
}

@Composable
private fun Figure(f: RuneTallyTable.Figure, w: Dp) {
    val none = stringResource(R.string.rune_tally_none)
    val text = when (f) {
        is RuneTallyTable.Figure.Tenths -> remember(f) { NumberFormat.getNumberInstance().apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }.format(f.n / 10.0) }
        is RuneTallyTable.Figure.Percent -> remember(f) { NumberFormat.getPercentInstance().format(f.p / 100.0) }
        RuneTallyTable.Figure.None -> "–"
    }
    Text(text, Modifier.width(w).semantics { if (f == RuneTallyTable.Figure.None) contentDescription = none }, textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
}

/*
 * Runes in a grid (the ledger's whole and worn runes). The whole grid is one picture: every rune's shapes gathered
 * into a handful of paths (RuneInk), built once when the runes, the ends, the weight or the width change, and drawn in
 * a few calls however many runes there are; no tile is a view of its own. of: how many runes each tile stands for,
 * written under it.
 */
@Composable
fun RuneTiles(runes: List<Rune>, ends: RuneEnds, weight: Double, of: List<Int>? = null) {
    val ink = LocalContentColor.current
    val res = LocalContext.current.resources
    val said = remember(of) { of?.joinToString(", ") { res.getString(R.string.rune_ledger_of, it) } ?: "" }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = maxOf(1, ((maxWidth.value + GAP) / (CELL + GAP)).toInt())
        val rows = (runes.size + cols - 1) / cols
        val rowH = CELL + GAP + (if (of != null) NOTE else 0f)
        Spacer(Modifier.fillMaxWidth().height((rows * rowH).dp).then(if (of == null) Modifier.clearAndSetSemantics { } else Modifier.semantics { contentDescription = said }).drawWithCache {
            val cellW = size.width / cols; val cell = CELL.dp.toPx(); val rh = rowH.dp.toPx()
            val all = RuneInk()
            for ((i, r) in runes.withIndex()) {
                val x = (i % cols) * cellW + (cellW - cell) / 2; val y = (i / cols) * rh
                all.add(r.drawing(weight = weight, ends = ends), x, y, cell)
            }
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 11.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER; color = ink.copy(alpha = 0.7f).toArgb()
            }
            onDrawBehind {
                all.draw(this, ink)
                if (of != null) drawIntoCanvas { c ->
                    for (i in runes.indices) if (i < of.size) c.nativeCanvas.drawText("×${of[i]}", (i % cols) * cellW + cellW / 2, (i / cols) * rh + cell + paint.textSize, paint)
                }
            }
        })
    }
}

private const val CELL = 40f
private const val GAP = 8f
private const val NOTE = 14f
