package com.lostf1sh.pixelplayeross.presentation.utils

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.window.core.layout.WindowSizeClass
import com.lostf1sh.pixelplayeross.utils.isLargeScreen
import com.lostf1sh.pixelplayeross.utils.isLegacyAndroid

/**
 * Whether the side navigation rail should replace the bottom navigation bar.
 *
 * Android 11+ keeps the original rule: the window is at least the medium width. Android 10 and
 * older also require a genuinely large screen, so a phone in landscape keeps the bottom bar.
 */
@Composable
fun rememberUseNavigationRail(): Boolean {
    val isWideWindow = currentWindowAdaptiveInfo().windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    if (!isLegacyAndroid) return isWideWindow
    return LocalConfiguration.current.isLargeScreen() && isWideWindow
}
