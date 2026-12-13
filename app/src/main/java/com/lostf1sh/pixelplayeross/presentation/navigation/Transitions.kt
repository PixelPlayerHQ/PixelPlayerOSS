package com.lostf1sh.pixelplayeross.presentation.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.graphics.TransformOrigin

private val EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private val EmphasizedDecelerateEasing = CubicBezierEasing(0.2f, 0.85f, 0.7f, 1f)

private val EmphasizedAccelerateEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

const val TRANSITION_DURATION = 450

private fun classicEnterTransition(): EnterTransition = slideInHorizontally(
    animationSpec = tween(TRANSITION_DURATION, easing = EmphasizedDecelerateEasing),
    initialOffsetX = { (it * 0.5f).toInt() }
) + scaleIn(
    animationSpec = tween(TRANSITION_DURATION, easing = EmphasizedDecelerateEasing),
    initialScale = 0.92f,
    transformOrigin = TransformOrigin(0.5f, 0.5f)
) + fadeIn(
    animationSpec = tween(TRANSITION_DURATION, easing = EmphasizedAccelerateEasing)
)

private fun classicExitTransition(): ExitTransition = slideOutHorizontally(
    animationSpec = tween(TRANSITION_DURATION, easing = EmphasizedAccelerateEasing),
    targetOffsetX = { -(it * 0.25f).toInt() }
) + fadeOut(
    animationSpec = tween(TRANSITION_DURATION / 2, easing = EmphasizedAccelerateEasing)
)

private fun classicPopEnterTransition(): EnterTransition = slideInHorizontally(
    animationSpec = tween(TRANSITION_DURATION, easing = EmphasizedDecelerateEasing),
    initialOffsetX = { -(it * 0.25f).toInt() }
) + scaleIn(
    animationSpec = tween(TRANSITION_DURATION, easing = EmphasizedDecelerateEasing),
    initialScale = 0.95f
) + fadeIn(
    animationSpec = tween(TRANSITION_DURATION / 2, easing = EmphasizedDecelerateEasing)
)

private fun classicPopExitTransition(): ExitTransition = slideOutHorizontally(
    animationSpec = tween(TRANSITION_DURATION, easing = EmphasizedAccelerateEasing),
    targetOffsetX = { (it * 0.5f).toInt() }
) + scaleOut(
    animationSpec = tween(TRANSITION_DURATION, easing = EmphasizedAccelerateEasing),
    targetScale = 0.92f,
    transformOrigin = TransformOrigin(0.5f, 0.5f)
) + fadeOut(
    animationSpec = tween(TRANSITION_DURATION / 2, easing = EmphasizedAccelerateEasing)
)


// ─────────────────────────────────────────────────────────────────────────────
// Animations ported from the PixelPlayer master branch.
// Enabled from Settings → Developer options → "Master animations".
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Process-wide switch for the master-branch animation set. It is kept in sync with the
 * DataStore preference from [AppNavigation]; NavHost reads it every time a transition starts,
 * so toggling the setting takes effect on the very next navigation.
 */
object MasterMotion {
    @Volatile
    var enabled: Boolean = false
}

// Official Material 3 Emphasized curve.
val M3EmphasizedEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
const val AOSP_TRANSITION_DURATION = 350

// Equivalent of sud_slide_next_in
fun aospSharedAxisEnter(): EnterTransition =
    slideInHorizontally(
        initialOffsetX = { it / 3 },
        animationSpec = tween(durationMillis = AOSP_TRANSITION_DURATION, easing = M3EmphasizedEasing)
    ) + fadeIn(
        animationSpec = tween(durationMillis = AOSP_TRANSITION_DURATION, easing = M3EmphasizedEasing)
    )

// Equivalent of sud_slide_next_out
fun aospSharedAxisExit(): ExitTransition =
    slideOutHorizontally(
        targetOffsetX = { -it / 3 },
        animationSpec = tween(durationMillis = AOSP_TRANSITION_DURATION, easing = M3EmphasizedEasing)
    ) + scaleOut(
        targetScale = 0.92f,
        animationSpec = tween(durationMillis = AOSP_TRANSITION_DURATION, easing = M3EmphasizedEasing)
    )

// Equivalent of sud_slide_back_in
fun aospSharedAxisPopEnter(): EnterTransition =
    slideInHorizontally(
        initialOffsetX = { -it / 3 },
        animationSpec = tween(durationMillis = AOSP_TRANSITION_DURATION, easing = M3EmphasizedEasing)
    ) + fadeIn(
        animationSpec = tween(durationMillis = AOSP_TRANSITION_DURATION, easing = M3EmphasizedEasing)
    )

// Equivalent of sud_slide_back_out
fun aospSharedAxisPopExit(): ExitTransition =
    slideOutHorizontally(
        targetOffsetX = { it },
        animationSpec = tween(
            durationMillis = AOSP_TRANSITION_DURATION,
            easing = Easing { f -> f * f * f }
        )
    ) + scaleOut(
        targetScale = 0.85f,
        animationSpec = tween(durationMillis = AOSP_TRANSITION_DURATION, easing = M3EmphasizedEasing)
    )

// Public entry points used by every destination in AppNavigation. They pick the master
// (AOSP shared-axis) animation set when the developer toggle is on, otherwise the OSS one.
fun enterTransition(): EnterTransition =
    if (MasterMotion.enabled) aospSharedAxisEnter() else classicEnterTransition()

fun exitTransition(): ExitTransition =
    if (MasterMotion.enabled) aospSharedAxisExit() else classicExitTransition()

fun popEnterTransition(): EnterTransition =
    if (MasterMotion.enabled) aospSharedAxisPopEnter() else classicPopEnterTransition()

fun popExitTransition(): ExitTransition =
    if (MasterMotion.enabled) aospSharedAxisPopExit() else classicPopExitTransition()
