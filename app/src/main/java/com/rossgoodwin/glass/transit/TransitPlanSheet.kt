package com.rossgoodwin.glass.transit

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.transit.Body
import com.rossgoodwin.glass.core.transit.Figures
import com.rossgoodwin.glass.core.transit.Filing
import com.rossgoodwin.glass.core.transit.Legends
import com.rossgoodwin.glass.core.transit.Warning
import com.rossgoodwin.glass.core.transit.Wreck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/*
 * Filing a plan: the sheet behind the view ahead's Plan control. A plan is a list of legs, each a charted place,
 * whether to go there and hold or to fly past, and how high (core's Filing holds the choices, the heights offered
 * and the arithmetic). "File plan" files the legs on the craft as it is this instant, hands the craft to the
 * autopilot, keeps the flight and closes the sheet.
 *
 * Heights are in km everywhere in Trip (the display, the recorder), so they are here too.
 *
 * Under each leg the sheet says what the autopilot expects of it: the time to the arrival or the passage, or where
 * the plan ends if it ends in a body. It is worked out off the main thread from the flight's own fate.
 *
 * The crash warning's choice is kept as soon as it is changed, and what Android holds for the craft follows it.
 * Filing a plan, or closing the sheet with a warning chosen, is when notices first matter: if Android has never been
 * asked, the card before its prompt comes up over the view once the sheet is down. With notifications refused in
 * Android's settings, one line under the warning says so.
 */
object TransitPlanWords {
    /** One calm line for an outcome. */
    fun line(c: Context, o: Filing.Outcome, legends: Legends, words: Wreck.Words): String {
        fun span(s: Double) = Figures.span(s, legends)
        return when (o) {
            is Filing.Outcome.Arrives -> c.getString(R.string.transit_plan_arrives, span(o.t))
            is Filing.Outcome.Passes -> c.getString(R.string.transit_plan_passes, span(o.t))
            is Filing.Outcome.Crashes -> c.getString(R.string.transit_plan_enters, words.name(o.body), span(o.t))
            is Filing.Outcome.Spent -> c.getString(R.string.transit_plan_rings, words.rings[o.orb] ?: words.name(Body.orb(o.orb)), span(o.t))
            Filing.Outcome.Unreached -> c.getString(R.string.transit_plan_unreached)
            Filing.Outcome.Beyond -> c.getString(R.string.transit_plan_beyond)
        }
    }

    /** A place's name as a list shows it: an asteroid with its number, as astronomers write it. */
    fun name(b: Body, legends: Legends): String = if (b is Body.OfMinor) "${b.minor.number} ${b.minor.name}" else legends.name(b)

