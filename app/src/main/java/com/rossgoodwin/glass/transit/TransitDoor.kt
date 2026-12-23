package com.rossgoodwin.glass.transit

import android.content.Context
import android.content.Intent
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.BuildConfig
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.goat.Goat
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.RuneMorph
import com.rossgoodwin.glass.core.runes.drawing
import com.rossgoodwin.glass.core.transit.Door
import com.rossgoodwin.glass.core.transit.DoorState
import com.rossgoodwin.glass.goat.GoatBook
import com.rossgoodwin.glass.runes.RuneInk
import com.rossgoodwin.glass.runes.RuneKeys
import com.rossgoodwin.glass.runes.drawRuneFrame
import com.rossgoodwin.glass.ui.GlassCard
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.pow

/*
 * Trip's gate off the concourse. Its door stands on the glass above Lines' door once Trip has come up: Trip's own
 * rune (core's Door), drawn as the user's runes are. A tap puts the view ahead up with the flight kept flown on to
 * now.
 *
 * The opening (core's Opening): Trip comes up at the first open that began with Lines already met, never in the
 * sitting where Lines itself came up, and at that open it comes first: every other first-time card waits
 * (`holding`). The state is core's DoorState; this class holds the record and the screen.
 */
class TransitDoorGate(context: Context) {
    private val app = context.applicationContext
    private val book = Book.of(app)
    private val state = DoorState(TransitBook.met(book.prefs))
    /** Bumped at every change of the state, so a composable that reads the gate is drawn again. */
    private var version by mutableIntStateOf(0)
    private fun <T> read(v: T): T { version; return v }
    private fun changed() { version++ }

    val met: Boolean get() = read(state.met)
    val due: Boolean get() = read(state.due)
    val card: Boolean get() = read(state.card)
    /** Every other first-time card waits while this is true (core's DoorState.holding). */
    val holding: Boolean get() = read(state.holding(TransitGate.deck != null))
    /** The view ahead is up. */
    val screen: TransitDeck? get() = TransitGate.deck

    /** An open begins: Lines' record as it stands now, before anything else happens this sitting, and Trip's. */
    fun opened(linesMet: Boolean) { state.opened(linesMet, TransitBook.met(book.prefs)); changed() }

    /** The glass is clear (the rune met, the keyboard down, no card up): the card rises. */
    fun rise() { state.rise(); changed() }

    /** The card closed, by either button: Trip has come up, and its door stands on the glass from now on. */
    fun close(open: Boolean) {
        TransitBook.meet(book.prefs)
        state.close(); changed()
        if (open) open()
    }

    /** The view ahead goes up at once (TransitGate.open). */
    fun open() { TransitGate.open(app) }

    /** The view ahead comes down. */
    fun shut() { TransitGate.shut() }

    /** The door's rune now: grown by the runes the user keeps, in the kind their sky's tier starts with. */
    fun rune(keys: RuneKeys = RuneKeys.of(app), tier: GoatTier = Goat.sky(GoatBook.record(book))): Rune = Door.rune(keys.keyboard, tier)

    /**
     * The declaration deleted these rows (by id). Without `tripMet` the door leaves the glass and the card comes back
     * at the next open that begins with Lines met. Without `trip` the flight and the warning are gone from the
     * record, so the screen comes down and the next way in starts over the Earth. What Android holds for the craft
     * goes with its row, or with the flight; the radio and the hum go back to how they began.
     */
    fun forgot(rows: Set<String>) {
        if ("tripMet" in rows) { state.forgot(); changed() }
        if ("trip" in rows) TransitGate.drop()   // not shut(): leaving would keep the flight again
        if ("tripSound" in rows) TransitGate.deck?.radio?.forgot()
        TransitNotices.of(app).forgot(rows)
    }

    /**
     * A debug build's launch extras: `--ez transit.door true` met at launch (the door up, no card); `--ez
     * transit.come true` the card due at this open whatever the records hold. The rest are TransitFlags'.
     */
    fun debug(intent: Intent?, debug: Boolean = BuildConfig.DEBUG) {
        if (!debug || intent == null) return
        if (TransitFlags.flag(intent, "transit.door")) { TransitBook.meet(book.prefs); state.meet(); changed() }
        if (TransitFlags.flag(intent, "transit.come")) { state.come(); changed() }
    }
}

object TransitDoorTimes {
    const val GLIDE = 1.1
    const val TRACE = 2.4
    const val EVERY = 21.0
    /** Ease in and out, so the glide starts and lands softly. */
    fun ease(t: Double): Double = if (t < 0.5) 2 * t * t else 1 - (-2 * t + 2).pow(2) / 2
}

/**
 * The door: `door` now, drawn with the user's line ends and weight. When it changes it glides into its new form, and
 * now and then it goes over its own lines like a pen; with animations removed (`calm`) it changes at once and never
 * traces. A tap opens Trip.
 */
@Composable
fun TransitDoorButton(door: Rune, ends: RuneEnds, weight: Double, calm: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier,
                      // the glass's own ink: outside a card nothing sets the content color, and its default is black
                      color: Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.9f)) {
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
    LaunchedEffect(move) {
        val m = move ?: return@LaunchedEffect
        val long = if (m.traced != null) TransitDoorTimes.TRACE else TransitDoorTimes.GLIDE
        var began = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (began == 0L) began = now
            t = min(1.0, (now - began) / 1e9 / long)
            if (t >= 1) break
        }
        if (move === m) move = null
    }
    LaunchedEffect(calm) {
        if (calm) return@LaunchedEffect
        while (true) {
            delay((TransitDoorTimes.EVERY * 1000).toLong())
            if (move == null) (shown ?: door).let { trace(it) }
        }
    }

    val name = stringResource(R.string.transit_door); val hint = stringResource(R.string.transit_door_hint)
    Canvas(modifier.testTag("transit.door").clickable(onClickLabel = hint, role = Role.Button, onClick = onOpen).semantics { contentDescription = name }) {
        val side = min(size.width, size.height)
        val m = move
        if (m != null) drawRuneFrame(m.frame(TransitDoorTimes.ease(t)), Offset(size.width / 2, size.height / 2), side, color)
        else RuneInk().add((shown ?: door).drawing(weight = weight, ends = ends), (size.width - side) / 2, (size.height - side) / 2, side).draw(this, color)
    }
}

/** Trip's rune, small, for the view ahead's way out: the same mark as the door on the glass. Said by the button's
 *  own word, so TalkBack passes over it. */
@Composable
fun TransitMark(rune: Rune, ends: RuneEnds, weight: Double, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    Canvas(modifier) {
        val side = min(size.width, size.height)
        RuneInk().add(rune.drawing(weight = weight, ends = ends), (size.width - side) / 2, (size.height - side) / 2, side).draw(this, color)
    }
}

/** The card at the open where Trip first comes up. */
@Composable
fun TransitCard(onLater: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    GlassCard(modifier.testTag("transit.card")) {
        // the words scroll when the largest text sizes won't fit them; the buttons stay
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.transit_card_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.transit_card_line), style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.padding(top = 16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onLater) { Text(stringResource(R.string.transit_card_later)) }
            Button(onClick = onOpen) { Text(stringResource(R.string.transit_card_open)) }
        }
    }
}
