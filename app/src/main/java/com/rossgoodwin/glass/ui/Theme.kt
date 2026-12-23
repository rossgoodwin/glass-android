package com.rossgoodwin.glass.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * The chrome around the glass: Material 3, in the glass's own ink. Darkly is the default and Brightly is the day look
 * (paper and ink). Dynamic color stays off on purpose, so the chrome never takes the wallpaper's tint: the glass's look
 * is the app's look. Every screen and card in the app sits inside GlassTheme.
 */
object Ink {
    val Night = Color(0xFF0D0C0B)      // the glass's ground, Darkly
    val NightText = Color(0xFFE9E6DF)
    val NightFaint = Color(0xFF8E8A82)
    val Paper = Color(0xFFFBFBF8)      // Brightly
    val PaperInk = Color(0xFF15171F)
    val PaperFaint = Color(0xFF6A6C74)
}

private val Dark = darkColorScheme(
    primary = Ink.NightText, onPrimary = Ink.Night,
    secondary = Ink.NightFaint, onSecondary = Ink.Night,
    background = Ink.Night, onBackground = Ink.NightText,
    surface = Color(0xFF171614), onSurface = Ink.NightText,
    surfaceVariant = Color(0xFF24221F), onSurfaceVariant = Ink.NightFaint,
    secondaryContainer = Color(0xFF2E2C28), onSecondaryContainer = Ink.NightText,
    primaryContainer = Color(0xFF2E2C28), onPrimaryContainer = Ink.NightText,
    tertiary = Ink.NightFaint, tertiaryContainer = Color(0xFF2E2C28), onTertiaryContainer = Ink.NightText,
    surfaceContainerLowest = Ink.Night, surfaceContainerLow = Color(0xFF171614), surfaceTint = Color.Transparent,
    surfaceContainer = Color(0xFF1B1A18), surfaceContainerHigh = Color(0xFF24221F), surfaceContainerHighest = Color(0xFF2E2C28),
    outline = Color(0xFF4A4741), outlineVariant = Color(0xFF2E2C28),
    error = Color(0xFFE5A39A), onError = Ink.Night,
)
private val Light = lightColorScheme(
    primary = Ink.PaperInk, onPrimary = Ink.Paper,
    secondary = Ink.PaperFaint, onSecondary = Ink.Paper,
    background = Ink.Paper, onBackground = Ink.PaperInk,
    surface = Color(0xFFF3F3EE), onSurface = Ink.PaperInk,
    surfaceVariant = Color(0xFFE8E8E2), onSurfaceVariant = Ink.PaperFaint,
    secondaryContainer = Color(0xFFE0E0DA), onSecondaryContainer = Ink.PaperInk,
    primaryContainer = Color(0xFFE0E0DA), onPrimaryContainer = Ink.PaperInk,
    tertiary = Ink.PaperFaint, tertiaryContainer = Color(0xFFE0E0DA), onTertiaryContainer = Ink.PaperInk,
    surfaceContainerLowest = Ink.Paper, surfaceContainerLow = Color(0xFFF3F3EE), surfaceTint = Color.Transparent,
    surfaceContainer = Color(0xFFEFEFEA), surfaceContainerHigh = Color(0xFFE8E8E2), surfaceContainerHighest = Color(0xFFE0E0DA),
    outline = Color(0xFFB4B4AE), outlineVariant = Color(0xFFD8D8D2),
    error = Color(0xFF8C2F25), onError = Ink.Paper,
)

@Composable
fun GlassTheme(brightly: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (brightly) Light else Dark, typography = Typography(), content = content)
}

/** A tall button's shape: one whose words can run to two lines or more (a pass, an answer). A rounded rectangle in
 *  place of Material's capsule, whose round ends crowd a second line's first and last letters. The cards' 28 halved,
 *  rounded up. Pass it as a button's `shape`. */
val TallButtonShape = RoundedCornerShape(16.dp)

/** A card over the glass: one at a time, never over the clock, capped so it fits a phone on its side. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.widthIn(max = 420.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 3.dp,
    ) { Column(Modifier.padding(24.dp), content = content) }
}
