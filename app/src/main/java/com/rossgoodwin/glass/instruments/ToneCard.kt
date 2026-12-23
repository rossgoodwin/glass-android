package com.rossgoodwin.glass.instruments

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.instruments.Tone
import com.rossgoodwin.glass.ui.GlassCard
import kotlinx.coroutines.delay

/** The News tone's card's words: which tone and why, and how old the reading is. */
object ToneWords {
    /** The sentence saying which of the board's two tones this phone draws, and why. */
    fun which(why: Tone.Why): Int = when (why) {
        Tone.Why.ENGLISH -> R.string.tone_card_which_english
        Tone.Why.UNSET -> R.string.tone_card_which_unset
        Tone.Why.WORLD -> R.string.tone_card_which_world
        Tone.Why.MISSING -> R.string.tone_card_which_missing
        Tone.Why.OLD -> R.string.tone_card_which_old
    }

    /** The age's sentence: from the reading's own fetch time, never below zero (Tone.minutes). */
    fun age(c: Context, s: Tone.Shown, now: Long): String {
        val m = Tone.minutes(s.fetched, now)
        return if (m < 1) c.getString(R.string.tone_card_age_now) else c.getString(R.string.tone_card_age, CardWords.span(c, m.toLong()))
    }
}

/*
 * The News tone's small print. The sphere keeps one style whatever the reading's age, and the card is where the app
 * says what it shows: which of the board's two tones this phone draws and why (core's Tone.Why), how old the reading
 * is by its own fetch time, and where it comes from; the full account behind a fold. Opened by touching the News tone.
 *
 * `shown`: what the ring holds (null: no reading has come). `have`: whether the ring draws it now (false once the
 * reading has aged out).
 */
@Composable
fun ToneCard(
    shown: Tone.Shown?,
    have: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    now: () -> Long = System::currentTimeMillis,
) {
    val c = LocalContext.current
    var more by rememberSaveable { mutableStateOf(false) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    // the age follows the clock while the card stands
    var at by remember { mutableLongStateOf(now()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); at = now() } }
    GlassCard(modifier) {
        Text(stringResource(R.string.tone_card_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.tone_card_line), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        if (shown != null && have) {
            Text(stringResource(ToneWords.which(shown.why)), style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.testTag("tone.card.which"))
            Spacer(Modifier.height(8.dp))
            Text(ToneWords.age(c, shown, at), style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.testTag("tone.card.age"))
        } else {
            Text(stringResource(R.string.tone_card_none), style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.testTag("tone.card.none"))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.tone_card_more),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { more = !more }.padding(vertical = 12.dp),
        )
        if (more) {
            Column(Modifier.weight(1f, fill = false).heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.tone_card_account), style = MaterialTheme.typography.bodySmall, color = quiet)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone) { Text(stringResource(R.string.tone_card_done)) }
        }
    }
}
