package com.gbros.tabslite.ui.tab

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.gbros.tabslite.R
import com.gbros.tabslite.audio.ChordFollowStatus
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlin.math.log2
import kotlin.math.pow

/**
 * Shortest delay between 1px autoscrolls (fastest speed), in milliseconds
 */
private const val MIN_AUTOSCROLL_DELAY_MS = 1f

/**
 * Delay between 1px autoscrolls with the slider in the middle (the default speed), in milliseconds
 */
private const val MIDDLE_AUTOSCROLL_DELAY_MS = 15f

/**
 * Longest delay between 1px autoscrolls (slowest speed), in milliseconds
 */
private const val MAX_AUTOSCROLL_DELAY_MS = 74f

/**
 * Exponent of the speed curve, chosen so the middle of the slider gives [MIDDLE_AUTOSCROLL_DELAY_MS]
 */
private val AUTOSCROLL_CURVE_EXPONENT =
    log2((MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) / (MIDDLE_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS))

/**
 * The delay between 1px autoscrolls, in milliseconds, for the autoscroll speed slider at
 * [sliderPosition] (0 to 1, where 1 is fastest). It's a power curve through (0, [MAX_AUTOSCROLL_DELAY_MS]),
 * (0.5, [MIDDLE_AUTOSCROLL_DELAY_MS]) and (1, [MIN_AUTOSCROLL_DELAY_MS]). It only reaches the fastest
 * speed at the very top, so every slider position is a different speed.
 */
fun autoscrollDelayMs(sliderPosition: Float): Float {
    val distanceFromFastest = 1f - sliderPosition.coerceIn(0f, 1f)
    return MIN_AUTOSCROLL_DELAY_MS +
        (MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) * distanceFromFastest.pow(AUTOSCROLL_CURVE_EXPONENT)
}

/**
 * Longest gap between frames that autoscroll catches up on, in milliseconds. After a longer gap (the
 * app was in the background, or a frame stalled) it scrolls as if only this much time had passed, so
 * the tab doesn't jump.
 */
private const val MAX_AUTOSCROLL_FRAME_MS = 100f

/**
 * Turns the time between frames into a distance to scroll, so autoscroll moves at the same speed
 * whatever the screen's refresh rate and however long each frame takes to draw. It scrolls whole
 * pixels and carries the fraction over to the next frame.
 */
class AutoscrollPacer {
    private var lastFrameNanos: Long? = null
    private var leftoverPx = 0f

    /**
     * The whole number of pixels to scroll for the frame at [frameTimeNanos], with [delayMs] per
     * pixel. The first frame scrolls nothing, since there's no earlier frame to measure from.
     */
    fun pixelsFor(frameTimeNanos: Long, delayMs: Float): Int {
        val last = lastFrameNanos
        lastFrameNanos = frameTimeNanos
        if (last == null) return 0
        val elapsedMs = ((frameTimeNanos - last) / 1_000_000f).coerceIn(0f, MAX_AUTOSCROLL_FRAME_MS)
        val px = leftoverPx + elapsedMs / delayMs
        val wholePx = px.toInt()
        leftoverPx = px - wholePx
        return wholePx
    }

    /**
     * Don't scroll for the time up to [frameTimeNanos], for when autoscroll was held (the user is
     * scrolling by hand, or the end of the tab is showing)
     */
    fun skip(frameTimeNanos: Long) {
        lastFrameNanos = frameTimeNanos
        leftoverPx = 0f
    }
}

/**
 * AutoScroll floating action button.  Play button shows when paused, and speed slider disappears.  Pause
 * button shows when playing, and speed slider appears.  When play button is clicked, onPlay is called
 * with the current delay.  When speed is changed while playing, [onValueChange] is called with the
 * new delay.  When pause button is clicked, onPause is called.  Up on the screen will be a lower value.
 *
 * While playing, a toggle above the button switches between scrolling at the slider's speed and
 * following the chords being played ([mode]), if the tab can be followed ([canFollowChords]). The
 * slider only shows for timed scrolling.
 *
 * While playing, the controls are drawn at [runningOpacity], or at least half opaque while
 * [revealed]. At 0 they're left out entirely, so taps reach the tab underneath.
 */
