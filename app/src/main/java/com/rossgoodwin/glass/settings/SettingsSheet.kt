package com.rossgoodwin.glass.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.declaration.Found
import com.rossgoodwin.glass.declaration.DeclarationScreen
import com.rossgoodwin.glass.risk.RiskAgain
import kotlinx.coroutines.launch

/*
 * The settings sheet: a Material 3 modal bottom sheet over the glass. Its rows: Darkly or Brightly, what the glass
 * reads by (`extra`: the units, the place, the altitude, the fares), the risk screen to read again, the declaration,
 * and the rest (`after`). Call it inside GlassTheme.
 *
 *   SettingsHost   the whole of settings in one call: the sheet, and the two screens its rows open
 *   SettingsSheet  the sheet alone, its rows reporting through callbacks
 *   SettingsRow    one row in the sheet's style, for the rows other features add
 */

/**
 * Settings, whole: the sheet while `open`, and the risk screen or the declaration over everything when its row is
 * pressed (back returns to the sheet). Put it last in the Box that holds the glass, so its screens cover the glass.
 *
 * @param brightly the look now. `onMode` is called with the look chosen; the caller keeps it and repaints.
 * @param onClose the sheet was dismissed: set `open` false.
 * @param found, purchasesRead, onForgot passed to DeclarationScreen.
 * @param extra rows other features add, between the look and the risk screen's row. Use SettingsRow.
 * @param after rows under the declaration's: the screens that open over the glass, the test again, and the notes.
 */
@Composable
fun SettingsHost(
    open: Boolean,
    brightly: Boolean,
    onMode: (brightly: Boolean) -> Unit,
    onClose: () -> Unit,
    found: Found = Found(),
    purchasesRead: Int? = null,
    onForgot: (Set<String>) -> Unit = {},
    extra: @Composable ColumnScope.() -> Unit = {},
    after: @Composable ColumnScope.() -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    if (!open) { if (page != null) page = null; return }
    when (page) {
        "risk" -> RiskAgain(onClose = { page = null })
        "declaration" -> DeclarationScreen(onClose = { page = null }, found = found, purchasesRead = purchasesRead, onForgot = onForgot)
        else -> SettingsSheet(
            brightly = brightly, onMode = onMode, onRisk = { page = "risk" }, onDeclaration = { page = "declaration" },
            onDismiss = onClose, extra = extra, after = after,
        )
    }
}

/** The sheet alone. `onRisk` and `onDeclaration` are its two rows; show RiskAgain and DeclarationScreen for them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    brightly: Boolean,
    onMode: (brightly: Boolean) -> Unit,
    onRisk: () -> Unit,
    onDeclaration: () -> Unit,
    onDismiss: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
    after: @Composable ColumnScope.() -> Unit = {},
) {
    val state = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        SettingsRows(
            brightly = brightly, onMode = onMode, onRisk = onRisk, onDeclaration = onDeclaration,
            // Done slides the sheet away before it goes
            onDone = { scope.launch { state.hide() }.invokeOnCompletion { onDismiss() } },
            extra = extra, after = after,
        )
    }
}

/** What the sheet holds, apart from the sheet, so a test can read it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsRows(
    brightly: Boolean,
    onMode: (brightly: Boolean) -> Unit,
    onRisk: () -> Unit,
    onDeclaration: () -> Unit,
    onDone: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
    after: @Composable ColumnScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
            TextButton(onClick = onDone, modifier = Modifier.testTag("settings.done")) { Text(stringResource(R.string.settings_done)) }
        }

        // the look: one of two, each a labelled choice
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.settings_mode), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !brightly, onClick = { if (brightly) onMode(false) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2), modifier = Modifier.testTag("settings.darkly"),
                ) { Text(stringResource(R.string.settings_mode_darkly)) }
                SegmentedButton(
                    selected = brightly, onClick = { if (!brightly) onMode(true) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2), modifier = Modifier.testTag("settings.brightly"),
                ) { Text(stringResource(R.string.settings_mode_brightly)) }
            }
        }

        extra()

        SettingsRow(stringResource(R.string.settings_risk), onClick = onRisk, modifier = Modifier.testTag("settings.risk"))
        SettingsRow(stringResource(R.string.settings_declaration), onClick = onDeclaration, modifier = Modifier.testTag("settings.declaration"))

        after()
    }
}

/** One row of the sheet: a line of words that opens something. `note` sits under it, smaller. */
@Composable
fun SettingsRow(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, note: String? = null) {
    Column(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        if (note != null) {
            Spacer(Modifier.height(2.dp))
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
