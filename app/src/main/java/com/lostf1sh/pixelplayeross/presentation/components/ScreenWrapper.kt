package com.lostf1sh.pixelplayeross.presentation.components

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.lostf1sh.pixelplayeross.presentation.viewmodel.PlayerViewModel
import com.lostf1sh.pixelplayeross.presentation.navigation.isMainRootRoute


@OptIn(UnstableApi::class)
@Composable
fun ScreenWrapper(
    navController: NavController,
    playerViewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    content: @Composable () -> Unit
) {
    val masterAnimationsEnabled by playerViewModel.masterAnimationsEnabled.collectAsStateWithLifecycle()
    val disableBlurAllOver by playerViewModel.disableBlurAllOver.collectAsStateWithLifecycle()
    // Keep the content under one stable parent and switch only the effects. Choosing between two
    // different wrapper composables would discard the remembered state of the screen beneath.
    ScreenSurface(
        navController = navController,
        masterAnimationsEnabled = masterAnimationsEnabled,
        disableBlurAllOver = disableBlurAllOver,
        animatedVisibilityScope = animatedVisibilityScope,
        modifier = modifier,
        content = content
    )
}

/**
 * Depth surface for a screen.
 *
 * The legacy path dims a screen that is being pushed over and rounds its corners while it is
 * paused. The master animation set (Settings → Developer options) additionally blurs it and
 * keeps the values in sync with the NavHost's own enter/exit transition, including predictive
 * back. "Disable Blur Effects" removes the blur and compensates with a stronger dim.
 */
@Composable
internal fun ScreenSurface(
    navController: NavController,
    modifier: Modifier = Modifier,
    masterAnimationsEnabled: Boolean = false,
    disableBlurAllOver: Boolean = false,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    content: @Composable () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current

    // Seed from the entry's current state; the observer below keeps it in sync afterwards.
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isResumed = true
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                isResumed = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
    val myEntry = lifecycleOwner as? androidx.navigation.NavBackStackEntry

    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val myRoute = myEntry?.destination?.route
    val isMainRootScreen = isMainRootRoute(myRoute)
    val hasVisibleNonMainRootScreen = visibleEntries.any { entry ->
        entry.destination.route?.let { route -> !isMainRootRoute(route) } == true
    }
    val shouldRunDepthEffects = !isMainRootScreen || hasVisibleNonMainRootScreen

    // The screen behind the top one, during a forward push, a committed pop or an in-progress
    // predictive back gesture, is always previousBackStackEntry. visibleEntries can't tell us
    // this: when a predictive back gesture starts, NavHost prepares and composes the previous
    // entry directly without re-emitting visibleEntries, and after a cancelled gesture the entry
    // lingers in NavHost's transition set, so the dim only showed on every other gesture.
    // previousBackStackEntry is a plain property; reading currentBackStackEntry makes Compose
    // re-read it whenever the back stack changes.
    val previousEntryId = navController.previousBackStackEntry?.id.also { _ -> currentBackStackEntry }
    val shouldDim = myEntry != null && previousEntryId == myEntry.id

    val targetRadius = if (shouldRunDepthEffects && !isResumed) 32f else 0f
    val dimTarget = if (masterAnimationsEnabled && disableBlurAllOver) 0.75f else 0.4f
    val targetDim = if (shouldRunDepthEffects && shouldDim) dimTarget else 0f
    val targetBlur = if (shouldRunDepthEffects && shouldDim && masterAnimationsEnabled && !disableBlurAllOver) {
        24f
    } else {
        0f
    }
    val transition = if (masterAnimationsEnabled) animatedVisibilityScope?.transition else null
    val depthEasing = CubicBezierEasing(0.5f, 0f, 0.8f, 0.2f)

    val cornerRadius: Float
    val dimAlpha: Float
    val blurRadius: Dp
    when {
        transition != null -> {
            val animatedCornerRadius by transition.animateFloat(
                transitionSpec = { tween(durationMillis = 350, easing = FastOutSlowInEasing) },
                label = "cornerRadius"
            ) { state ->
                if (shouldRunDepthEffects && (state == EnterExitState.PostExit || state == EnterExitState.PreEnter)) 32f else 0f
            }
            val animatedDimAlpha by transition.animateFloat(
                transitionSpec = { tween(durationMillis = 350, easing = depthEasing) },
                label = "dimAlpha"
            ) { state ->
                if (shouldRunDepthEffects && shouldDim &&
                    (state == EnterExitState.PostExit || state == EnterExitState.PreEnter)
                ) dimTarget else 0f
            }
            val animatedBlurRadius by transition.animateDp(
                transitionSpec = { tween(durationMillis = 350, easing = depthEasing) },
                label = "blurRadius"
            ) { state ->
                if (shouldRunDepthEffects && shouldDim && !disableBlurAllOver &&
                    (state == EnterExitState.PostExit || state == EnterExitState.PreEnter)
                ) 24.dp else 0.dp
            }
            cornerRadius = animatedCornerRadius
            dimAlpha = animatedDimAlpha
            blurRadius = animatedBlurRadius
        }
        masterAnimationsEnabled -> {
            val fallbackCorner = remember { Animatable(targetRadius) }
            LaunchedEffect(targetRadius) {
                fallbackCorner.animateTo(targetRadius, animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing))
            }
            val fallbackDim = remember { Animatable(targetDim) }
            LaunchedEffect(targetDim) {
                fallbackDim.animateTo(targetDim, animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing))
            }
            val fallbackBlur = remember { Animatable(targetBlur) }
            LaunchedEffect(targetBlur) {
                fallbackBlur.animateTo(targetBlur, animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing))
            }
            cornerRadius = fallbackCorner.value
            dimAlpha = fallbackDim.value
            blurRadius = fallbackBlur.value.dp
        }
        else -> {
            val legacyCorner by animateFloatAsState(
                targetValue = targetRadius,
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
                label = "cornerRadius"
            )
            val legacyDim by animateFloatAsState(
                targetValue = targetDim,
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
                label = "dimAlpha"
            )
            cornerRadius = legacyCorner
            dimAlpha = legacyDim
            blurRadius = 0.dp
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            // Keep the graphicsLayer and its compositingStrategy stable for the whole screen
            // lifecycle: flipping Auto/Offscreen mid-transition flashes the outgoing screen.
            // Main root tab switches skip the offscreen depth layer while no deeper screen
            // is visible.
            .graphicsLayer {
                compositingStrategy = if (shouldRunDepthEffects) {
                    CompositingStrategy.Offscreen
                } else {
                    CompositingStrategy.Auto
                }
                if (shouldRunDepthEffects && cornerRadius > 0.5f) {
                    this.shape = RoundedCornerShape(cornerRadius.dp)
                    this.clip = true
                } else {
                    this.clip = false
                }
            }
            .blur(radius = blurRadius)
            .background(MaterialTheme.colorScheme.background)
    ) {
        content()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = dimAlpha }
                .background(Color.Black)
        )
    }
}
