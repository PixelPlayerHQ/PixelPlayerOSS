package com.lostf1sh.pixelplayeross.presentation.utils

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.window.core.layout.WindowSizeClass
import com.lostf1sh.pixelplayeross.utils.isLegacyAndroid

/**
 * Whether the window is too short for the full chrome (top bar and the like).
 *
 * Android 11+ keeps the original rule: the window size class is below the medium height. On
 * Android 10 and older the window metrics can follow the physical display rotation while the
 * activity stays locked to portrait, so a phone turned sideways reported a 360dp-tall window and
 * the player lost its top bar. There the activity's own configuration is used instead, which
 * always matches what is actually on screen.
 */
@Composable
fun rememberIsCompactHeight(): Boolean {
    if (!isLegacyAndroid) {
        return !currentWindowAdaptiveInfo().windowSizeClass
            .isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    }
    return LocalConfiguration.current.screenHeightDp < WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND
}
