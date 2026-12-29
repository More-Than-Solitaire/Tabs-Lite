package com.gbros.tabslite.ui.tab

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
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

/** Longest gap between frames, in ms, that autoscroll scrolls for; a longer one counts as this long, so the tab doesn't jump. */
private const val MAX_AUTOSCROLL_FRAME_MS = 100f

/**
 * Turns the time between frames into whole pixels to scroll, so autoscroll's speed doesn't depend on the frame rate;
 * [pxPerReferencePx] is the screen's pixels per [AUTOSCROLL_REFERENCE_PX_PER_DP]th of a dp, so it doesn't depend on density either.
 */
class AutoscrollPacer(private val pxPerReferencePx: Float = 1f) {
    /** Time of the last frame measured, or null before the first one (or after [reset]). */
    private var lastFrameNanos: Long? = null
    /** Fraction of a pixel not yet scrolled, carried over to the next frame. */
    private var leftoverPx = 0f

    /** Whole pixels to scroll for the frame at [frameTimeNanos] at [delayMs] per reference pixel; 0 for the first frame. */
    fun pixelsFor(frameTimeNanos: Long, delayMs: Float): Int {
        val last = lastFrameNanos
        lastFrameNanos = frameTimeNanos
        if (last == null) return 0
        val elapsedMs = ((frameTimeNanos - last) / 1_000_000f).coerceIn(0f, MAX_AUTOSCROLL_FRAME_MS)
        val px = leftoverPx + elapsedMs / delayMs * pxPerReferencePx
        val wholePx = px.toInt()
        leftoverPx = px - wholePx
        return wholePx
    }

    /** Forgets the last frame (and any leftover fraction), so the time autoscroll was held isn't scrolled. */
    fun reset() {
        lastFrameNanos = null
        leftoverPx = 0f
    }
}

