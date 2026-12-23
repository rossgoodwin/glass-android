package com.rossgoodwin.glass.instruments

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.instruments.TypedAltitude
import kotlinx.coroutines.delay

/*
 * The typed altitude's field (AltitudeBook keeps it; core's TypedAltitude holds the rules): a whole number in feet or
 * meters, the app's units first with a switch beside it for the other (the switch isn't kept, since the figure is
 * kept in meters either way). Kept when the keyboard goes or Done is pressed, cleared by its button or by emptying
 * it. A figure outside the Dead Sea to above Everest isn't kept, and the field goes back to what stands.
 */

/**
 * @param metric the app's units: meters first when true, feet when false.
 * @param changed told when the kept figure changes (the hub's `altitudeChanged`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AltitudeField(metric: Boolean, changed: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { Book.of(context).prefs }
    val focus = LocalFocusManager.current
    var picked by rememberSaveable { mutableStateOf<TypedAltitude.Unit?>(null) }
    val unit = picked ?: TypedAltitude.unit(metric)
    var kept by remember { mutableStateOf(AltitudeBook.typed(prefs) != null) }
    var text by rememberSaveable { mutableStateOf(AltitudeBook.shown(prefs, unit)) }
    var focused by remember { mutableStateOf(false) }

    fun commit(u: TypedAltitude.Unit = unit) {
        val (moved, shown) = AltitudeBook.commit(prefs, text, u)
        text = shown; kept = AltitudeBook.typed(prefs) != null
        if (moved) changed()
    }
    /** The other unit: what's typed so far is read in the old one and kept, then shown in the new. */
    fun switch(to: TypedAltitude.Unit) {
        if (to == unit) return
        commit(unit); picked = to; text = AltitudeBook.shown(prefs, to)
    }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                label = { Text(stringResource(R.string.altitude_field)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commit(); focus.clearFocus() }),
                modifier = Modifier.weight(1f).testTag("altitude.field").onFocusChanged {
                    if (focused && !it.isFocused) commit()
                    focused = it.isFocused
                },
            )
            Spacer(Modifier.width(12.dp))
            val name = stringResource(R.string.altitude_unit)
            SingleChoiceSegmentedButtonRow(Modifier.testTag("altitude.unit").semantics { contentDescription = name }) {
                SegmentedButton(
                    selected = unit == TypedAltitude.Unit.FEET, onClick = { switch(TypedAltitude.Unit.FEET) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2), icon = {},
                ) { Text(stringResource(R.string.altitude_unit_feet)) }
                SegmentedButton(
                    selected = unit == TypedAltitude.Unit.METERS, onClick = { switch(TypedAltitude.Unit.METERS) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2), icon = {},
                ) { Text(stringResource(R.string.altitude_unit_meters)) }
            }
        }
        if (kept) TextButton(
            onClick = { AltitudeBook.forget(prefs); kept = false; text = ""; changed() },
            modifier = Modifier.testTag("altitude.clear"),
        ) { Text(stringResource(R.string.altitude_clear)) }
    }
}

/** The typed altitude folded away, where Glass already has an altitude of its own making: why typing one helps, and
 *  the field. Open from the start once one has been typed. */
@Composable
fun AltitudeFold(metric: Boolean, changed: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(AltitudeBook.typed(Book.of(context).prefs) != null) }
    Column(modifier) {
        Text(
            stringResource(R.string.altitude_more), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.padding(vertical = 12.dp).testTag("altitude.more"),
        )
        if (open) {
            Text(stringResource(R.string.altitude_closer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AltitudeField(metric, changed, Modifier.padding(top = 8.dp))
        }
    }
}

/** Which words say where Pressure's figure comes from, as a string resource; null for none to say. */
fun pressureLine(s: PressureSource.State): Int? = when {
    !s.barometer -> R.string.pressure_card_none
    s.from == TypedAltitude.From.TYPED -> R.string.pressure_card_altitude_typed
    s.from == TypedAltitude.From.GROUND -> R.string.pressure_card_altitude_ground
    s.from == TypedAltitude.From.WEATHER -> R.string.pressure_card_altitude_weather
    s.wantsAltitude -> R.string.pressure_card_altitude_none
    else -> null
}

/**
 * Settings' Altitude: its heading, where Pressure's figure comes from now, and the field. On a phone with no
 * barometer an altitude changes nothing, so there the section only says where Pressure comes from. Put it in the
 * settings sheet's `extra` rows.
 *
 * @param state where Pressure stands now (the hub's `pressureState`); read again each second while this shows.
 * @param metric the app's units.
 * @param changed the kept figure changed (the hub's `altitudeChanged`).
 */
@Composable
fun AltitudeSection(state: () -> PressureSource.State, metric: Boolean, changed: () -> Unit, modifier: Modifier = Modifier) {
    val s by produceState(state()) { while (true) { delay(1000); value = state() } }
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.settings_altitude), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
        pressureLine(s)?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("altitude.line")) }
        if (!s.barometer) return@Column
        // Glass has one already: the field folds away. Settled when the section first shows, so the field never
        // folds under a figure being typed when the weather's answer comes
        val fold = remember { s.from == TypedAltitude.From.GROUND || s.from == TypedAltitude.From.WEATHER }
        if (fold) AltitudeFold(metric, changed)
        else AltitudeField(metric, changed, Modifier.padding(top = 8.dp))
        Text(stringResource(R.string.settings_altitude_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }
}
