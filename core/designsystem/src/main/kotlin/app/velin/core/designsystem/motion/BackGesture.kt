package app.velin.core.designsystem.motion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationEventState

/**
 * How far a running back gesture has travelled: 0 when idle, up to 1 at completion.
 * The value follows the finger and settles whenever the gesture is cancelled or completed.
 */
@Composable
fun NavigationEventState<*>.backGestureProgress(): Float {
    val gesture = transitionState as? NavigationEventTransitionState.InProgress
    val progress by animateFloatAsState(
        targetValue = gesture?.latestEvent?.progress ?: 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "backGestureProgress",
    )
    return progress
}
