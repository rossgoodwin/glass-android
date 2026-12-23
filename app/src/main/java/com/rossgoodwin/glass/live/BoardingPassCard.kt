package com.rossgoodwin.glass.live

import android.Manifest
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.ui.GlassCard

/*
 * The boarding pass card: before the first notification, and before Android's own prompt, which can carry no account
 * of what is being asked. The line, the whole account behind a fold, the next step, and Continue, its one button: a
 * no is said on Android's own prompt.
 */

/** Shows the card while a pass's first notification waits on it, and brings Android's prompt on Continue. Nothing otherwise. */
@Composable
fun BoardingPassHost(pass: BoardingPass, modifier: Modifier = Modifier) {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed -> pass.answered(allowed) }
    if (pass.asking != null) {
        BoardingPassCard(
            prompts = pass.needsPrompt(),
            onContinue = { if (pass.needsPrompt()) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else pass.answered(true) },
            modifier = modifier,
        )
    }
}

/** `prompts`: Android's own prompt comes next (Android 13 and later), so the card says so. */
@Composable
fun BoardingPassCard(prompts: Boolean, onContinue: () -> Unit, modifier: Modifier = Modifier) {
    var more by rememberSaveable { mutableStateOf(false) }
    GlassCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.live_card_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.live_card_line), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.live_card_more) + if (more) "  ▴" else "  ▾",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { more = !more }.padding(vertical = 8.dp),
            )
            if (more) {
                Box(Modifier.weight(1f, fill = false).heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.live_card_account), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (prompts) Text(stringResource(R.string.live_card_next), style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.8f))
            Row {
                Spacer(Modifier.weight(1f))
                Button(onClick = onContinue) { Text(stringResource(R.string.live_card_ask)) }
            }
        }
    }
}