@Composable
fun AutoscrollFloatingActionButton(
    sliderValue: Float,
    paused: Boolean,
    onValueChange: (sliderPosition: Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    onButtonClick: () -> Unit,
    alignment: Alignment = Alignment.BottomEnd,
    mode: AutoscrollMode = AutoscrollMode.Timed,
    canFollowChords: Boolean = false,
    followStatus: ChordFollowStatus? = null,
    onModeChange: (AutoscrollMode) -> Unit = {},
    runningOpacity: Float = 0.5f,
    revealed: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val buttonIsTouched by interactionSource.collectIsPressedAsState()
    var sliderIsTouched by remember { mutableStateOf(false) }
    val layoutDirection = LocalLayoutDirection.current

    val targetOpacity = when {
        buttonIsTouched || sliderIsTouched || paused -> 1f
        revealed -> maxOf(runningOpacity, REVEALED_MIN_OPACITY)
        else -> runningOpacity
    }
    val animatedOpacity = remember { Animatable(targetOpacity) }
    LaunchedEffect(targetOpacity) {
        val fadeMs = if (targetOpacity > animatedOpacity.value) FADE_IN_MS else FADE_OUT_MS
        animatedOpacity.animateTo(targetOpacity, tween(durationMillis = fadeMs))
    }
    val opacity = animatedOpacity.value

    // fully transparent: leave the controls out so taps reach the tab underneath
    if (targetOpacity == 0f && opacity == 0f) return

    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .alpha(opacity)
                .align(alignment)
                .padding(
                    // in landscape the navigation bar can be on either side; leave room between it and the button
                    start = max(
                        WindowInsets.navigationBars.asPaddingValues().calculateStartPadding(layoutDirection) + 16.dp,
                        WindowInsets.safeContent.asPaddingValues().calculateStartPadding(layoutDirection)
                    ),
                    end = max(
                        WindowInsets.navigationBars.asPaddingValues().calculateEndPadding(layoutDirection) + 16.dp,
                        WindowInsets.safeContent.asPaddingValues().calculateEndPadding(layoutDirection)
                    ),
                    top = max(16.dp, WindowInsets.safeContent.asPaddingValues().calculateTopPadding()),
                    bottom = max(WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + 16.dp,  // leave room between the navigation bar
                        WindowInsets.safeContent.asPaddingValues().calculateBottomPadding())  // if we're just leaving room for gestures, that's fine
                )

        ) {
            if (!paused && mode == AutoscrollMode.Timed) {
                // vertical slider thanks https://stackoverflow.com/a/71129399/3437608
                Slider(
                    value = sliderValue,
                    valueRange = 0f..1f,
                    onValueChange = { newValue ->
                        sliderIsTouched = true
                        onValueChange(newValue)
                    },
                    onValueChangeFinished = {
                        sliderIsTouched = false
                        onValueChangeFinished()
                    },
                    modifier = Modifier
                        .graphicsLayer {
                            rotationZ = 270f
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(
                                Constraints(
                                    minWidth = constraints.minHeight,
                                    maxWidth = constraints.maxHeight,
                                    minHeight = constraints.minWidth,
                                    maxHeight = constraints.maxHeight,
                                )
                            )
                            layout(placeable.height, placeable.width) {
                                placeable.place(-placeable.width, 0)
                            }
                        }
                        .width(200.dp)
                        .height(54.dp)

                )
            }

            if (!paused && canFollowChords) {
                AutoscrollModeToggle(mode = mode, followStatus = followStatus, onModeChange = onModeChange)
            }

            FloatingActionButton(
                onClick = onButtonClick,
                interactionSource = interactionSource
            ) {
                if (paused) {
                    Icon(imageVector = Icons.Default.PlayArrow, contentDescription = stringResource(R.string.generic_action_play))
                } else {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_pause),
                        contentDescription = stringResource(R.string.generic_action_pause)
                    )
                }
            }
        }
    }
}

/**
 * While scrolling by hand, the button shows at least this opaque even if it's set fainter
 */
