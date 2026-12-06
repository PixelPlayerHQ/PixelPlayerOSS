package com.lostf1sh.pixelplayeross.presentation.utils

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.window.core.layout.WindowSizeClass
import com.lostf1sh.pixelplayeross.utils.isLargeScreen

/**
 * Whether the side navigation rail should replace the bottom navigation bar.
 *
 * Requires a genuinely large screen. Checking the window width alone makes a phone in landscape
 * look like a tablet and moves the dock to the left edge, so the smallest width must qualify too.
 */
@Composable
fun rememberUseNavigationRail(): Boolean {
    val isLargeScreen = LocalConfiguration.current.isLargeScreen()
    return isLargeScreen &&
        currentWindowAdaptiveInfo().windowSizeClass
            .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
}
