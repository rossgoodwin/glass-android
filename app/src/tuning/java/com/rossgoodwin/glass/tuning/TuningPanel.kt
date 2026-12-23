package com.rossgoodwin.glass.tuning

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.tuning.Tuning
import java.util.Locale

/*
 * The tuning panel: the switches for a real phone, in the Debug and Beta builds only (src/tuning; Release has none of
 * it, which TuningBuildTest holds).
 *
 * Each switch (core's Tuning.knobs) changes the glass live, under the sheet, and is kept across launches. Send
 * settings hands the file to Android's share sheet (the user's choice of where; nothing is sent by the app). Paste
 * settings reads a file back from the clipboard, for a set someone sends to try.
 */

/** The mark of a switch set away from its default. */
private val Changed = Color(0xFFD9A066)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuningPanel(onClose: () -> Unit) {
    val context = LocalContext.current
    val book = remember { TuningBook.of(context) }
    val t = book.t
    var pasted by remember { mutableStateOf<String?>(null) }
    val sections = remember { Tuning.knobs.map { it.section }.distinct() }
    val count = t.changed.size
    val none = stringResource(R.string.tuning_paste_none)

    // no scrim, and it rests part open: the glass shows above it and answers each switch as it moves
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false), scrimColor = Color.Transparent) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (count == 0) stringResource(R.string.tuning_title) else stringResource(R.string.tuning_title_changed, count),
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                TextButton(onClick = onClose) { Text(stringResource(R.string.tuning_done)) }
            }
            for (s in sections) {
                Text(s, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp).semantics { heading() })
                for (k in Tuning.knobs) if (k.section == s) KnobRow(k, t[k.key]) { book.set(k.key, it) }
                HorizontalDivider()
            }
            TuningTrip(onClose)
            OutlinedButton(onClick = { send(context, t.file(book.about)) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.tuning_send)) }
            OutlinedButton(onClick = {
                val read = clip(context)?.let { Tuning.read(it) }
                pasted = if (read == null) none else { book.use(read); context.getString(R.string.tuning_pasted, read.changed.size) }
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.tuning_paste)) }
            pasted?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text(stringResource(R.string.tuning_footer, count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { book.reset(); pasted = null }, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Text(stringResource(R.string.tuning_reset), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun KnobRow(knob: Tuning.Knob, value: Double, set: (Double) -> Unit) {
    val changed = value != knob.initial
    val title: @Composable (Modifier) -> Unit = { m ->
        Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(knob.label, style = MaterialTheme.typography.bodyLarge)
            if (changed) Box(Modifier.size(6.dp).background(Changed, CircleShape))
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        when (val kind = knob.kind) {
            is Tuning.Kind.Range -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    title(Modifier.weight(1f))
                    Text(show(value, kind.step) + kind.unit, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium,
                        color = if (changed) Changed else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Slider(value = value.toFloat(), onValueChange = { set(stepped(it.toDouble(), kind.step)) },
                    valueRange = kind.min.toFloat()..kind.max.toFloat())
            }
            Tuning.Kind.Toggle -> Row(
                Modifier.fillMaxWidth().toggleable(value = value == 1.0, role = Role.Switch, onValueChange = { set(if (it) 1.0 else 0.0) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                title(Modifier.weight(1f))
                Switch(checked = value == 1.0, onCheckedChange = null)
            }
            is Tuning.Kind.Choice -> {
                title(Modifier)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    kind.names.forEachIndexed { i, name -> FilterChip(selected = value.toInt() == i, onClick = { set(i.toDouble()) }, label = { Text(name) }) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(knob.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (changed) TextButton(onClick = { set(knob.initial) }) { Text(stringResource(R.string.tuning_default)) }
        }
    }
}

/** A slider's place held to the switch's steps (and to a clean figure: 0.15, not 0.15000000000000002). */
internal fun stepped(v: Double, step: Double): Double = Math.round(Math.round(v / step) * step * 1e6) / 1e6

internal fun show(v: Double, step: Double): String {
    val places = if (step >= 1) 0 else if (step >= 0.1) 1 else if (step >= 0.01) 2 else 3
    return String.format(Locale.US, "%.${places}f", v)
}

/** The file to Android's share sheet, as text: where it goes is the user's choice there. */
private fun send(c: Context, file: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "glass-tuning.json").putExtra(Intent.EXTRA_TEXT, file)
    try { c.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: RuntimeException) { /* nothing to share with */ }
}

private fun clip(c: Context): String? = try {
    c.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString()
} catch (e: RuntimeException) { null }