private const val REVEALED_MIN_OPACITY = 0.5f

/**
 * How long the button stays revealed after scrolling by hand stops
 */
private const val REVEAL_AFTER_SCROLL_MS = 1_000L
private const val FADE_IN_MS = 150
private const val FADE_OUT_MS = 400

/**
 * Whether the user is scrolling [scrollState] by hand, or stopped less than a second ago, while
 * [enabled]. Scrolling done by the app (autoscroll, following chords) doesn't count.
 */
@Composable
fun rememberRevealOnManualScroll(scrollState: LazyListState, enabled: Boolean): Boolean {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(scrollState, enabled) {
        revealed = false
        if (!enabled) return@LaunchedEffect
        scrollState.interactionSource.interactions
            .filterIsInstance<DragInteraction>()
            .collectLatest { interaction ->
                when (interaction) {
                    is DragInteraction.Start -> revealed = true
                    is DragInteraction.Stop, is DragInteraction.Cancel -> {
                        // let a fling finish, then keep showing the button for a moment
                        snapshotFlow { scrollState.isScrollInProgress }.first { !it }
                        delay(REVEAL_AFTER_SCROLL_MS)
                        revealed = false
                    }
                }
            }
    }
    return revealed
}

/**
 * Two stacked buttons to pick how autoscroll moves: at the slider's speed, or following the
 * chords. While chord following is still finding its place, its microphone icon pulses.
 */
@Composable
private fun AutoscrollModeToggle(
    mode: AutoscrollMode,
    followStatus: ChordFollowStatus?,
    onModeChange: (AutoscrollMode) -> Unit,
) {
    val searching = mode == AutoscrollMode.FollowChords && followStatus != ChordFollowStatus.Following
    val pulse = rememberInfiniteTransition(label = "listening")
    val micAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (searching) 0.35f else 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 700), RepeatMode.Reverse),
        label = "listening alpha"
    )
    val statusDescription = when {
        mode != AutoscrollMode.FollowChords -> null
        followStatus == ChordFollowStatus.Lost -> stringResource(R.string.chord_follow_status_lost)
        followStatus == ChordFollowStatus.Following -> stringResource(R.string.chord_follow_status_following)
        else -> stringResource(R.string.chord_follow_status_listening)
    }

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 3.dp,
    ) {
        Column(modifier = Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledIconToggleButton(
                checked = mode == AutoscrollMode.FollowChords,
                onCheckedChange = { onModeChange(AutoscrollMode.FollowChords) },
                modifier = Modifier.semantics { statusDescription?.let { stateDescription = it } }
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = stringResource(R.string.autoscroll_mode_follow_chords_description),
                    modifier = Modifier.alpha(micAlpha)
                )
            }
            FilledIconToggleButton(
                checked = mode == AutoscrollMode.Timed,
                onCheckedChange = { onModeChange(AutoscrollMode.Timed) }
            ) {
                Icon(imageVector = Icons.Default.Speed, contentDescription = stringResource(R.string.autoscroll_mode_timed_description))
            }
        }
    }
}

/**
 * The string resource that names this autoscroll mode in settings
 */
fun AutoscrollMode.labelResId(): Int = when (this) {
    AutoscrollMode.Timed -> R.string.autoscroll_mode_timed
    AutoscrollMode.FollowChords -> R.string.autoscroll_mode_follow_chords
}

@Composable @Preview
private fun AutoscrollFollowChordsPreview() {
    AppTheme {
        AutoscrollFloatingActionButton(
            sliderValue = 0.5f,
            paused = false,
            onValueChange = {},
            onButtonClick = {},
            onValueChangeFinished = {},
            mode = AutoscrollMode.FollowChords,
            canFollowChords = true,
            followStatus = ChordFollowStatus.Following,
        )
    }
}

@Composable @Preview
private fun AutoscrollFloatingActionButtonPreview() {
    AppTheme {
        AutoscrollFloatingActionButton(
            sliderValue = 0.5f,
            paused = false,
            onValueChange = {},
            onButtonClick = {},
            onValueChangeFinished = {}
        )
    }
}