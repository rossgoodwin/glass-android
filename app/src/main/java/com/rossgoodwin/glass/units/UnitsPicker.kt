package com.rossgoodwin.glass.units

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.units.TempUnit

/*
 * The units' control: °C or °F, the phone's until picked (UnitsBook). A pick is kept as the user's own, and
 * `onPicked` tells the caller, so the glass can take it at once. Call these inside GlassTheme.
 *
 *   UnitsPicker   the two choices alone (the funnel's first sheet)
 *   UnitsRow      the settings sheet's block: the header, the two choices, the note under them
 */

/** The string for a unit's name on the control. */
fun unitName(u: TempUnit): Int = if (u == TempUnit.f) R.string.settings_units_f else R.string.settings_units_c

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnitsPicker(modifier: Modifier = Modifier, tag: String = "units", onPicked: (TempUnit) -> Unit = {}) {
    val book = Book.of(LocalContext.current)
    LocalConfiguration.current          // the phone's region or language changed: read again
    var kept by remember { mutableStateOf(UnitsBook.chosen(book)) }
    val now = kept ?: UnitsBook.now(book)
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth().testTag(tag)) {
        for ((i, u) in TempUnit.entries.withIndex()) {
            SegmentedButton(
                selected = now == u,
                onClick = { if (kept != u) { UnitsBook.choose(book, u); kept = u; onPicked(u) } },
                shape = SegmentedButtonDefaults.itemShape(index = i, count = TempUnit.entries.size),
                modifier = Modifier.testTag("$tag.${u.name}"),
            ) { Text(stringResource(unitName(u))) }
        }
    }
}

/** The settings sheet's block for the units, in the sheet's own spacing. */
@Composable
fun UnitsRow(modifier: Modifier = Modifier, onPicked: (TempUnit) -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.settings_units), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
        UnitsPicker(tag = "settings.units", onPicked = onPicked)
        Text(stringResource(R.string.settings_units_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp))
    }
}
