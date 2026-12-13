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
    if (masterAnimationsEnabled) {
        // Animation set ported from the master branch (Settings → Developer options).
        val disableBlurAllOver by playerViewModel.disableBlurAllOver.collectAsStateWithLifecycle()
        MasterScreenSurface(
            navController = navController,
            animatedVisibilityScope = animatedVisibilityScope,
            disableBlurAllOver = disableBlurAllOver,
            modifier = modifier,
            content = content
        )
    } else {
        ScreenSurface(navController = navController, modifier = modifier, content = content)
    }
}

@Composable
internal fun ScreenSurface(
    navController: NavController,
    modifier: Modifier = Modifier,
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
    val cornerRadius by animateFloatAsState(
        targetValue = targetRadius,
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "cornerRadius"
    )

    val targetDim = if (shouldRunDepthEffects && shouldDim) 0.4f else 0f
    val dimAlpha by animateFloatAsState(
        targetValue = targetDim,
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "dimAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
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


/**
 * Port of master's ScreenWrapper depth effect. While another screen is pushed on top, the
 * screen underneath is dimmed, blurred and gets rounded corners. The three values are driven
 * by the NavHost's own enter/exit [androidx.compose.animation.core.Transition], so they stay
 * perfectly in sync with the slide animation (and with predictive back).
 *
 * "Disable Blur Effects" (developer options) removes the blur and compensates with a
 * stronger dim.
 */
@Composable
internal fun MasterScreenSurface(
    navController: NavController,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    disableBlurAllOver: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current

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

    // The screen "behind" during a push, a committed pop or a predictive back gesture is
    // always previousBackStackEntry (see ScreenSurface for the long explanation).
    val previousEntryId = navController.previousBackStackEntry?.id.also { _ -> currentBackStackEntry }
    val shouldDim = myEntry != null && previousEntryId == myEntry.id

    val targetRadius = if (shouldRunDepthEffects && !isResumed) 32f else 0f
    val transition = animatedVisibilityScope?.transition
    val depthEasing = CubicBezierEasing(0.5f, 0f, 0.8f, 0.2f)
    val dimTarget = if (disableBlurAllOver) 0.75f else 0.4f

    // Corner radius
    val animatedCornerRadius = if (transition != null) {
        val animatedValue by transition.animateFloat(
            transitionSpec = { tween(durationMillis = 350, easing = FastOutSlowInEasing) },
            label = "cornerRadius"
        ) { state ->
            if (shouldRunDepthEffects && (state == EnterExitState.PostExit || state == EnterExitState.PreEnter)) 32f else 0f
        }
        animatedValue
    } else {
        val fallback = remember { Animatable(targetRadius) }
        LaunchedEffect(targetRadius) {
            fallback.animateTo(targetRadius, animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing))
        }
        fallback.value
    }

    // Dim: strictly "behind the top screen" -> 0.4f (0.75f when blur is disabled), else 0f.
    val targetDim = if (shouldRunDepthEffects && shouldDim) dimTarget else 0f
    val animatedDimAlpha = if (transition != null) {
        val animatedValue by transition.animateFloat(
            transitionSpec = { tween(durationMillis = 350, easing = depthEasing) },
            label = "dimAlpha"
        ) { state ->
            if (shouldRunDepthEffects && shouldDim &&
                (state == EnterExitState.PostExit || state == EnterExitState.PreEnter)
            ) dimTarget else 0f
        }
        animatedValue
    } else {
        val fallback = remember { Animatable(targetDim) }
        LaunchedEffect(targetDim) {
            fallback.animateTo(targetDim, animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing))
        }
        fallback.value
    }

    // Blur: strictly "behind the top screen" -> 24dp, else 0dp. Never when blur is disabled.
    val targetBlur = if (shouldRunDepthEffects && shouldDim && !disableBlurAllOver) 24f else 0f
    val animatedBlurRadius = if (transition != null) {
        val animatedValue by transition.animateDp(
            transitionSpec = { tween(durationMillis = 350, easing = depthEasing) },
            label = "blurRadius"
        ) { state ->
            if (shouldRunDepthEffects && shouldDim && !disableBlurAllOver &&
                (state == EnterExitState.PostExit || state == EnterExitState.PreEnter)
            ) 24.dp else 0.dp
        }
        animatedValue
    } else {
        val fallback = remember { Animatable(targetBlur) }
        LaunchedEffect(targetBlur) {
            fallback.animateTo(targetBlur, animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing))
        }
        fallback.value.dp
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
                if (shouldRunDepthEffects && animatedCornerRadius > 0.5f) {
                    this.shape = RoundedCornerShape(animatedCornerRadius.dp)
                    this.clip = true
                } else {
                    this.clip = false
                }
            }
            .blur(radius = if (shouldRunDepthEffects && !disableBlurAllOver) animatedBlurRadius else 0.dp)
            .background(MaterialTheme.colorScheme.background)
    ) {
        content()

        // Dim layer overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = animatedDimAlpha }
                .background(Color.Black)
        )
    }
}
