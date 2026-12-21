package top.kagg886.pmf2.util.nav3.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeGesturesPadding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import top.kagg886.pmf2.util.nav3.ui.OverlayScope
import kotlin.math.roundToInt

private data class DialogBackEventInfo(val overlayId: String) : NavigationEventInfo()

/**
 * Full-screen overlay container for dialog routes.
 *
 * Drives the scrim alpha, dialog entrance/exit animation, outside click dismissal,
 * predictive back progress, and [OverlayScope.onRemove] coordination from a single animation source.
 */
@Composable
public fun OverlayScope.DialogOverlayContainer(
    modifier: Modifier = Modifier,
    dismissOnBack: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    scrimColor: Color = MaterialTheme.colorScheme.scrim.copy(alpha = DefaultScrimAlpha),
    content: @Composable OverlayScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val visibilityProgress = remember { Animatable(0f) }
    var backProgress by remember { mutableFloatStateOf(0f) }

    val backEventState = rememberNavigationEventState(DialogBackEventInfo(overlayId))
    val transitionState = backEventState.transitionState
    if (transitionState is NavigationEventTransitionState.InProgress) {
        backProgress = transitionState.latestEvent.progress.coerceIn(0f, 1f)
    }

    val effectiveProgress = (visibilityProgress.value * (1f - backProgress)).coerceIn(0f, 1f)

    LaunchedEffect(visible) {
        if (visible) {
            backProgress = 0f
            val remaining = (1f - visibilityProgress.value).coerceIn(0f, 1f)
            if (remaining > 0.001f) {
                visibilityProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = (DialogAnimationDurationMs * remaining).roundToInt().coerceAtLeast(1),
                        easing = FastOutSlowInEasing,
                    ),
                )
            } else {
                visibilityProgress.snapTo(1f)
            }
        }
    }

    SideEffect {
        onRemove {
            val start = (visibilityProgress.value * (1f - backProgress)).coerceIn(0f, 1f)
            if (backProgress > 0f) {
                visibilityProgress.snapTo(start)
                backProgress = 0f
            }
            if (start > 0.001f) {
                visibilityProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = (DialogAnimationDurationMs * start).roundToInt().coerceAtLeast(1),
                        easing = FastOutSlowInEasing,
                    ),
                )
            } else {
                visibilityProgress.snapTo(0f)
            }
        }
    }

    NavigationBackHandler(
        state = backEventState,
        isBackEnabled = visible && dismissOnBack,
        onBackCancelled = {
            val start = (visibilityProgress.value * (1f - backProgress)).coerceIn(0f, 1f)
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                visibilityProgress.snapTo(start)
                backProgress = 0f
                if (visible) {
                    val remaining = (1f - start).coerceIn(0f, 1f)
                    visibilityProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = (DialogAnimationDurationMs * remaining).roundToInt().coerceAtLeast(1),
                            easing = FastOutSlowInEasing,
                        ),
                    )
                }
            }
        },
        onBackCompleted = {
            val start = (visibilityProgress.value * (1f - backProgress)).coerceIn(0f, 1f)
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                visibilityProgress.snapTo(start)
                backProgress = 0f
            }
            dismiss()
        },
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor.copy(alpha = scrimColor.alpha * effectiveProgress))
                .clickable(
                    enabled = visible && dismissOnClickOutside,
                    interactionSource = null,
                    indication = null,
                    onClick = { dismiss() },
                ),
        )
        Box(
            modifier = Modifier.graphicsLayer {
                alpha = effectiveProgress
                val scale = DialogMinScale + (1f - DialogMinScale) * effectiveProgress
                scaleX = scale
                scaleY = scale
            },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/**
 * Material 3 dialog scaffold suitable for rendering inside a nav3 dialog overlay.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun DialogPageScaffold(
    modifier: Modifier = Modifier,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
) {
    val windowWidthDp = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp()
    }
    val maxWidth = if (windowWidthDp > 0.dp) {
        min(DialogMaxWidth, windowWidthDp * 0.9f)
    } else {
        DialogMaxWidth
    }

    Box(
        modifier = modifier
            .sizeIn(minWidth = DialogMinWidth, maxWidth = maxWidth)
            .safeGesturesPadding()
            .imePadding()
            .semantics { paneTitle = DialogPaneDescription }
            .pointerInput(Unit) { detectTapGestures {} },
        propagateMinConstraints = true,
    ) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(Modifier.padding(DialogPadding)) {
                icon?.let {
                    CompositionLocalProvider(
                        LocalContentColor provides AlertDialogDefaults.iconContentColor,
                    ) {
                        Box(
                            Modifier
                                .padding(IconPadding)
                                .align(Alignment.CenterHorizontally),
                        ) {
                            icon()
                        }
                    }
                }
                title?.let {
                    CompositionLocalProvider(
                        LocalContentColor provides AlertDialogDefaults.titleContentColor,
                        LocalTextStyle provides MaterialTheme.typography.headlineSmall,
                    ) {
                        Box(
                            Modifier
                                .padding(TitlePadding)
                                .align(
                                    if (icon == null) Alignment.Start else Alignment.CenterHorizontally,
                                ),
                        ) {
                            title()
                        }
                    }
                }
                text?.let {
                    CompositionLocalProvider(
                        LocalContentColor provides AlertDialogDefaults.textContentColor,
                        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                    ) {
                        Box(
                            Modifier
                                .weight(weight = 1f, fill = false)
                                .padding(TextPadding)
                                .align(Alignment.Start),
                        ) {
                            text()
                        }
                    }
                }
                Box(modifier = Modifier.align(Alignment.End)) {
                    CompositionLocalProvider(
                        LocalContentColor provides MaterialTheme.colorScheme.primary,
                        LocalTextStyle provides MaterialTheme.typography.labelLarge,
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(ButtonsMainAxisSpacing),
                            verticalArrangement = Arrangement.spacedBy(ButtonsCrossAxisSpacing),
                        ) {
                            dismissButton?.invoke()
                            confirmButton()
                        }
                    }
                }
            }
        }
    }
}

private const val DialogAnimationDurationMs = 320
private const val DefaultScrimAlpha = 0.32f
private const val DialogMinScale = 0.92f
private const val DialogPaneDescription = "Dialog"

private val DialogMinWidth = 280.dp
private val DialogMaxWidth = 560.dp
private val DialogPadding = PaddingValues(24.dp)
private val IconPadding = PaddingValues(bottom = 16.dp)
private val TitlePadding = PaddingValues(bottom = 16.dp)
private val TextPadding = PaddingValues(bottom = 24.dp)
private val ButtonsMainAxisSpacing = 8.dp
private val ButtonsCrossAxisSpacing = 8.dp
