package com.rossgoodwin.glass.transit

import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.transit.Recorder
import com.rossgoodwin.glass.ui.GlassCard
import kotlinx.coroutines.delay
import java.util.Date

/*
 * What Trip's view ahead shows besides the flying: the recorder's card when a flight is over, the line that says so
 * once the card is put away, the line at a safe arrival, and the Plan control (TransitPlanSheet).
 *
 * A crash is told in words and never sung. The frame that records the crash stops the hand's controls
 * (TransitDeck.frame), and this cuts to white for a moment and puts the card up, so the craft is never left looking
 * stuck in the ground with nothing said. A flight found already over when Trip opens gets the same card with the
 * moment it ended, and no cut.
 *
 * Every sentence of the read-back is core's (Recorder, from Wreck's words).
 */
@Composable
fun BoxScope.TransitExtras(deck: TransitDeck, calm: Boolean, tall: Boolean) {
    val context = LocalContext.current
    var planning by remember { mutableStateOf(false) }
    val words = remember { TransitWords.wreck(context) }

    if (!deck.over) TransitChip(stringResource(R.string.transit_plan), onClick = { planning = true },
        // below the heading tape, across from the way out
        modifier = Modifier.align(Alignment.TopEnd).padding(end = 20.dp, top = 56.dp).testTag("transit.plan"))
    val arrived = deck.arrived
    if (arrived != null && !deck.over) {
        TransitLine(stringResource(R.string.transit_arrived, words.name(arrived)),
            // over the button that takes the controls
            Modifier.align(Alignment.BottomCenter).padding(bottom = 124.dp).testTag("transit.arrived").semantics { liveRegion = LiveRegionMode.Polite })
    }
    if (deck.over && !deck.recorder) {
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TransitLine(stringResource(R.string.transit_over), Modifier.testTag("transit.over"))
            TransitChip(stringResource(R.string.transit_recorder_open), onClick = { deck.recorder = true }, modifier = Modifier.testTag("transit.recorder.open"))
        }
    }
    if (deck.over && deck.recorder) {
        val record = remember(deck.flight) { deck.record() }
        if (record != null) TransitRecorderCard(record, if (deck.away) transitEnded(context, record.t) else null,
            onAgain = { deck.restart() }, onClose = { deck.recorder = false },
            // clear of the way out in the top corner; on its side the card stands beside it
            modifier = Modifier.align(Alignment.Center).widthIn(max = 460.dp).padding(start = 20.dp, end = 20.dp, bottom = 12.dp, top = if (tall) 104.dp else 12.dp))
    }

    LaunchedEffect(arrived) {
        if (arrived == null) return@LaunchedEffect
        delay(7000)
        deck.arrived = null
    }
    // the stick rests while the plan is up
    DisposableEffect(planning) { deck.cover("plan", planning); onDispose { deck.cover("plan", false) } }
    if (planning) TransitPlanSheet(deck, onDone = { planning = false })
}

/** The cut at the moment of impact: a white over the whole screen, the phone's own edges included, that fades;
 *  nothing where the phone asks for no animation, or where the flight was over before the screen came up. */
@Composable
fun TransitFlash(deck: TransitDeck, calm: Boolean, modifier: Modifier = Modifier) {
    val flash = remember { Animatable(0f) }
    Box(modifier.background(Color.White.copy(alpha = flash.value)).clearAndSetSemantics {})
    LaunchedEffect(deck.over) {
        if (!deck.over || deck.away || calm) return@LaunchedEffect
        flash.snapTo(0.9f)
        delay(60)
        flash.animateTo(0f, tween(600))
    }
}

/** A moment as the phone writes dates, in the phone's own time zone, in the recorder's sentence. */
fun transitEnded(c: android.content.Context, t: Double): String {
    val d = Date((t * 1000).toLong())
    return c.getString(R.string.transit_recorder_when, DateFormat.getMediumDateFormat(c).format(d) + ", " + DateFormat.getTimeFormat(c).format(d))
}

/** The recorder's card: the body's name, the read-back, and the two ways on. `whenEnded` is the moment the flight
 *  ended, in words, when it ended while nobody was looking. */
@Composable
fun TransitRecorderCard(record: Recorder, whenEnded: String?, onAgain: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    GlassCard(modifier.testTag("transit.recorder")) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text(stringResource(R.string.transit_recorder_kicker), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(record.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            }
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (whenEnded != null) Text(whenEnded, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("transit.recorder.when"))
                for (s in record.lines) Text(s, style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.transit_recorder_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose, modifier = Modifier.testTag("transit.recorder.close")) { Text(stringResource(R.string.transit_recorder_close)) }
                Button(onClick = onAgain, modifier = Modifier.testTag("transit.recorder.again")) { Text(stringResource(R.string.transit_recorder_again)) }
            }
        }
    }
}
