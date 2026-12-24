package com.rossgoodwin.glass.declaration

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.declaration.Declaration
import com.rossgoodwin.glass.core.declaration.Found
import com.rossgoodwin.glass.core.declaration.Kind
import com.rossgoodwin.glass.lines.LinesBook
import com.rossgoodwin.glass.tuning.TuningDoor

/*
 * The declaration on screen, opened from a row of the settings sheet. It lists every record Glass keeps on the phone,
 * what each drives, its size and its delete; what the app reads and keeps nowhere; what it sends and keeps nothing
 * of; and the purchase history, which is Google's: the app reads it and can't delete it.
 *
 * Deleting: Select, tick the rows, Delete. A confirmation says what comes back. A covered row shows that it exists,
 * its size and its delete, and nothing of what it hides.
 *
 * The rows are core's Declaration.rows, and their words are string resources found by name (strings_declaration.xml),
 * so a new row is one line there and its strings here. Call it inside GlassTheme; it fills the screen.
 */

/**
 * @param onClose the back arrow or the back button, out of Select.
 * @param found what the user has found, for the covered rows. Until the apple and the rune can say, they stay covered.
 * @param purchasesRead how many purchases Play Billing handed the app this visit, shown on Google's row; null shows
 *   no count.
 * @param onForgot called after a delete with the ids of the rows deleted (core's DeclarationRow.id), so what they
 *   drove can start over: "mode" goes back to Darkly, "place" is asked for again, and so on.
 * @param hasLines whether this build carries Lines. One made without the story lists none of Lines' rows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeclarationScreen(
    onClose: () -> Unit,
    found: Found = Found(),
    purchasesRead: Int? = null,
    onForgot: (Set<String>) -> Unit = {},
    hasLines: Boolean = LinesBook.here(LocalContext.current),
) {
    val context = LocalContext.current
    val book = remember { Book.of(context) }
    var values by remember { mutableStateOf(DeclarationBook.values(book)) }
    var selecting by remember { mutableStateOf(false) }
    var ticked by remember { mutableStateOf(setOf<String>()) }
    var asking by remember { mutableStateOf<Set<String>?>(null) }

    // the tuning panel's record is listed only in a build that has the panel
    val kept = Declaration.shown(Kind.KEPT, TuningDoor.HAS, hasLines)
    val anyHeld = kept.any { Declaration.holds(it, values) }
    fun word(name: String) = DeclarationBook.word(context, name)

    BackHandler { if (selecting) { selecting = false; ticked = emptySet() } else onClose() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.declaration_title), Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("declaration.back")) {
                        Icon(Back, contentDescription = stringResource(R.string.declaration_back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = { selecting = !selecting; ticked = emptySet() },
                        enabled = anyHeld || selecting,
                        modifier = Modifier.testTag("declaration.select"),
                    ) { Text(stringResource(if (selecting) R.string.declaration_done else R.string.declaration_select)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (selecting) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(
                        onClick = { asking = ticked },
                        enabled = ticked.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                        modifier = Modifier.testTag("declaration.delete"),
                    ) { Text(stringResource(R.string.declaration_delete_ticked)) }
                }
            }
        },
    ) { pad ->
        // a column in the middle of a wide screen, so a line of words never runs the width of a tablet
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = pad) {
            item { Header(stringResource(R.string.declaration_kept)) }
            items(kept, key = { it.id }) { r ->
                val holds = Declaration.holds(r, values)
                val trailing = if (holds) DeclarationBook.size(context, Declaration.size(r, values)) else stringResource(R.string.declaration_nothing)
                Line(
                    title = word(r.titleKey(found)), drives = word(r.drivesKey(found)), trailing = trailing, figures = holds,
                    tick = if (selecting && holds) r.id in ticked else null,
                    onTick = { on -> ticked = if (on) ticked + r.id else ticked - r.id },
                    modifier = Modifier.testTag("declaration.row.${r.id}"),
                )
            }
            item { Note(stringResource(R.string.declaration_kept_note)) }

            item { Header(stringResource(R.string.declaration_read)) }
            items(Declaration.shown(Kind.READ, TuningDoor.HAS, hasLines), key = { it.id }) { r ->
                Line(word(r.titleKey(found)), word(r.drivesKey(found)), stringResource(R.string.declaration_nowhere), Modifier.testTag("declaration.row.${r.id}"))
            }
            item { Note(stringResource(R.string.declaration_read_note)) }

            item { Header(stringResource(R.string.declaration_sent)) }
            items(Declaration.shown(Kind.SENT, TuningDoor.HAS, hasLines), key = { it.id }) { r ->
                Line(word(r.titleKey(found)), word(r.drivesKey(found)), stringResource(R.string.declaration_nowhere), Modifier.testTag("declaration.row.${r.id}"))
            }
            item { Note(stringResource(R.string.declaration_sent_note)) }

            item { Header(stringResource(R.string.declaration_googles)) }
            items(Declaration.rows(Kind.GOOGLES), key = { it.id }) { r ->
                val count = if (r.id == "purchases" && purchasesRead != null) stringResource(R.string.declaration_purchases_count, purchasesRead) else null
                Line(word(r.titleKey(found)), word(r.drivesKey(found)), count, Modifier.testTag("declaration.row.${r.id}"))
            }
            item { Note(stringResource(R.string.declaration_googles_note)) }

            // the same account on the web, which Google Play asks an app to lead to
            item {
                TextButton(
                    onClick = { PrivacyPage.open(context) },
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 12.dp).testTag("declaration.privacy"),
                ) { Text(stringResource(R.string.declaration_privacy)) }
            }
        }
        }
    }

    asking?.let { ids ->
        // what comes back, row by row, in the list's order
        val rows = Declaration.rows.filter { it.id in ids && it.deletable }
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(stringResource(R.string.declaration_confirm)) },
            text = { Text(rows.mapNotNull { it.afterKey(found) }.distinct().joinToString("\n") { word(it) }) },
            confirmButton = {
                TextButton(
                    onClick = {
                        DeclarationBook.forget(book, rows)
                        asking = null; ticked = emptySet(); selecting = false
                        values = DeclarationBook.values(book)
                        onForgot(rows.map { it.id }.toSet())
                    },
                    modifier = Modifier.testTag("declaration.confirm"),
                ) { Text(stringResource(R.string.declaration_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { asking = null }) { Text(stringResource(R.string.declaration_cancel)) } },
        )
    }
}

/**
 * The privacy policy's page. Glass asks nothing of that address itself; it hands the phone the address, with nothing
 * after it, and the browser opens it. It is on the declaration's list of addresses handed on (core's
 * Declaration.opens), and the app's DeclarationTest holds that nothing here asks it anything.
 */