/**
 * Autoscroll's play/pause button; while running, a vertical speed slider (0 to 1, up is faster) in timed mode and a [mode]
 * toggle if [canFollowChords]. Unless [revealed] or in use, only the pause button is left, at [runningOpacity] (at 0, not even that).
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
    revealed: Boolean = true,
    /** Whether its end is the screen's, where it keeps clear of the navigation bar and cutouts, rather than a panel's */
    atScreenEnd: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val buttonIsTouched by interactionSource.collectIsPressedAsState()
    var sliderIsTouched by remember { mutableStateOf(false) }
    val layoutDirection = LocalLayoutDirection.current

    // a keyboard has no other way to bring the controls back; a touch can leave the focus behind, so only count it for keys
    var hasFocus by remember { mutableStateOf(false) }
    val focusedByKeys = hasFocus && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val showAll = revealed || sliderIsTouched || focusedByKeys

    val targetOpacity = if (paused || showAll || buttonIsTouched) 1f else runningOpacity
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
                .onFocusChanged { hasFocus = it.hasFocus }
                .alpha(opacity)
                .align(alignment)
                .padding(
                    // in landscape the navigation bar can be on either side; leave room between it and the button
                    start = max(
                        WindowInsets.navigationBars.asPaddingValues().calculateStartPadding(layoutDirection) + 16.dp,
                        WindowInsets.safeContent.asPaddingValues().calculateStartPadding(layoutDirection)
                    ),
                    end = if (!atScreenEnd) 16.dp else max(
                        WindowInsets.navigationBars.asPaddingValues().calculateEndPadding(layoutDirection) + 16.dp,
                        WindowInsets.safeContent.asPaddingValues().calculateEndPadding(layoutDirection)
                    ),
                    top = max(16.dp, WindowInsets.safeContent.asPaddingValues().calculateTopPadding()),
                    bottom = max(WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + 16.dp,
                        WindowInsets.safeContent.asPaddingValues().calculateBottomPadding())
                )

        ) {
            AnimatedVisibility(
                visible = !paused && showAll && mode == AutoscrollMode.Timed,
                // shorter where there's little height (a phone in landscape), rather than
                // leaving none for the button under it
                modifier = Modifier.weight(1f, fill = false),
                enter = fadeIn(tween(FADE_IN_MS)),
                exit = fadeOut(tween(FADE_OUT_MS)),
            ) {
                // Laid out left to right whatever the language, or right to left the rotation would put fast at the bottom
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    val speedDescription = stringResource(R.string.autoscroll_speed)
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
                            .width(if (LocalConfiguration.current.smallestScreenWidthDp >= TabPageLayout.LARGE_SCREEN_MIN_WIDTH_DP) TABLET_SLIDER_LENGTH else SLIDER_LENGTH)
                            .height(54.dp)
                            .semantics { contentDescription = speedDescription }
                    )
                }
            }

            AnimatedVisibility(
                visible = !paused && showAll && canFollowChords,
                enter = fadeIn(tween(FADE_IN_MS)),
                exit = fadeOut(tween(FADE_OUT_MS)),
            ) {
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

/** How long the controls stay after autoscroll starts, or after the tab or they are touched, in ms (as on the website). */
private const val CONTROLS_SHOWN_MS = 3_000L
/** How long the controls take to fade in, in ms. */
private const val FADE_IN_MS = 150
/** How long the controls take to fade out, in ms. */
private const val FADE_OUT_MS = 400

/** Length of the autoscroll speed slider on a phone. */
private val SLIDER_LENGTH = 200.dp

/** Length of the autoscroll speed slider on a tablet, for finer control of the speed. */
private val TABLET_SLIDER_LENGTH = 320.dp

/** Whether autoscroll's controls are all shown, rather than only its pause button, and what shows them for a moment. */
class AutoscrollControlsReveal {
    /** Whether they're all shown */
    var revealed by mutableStateOf(true)
        internal set

    /** Goes up each time [reveal] is called, which starts the wait to hide them again */
    internal var uses by mutableIntStateOf(0)
        private set

    /** Shows the controls, or keeps them there for longer */
    fun reveal() {
        uses++
    }
}

/** Autoscroll's controls, which hide a moment after it starts [running] and after each [AutoscrollControlsReveal.reveal]; they stay for TalkBack. */
@Composable
fun rememberAutoscrollControlsReveal(running: Boolean): AutoscrollControlsReveal {
    val reveal = remember { AutoscrollControlsReveal() }
    val context = LocalContext.current
    // Android's "Time to take action" setting can ask for longer
    val shownMs = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(CONTROLS_SHOWN_MS, containsIcons = true, containsControls = true)
        ?: CONTROLS_SHOWN_MS
    LaunchedEffect(running, shownMs) {
        reveal.revealed = true
        if (!running) return@LaunchedEffect
        // read here rather than while composing, so dragging the tab doesn't recompose the screen on every move
        snapshotFlow { reveal.uses }.collectLatest {
            reveal.revealed = true
            delay(shownMs)
            // TalkBack takes the touches that would bring them back
            val touchExploration = context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
            if (!touchExploration) reveal.revealed = false
        }
    }
    return reveal
}

/** Calls [AutoscrollControlsReveal.reveal] for every touch, drag or mouse wheel turn on this, which still gets them; autoscroll's own scrolling doesn't count. */
fun Modifier.revealsAutoscrollControls(reveal: AutoscrollControlsReveal): Modifier = pointerInput(reveal) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Scroll || event.changes.any { it.pressed || it.previousPressed }) reveal.reveal()
        }
    }
}

/** Two stacked buttons to pick timed or chord-following autoscroll; the mic pulses while following hasn't found its place. */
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
        Column(
            modifier = Modifier.padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // the mic button's description already says it's a beta
            Text(
                text = stringResource(R.string.beta_badge),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics {}
            )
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

/** Preview of the button following chords. */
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

/** Preview of the button scrolling at the slider's speed. */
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