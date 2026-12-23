package com.rossgoodwin.glass.listen

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.listen.ListenRules
import com.rossgoodwin.glass.ui.GlassCard

/*
 * Listen's chrome: its row for settings, the card that comes the first time and before Android's microphone prompt (the visualizer's introduction:
 * the line, the author's story, and the account of what is read and kept, behind a fold), the same card pointing to
 * Settings once Android has said no, the line Battery Saver puts on the glass, and the line for no sound.
 */

/** Settings' row: Listen, with its switch. Off: a press offers the two sources, N. Hell's songs or the microphone,
 *  and the choice turns it on or brings the card (the host shows ListenCard while `listen.card`). On: a press turns
 *  it off. */
@Composable
fun ListenRow(modifier: Modifier = Modifier, listen: Listen = Listen.of(LocalContext.current)) {
    val on = listen.on
    val says = stringResource(if (on) R.string.listen_on else R.string.listen_off)
    var choosing by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = on, role = Role.Switch, onValueChange = { if (on) listen.press() else choosing = true })
                .semantics { stateDescription = says }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.listen_button), style = MaterialTheme.typography.bodyLarge)
                if (on) Text(stringResource(if (listen.source == ListenRules.Source.SONGS) R.string.listen_songs else R.string.listen_room),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = on, onCheckedChange = null)
        }
        DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.listen_songs)) }, onClick = { choosing = false; listen.press(ListenRules.Source.SONGS) })
            DropdownMenuItem(text = { Text(stringResource(R.string.listen_room)) }, onClick = { choosing = false; listen.press(ListenRules.Source.ROOM) })
        }
    }
}

/** What the card says, shared with settings' reading of it again: the line, the author's story, the account behind a
 *  fold. */
@Composable
fun ListenWords(modifier: Modifier = Modifier, refused: Boolean = false, openAccount: Boolean = false) {
    var more by rememberSaveable { mutableStateOf(openAccount) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (refused) Text(stringResource(R.string.listen_refused), style = MaterialTheme.typography.bodyLarge)
        else {
            Text(stringResource(R.string.listen_card_line), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.listen_card_story), style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic)
        }
        val fold = stringResource(R.string.listen_card_more)
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { more = !more }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(fold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(if (more) "−" else "+", style = MaterialTheme.typography.titleMedium, modifier = Modifier.clearAndSetSemantics {})
        }
        if (more) Text(stringResource(R.string.listen_card_account), style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * The card, shown by the host while `listen.card`. Asking: the introduction, then Continue (which brings Android's
 * microphone prompt, or turns Listen on if Android already grants it) or Not now. Refused: the microphone is off for
 * Glass, with a button to the app's settings. onDone: the card is finished with, whichever way.
 */
@Composable
fun ListenCard(onDone: () -> Unit, modifier: Modifier = Modifier, listen: Listen = Listen.of(LocalContext.current)) {
    val context = LocalContext.current
    val prompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        listen.answered(ok)
        if (ok) onDone()
    }
    val state = listen.state
    if (state != ListenRules.State.ASKING && state != ListenRules.State.REFUSED) return
    val refused = state == ListenRules.State.REFUSED
    GlassCard(modifier) {
        Text(stringResource(R.string.listen_card_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.padding(top = 12.dp))
        // the words scroll in whatever room the screen leaves, so the buttons stay in sight on a phone on its side
        ListenWords(Modifier.weight(1f, fill = false).heightIn(max = 360.dp).verticalScroll(rememberScrollState()), refused = refused)
        if (!refused && listen.source == ListenRules.Source.ROOM && !listen.ear.granted()) {
            Spacer(Modifier.padding(top = 12.dp))
            Text(stringResource(R.string.listen_card_next), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.padding(top = 16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { listen.dismiss(); onDone() }) { Text(stringResource(R.string.listen_card_not)) }
            if (refused) {
                Button(onClick = {
                    listen.dismiss()
                    try {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: RuntimeException) { /* no settings screen to open: the card just closes */ }
                    onDone()
                }) { Text(stringResource(R.string.listen_refused_open)) }
            } else {
                Button(onClick = { if (listen.proceed()) prompt.launch(Manifest.permission.RECORD_AUDIO) else onDone() }) { Text(stringResource(R.string.listen_card_ask)) }
            }
        }
    }
}

/** Battery Saver holding Listen back: two lines, still, in the glass's accent. The host centres it below the top of
 *  the glass while `listen.notice` (Listen paused, or a choice just held back). TalkBack reads it as it comes, since
 *  nothing else answers a held press. */
@Composable
fun ListenPaused(modifier: Modifier = Modifier, accent: Color = Color(0xFFD9A066)) {
    val big = stringResource(R.string.listen_paused_big); val small = stringResource(R.string.listen_paused_small)
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = "$big. $small"; liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(big.uppercase(), fontFamily = FontFamily.Monospace, fontSize = 16.sp, letterSpacing = 1.6.sp, color = accent.copy(alpha = 0.92f), textAlign = TextAlign.Center, modifier = Modifier.clearAndSetSemantics {})
        Text(small.uppercase(), fontFamily = FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 1.2.sp, color = accent.copy(alpha = 0.7f), textAlign = TextAlign.Center, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** "No sound came through this time.", in the middle of the glass for a few seconds, while `listen.note`. */
@Composable
fun ListenNote(modifier: Modifier = Modifier) {
    Text(stringResource(R.string.listen_failed), style = MaterialTheme.typography.headlineSmall, fontStyle = FontStyle.Italic,
        color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center, modifier = modifier.padding(24.dp))
}
