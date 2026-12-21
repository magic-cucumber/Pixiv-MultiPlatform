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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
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
import kotlin.math.max
import kotlin.math.roundToInt

public enum class SheetPosition {
    Hidden,
    PartiallyExpanded,
    Expanded,
}

@Stable
public interface BottomSheetPageScaffoldScope {
    /** Makes this layout match the part of the sheet that is currently visible. */
    public fun Modifier.matchContent(): Modifier

    /** Steps down one position (Expanded -> PartiallyExpanded -> Hidden), dismissing the overlay when reaching Hidden. */
    public fun close()

    /** Immediately requests overlay dismissal regardless of current sheet position. */
    public fun dismiss()
}

private class BottomSheetPageScaffoldScopeImpl(
    private val minimumContentHeight: Int,
    private val visibleContentHeight: () -> Int,
    private val onClose: () -> Unit,
    private val onDismiss: () -> Unit,
) : BottomSheetPageScaffoldScope {
    override fun Modifier.matchContent(): Modifier = layout { measurable, constraints ->
        val height = visibleContentHeight()
            .coerceAtLeast(minimumContentHeight)
            .coerceIn(
                minimumValue = constraints.minHeight,
                maximumValue = constraints.maxHeight,
            )
        val placeable = measurable.measure(
            constraints.copy(minHeight = height, maxHeight = height),
        )
        layout(placeable.width, height) {
            placeable.placeRelative(0, 0)
        }
    }

    override fun close() = onClose()

    override fun dismiss() = onDismiss()
}

private data class BottomSheetBackEventInfo(val overlayId: String) : NavigationEventInfo()

/**
 * A bottom-sheet overlay scaffold that lives in the current composition and coordinates
 * entrance, dragging, predictive back, scrim opacity, and [OverlayScope.onRemove] exit animations
 * from a single animation source.
 *
 * @param initialPopupType the position the sheet animates to when first shown.
 * Must not be [SheetPosition.Hidden]; if [SheetPosition.PartiallyExpanded] has no anchor
 * (sheet not taller than half the screen), it falls back to [SheetPosition.Expanded].
 * @param popupTypeChangeRequest decides which positions the user may settle at.
 * It must at least allow [SheetPosition.Expanded].
 */
