package com.rossgoodwin.glass.transit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.listen.ListenCard
import com.rossgoodwin.glass.listen.ListenNote
import com.rossgoodwin.glass.listen.ListenPaused
import com.rossgoodwin.glass.ui.GlassCard

/** The radio's control on the view ahead, under the way out, and its panel. Listen's card, its line and its Battery
 *  Saver notice stand over the view as they do over the glass. */
@Composable
fun BoxScope.TransitRadioLayer(deck: TransitDeck, radio: TransitRadio) {
    val listen = radio.listen
    var panel by remember { mutableStateOf(false) }
    val state = stringResource(transitRadioWord(radio.playing))

    // under the way out, clear of the Plan control across from it
    TransitChip(stringResource(R.string.transit_radio), onClick = { panel = !panel }, prominent = listen.on,
        modifier = Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 112.dp).testTag("transit.radio").semantics { stateDescription = state })
    if (panel) TransitRadioPanel(radio, onClose = { panel = false },
        modifier = Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 168.dp, end = 20.dp, bottom = 12.dp).widthIn(max = 320.dp))

    if (listen.note) ListenNote(Modifier.align(Alignment.Center))
    if (listen.notice) ListenPaused(Modifier.align(Alignment.BottomCenter).padding(bottom = 124.dp)
        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(22.dp)).padding(vertical = 14.dp, horizontal = 22.dp))
    if (listen.card) ListenCard(onDone = {}, modifier = Modifier.align(Alignment.TopCenter).padding(start = 16.dp, end = 16.dp, top = 60.dp), listen = listen)
    // Listen's card takes the panel's place, so the two never stand together
    LaunchedEffect(listen.card) { if (listen.card) panel = false }
    // the stick rests while the panel is read
    LaunchedEffect(panel) { deck.cover("radio", panel) }
}

/** The radio's panel: its three choices, what the display does, and the hum's switch. */
@Composable
fun TransitRadioPanel(radio: TransitRadio, onClose: () -> Unit, modifier: Modifier = Modifier) {
    GlassCard(modifier.testTag("transit.radio.panel")) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.transit_radio), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Column {
                for (c in TransitRadio.Choice.entries) {
                    val on = radio.playing == c
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = on, role = Role.RadioButton, onClick = { radio.choose(c) }).testTag("radio-choice-${c.raw}"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RadioButton(selected = on, onClick = null)
                        Text(stringResource(transitRadioWord(c)))
                    }
                }
            }
            Text(stringResource(R.string.transit_radio_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = radio.humOn, role = Role.Switch, onValueChange = { radio.setHum(it) }).testTag("transit.hum"),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.transit_hum), Modifier.weight(1f))
                Switch(checked = radio.humOn, onCheckedChange = null)
            }
            Text(stringResource(R.string.transit_hum_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row { Spacer(Modifier.weight(1f)); TextButton(onClick = onClose) { Text(stringResource(R.string.transit_done)) } }
        }
    }
}
