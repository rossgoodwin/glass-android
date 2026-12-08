package com.rossgoodwin.glass.runes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneAngles
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.RuneGrid
import com.rossgoodwin.glass.core.runes.RuneKeysSettings
import kotlin.math.roundToInt

/*
 * The keyboard's settings, behind its settings key (Glass for iOS's RuneKeysControls): the line ends (Angled by
 * default; Square, Round, Mixed), the weight, whether the keys dance, and what the keys draw with (lines, grid,
 * angles, joined, curves, rings, dots, mirror), which start as the starting rune's own until one changes. The sheet
 * covers the keys, so its first row shows the first keys' runes as the keyboard will draw them, and a change shows
 * there at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuneKeysControls(model: RuneKeys, onDone: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDone) {
        model.version; model.sheetVersion
        val k = model.keyboard
        val s = k.settings
        val b = s.builder ?: RuneKeysSettings.Builder(k.drawsWith)
        fun set(n: RuneKeysSettings) = model.settings(n)
        fun build(n: RuneKeysSettings.Builder) = model.settings(model.settings.copy(builder = n))

        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.rune_set_title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                TextButton(onDone) { Text(stringResource(R.string.rune_set_done)) }
            }
            // the first keys' runes as the keyboard will show them, since the sheet covers the keys
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (r in k.sheet(6)) RuneFace(r, s.ends, s.lineWeight, Modifier.weight(1f).height(44.dp))
            }

            Label(R.string.rune_set_ends)
            Choice(listOf(RuneEnds.ANGLED, RuneEnds.SQUARE, RuneEnds.ROUND, RuneEnds.MIX), s.ends, { set(model.settings.copy(ends = it)) }) {
                stringResource(when (it) { RuneEnds.ANGLED -> R.string.rune_ends_angled; RuneEnds.SQUARE -> R.string.rune_ends_square; RuneEnds.ROUND -> R.string.rune_ends_round; RuneEnds.MIX -> R.string.rune_ends_mix })
            }
            Slide(stringResource(R.string.rune_set_weight), s.lineWeight.toFloat(), 3f..10f, 0) { set(model.settings.copy(weight = it.toDouble())) }
            Toggle(R.string.rune_set_dance, s.dance) { set(model.settings.copy(dance = it, danceSeen = true)) }

            Text(stringResource(R.string.rune_set_draws), Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Slide(stringResource(R.string.rune_set_fewest, b.settings.min), b.settings.min.toFloat(), 1f..Rune.MAX_LINES.toFloat(), Rune.MAX_LINES - 2) {
                val n = it.roundToInt(); build(b.copy(min = n, max = maxOf(b.settings.max, n)))
            }
            Slide(stringResource(R.string.rune_set_most, b.settings.max), b.settings.max.toFloat(), 1f..Rune.MAX_LINES.toFloat(), Rune.MAX_LINES - 2) {
                val n = it.roundToInt(); build(b.copy(max = n, min = minOf(b.settings.min, n)))
            }
            Label(R.string.rune_set_grid)
            Choice(RuneGrid.entries, b.grid, { build(b.copy(grid = it)) }) { "${it.cols} × ${it.rows}" }
            Label(R.string.rune_set_angles)
            Choice(RuneAngles.entries, b.angles, { build(b.copy(angles = it)) }) {
                stringResource(when (it) { RuneAngles.ANY -> R.string.rune_angles_any; RuneAngles.FORTY_FIVE -> R.string.rune_angles_45; RuneAngles.SQUARE -> R.string.rune_angles_square })
            }
            Toggle(R.string.rune_set_joined, b.joined) { build(b.copy(joined = it)) }
            Slide(stringResource(R.string.rune_set_curves), b.settings.curves.toFloat(), 0f..1f, 0) { build(b.copy(curves = it.toDouble())) }
            Toggle(R.string.rune_set_ring, b.rings) { build(b.copy(rings = it)) }
            Toggle(R.string.rune_set_dot, b.dots) { build(b.copy(dots = it)) }
            Toggle(R.string.rune_set_mirror, b.mirror) { build(b.copy(mirror = it)) }
            if (s.builder != null) TextButton({ set(model.settings.copy(builder = null)) }) { Text(stringResource(R.string.rune_set_reset)) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun Label(id: Int) = Text(stringResource(id), style = MaterialTheme.typography.bodyLarge)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(all: List<T>, now: T, pick: (T) -> Unit, name: @Composable (T) -> String) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        all.forEachIndexed { i, v ->
            SegmentedButton(v == now, { pick(v) }, SegmentedButtonDefaults.itemShape(i, all.size), icon = {}) { Text(name(v), maxLines = 1) }
        }
    }
}

@Composable
private fun Slide(label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, change: (Float) -> Unit) {
    Column {
        Text(label, Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.bodyLarge)
        Slider(value, change, Modifier.semantics { contentDescription = label }, valueRange = range, steps = steps)
    }
}

@Composable
private fun Toggle(id: Int, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(id), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(on, null)
    }
}
