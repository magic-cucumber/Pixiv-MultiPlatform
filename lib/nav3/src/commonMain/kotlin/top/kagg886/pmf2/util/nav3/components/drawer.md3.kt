package top.kagg886.pmf2.util.nav3.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.kagg886.pmf2.util.nav3.ui.OverlayScope
import kotlin.math.abs
import kotlin.math.roundToInt

public enum class DrawerSheetPopupDirection {
    LEFT,
    RIGHT,
}

@Stable
public interface DrawerSheetPageScaffoldScope {
    public fun close()
}

private class DrawerSheetPageScaffoldScopeImpl(
    private val onClose: () -> Unit,
) : DrawerSheetPageScaffoldScope {
    override fun close() = onClose()
}

private enum class DrawerPosition {
    Closed,
    Open,
}

private data class DrawerBackEventInfo(val overlayId: String) : NavigationEventInfo()

/**
 * A drawer-sheet overlay scaffold that lives in the current composition and coordinates
 * entrance, dragging, predictive back, scrim opacity, and [OverlayScope.onRemove] exit animations
 * from a single animation source.
 */
@Composable
public fun OverlayScope.DrawerSheetPageScaffold(
    modifier: Modifier = Modifier,
    direction: DrawerSheetPopupDirection = DrawerSheetPopupDirection.LEFT,
    dismissOnBack: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    scrimColor: Color = MaterialTheme.colorScheme.scrim.copy(alpha = DefaultDrawerScrimAlpha),
    content: @Composable DrawerSheetPageScaffoldScope.() -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val draggableState = remember { AnchoredDraggableState(DrawerPosition.Closed) }
    val draggableInteractionSource = remember { MutableInteractionSource() }
    val isDragging by draggableInteractionSource.collectIsDraggedAsState()
    val animationSpec = remember {
        tween<Float>(durationMillis = DrawerAnimationDurationMs, easing = FastOutSlowInEasing)
    }
    val flingBehavior = AnchoredDraggableDefaults.flingBehavior(
        state = draggableState,
        positionalThreshold = { distance -> distance * 0.5f },
        animationSpec = animationSpec,
    )

    var hasAnchors by remember { mutableStateOf(false) }
    var predictiveBackOffset by remember { mutableStateOf<Float?>(null) }
    var predictiveBackStartOffset by remember { mutableFloatStateOf(0f) }
    var predictiveBackInProgress by remember { mutableStateOf(false) }
    var predictiveBackAnimationJob by remember { mutableStateOf<Job?>(null) }

    // Detect drag-to-closed dismissal after release.
    LaunchedEffect(draggableState) {
        var hasBeenVisible = false
        snapshotFlow {
            Triple(
                isDragging || predictiveBackInProgress,
                draggableState.targetValue,
                draggableState.settledValue,
            )
        }.collect { (interacting, target, settled) ->
            if (settled != DrawerPosition.Closed) {
                hasBeenVisible = true
            }
            if (visible && !interacting && hasBeenVisible && target == DrawerPosition.Closed) {
                dismiss()
            }
        }
    }

    // Enter or restore when overlay becomes visible (including after temporary hide).
    LaunchedEffect(visible, hasAnchors) {
        if (visible && hasAnchors) {
            predictiveBackAnimationJob?.cancel()
            predictiveBackOffset = null
            predictiveBackInProgress = false
            if (draggableState.settledValue != DrawerPosition.Open ||
                draggableState.targetValue != DrawerPosition.Open
            ) {
                draggableState.animateTo(DrawerPosition.Open, animationSpec)
            }
        }
    }

    // Coordinate all exit paths through OverlayScope.onRemove.
    SideEffect {
        onRemove {
            predictiveBackAnimationJob?.cancel()
            val closedOffset = draggableState.anchors.positionOf(DrawerPosition.Closed)
            if (closedOffset.isNaN()) {
                predictiveBackOffset = null
                predictiveBackInProgress = false
                return@onRemove
            }

            val currentOffset = predictiveBackOffset ?: draggableState.offset
            if (currentOffset.isNaN() || abs(closedOffset - currentOffset) <= 1f) {
                draggableState.snapTo(DrawerPosition.Closed)
                predictiveBackOffset = null
                predictiveBackInProgress = false
                return@onRemove
            }

            val fullDistance = abs(closedOffset).coerceAtLeast(1f)
            val remainingFraction = (abs(closedOffset - currentOffset) / fullDistance).coerceIn(0f, 1f)
            val durationMs = (DrawerAnimationDurationMs * remainingFraction).roundToInt().coerceAtLeast(1)

            if (predictiveBackOffset != null) {
                animate(
                    initialValue = currentOffset,
                    targetValue = closedOffset,
                    animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
                ) { value, _ ->
                    predictiveBackOffset = value
                }
                draggableState.snapTo(DrawerPosition.Closed)
                predictiveBackOffset = null
                predictiveBackInProgress = false
            } else {
                draggableState.animateTo(
                    targetValue = DrawerPosition.Closed,
                    animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
                )
            }
        }
    }

    // Predictive back handling via androidx.navigationevent.compose.NavigationBackHandler.
    val backEventState = rememberNavigationEventState(DrawerBackEventInfo(overlayId))
    val transitionState = backEventState.transitionState
    if (transitionState is NavigationEventTransitionState.InProgress) {
        if (!predictiveBackInProgress) {
            predictiveBackAnimationJob?.cancel()
            val startOffset = predictiveBackOffset ?: draggableState.offset.takeUnless(Float::isNaN) ?: 0f
            predictiveBackStartOffset = startOffset
            predictiveBackInProgress = true
            predictiveBackOffset = startOffset
        }
        val closedOffset = draggableState.anchors.positionOf(DrawerPosition.Closed)
        if (!closedOffset.isNaN()) {
            val p = transitionState.latestEvent.progress.coerceIn(0f, 1f)
            predictiveBackOffset = predictiveBackStartOffset + (closedOffset - predictiveBackStartOffset) * p
        }
    }

    NavigationBackHandler(
        state = backEventState,
        isBackEnabled = visible && dismissOnBack,
        onBackCancelled = {
            if (!predictiveBackInProgress) return@NavigationBackHandler
            predictiveBackAnimationJob?.cancel()
            predictiveBackAnimationJob = scope.launch {
                val closedOffset = draggableState.anchors.positionOf(DrawerPosition.Closed)
                val startOffset = predictiveBackOffset ?: draggableState.offset.takeUnless(Float::isNaN) ?: 0f
                val endOffset = predictiveBackStartOffset
                val fullDistance = if (!closedOffset.isNaN()) abs(closedOffset - predictiveBackStartOffset) else 0f
                val remainingFraction = if (fullDistance > 0f) {
                    (abs(endOffset - startOffset) / fullDistance).coerceIn(0f, 1f)
                } else {
                    1f
                }
                animate(
                    initialValue = startOffset,
                    targetValue = endOffset,
                    animationSpec = tween(
                        durationMillis = (DrawerAnimationDurationMs * remainingFraction).roundToInt().coerceAtLeast(1),
                        easing = FastOutSlowInEasing,
                    ),
                ) { value, _ ->
                    predictiveBackOffset = value
                }
                predictiveBackOffset = null
                predictiveBackInProgress = false
            }
        },
        onBackCompleted = {
            predictiveBackInProgress = false
            dismiss()
        },
    )

    val sheetShape = remember(direction) {
        when (direction) {
            DrawerSheetPopupDirection.LEFT -> RoundedCornerShape(
                topEnd = DrawerCornerRadius,
                bottomEnd = DrawerCornerRadius,
            )

            DrawerSheetPopupDirection.RIGHT -> RoundedCornerShape(
                topStart = DrawerCornerRadius,
                bottomStart = DrawerCornerRadius,
            )
        }
    }
    val sheetAlignment = if (direction == DrawerSheetPopupDirection.LEFT) {
        Alignment.CenterStart
    } else {
        Alignment.CenterEnd
    }
    val sheetInsetSide = if (direction == DrawerSheetPopupDirection.LEFT) {
        WindowInsetsSides.Start
    } else {
        WindowInsetsSides.End
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .anchoredDraggable(
                state = draggableState,
                enabled = visible && !predictiveBackInProgress,
                orientation = Orientation.Horizontal,
                interactionSource = draggableInteractionSource,
                flingBehavior = flingBehavior,
            ),
        contentAlignment = sheetAlignment,
    ) {
        val closedAnchor = draggableState.anchors.positionOf(DrawerPosition.Closed)
        val currentOffset = (predictiveBackOffset ?: draggableState.offset)
            .takeUnless(Float::isNaN)
            ?: closedAnchor
        val scrimFraction = if (!closedAnchor.isNaN() && abs(closedAnchor) >= 1f && !currentOffset.isNaN()) {
            (1f - abs(currentOffset / closedAnchor)).coerceIn(0f, 1f)
        } else {
            0f
        }

        // Scrim layer derived directly from drawer progress.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor.copy(alpha = scrimColor.alpha * scrimFraction))
                .clickable(
                    enabled = visible && dismissOnClickOutside,
                    interactionSource = null,
                    indication = null,
                    onClick = { dismiss() },
                ),
        )

        val drawerScope = remember { DrawerSheetPageScaffoldScopeImpl(onClose = { dismiss() }) }

        Surface(
            modifier = modifier
                .widthIn(min = MinimumDrawerWidth, max = MaximumDrawerWidth)
                .fillMaxHeight()
                .offset {
                    IntOffset(
                        x = (predictiveBackOffset ?: draggableState.offset)
                            .takeUnless(Float::isNaN)
                            ?.roundToInt()
                            ?: if (direction == DrawerSheetPopupDirection.LEFT) {
                                -constraints.maxWidth
                            } else {
                                constraints.maxWidth
                            },
                        y = 0,
                    )
                }
                .onSizeChanged { sheetSize ->
                    val closedOffset = if (direction == DrawerSheetPopupDirection.LEFT) {
                        -sheetSize.width.toFloat()
                    } else {
                        sheetSize.width.toFloat()
                    }
                    draggableState.updateAnchors(
                        DraggableAnchors {
                            DrawerPosition.Closed at closedOffset
                            DrawerPosition.Open at 0f
                        },
                        draggableState.targetValue,
                    )
                    if (!hasAnchors) {
                        hasAnchors = true
                    }
                }
                .imePadding()
                .pointerInput(Unit) { detectTapGestures {} }
                .semantics { paneTitle = DrawerPaneDescription },
            shape = sheetShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = ModalDrawerElevation,
        ) {
            Column(
                Modifier
                    .fillMaxHeight()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Vertical + sheetInsetSide,
                        ),
                    ),
            ) {
                drawerScope.content()
            }
        }
    }
}

private const val DrawerAnimationDurationMs = 320
private const val DefaultDrawerScrimAlpha = 0.32f
private const val DrawerPaneDescription = "Navigation Drawer"

private val MinimumDrawerWidth = 240.dp
private val MaximumDrawerWidth = 360.dp
private val DrawerCornerRadius = 16.dp
private val ModalDrawerElevation = 0.dp