@Composable
public fun OverlayScope.BottomSheetPageScaffold(
    modifier: Modifier = Modifier,
    maxExpandedHeight: Dp = Dp.Unspecified,
    initialPopupType: SheetPosition = SheetPosition.PartiallyExpanded,
    dismissOnBack: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    scrimColor: Color = MaterialTheme.colorScheme.scrim.copy(alpha = DefaultSheetScrimAlpha),
    popupTypeChangeRequest: (SheetPosition) -> Boolean = { true },
    content: @Composable BottomSheetPageScaffoldScope.() -> Unit = {},
) {
    require(maxExpandedHeight == Dp.Unspecified || maxExpandedHeight > 0.dp) {
        "maxExpandedHeight must be positive or Dp.Unspecified."
    }
    require(initialPopupType != SheetPosition.Hidden) {
        "initialPopupType must not be SheetPosition.Hidden."
    }
    require(popupTypeChangeRequest(SheetPosition.Expanded)) {
        "popupTypeChangeRequest must allow SheetPosition.Expanded."
    }

    val scope = rememberCoroutineScope()
    val animationSpec = remember {
        tween<Float>(durationMillis = SheetAnimationDurationMs, easing = FastOutSlowInEasing)
    }
    val sheetShape = remember {
        RoundedCornerShape(topStart = SheetCornerRadius, topEnd = SheetCornerRadius)
    }

    val allowProgrammaticTransition = remember { mutableStateOf(false) }
    val popupTypeChangeRequestState = rememberUpdatedState(popupTypeChangeRequest)

    var hasAnchors by remember { mutableStateOf(false) }
    var lastVisiblePosition by remember { mutableStateOf<SheetPosition?>(null) }
    var fullHeightPxState by remember { mutableFloatStateOf(0f) }

    var predictiveBackOffset by remember { mutableStateOf<Float?>(null) }
    var predictiveBackStartOffset by remember { mutableFloatStateOf(0f) }
    var predictiveBackTarget by remember { mutableStateOf<SheetPosition?>(null) }
    var predictiveBackInProgress by remember { mutableStateOf(false) }
    var predictiveBackAnimationJob by remember { mutableStateOf<Job?>(null) }

    lateinit var draggableState: AnchoredDraggableState<SheetPosition>

    @Suppress("DEPRECATION")
    val state = remember {
        AnchoredDraggableState(
            initialValue = SheetPosition.Hidden,
            confirmValueChange = { target ->
                if (allowProgrammaticTransition.value) {
                    true
                } else {
                    val current = draggableState.settledValue
                    val isClosing = when (current) {
                        SheetPosition.Expanded ->
                            target == SheetPosition.PartiallyExpanded || target == SheetPosition.Hidden

                        SheetPosition.PartiallyExpanded -> target == SheetPosition.Hidden
                        SheetPosition.Hidden -> false
                    }
                    if (isClosing) popupTypeChangeRequestState.value(target) else true
                }
            },
        )
    }
    draggableState = state

    val draggableInteractionSource = remember { MutableInteractionSource() }
    val isDragging by draggableInteractionSource.collectIsDraggedAsState()
    val flingBehavior = AnchoredDraggableDefaults.flingBehavior(
        state = draggableState,
        positionalThreshold = { distance -> distance * 0.5f },
        animationSpec = animationSpec,
    )

    suspend fun animateSheetTo(target: SheetPosition, durationMs: Int = SheetAnimationDurationMs) {
        if (!draggableState.anchors.hasPositionFor(target)) return
        allowProgrammaticTransition.value = true
        try {
            draggableState.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = durationMs.coerceAtLeast(1),
                    easing = FastOutSlowInEasing,
                ),
            )
        } finally {
            allowProgrammaticTransition.value = false
        }
    }

    suspend fun snapSheetTo(target: SheetPosition) {
        if (!draggableState.anchors.hasPositionFor(target)) return
        allowProgrammaticTransition.value = true
        try {
            draggableState.snapTo(target)
        } finally {
            allowProgrammaticTransition.value = false
        }
    }

    fun closeTarget(): SheetPosition? {
        val current = when {
            draggableState.settledValue != SheetPosition.Hidden -> draggableState.settledValue
            draggableState.targetValue != SheetPosition.Hidden -> draggableState.targetValue
            else -> return null
        }
        val target = when (current) {
            SheetPosition.Expanded -> when {
                draggableState.anchors.hasPositionFor(SheetPosition.PartiallyExpanded) &&
                    popupTypeChangeRequestState.value(SheetPosition.PartiallyExpanded) ->
                    SheetPosition.PartiallyExpanded

                draggableState.anchors.hasPositionFor(SheetPosition.Hidden) &&
                    popupTypeChangeRequestState.value(SheetPosition.Hidden) ->
                    SheetPosition.Hidden

                else -> null
            }

            SheetPosition.PartiallyExpanded ->
                if (draggableState.anchors.hasPositionFor(SheetPosition.Hidden) &&
                    popupTypeChangeRequestState.value(SheetPosition.Hidden)
                ) {
                    SheetPosition.Hidden
                } else {
                    null
                }

            SheetPosition.Hidden -> null
        }
        return target
    }

    fun onStepClose() {
        if (!visible || predictiveBackInProgress) return
        val target = closeTarget() ?: return
        if (target == SheetPosition.Hidden) {
            dismiss()
        } else {
            scope.launch {
                animateSheetTo(target)
            }
        }
    }

    fun resolveRestoreTarget(): SheetPosition {
        val preferred = lastVisiblePosition ?: initialPopupType
        return when (preferred) {
            SheetPosition.PartiallyExpanded ->
                if (draggableState.anchors.hasPositionFor(SheetPosition.PartiallyExpanded)) {
                    SheetPosition.PartiallyExpanded
                } else {
                    SheetPosition.Expanded
                }

            SheetPosition.Expanded -> SheetPosition.Expanded
            SheetPosition.Hidden -> SheetPosition.Expanded
        }
    }

    // Track last non-hidden settled position and detect drag-to-hidden dismissal.
    LaunchedEffect(draggableState) {
        var hasBeenVisible = false
        snapshotFlow {
            Triple(
                isDragging || predictiveBackInProgress,
                draggableState.targetValue,
                draggableState.settledValue,
            )
        }.collect { (interacting, target, settled) ->
            if (settled != SheetPosition.Hidden) {
                hasBeenVisible = true
                lastVisiblePosition = settled
            }
            if (visible && !interacting && hasBeenVisible && target == SheetPosition.Hidden) {
                dismiss()
            }
        }
    }

    // Enter or restore when overlay becomes visible (including after temporary hide).
    LaunchedEffect(visible, hasAnchors) {
        if (visible && hasAnchors) {
            predictiveBackAnimationJob?.cancel()
            predictiveBackOffset = null
            predictiveBackTarget = null
            predictiveBackInProgress = false
            val target = resolveRestoreTarget()
            if (draggableState.settledValue != target || draggableState.targetValue != target) {
                animateSheetTo(target)
            }
        }
    }

    // Coordinate all exit paths (dismiss(), external close, back key, owner pop/tab switch).
    SideEffect {
        onRemove {
            predictiveBackAnimationJob?.cancel()
            val hiddenOffset = draggableState.anchors.positionOf(SheetPosition.Hidden)
            if (hiddenOffset.isNaN()) {
                predictiveBackOffset = null
                predictiveBackTarget = null
                predictiveBackInProgress = false
                return@onRemove
            }

            val currentOffset = predictiveBackOffset ?: draggableState.offset
            if (currentOffset.isNaN() || abs(hiddenOffset - currentOffset) <= 1f) {
                snapSheetTo(SheetPosition.Hidden)
                predictiveBackOffset = null
                predictiveBackTarget = null
                predictiveBackInProgress = false
                return@onRemove
            }

            val referenceOffset = when {
                draggableState.anchors.hasPositionFor(SheetPosition.PartiallyExpanded) ->
                    draggableState.anchors.positionOf(SheetPosition.PartiallyExpanded)

                draggableState.anchors.hasPositionFor(SheetPosition.Expanded) ->
                    draggableState.anchors.positionOf(SheetPosition.Expanded)

                else -> 0f
            }
            val fullDistance = abs(hiddenOffset - referenceOffset).coerceAtLeast(1f)
            val remainingFraction = (abs(hiddenOffset - currentOffset) / fullDistance).coerceIn(0f, 1f)
            val durationMs = (SheetAnimationDurationMs * remainingFraction).roundToInt().coerceAtLeast(1)

            if (predictiveBackOffset != null) {
                animate(
                    initialValue = currentOffset,
                    targetValue = hiddenOffset,
                    animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
                ) { value, _ ->
                    predictiveBackOffset = value
                }
                snapSheetTo(SheetPosition.Hidden)
                predictiveBackOffset = null
                predictiveBackTarget = null
                predictiveBackInProgress = false
            } else {
                animateSheetTo(SheetPosition.Hidden, durationMs = durationMs)
            }
        }
    }

    // Predictive back handling via androidx.navigationevent.compose.NavigationBackHandler.
    val backEventState = rememberNavigationEventState(BottomSheetBackEventInfo(overlayId))
    val transitionState = backEventState.transitionState
    if (transitionState is NavigationEventTransitionState.InProgress) {
        if (!predictiveBackInProgress) {
            predictiveBackAnimationJob?.cancel()
            val startOffset = predictiveBackOffset ?: draggableState.offset.takeUnless(Float::isNaN) ?: fullHeightPxState
            predictiveBackStartOffset = startOffset
            predictiveBackTarget = closeTarget()
            predictiveBackInProgress = true
            predictiveBackOffset = startOffset
        }
        val target = predictiveBackTarget
        if (target != null) {
            val targetOffset = draggableState.anchors.positionOf(target)
            if (!targetOffset.isNaN()) {
                val p = transitionState.latestEvent.progress.coerceIn(0f, 1f)
                predictiveBackOffset = predictiveBackStartOffset + (targetOffset - predictiveBackStartOffset) * p
            }
        }
    }

    fun finishPredictiveBack(commit: Boolean) {
        val target = predictiveBackTarget
        if (!predictiveBackInProgress || target == null) {
            predictiveBackOffset = null
            predictiveBackTarget = null
            predictiveBackInProgress = false
            if (commit) onStepClose()
            return
        }

        if (commit && target == SheetPosition.Hidden) {
            // Hand off remaining closing animation to onRemove via dismiss().
            predictiveBackInProgress = false
            predictiveBackTarget = null
            dismiss()
            return
        }

        predictiveBackAnimationJob?.cancel()
        predictiveBackAnimationJob = scope.launch {
            val startOffset = predictiveBackOffset ?: draggableState.offset.takeUnless(Float::isNaN) ?: fullHeightPxState
            val endOffset = if (commit) {
                draggableState.anchors.positionOf(target)
            } else {
                predictiveBackStartOffset
            }
            if (!endOffset.isNaN()) {
                val fullDistance = abs(draggableState.anchors.positionOf(target) - predictiveBackStartOffset)
                val remainingFraction = if (fullDistance > 0f) {
                    (abs(endOffset - startOffset) / fullDistance).coerceIn(0f, 1f)
                } else {
                    1f
                }
                animate(
                    initialValue = startOffset,
                    targetValue = endOffset,
                    animationSpec = tween(
                        durationMillis = (SheetAnimationDurationMs * remainingFraction).roundToInt().coerceAtLeast(1),
                        easing = FastOutSlowInEasing,
                    ),
                ) { value, _ ->
                    predictiveBackOffset = value
                }
                if (commit) {
                    snapSheetTo(target)
                }
            }
            predictiveBackOffset = null
            predictiveBackTarget = null
            predictiveBackInProgress = false
        }
    }

    NavigationBackHandler(
        state = backEventState,
        isBackEnabled = visible && dismissOnBack && closeTarget() != null,
        onBackCancelled = { finishPredictiveBack(commit = false) },
        onBackCompleted = { finishPredictiveBack(commit = true) },
    )

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val fullHeightPx = constraints.maxHeight.toFloat()
        fullHeightPxState = fullHeightPx

        val currentOffset = (predictiveBackOffset ?: draggableState.offset)
            .takeUnless(Float::isNaN)
            ?: fullHeightPx
        val scrimReferenceOffset = when {
            draggableState.anchors.hasPositionFor(SheetPosition.PartiallyExpanded) ->
                draggableState.anchors.positionOf(SheetPosition.PartiallyExpanded)

            draggableState.anchors.hasPositionFor(SheetPosition.Expanded) ->
                draggableState.anchors.positionOf(SheetPosition.Expanded)

            else -> Float.NaN
        }
        val scrimFraction = if (!scrimReferenceOffset.isNaN() && fullHeightPx > scrimReferenceOffset) {
            ((fullHeightPx - currentOffset) / (fullHeightPx - scrimReferenceOffset)).coerceIn(0f, 1f)
        } else {
            0f
        }

        // Scrim layer derived directly from sheet progress.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor.copy(alpha = scrimColor.alpha * scrimFraction))
                .clickable(
                    enabled = visible && dismissOnClickOutside,
                    interactionSource = null,
                    indication = null,
                    onClick = { onStepClose() },
                ),
        )

        val density = LocalDensity.current
        val sheetMaxHeight = if (maxExpandedHeight != Dp.Unspecified) {
            minOf(maxHeight, maxExpandedHeight)
        } else {
            maxHeight
        }
        val sheetMaxHeightPx = with(density) { sheetMaxHeight.toPx() }
        val dragHandleHeightPx = with(density) { DragHandleContainerHeight.toPx() }
        val bottomInsetPx = WindowInsets.safeDrawing.getBottom(density).toFloat()
        val initialContentHeight = (
            minOf(fullHeightPx / 2f, sheetMaxHeightPx) -
                dragHandleHeightPx -
                bottomInsetPx
            ).roundToInt().coerceAtLeast(0)

        val sheetScope = remember(
            draggableState,
            fullHeightPx,
            dragHandleHeightPx,
            bottomInsetPx,
            initialContentHeight,
        ) {
            BottomSheetPageScaffoldScopeImpl(
                minimumContentHeight = initialContentHeight,
                visibleContentHeight = {
                    val sheetOffset = predictiveBackOffset ?: draggableState.offset
                        .takeUnless(Float::isNaN)
                        ?: fullHeightPx
                    (fullHeightPx - sheetOffset - dragHandleHeightPx - bottomInsetPx)
                        .roundToInt()
                        .coerceAtLeast(0)
                },
                onClose = { onStepClose() },
                onDismiss = { dismiss() },
            )
        }

        Surface(
            modifier = modifier
                .widthIn(max = SheetMaxWidth)
                .fillMaxWidth()
                .height(sheetMaxHeight)
                .offset {
                    IntOffset(
                        x = 0,
                        y = (predictiveBackOffset ?: draggableState.offset)
                            .takeUnless(Float::isNaN)
                            ?.roundToInt()
                            ?: constraints.maxHeight,
                    )
                }
                .onSizeChanged { sheetSize ->
                    val expandedOffset = max(0f, fullHeightPx - sheetSize.height)
                    val hasPartialAnchor = sheetSize.height > fullHeightPx / 2f
                    val anchors = DraggableAnchors {
                        SheetPosition.Hidden at fullHeightPx
                        if (hasPartialAnchor && popupTypeChangeRequestState.value(SheetPosition.PartiallyExpanded)) {
                            SheetPosition.PartiallyExpanded at fullHeightPx / 2f
                        }
                        SheetPosition.Expanded at expandedOffset
                    }
                    val target = when {
                        anchors.hasPositionFor(draggableState.targetValue) -> draggableState.targetValue
                        anchors.hasPositionFor(SheetPosition.Expanded) -> SheetPosition.Expanded
                        anchors.hasPositionFor(SheetPosition.PartiallyExpanded) -> SheetPosition.PartiallyExpanded
                        else -> SheetPosition.Hidden
                    }
                    draggableState.updateAnchors(anchors, target)
                    if (!hasAnchors) {
                        hasAnchors = true
                    }
                }
                .imePadding()
                .pointerInput(Unit) { detectTapGestures {} },
            shape = sheetShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 1.dp,
            shadowElevation = 6.dp,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .anchoredDraggable(
                            state = draggableState,
                            enabled = visible && !predictiveBackInProgress,
                            orientation = Orientation.Vertical,
                            interactionSource = draggableInteractionSource,
                            flingBehavior = flingBehavior,
                        )
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = { onStepClose() },
                        )
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .width(32.dp)
                            .height(4.dp)
                            .background(
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(2.dp),
                            ),
                    )
                }
                sheetScope.content()
            }
        }
    }
}

private const val SheetAnimationDurationMs = 320
private const val DefaultSheetScrimAlpha = 0.32f
private val SheetMaxWidth = 640.dp
private val DragHandleContainerHeight = 24.dp
private val SheetCornerRadius = 28.dp
