package com.rossgoodwin.glass.lines

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.RuneMorph
import com.rossgoodwin.glass.core.runes.drawing
import com.rossgoodwin.glass.runes.RuneInk
import com.rossgoodwin.glass.runes.drawRuneFrame
import com.rossgoodwin.glass.ui.GlassCard
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.pow

/*
 * Lines' gate off the concourse: its door stands on the glass, once Lines has come up. The door is Lines' own rune
 * (core's LinesDoor): its first form from Lines' fixed seed, grown by the same kept runes as the user's rune, in the
 * same moment, never the same as it. When it changes it glides into its new form (RuneMorph from the old to the new,
 * about a second), and now and then it goes over its own lines like a pen (RuneMorph's trace). With animations
 * removed it changes at once and never traces. A tap opens Lines.
 *
 * And the card that introduces it, at the open where Lines first comes up (LinesGate): Lines comes first, every
 * other first-time card waits.
 */
object LinesDoorTimes {
    const val GLIDE = 1.1
    const val TRACE = 2.4
    const val EVERY = 21.0
    /** Ease in and out, so the glide starts and lands softly. */
    fun ease(t: Double): Double = if (t < 0.5) 2 * t * t else 1 - (-2 * t + 2).pow(2) / 2
}

/** The door: `door` now, drawn with the user's line ends and weight (as their runes are). */
@Composable
fun LinesDoorButton(door: Rune, ends: RuneEnds, weight: Double, calm: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier,
                    color: Color = LocalContentColor.current.copy(alpha = 0.9f)) {
    var shown by remember { mutableStateOf<Rune?>(null) }
    var move by remember { mutableStateOf<RuneMorph?>(null) }
    var t by remember { mutableDoubleStateOf(1.0) }

    fun trace(r: Rune) { if (!calm) { t = 0.0; move = RuneMorph.tracing(r, weight, ends) } }

    LaunchedEffect(door.code, calm) {
        val from = shown
        shown = door
        if (from == null) trace(door)
        else if (calm || from.code == door.code) { if (calm) move = null }
        else { t = 0.0; move = RuneMorph.between(from, door, weight, ends) }
    }
    // the move under way, a frame at a time, until it lands
    LaunchedEffect(move) {
        val m = move ?: return@LaunchedEffect
        val long = if (m.traced != null) LinesDoorTimes.TRACE else LinesDoorTimes.GLIDE
        var began = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (began == 0L) began = now
            t = min(1.0, (now - began) / 1e9 / long)
            if (t >= 1) break
        }
        if (move === m) move = null
    }
    // now and then the door goes over its own lines
    LaunchedEffect(calm) {
        if (calm) return@LaunchedEffect
        while (true) {
            delay((LinesDoorTimes.EVERY * 1000).toLong())
            if (move == null) (shown ?: door).let { trace(it) }
        }
    }

    val name = stringResource(R.string.lines_door); val hint = stringResource(R.string.lines_door_hint)
    Canvas(modifier.clickable(onClickLabel = hint, role = Role.Button, onClick = onOpen).semantics { contentDescription = name }) {
        val side = min(size.width, size.height)
        val m = move
        if (m != null) drawRuneFrame(m.frame(LinesDoorTimes.ease(t)), Offset(size.width / 2, size.height / 2), side, color)
        else RuneInk().add((shown ?: door).drawing(weight = weight, ends = ends), (size.width - side) / 2, (size.height - side) / 2, side).draw(this, color)
    }
}

/** The card at the open where Lines first comes up. */
@Composable
fun LinesCard(onLater: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    GlassCard(modifier) {
        // the words scroll when the largest text sizes won't fit them; the buttons stay
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.lines_card_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.lines_card_line), style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.padding(top = 16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onLater) { Text(stringResource(R.string.lines_card_later)) }
            Button(onClick = onOpen) { Text(stringResource(R.string.lines_card_open)) }
        }
    }
}
