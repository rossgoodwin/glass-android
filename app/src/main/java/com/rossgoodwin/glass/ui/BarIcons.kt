package com.rossgoodwin.glass.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat

/**
 * The status bar's and the navigation bar's icons, dark or light by what Glass draws under them. enableEdgeToEdge
 * picks them by the phone's own theme, once, and Glass's look is its own: on a phone in dark mode the clock stood
 * white on Brightly's paper, and the other way round. Set again when the look turns, and when the phone's theme does.
 */
@Composable
fun BarIcons(dark: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val theme = LocalConfiguration.current.uiMode
    LaunchedEffect(window, dark, theme) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = dark   // "light bars" is Android's name for dark icons on a light ground
            isAppearanceLightNavigationBars = dark
        }
    }
}
