package com.rossgoodwin.glass.shortcuts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.instruments.InstrumentWords
import com.rossgoodwin.glass.ui.GlassCard

/*
 * The cards a shortcut opens, over the glass: lay ShortcutHost where the other cards stand. It shows nothing until a
 * shortcut is pressed (ShortcutInbox), then the one card asked for, until Done or Back. `lines` are the instruments'
 * lines as the app last made them for TalkBack (InstrumentWords.lines); with none yet, each instrument says it has no
 * reading.
 */
@Composable
fun ShortcutHost(lines: List<InstrumentWords.Line>, modifier: Modifier = Modifier, now: () -> Long = System::currentTimeMillis,
                 /** Under the instruments' lines: the Pilot's note (notes/NoteFoot), where one shows. */
                 foot: (@Composable () -> Unit)? = null) {
    val showing = ShortcutInbox.showing ?: return
    BackHandler { ShortcutInbox.close() }
    when (showing) {
        Shortcut.WHERE -> WhereCard(onDone = { ShortcutInbox.close() }, modifier = modifier, now = now)
        Shortcut.INSTRUMENTS -> InstrumentsCard(lines, onDone = { ShortcutInbox.close() }, modifier = modifier, foot = foot)
        Shortcut.BRIGHTLY -> {}
    }
}

/** Find in the Sky: pick a body, read where it stands. The answer is worked out at the press, and kept nowhere. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhereCard(onDone: () -> Unit, modifier: Modifier = Modifier, now: () -> Long = System::currentTimeMillis) {
    val c = LocalContext.current
    var picked by remember { mutableStateOf<String?>(null) }
    var line by remember { mutableStateOf<String?>(null) }
    ShortcutCard(R.string.where_title, onDone, modifier.testTag("where.card")) {
        Text(stringResource(R.string.where_ask), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (b in WhereBook.bodies) FilterChip(
                selected = picked == b,
                onClick = { picked = b; line = WhereBook.words(c, WhereBook.answer(c, b, now()), b) },
                label = { Text(WhereBook.name(c, b)) },
                modifier = Modifier.testTag("where.body.$b"),
            )
        }
        line?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, Modifier.testTag("where.answer").semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** The eight instruments, each with the one line TalkBack is given for it on the glass. */
@Composable
fun InstrumentsCard(lines: List<InstrumentWords.Line>, onDone: () -> Unit, modifier: Modifier = Modifier, foot: (@Composable () -> Unit)? = null) {
    val c = LocalContext.current
    val all = lines.ifEmpty { InstrumentWords.lines(c, null) }
    ShortcutCard(R.string.instruments_card_title, onDone, modifier.testTag("instruments.card")) {
        for (l in all) Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("instruments.line.${l.id}")
                .semantics(mergeDescendants = true) { contentDescription = l.label; stateDescription = l.value },
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top,
        ) {
            Text(l.label, Modifier.weight(0.4f), style = MaterialTheme.typography.labelLarge)
            Text(l.value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium)
        }
        if (foot != null) Column(Modifier.padding(top = 10.dp)) { foot() }
    }
}

/** A card with a title, words that scroll where the screen is short (a phone on its side), and Done kept in sight. */
@Composable
private fun ShortcutCard(title: Int, onDone: () -> Unit, modifier: Modifier, words: @Composable ColumnScope.() -> Unit) {
    GlassCard(modifier) {
        Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = words)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone, modifier = Modifier.testTag("shortcut.done")) { Text(stringResource(R.string.shortcut_done)) }
        }
    }
}