object PrivacyPage {
    const val ADDRESS = "https://rossgoodwin.com/glass/android/privacy"
    val address: Uri get() = Uri.parse(ADDRESS)
    fun intent(): Intent = Intent(Intent.ACTION_VIEW, address).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    /** False if nothing on the phone can open it. */
    fun open(c: Context): Boolean = try { c.startActivity(intent()); true } catch (e: Exception) { false }
}

@Composable
private fun Header(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)),
    )
}

/**
 * One row's lines: the title, what it drives under it, and on the trailing edge its size or its state. TalkBack reads
 * a row as one thing; in Select a row that holds something is a checkbox.
 */
@Composable
private fun Line(
    title: String, drives: String, trailing: String?, modifier: Modifier = Modifier,
    figures: Boolean = false, tick: Boolean? = null, onTick: (Boolean) -> Unit = {},
) {
    val whole = if (tick != null) Modifier.toggleable(value = tick, role = Role.Checkbox, onValueChange = onTick)
    else Modifier.semantics(mergeDescendants = true) {}
    Row(
        modifier.then(whole).fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tick != null) { Checkbox(checked = tick, onCheckedChange = null); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(drives, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                trailing, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = if (figures) MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum") else MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** The back arrow, drawn here so the app needs no icon library; it turns around where text runs right to left. */
private val Back: ImageVector = ImageVector.Builder(
    name = "Back", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = true,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(20f, 11f); horizontalLineTo(7.83f); lineToRelative(5.59f, -5.59f); lineTo(12f, 4f); lineToRelative(-8f, 8f)
        lineToRelative(8f, 8f); lineToRelative(1.41f, -1.41f); lineTo(7.83f, 13f); horizontalLineTo(20f); verticalLineToRelative(-2f); close()
    }
}.build()
