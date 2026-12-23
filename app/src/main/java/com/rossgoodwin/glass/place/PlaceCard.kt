package com.rossgoodwin.glass.place

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.ui.GlassCard

/*
 * The sky's ask for the location: a card over the glass, shown before Android's own prompt, saying the sky is drawn
 * for where you are, with the full account behind a fold. "Continue" brings Android's prompt; "Not now" closes the
 * card and asks nothing. It comes once: whether it has been shown is a record (Book's prefs, `place.asked`). When
 * Android has the user's no, the card says so and offers the app's page in Settings instead.
 *
 * The card reads no location itself. `onDone` is called when it closes; the caller then takes the fix if Android
 * allows it (PlaceSource).
 */
object PlaceBook {
    /** The record's key: whether the Location card has been seen. */
    const val ASKED = "place.asked"
    fun asked(book: Book): Boolean = book.prefs.getBoolean(ASKED, false)
    fun ask(book: Book) { book.prefs.edit().putBoolean(ASKED, true).apply() }
    /** Whether the card should come up by itself: not seen yet, and Android hasn't allowed the location. */
    fun wants(c: Context, book: Book): Boolean = !asked(book) && !PlaceSource.allowed(c)
}

@Composable
fun PlaceCard(onDone: () -> Unit, refused: Boolean = false, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val book = Book.of(context)
    var no by rememberSaveable { mutableStateOf(refused) }
    var more by rememberSaveable { mutableStateOf(false) }
    val prompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        PlaceBook.ask(book)
        if (granted) onDone() else no = true
    }
    GlassCard(modifier) {
        Text(stringResource(R.string.place_card_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(12.dp))
        Text(stringResource(if (no) R.string.place_card_refused else R.string.place_card_line), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.place_card_more),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { more = !more }.padding(vertical = 12.dp),
        )
        if (more) {
            Column(Modifier.weight(1f, fill = false).heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.place_card_account), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { PlaceBook.ask(book); onDone() }) { Text(stringResource(R.string.place_card_not)) }
            Spacer(Modifier.width(8.dp))
            if (no) {
                Button(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text(stringResource(R.string.place_card_settings)) }
            } else {
                Button(onClick = { prompt.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) { Text(stringResource(R.string.place_card_ask)) }
            }
        }
    }
}
