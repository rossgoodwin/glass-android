package com.rossgoodwin.glass.place

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.Book
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.place.TypedPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/*
 * The place a user types in, and the way to ask for the phone's own again. Core's TypedPlace holds the rules:
 * coordinates read on the phone, rounded to about a kilometer.
 *
 * The rule behind it: nothing Glass retrieves by itself is the only way in. Where it works something out
 * automatically, the user can type it instead, and can ask for the automatic one again.
 *
 * - Coordinates typed as figures never leave the phone.
 * - Anything else is taken as an address and handed to Android's own address service (android.location.Geocoder, the
 *   declaration's `geocode` row), once each time the user presses Find. What Glass hands over: the words typed, a
 *   request for one answer, and the phone's language. Android passes them to whichever address service the phone
 *   carries (Google's, on most phones), which finds the address over the network. Glass keeps the coordinates the
 *   answer gave, rounded, never the address. A phone with no such service takes coordinates only.
 * - Kept (`place.typed`, the declaration's `typedPlace` row) until cleared or deleted. While it stands it is the
 *   place: it is written to the book's `place` as well, which the sky, the weather and the Sea all read, and
 *   PlaceSource reads nothing of the phone's location.
 * - Refresh has Android look again and takes its next good, recent fix, however near the place held.
 *
 * This is the one file that names Android's address service (PlaceFieldTest holds it to that), and it only ever
 * asks for a place from an address, never an address from a place.
 */
object TypedPlaceBook {
    /** The record's key: the typed place, {"lat":..,"lon":..} rounded to a hundredth of a degree. */
    const val TYPED = "place.typed"

    /** Every key the record writes. */
    val keys = setOf(TYPED)

    fun typed(book: Book): TypedPlace.Point? =
        try { TypedPlace.read(book.prefs.getString(TYPED, null)) } catch (e: ClassCastException) { null }

    /** Keeps the place, rounded, and makes it the place the glass reads. */
    fun keep(book: Book, p: TypedPlace.Point, now: Long) {
        val r = TypedPlace.rounded(p.lat, p.lon) ?: return
        book.prefs.edit().putString(TYPED, TypedPlace.json(r)).apply()
        seat(book, now)
    }

    /** Forgets the typed place, and nothing else: see `cleared` for what follows. */
    fun forget(book: Book) { book.prefs.edit().remove(TYPED).apply() }

    /**
     * The typed place has gone (its Clear button, or the declaration's delete): the phone's own place again. Where
     * Android lets Glass read the location, the place held stays until the phone's next good fix, taken as Refresh
     * takes it. Where it doesn't, nothing would ever replace the place that was typed, so it goes from the book too.
     * `onPlaced` is called on the main thread whenever the book's place changed.
     */
    fun cleared(book: Book, source: PlaceSource, onPlaced: () -> Unit) {
        if (typed(book) != null) return
        if (source.allowed()) source.refresh { moved -> if (moved) onPlaced() }
        else if (book.place() != null) { book.delete(Book.PLACE); onPlaced() }
    }

    /** The typed place into the book's place, if it isn't there already (the declaration may have deleted that
     *  row). True when the book's place changed. */
    fun seat(book: Book, now: Long): Boolean {
        val p = typed(book) ?: return false
        if (book.place() == p.lat to p.lon) return false
        book.place(p.lat, p.lon, now)
        return true
    }

    /** What was typed, found: coordinates on the phone, anything else by `addresses` (null: this phone has no
     *  address service). Null when nothing matched. May wait on the network: never call it on the main thread. */
    fun find(typed: String, addresses: AddressFinder?): TypedPlace.Point? {
        val t = typed.trim()
        if (t.isEmpty()) return null
        TypedPlace.coordinates(t)?.let { return it }
        val found = try { addresses?.find(t) } catch (e: RuntimeException) { null } ?: return null
        return TypedPlace.rounded(found.first, found.second)
    }
}

/** Something that finds an address: its latitude and longitude, or null. May wait on the network. */
fun interface AddressFinder { fun find(address: String): Pair<Double, Double>? }

/** Android's own address service. Glass hands it the words typed, asks for one answer, and names the phone's
 *  language; nothing else. */
class PlatformAddresses private constructor(private val geocoder: Geocoder) : AddressFinder {
    override fun find(address: String): Pair<Double, Double>? {
        val found: List<Address>? = try {
            if (Build.VERSION.SDK_INT >= 33) {
                val wait = CountDownLatch(1); var got: List<Address>? = null
                geocoder.getFromLocationName(address, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(a: MutableList<Address>) { got = a; wait.countDown() }
                    override fun onError(message: String?) { wait.countDown() }
                })
                wait.await(WAIT_S, TimeUnit.SECONDS); got
            } else {
                @Suppress("DEPRECATION") geocoder.getFromLocationName(address, 1)
            }
        } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null }
        val a = found?.firstOrNull { it.hasLatitude() && it.hasLongitude() } ?: return null
        return a.latitude to a.longitude
    }

    companion object {
        const val WAIT_S = 20L
        /** The phone's address service, or null where it has none. */
        fun of(c: Context): AddressFinder? =
            if (Geocoder.isPresent()) PlatformAddresses(Geocoder(c.applicationContext, Locale.getDefault())) else null
    }
}

