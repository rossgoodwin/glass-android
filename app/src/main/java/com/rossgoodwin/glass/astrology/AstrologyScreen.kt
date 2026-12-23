package com.rossgoodwin.glass.astrology

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.astrology.Astrology
import com.rossgoodwin.glass.core.astrology.AstrologyRecord
import com.rossgoodwin.glass.core.astrology.BirthDate
import com.rossgoodwin.glass.core.astrology.ZodiacDraw
import com.rossgoodwin.glass.core.astrology.ZodiacRead
import kotlinx.coroutines.launch

/*
 * The Astrology view: the zodiac's own switch, the birth date, and the three choices (read it by, draw it by,
 * Placidus houses). Opened from its row in the settings sheet, as a bottom sheet of its own with nothing dimmed
 * behind it, so the glass shows above it and each choice is seen on the zodiac as it is made.
 *
 * The birth date is asked here and nowhere else. No zodiac shows without one, so a user who won't give one ("I'd
 * rather not say", or the switch turned on with none) gets a date picked at random, kept like a given one, and is
 * told which, on the screen and by TalkBack (the line is a live region); "Change the date" swaps it for their own.
 * The switch wins at every tier of the sky test (Astrology.shows takes no tier).
 *
 * Every change is kept at once (AstrologyBook.keep), and `onChanged` tells the glass. Call it inside GlassTheme.
 *
 *   AstrologySheet  the sheet, for the app
 *   AstrologyRows   what it holds, apart from the sheet, so a test can read it
 */

/**
 * @param onClose the sheet was dismissed: stop showing it.
 * @param onChanged the record changed: have the glass take the chart (GlassView.read).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AstrologySheet(onClose: () -> Unit, onChanged: () -> Unit) {
    val state = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onClose, sheetState = state, scrimColor = Color.Transparent) {
        AstrologyRows(onChanged = onChanged, onDone = { scope.launch { state.hide() }.invokeOnCompletion { onClose() } })
    }
}

/** @param roll 32 bits for the picked date: the phone's own randomness, or a test's. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AstrologyRows(
    onChanged: () -> Unit,
    onDone: () -> Unit,
    book: Book = Book.of(LocalContext.current),
    roll: () -> Long = { java.security.SecureRandom().nextInt().toLong() and 0xffffffffL },
) {
    var record by remember { mutableStateOf(AstrologyBook.record(book)) }
    /** The picker's date while the user is choosing one. */
    var choosing by remember { mutableStateOf(BirthDate(1990, 1, 1)) }
    /** The date is being asked: always with no date kept, and after "Change the date". */
    var changing by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }

    fun keep(r: AstrologyRecord) { if (r == record) return; record = r; AstrologyBook.keep(book, r); onChanged() }

    // the sheet's whole height, as the settings sheet has: at just about a screen of rows the sheet, drawn up, never
    // settled, and no tap on it landed (seen on the emulator)
    Column(Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.astrology_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
            TextButton(onClick = onDone, modifier = Modifier.testTag("astrology.done")) { Text(stringResource(R.string.settings_done)) }
        }

        // the zodiac's own switch: on with no date picks one, and says which
        SwitchRow(stringResource(R.string.astrology_on), Astrology.shows(record), "astrology.switch") { on ->
            val had = record.birth != null
            keep(Astrology.switched(record, on, roll(), AstrologyBook.thisYear()))
            if (!had) changing = false
        }
        Note(stringResource(R.string.astrology_on_note))

        // the birth date: kept and shown, or asked
        Header(stringResource(R.string.astrology_birth))
        val b = record.birth
        if (b != null && !changing) {
            Text(AstrologyBook.words(b), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).testTag("astrology.date"))
            if (record.picked) Text(
                stringResource(R.string.astrology_birth_picked, AstrologyBook.words(b)), style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp).testTag("astrology.picked").semantics { liveRegion = LiveRegionMode.Polite },
            )
            AstrologyBook.sun(b, record.read)?.let {
                Text(stringResource(R.string.astrology_sun, it.second), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp).testTag("astrology.sun"))
            }
            TextButton(onClick = { choosing = b; changing = true }, modifier = Modifier.padding(horizontal = 12.dp).testTag("astrology.change")) { Text(stringResource(R.string.astrology_birth_change)) }
        } else {
            val change = stringResource(R.string.astrology_birth_change)
            Text(
                AstrologyBook.words(choosing), style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.fillMaxWidth().clickable(onClickLabel = change, role = Role.Button) { picker = true }
                    .heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 16.dp).testTag("astrology.choosing"),
            )
            Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = { keep(Astrology.given(record, choosing)); changing = false }, modifier = Modifier.testTag("astrology.give")) {
                    Text(stringResource(R.string.astrology_birth_give))
                }
                if (b == null) TextButton(onClick = { keep(Astrology.declined(record, roll(), AstrologyBook.thisYear())) }, modifier = Modifier.testTag("astrology.decline")) {
                    Text(stringResource(R.string.astrology_birth_decline))
                }
            }
            Note(stringResource(R.string.astrology_birth_ask))
        }

        // read it by
        Header(stringResource(R.string.astrology_read))
        Column(Modifier.selectableGroup()) {
            for (m in ZodiacRead.entries) ChoiceRow(stringResource(AstrologyBook.word(m)), record.read == m, "astrology.read.${m.raw}") { keep(record.copy(read = m)) }
        }
        Note(stringResource(R.string.astrology_read_note))

        // draw it by
        Header(stringResource(R.string.astrology_draw))
        Column(Modifier.selectableGroup()) {
            for (m in ZodiacDraw.entries) ChoiceRow(stringResource(AstrologyBook.word(m)), record.draw == m, "astrology.draw.${m.name}") { keep(record.copy(draw = m)) }
        }
        Note(stringResource(R.string.astrology_draw_note))

        SwitchRow(stringResource(R.string.astrology_houses), record.houses, "astrology.houses") { keep(record.copy(houses = it)) }
        Note(stringResource(R.string.astrology_houses_note))

        Note(stringResource(R.string.astrology_science), top = 16)
        Note(stringResource(R.string.astrology_kept), top = 8)
    }

    if (picker) {
        val today = AstrologyBook.today()
        val last = AstrologyBook.millis(today)
        val state = rememberDatePickerState(
            initialSelectedDateMillis = AstrologyBook.millis(choosing).coerceAtMost(last),
            yearRange = minOf(Astrology.FIRST_YEAR, choosing.year)..today.year,
            selectableDates = object : SelectableDates {   // no day after today
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= last
                override fun isSelectableYear(year: Int) = year <= today.year
            },
        )
        DatePickerDialog(
            onDismissRequest = { picker = false },
            confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { choosing = AstrologyBook.birth(it) }; picker = false }) { Text(stringResource(android.R.string.ok)) } },
            dismissButton = { TextButton(onClick = { picker = false }) { Text(stringResource(android.R.string.cancel)) } },
        ) { DatePicker(state) }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 4.dp).semantics { heading() })
}

@Composable
private fun Note(text: String, top: Int = 0) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = top.dp, bottom = 4.dp))
}

/** A line of words and its switch, one thing to TalkBack. */
@Composable
private fun SwitchRow(text: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = on, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = null)
    }
}

/** One of a few choices, one thing to TalkBack. */
@Composable
private fun ChoiceRow(text: String, chosen: Boolean, tag: String, onChoose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = chosen, role = Role.RadioButton, onClick = onChoose).heightIn(min = 48.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = chosen, onClick = null)
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
    }
}
