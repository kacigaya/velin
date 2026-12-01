package app.velin.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene

/** A push slides in from the end edge by this share of the scene width. */
private const val PushSlideShare = 8

/** Scale the leaving scene reaches at the end of a back gesture. */
internal const val PredictiveBackScale = 0.92f

/**
 * Motion for the back stack. The pop and predictive pop transforms match, so a back gesture
 * that completes does not jump when it hands over to the pop transition.
 */
internal class NavTransitions(
    val push: AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform,
    val pop: AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform,
    val predictivePop: AnimatedContentTransitionScope<Scene<NavKey>>.(Int) -> ContentTransform,
)

/**
 * @param twoPanes true when the window shows a list and a detail pane side by side. A back
 * gesture there collapses a pane, so the scene itself only fades instead of sliding away.
 */
@Composable
internal fun navTransitions(twoPanes: Boolean): NavTransitions {
    val motion = MaterialTheme.motionScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val spatial = motion.defaultSpatialSpec<Float>()
    val slide = motion.defaultSpatialSpec<IntOffset>()
    val effects = motion.defaultEffectsSpec<Float>()
    val fastEffects = motion.fastEffectsSpec<Float>()
    val leaving = fadeOut(fastEffects) + scaleOut(spatial, targetScale = PredictiveBackScale)
    return remember(twoPanes, motion, rtl) {
        NavTransitions(
            push = {
                val enter = if (twoPanes) fadeIn(effects) else slideInHorizontally(
                    animationSpec = slide,
                    initialOffsetX = { width -> if (rtl) -width / PushSlideShare else width / PushSlideShare },
                ) + fadeIn(effects)
                enter togetherWith fadeOut(fastEffects)
            },
            pop = { fadeIn(effects) togetherWith leaving },
            predictivePop = { fadeIn(effects) togetherWith leaving },
        )
    }
}