/**
 * Where the glass's place comes from, the field to type one, and Refresh.
 *
 * @param onPlaced the place in the book changed: have the glass and the instruments read it again.
 * @param source the app's own PlaceSource, for Refresh; one is made if none is given.
 * @param addresses the phone's address service; null where it has none, and the field takes coordinates only.
 */
@Composable
fun PlaceField(
    onPlaced: () -> Unit,
    modifier: Modifier = Modifier,
    source: PlaceSource? = null,
    addresses: AddressFinder? = PlatformAddresses.of(LocalContext.current),
) {
    val context = LocalContext.current
    val book = remember { Book.of(context) }
    val src = source ?: remember { PlaceSource(context, book) }
    if (source == null) DisposableEffect(Unit) { onDispose { src.cancel() } }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var typed by remember { mutableStateOf(TypedPlaceBook.typed(book)) }
    var text by rememberSaveable { mutableStateOf("") }
    var finding by remember { mutableStateOf(false) }
    var missed by rememberSaveable { mutableStateOf(false) }
    var refreshed by remember { mutableStateOf(false) }
    val allowed = src.allowed()

    fun find() {
        val t = text
        if (t.isBlank() || finding) return
        focus.clearFocus(); finding = true; missed = false
        scope.launch {
            val p = withContext(Dispatchers.IO) { TypedPlaceBook.find(t, addresses) }
            finding = false
            if (p != null) {
                TypedPlaceBook.keep(book, p, System.currentTimeMillis())
                typed = TypedPlaceBook.typed(book); text = ""; onPlaced()
            } else missed = true
        }
    }

    Column(modifier) {
        val p = typed
        Text(
            when {
                p != null -> stringResource(R.string.place_typed_using, TypedPlace.shown(p))
                allowed -> stringResource(R.string.place_typed_device)
                else -> stringResource(R.string.place_typed_off)
            },
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("place.typed.line"),
        )
        Spacer(Modifier.padding(top = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text, onValueChange = { text = it; missed = false },
                label = { Text(stringResource(if (addresses != null) R.string.place_typed_field else R.string.place_typed_field_figures)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { find() }),
                modifier = Modifier.weight(1f).testTag("place.typed.field"),
            )
            Spacer(Modifier.width(8.dp))
            if (finding) CircularProgressIndicator(Modifier.padding(horizontal = 12.dp).size(24.dp), strokeWidth = 2.dp)
            else TextButton(onClick = { find() }, enabled = text.isNotBlank(), modifier = Modifier.testTag("place.typed.find")) {
                Text(stringResource(R.string.place_typed_find))
            }
        }
        if (missed) Text(
            stringResource(if (addresses != null) R.string.place_typed_missed else R.string.place_typed_missed_figures),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp).testTag("place.typed.missed"),
        )
        if (p != null) {
            TextButton(onClick = {
                TypedPlaceBook.forget(book); typed = null; text = ""; missed = false
                TypedPlaceBook.cleared(book, src, onPlaced)
            }, modifier = Modifier.testTag("place.typed.clear")) { Text(stringResource(R.string.place_typed_clear)) }
        } else if (allowed) {
            TextButton(onClick = { refreshed = true; src.refresh { moved -> if (moved) onPlaced() } }, modifier = Modifier.testTag("place.refresh")) {
                Text(stringResource(if (refreshed) R.string.place_refresh_done else R.string.place_refresh))
            }
        }
    }
}

/** The field folded, for a card that finds the place may be wrong (the Sea's, when no forecast place lies near). */
@Composable
fun PlaceFold(onPlaced: () -> Unit, modifier: Modifier = Modifier, source: PlaceSource? = null) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Text(
            stringResource(R.string.place_typed_more), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.padding(vertical = 12.dp).testTag("place.typed.more"),
        )
        if (open) PlaceField(onPlaced, source = source)
    }
}

/** Settings' Place: its heading, the field, and what it does. Put it in the settings sheet's `extra` rows. */
@Composable
fun PlaceSection(
    onPlaced: () -> Unit,
    modifier: Modifier = Modifier,
    source: PlaceSource? = null,
    addresses: AddressFinder? = PlatformAddresses.of(LocalContext.current),
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.settings_place_header), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
        PlaceField(onPlaced, source = source, addresses = addresses)
        Text(
            stringResource(if (addresses != null) R.string.settings_place_note else R.string.settings_place_note_figures),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
        )
    }
}
