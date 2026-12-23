package com.rossgoodwin.glass.runes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.runes.Rune
import com.rossgoodwin.glass.core.runes.RuneEnds
import com.rossgoodwin.glass.core.runes.drawing
import kotlin.math.min

/**
 * The rune corner (Glass for iOS's RuneCorner): from the moment the user meets their rune it stands at the bottom
 * start, under Lines' door and Trip's, drawn flat as they are. A tap opens the rune keyboard, or, once the apple is at
 * its core (`ledger`), the user's runes, with the keyboard a tap inside.
 */
@Composable
fun RuneCornerButton(rune: Rune, ends: RuneEnds, weight: Double, ledger: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier,
                     // the glass's own ink: outside a card nothing sets the content color, and its default is black
                     color: Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.9f)) {
    val name = stringResource(R.string.rune_corner)
    val hint = stringResource(if (ledger) R.string.rune_corner_hint_ledger else R.string.rune_corner_hint)
    Canvas(modifier.testTag("rune.corner").clickable(onClickLabel = hint, role = Role.Button, onClick = onOpen).semantics { contentDescription = name }) {
        val side = min(size.width, size.height)
        RuneInk().add(rune.drawing(weight = weight, ends = ends), (size.width - side) / 2, (size.height - side) / 2, side).draw(this, color)
    }
}
