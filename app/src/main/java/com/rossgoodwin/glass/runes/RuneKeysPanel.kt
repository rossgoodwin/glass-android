package com.rossgoodwin.glass.runes

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.core.runes.Region
import com.rossgoodwin.glass.ui.GlassCard

/*
 * The rune keyboard over the glass (Glass for iOS's RuneKeysPanel): a card along the top with the user's rune, the
 * keyboard along the bottom, and the glass live between them, so the rune at its middle moves as keys are pressed.
 * The return key (and the system's back) closes both. Touches between the card and the keys go on to the glass.
 *
 * Put it over the glass inside GlassTheme, filling the screen, while the keyboard is open; take it away in onDone.
 * introducing: the card also carries the introduction's line (RuneIntroCard).
 */
@Composable
fun RuneKeysPanel(onDone: () -> Unit, modifier: Modifier = Modifier, introducing: Boolean = false, crease: Region? = null, model: RuneKeys = RuneKeys.of(LocalContext.current)) {
    val calm = rememberCalm()
    var shown by remember { mutableStateOf(calm) }
    LaunchedEffect(Unit) { model.settle(); shown = true }
    BackHandler(onBack = onDone)
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(shown, Modifier.align(Alignment.TopCenter), enter = if (calm) EnterTransition.None else slideInVertically { -it } + fadeIn()) {
            Box(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(16.dp)) { RuneCard(model, introducing, calm) }
        }
        AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter), enter = if (calm) EnterTransition.None else slideInVertically { it }) {
            Surface(
                Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                color = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface, tonalElevation = 3.dp,
            ) {
                RuneKeyboardView(model, onDone, Modifier.windowInsetsPadding(WindowInsets.navigationBars), calm, crease)
            }
        }
    }
}

/**
 * The rune's introduction: the keyboard with the card's line, "This is what I think your rune looks like. Why don't
 * you change it for me?" Shown once, when core's RuneIntro says it is due; it marks the rune as met as it shows.
 */
@Composable
fun RuneIntroCard(onDone: () -> Unit, modifier: Modifier = Modifier, model: RuneKeys = RuneKeys.of(LocalContext.current)) {
    LaunchedEffect(Unit) { model.met() }
    RuneKeysPanel(onDone, modifier, introducing = true, model = model)
}

/** The keyboard's card: the user's rune, which pops as it changes, and, introducing, the line. */
@Composable
private fun RuneCard(model: RuneKeys, introducing: Boolean, calm: Boolean) {
    model.version
    val user = model.user
    val pop = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(user.code) {
        if (first[0]) { first[0] = false; return@LaunchedEffect }
        if (!calm) { pop.snapTo(1.12f); pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMediumLow)) }
    }
    val name = stringResource(R.string.rune_corner)
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RuneFace(user, model.settings.ends, model.settings.lineWeight,
                Modifier.size(76.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.semantics { contentDescription = name })
            if (introducing) {
                Spacer(Modifier.width(14.dp))
                Text(stringResource(R.string.rune_intro_line), Modifier.weight(1f, fill = false).semantics { heading() }, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