    /** A height as the sheet writes it. */
    fun height(c: Context, km: Double): String = c.getString(R.string.transit_plan_height, Figures.grouped(km.roundToInt()))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransitPlanSheet(deck: TransitDeck, onDone: () -> Unit, notices: TransitNotices = TransitNotices.of(LocalContext.current)) {
    val context = LocalContext.current
    val prefs = remember { Book.of(context).prefs }
    val legends = remember { TransitWords.legends(context) }
    val words = remember { TransitWords.wreck(context) }
    val kept = remember { Filing.choices(deck.flight) }
    val rows = remember { kept.toMutableStateList() }
    var warning by remember { mutableStateOf(TransitBook.warning(prefs)) }
    var outlook by remember { mutableStateOf<Pair<List<Filing.Choice>, Filing.Outlook>?>(null) }
    var picking by remember { mutableStateOf(false) }
    val choices = rows.toList()
    val current = outlook?.takeIf { it.first == choices }?.second

    LaunchedEffect(Unit) { notices.read() }
    // works the outlook out away from the main thread: a tenth or two of a second for most plans
    LaunchedEffect(choices) {
        if (!Filing.foretells) return@LaunchedEffect
        if (choices.isEmpty()) { outlook = null; return@LaunchedEffect }
        val flight = deck.flight.copy()
        val o = withContext(Dispatchers.Default) { Filing.outlook(flight, choices, deck.sky) }
        outlook = choices to o
    }
    // a warning chosen and the sheet closed without filing: notices matter all the same
    DisposableEffect(Unit) { onDispose { if (warning != Warning.OFF) notices.matters() } }

    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().testTag("transit.plan.sheet"), color = MaterialTheme.colorScheme.background) {
            if (picking) {
                BackHandler { picking = false }
                TransitPlacePicker(legends, words, onBack = { picking = false }) { b -> rows.add(Filing.Choice(b)); picking = false }
                return@Surface
            }
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDone) { Text(stringResource(R.string.transit_plan_cancel)) }
                    Text(stringResource(R.string.transit_plan_title), style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() })
                    Button(onClick = { deck.file(choices); notices.matters(); onDone() }, enabled = rows.isNotEmpty(), modifier = Modifier.testTag("transit.plan.file")) {
                        Text(stringResource(R.string.transit_plan_file))
                    }
                }
                HorizontalDivider()
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp).widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.transit_plan_legs), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
                    rows.forEachIndexed { i, choice ->
                        TransitLegRow(choice, legends, outcome = current?.legs?.getOrNull(i)?.let { TransitPlanWords.line(context, it, legends, words) },
                            onChange = { rows[i] = it },
                            onEarlier = if (i > 0) ({ rows.add(i - 1, rows.removeAt(i)) }) else null,
                            onLater = if (i < rows.size - 1) ({ rows.add(i + 1, rows.removeAt(i)) }) else null,
                            onRemove = { rows.removeAt(i) })
                        HorizontalDivider()
                    }
                    OutlinedButton(onClick = { picking = true }, modifier = Modifier.testTag("transit.plan.add")) { Text(stringResource(R.string.transit_plan_add)) }
                    Text(stringResource(R.string.transit_plan_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (rows.lastOrNull()?.kind == Filing.Kind.PAST) Text(stringResource(R.string.transit_plan_unsteered), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    current?.after?.let { Text(TransitPlanWords.line(context, it, legends, words), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

                    HorizontalDivider()
                    Text(stringResource(R.string.transit_warning), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
                    Column(Modifier.testTag("transit.warning")) {
                        for (w in Warning.entries) Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = warning == w, role = Role.RadioButton, onClick = {
                                warning = w; TransitBook.warn(prefs, w); notices.refresh()
                            }), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            RadioButton(selected = warning == w, onClick = null)
                            Text(if (w == Warning.OFF) stringResource(R.string.transit_warning_off) else stringResource(R.string.transit_warning_minutes, w.minutes))
                        }
                    }
                    Text(stringResource(R.string.transit_warning_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // Android holds notifications off for Glass: said once, quietly, with the way to change it
                    if (notices.allowed == TransitNotices.Status.DENIED) TransitNoticesDenied()

                    if (kept.isNotEmpty()) {
                        HorizontalDivider()
                        TextButton(onClick = { deck.file(emptyList()); onDone() }, modifier = Modifier.testTag("transit.plan.clear")) {
                            Text(stringResource(R.string.transit_plan_clear), color = MaterialTheme.colorScheme.error)
                        }
                        Text(stringResource(R.string.transit_plan_clear_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** One leg: where, what it does there, how high, and what the autopilot expects of it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransitLegRow(choice: Filing.Choice, legends: Legends, outcome: String?, onChange: (Filing.Choice) -> Unit,
                  onEarlier: (() -> Unit)?, onLater: (() -> Unit)?, onRemove: () -> Unit) {
    val context = LocalContext.current
    val height = TransitPlanWords.height(context, choice.km)
    val label = stringResource(R.string.transit_plan_height_label)
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(TransitPlanWords.name(choice.body, legends), style = MaterialTheme.typography.titleMedium)
        val kind = stringResource(R.string.transit_plan_kind)
        FlowRow(Modifier.semantics { contentDescription = kind }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = choice.kind == Filing.Kind.HOLD, onClick = { onChange(choice.turned(Filing.Kind.HOLD)) }, label = { Text(stringResource(R.string.transit_plan_hold)) })
            FilterChip(selected = choice.kind == Filing.Kind.PAST, onClick = { onChange(choice.turned(Filing.Kind.PAST)) }, label = { Text(stringResource(R.string.transit_plan_past)) })
        }
        Text(height, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { contentDescription = "$label: $height" })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onChange(Filing.Choice(choice.body, choice.kind, Filing.stepped(choice.km, false, choice.body, choice.kind))) }) { Text(stringResource(R.string.transit_plan_lower)) }
            OutlinedButton(onClick = { onChange(Filing.Choice(choice.body, choice.kind, Filing.stepped(choice.km, true, choice.body, choice.kind))) }) { Text(stringResource(R.string.transit_plan_higher)) }
        }
        if (outcome != null) Text(outcome, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("transit.plan.outcome"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (onEarlier != null) TextButton(onClick = onEarlier) { Text(stringResource(R.string.transit_plan_earlier)) }
            if (onLater != null) TextButton(onClick = onLater) { Text(stringResource(R.string.transit_plan_later)) }
            TextButton(onClick = onRemove) { Text(stringResource(R.string.transit_plan_remove)) }
        }
    }
}

/** The charted places, grouped, with a search over all of them. */
@Composable
fun TransitPlacePicker(legends: Legends, words: Wreck.Words, onBack: () -> Unit, onPick: (Body) -> Unit) {
    var query by remember { mutableStateOf("") }
    val large = remember { Filing.largest(20) }
    val typed = query.trim()
    val found = remember(typed) { if (typed.isEmpty()) emptyList() else Filing.found(typed, legends) }

    @Composable fun head(s: String) = Text(s, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() })
    @Composable fun place(b: Body) = Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { onPick(b) }, contentAlignment = Alignment.CenterStart) {
        Text(TransitPlanWords.name(b, legends))
    }

    Column(Modifier.safeDrawingPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.transit_places_back)) }
            Text(stringResource(R.string.transit_places_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 8.dp).semantics { heading() })
        }
        OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true, label = { Text(stringResource(R.string.transit_places_search)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("transit.places.search"))
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            if (typed.isEmpty()) {
                item { head(stringResource(R.string.transit_places_planets)) }
                items(Filing.planets) { place(it) }
                for (group in Filing.moons) {
                    item { head(stringResource(R.string.transit_places_moons, words.name(Body.orb(group.planet)))) }
                    items(group.moons) { place(it) }
                }
                item { head(stringResource(R.string.transit_places_asteroids)) }
                items(large) { place(it) }
                item { Text(stringResource(R.string.transit_places_more), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp)) }
            } else if (found.isEmpty()) {
                item { Text(stringResource(R.string.transit_places_none), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
            } else items(found) { place(it) }
        }
    }
}
