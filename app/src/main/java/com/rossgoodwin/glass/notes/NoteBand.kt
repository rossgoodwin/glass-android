package com.rossgoodwin.glass.notes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.goat.GoatTier
import com.rossgoodwin.glass.core.notes.Notes

/*
 * The band the Pilot's note stands in: the title, then the note, or, with the title touched, the account of how it's
 * written in its place. A fixed height, so nothing moves as a note arrives; no wider than a card's words read well.
 */
@Composable
fun NoteBand(notes: NoteWriter, modifier: Modifier = Modifier) {
    var more by rememberSaveable { mutableStateOf(false) }
    val said = stringResource(R.string.notes_voiceover)
    Column(modifier.widthIn(max = NoteBandSize.MAXW.dp).fillMaxWidth().height(NoteBandSize.HEIGHT.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.clickable(role = Role.Button) { more = !more }.heightIn(min = 32.dp).semantics { heading() }.testTag("notes.title"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.notes_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(if (more) "▾" else "▸", Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelLarge)
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            val t = notes.text
            when {
                more -> Text(stringResource(R.string.notes_fold), Modifier.testTag("notes.fold"), style = MaterialTheme.typography.bodySmall)
                notes.compass -> Text(stringResource(R.string.notes_compass), Modifier.testTag("notes.compass"), style = MaterialTheme.typography.bodySmall)
                t != null -> Text(t, Modifier.testTag("notes.note").semantics { contentDescription = "$said. $t" }, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/**
 * The band at the foot of the instruments read out: nothing where no band is kept for this sky (no sky yet, or a sky
 * to write about and no model to write); otherwise the band, and the note asked for as it comes up and whenever the
 * sky changes. `facts` are worked out then, for the moment handed in.
 */
@Composable
fun NoteFoot(notes: NoteWriter, tier: GoatTier?, modifier: Modifier = Modifier, now: () -> Long = System::currentTimeMillis, facts: (Long) -> Notes.Facts) {
    if (!notes.band(tier)) return
    LaunchedEffect(tier) { val ms = now(); notes.wanted(tier, facts(ms), ms) }
    NoteBand(notes, modifier)
}

object NoteBandSize {
    /** The band's height, and the most its words spread, in dp. */
    const val HEIGHT = 112
    const val MAXW = 560
}
