package com.rossgoodwin.glass.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.rossgoodwin.glass.R
import com.rossgoodwin.glass.ui.GlassCard

/*
 * The camera sky's chrome: its button for the corner above the settings gear, and the card that stands before
 * Android's camera prompt (the line up front, the full account behind a fold). The same card points to Settings once
 * Android has the user's lasting no. Before the prompt the card has one button, Continue: a no is said in Android's
 * own prompt. The card for Settings leads to no prompt, so it keeps its Not now.
 *
 * The few words for when no camera comes through are drawn by the glass itself, in the middle (sky's Lens).
 */

/** The camera's button: a small camera, filled while the camera sky is on. Nothing is drawn on a phone with no camera. */
@Composable
fun CameraButton(sky: CameraSky, modifier: Modifier = Modifier) {
    if (!sky.offered) return
    val activity = LocalContext.current.activity() ?: return
    val name = stringResource(R.string.camera_button)
    val state = stringResource(if (sky.on) R.string.camera_on else R.string.camera_off)
    FilledTonalIconToggleButton(
        checked = sky.on,
        onCheckedChange = { sky.pressed(activity) },
        modifier = modifier.testTag("camera.button").semantics { contentDescription = name; stateDescription = state },
    ) {
        val ink = LocalContentColor.current
        val on = sky.on
        Canvas(Modifier.size(22.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val w = size.width; val h = size.height; val line = w / 11
            val body = Size(w * 0.92f, h * 0.62f); val at = Offset((w - body.width) / 2, h * 0.27f)
            val r = CornerRadius(w * 0.12f)
            // the hump over the lens, the body, the lens
            drawRoundRect(ink, Offset(w * 0.34f, h * 0.13f), Size(w * 0.32f, h * 0.24f), CornerRadius(w * 0.06f), style = if (on) Fill else Stroke(line))
            if (on) {
                drawRoundRect(ink, at, body, r)
                drawCircle(ink, w * 0.17f, Offset(w / 2, at.y + body.height / 2), blendMode = BlendMode.Clear)
                drawCircle(ink, w * 0.09f, Offset(w / 2, at.y + body.height / 2))
            } else {
                drawRoundRect(ink, at, body, r, style = Stroke(line))
                drawCircle(ink, w * 0.17f, Offset(w / 2, at.y + body.height / 2), style = Stroke(line))
            }
        }
    }
}

/** The card, while the camera sky wants one: place it where the cards stand. Draws nothing otherwise. */
@Composable
fun CameraCardHost(sky: CameraSky, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = context.activity()
    val prompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (activity != null) sky.answered(granted, activity) else sky.card = null
    }
    val kind = sky.card
    if (kind != null) CameraCard(
        kind = kind,
        onAsk = { prompt.launch(Manifest.permission.CAMERA) },
        onSettings = {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            sky.card = null
        },
        onClose = { sky.card = null },
        modifier = modifier,
    )
}

@Composable
fun CameraCard(kind: CameraCardKind, onAsk: () -> Unit, onSettings: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    var more by rememberSaveable { mutableStateOf(false) }
    GlassCard(modifier.testTag("card.camera")) {
        Text(stringResource(R.string.camera_card_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(12.dp))
        Text(stringResource(if (kind == CameraCardKind.ASK) R.string.camera_card_line else R.string.camera_refused), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.camera_card_more),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { more = !more }.padding(vertical = 12.dp).testTag("camera.more"),
        )
        if (more) {
            Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.camera_card_account), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (kind == CameraCardKind.ASK) {
                Button(onClick = onAsk, modifier = Modifier.testTag("camera.ask")) { Text(stringResource(R.string.camera_card_ask)) }
            } else {
                TextButton(onClick = onClose, modifier = Modifier.testTag("camera.not")) { Text(stringResource(R.string.camera_card_not)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onSettings, modifier = Modifier.testTag("camera.settings")) { Text(stringResource(R.string.camera_refused_open)) }
            }
        }
    }
}

private fun Context.activity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}
