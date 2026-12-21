package top.kagg886.pmf2.util.nav3.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.flow.first
import top.kagg886.pmf2.util.nav3.controller.NavController
import top.kagg886.pmf2.util.nav3.graph.OverlaySpec
import top.kagg886.pmf2.util.nav3.tree.NavNode
import top.kagg886.pmf2.util.nav3.tree.OverlayInstance
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavScopeChain
import top.kagg886.pmf2.util.nav3.viewmodel.rememberNavScopeChain

private data class OverlayNavEventInfo(val overlayId: String?) : NavigationEventInfo()

private class TrackedOverlay(
    instance: OverlayInstance,
    val spec: OverlaySpec,
    ancestorChain: List<NavNode>,
) {
    var instance by mutableStateOf(instance)
    var ancestorChain by mutableStateOf(ancestorChain)
    val visibleState = MutableTransitionState(false).apply { targetState = true }
    var isActive by mutableStateOf(true)
    var onRemoveCallback: (suspend () -> Unit)? = null
}

private class OverlayScopeImpl(
    private val tracked: TrackedOverlay,
    private val animatedVisibilityScope: AnimatedVisibilityScope,
    private val onDismiss: () -> Unit,
) : OverlayScope, AnimatedVisibilityScope by animatedVisibilityScope {
    override val overlayId: String
        get() = tracked.instance.id

    override val timestamp: Long
        get() = tracked.instance.timestamp

    override val visible: Boolean
        get() = tracked.isActive

    override fun dismiss() {
        onDismiss()
    }

    override fun onRemove(block: suspend () -> Unit) {
        tracked.onRemoveCallback = block
    }
}

@Composable
internal fun OverlayHostContainer(
    controller: NavController,
    vmProvider: ViewModelStoreProvider,
    overlayHost: @Composable (List<RenderedOverlay>) -> Unit,
) {
    val tree = controller.tree
    val activeChain = remember(tree) { tree.activeChain() }
    val activeOverlays = remember(tree) { tree.activeOverlays() }

    val trackedOverlays = remember { mutableStateListOf<TrackedOverlay>() }

    // Synchronize trackedOverlays with activeOverlays while preserving strict (timestamp, id) ordering
    val activeIds = remember(activeOverlays) { activeOverlays.mapTo(mutableSetOf()) { it.id } }
    val activeById = remember(activeOverlays) { activeOverlays.associateBy { it.id } }

    remember(activeOverlays, activeChain) {
        // Update existing tracked overlays
        trackedOverlays.forEach { tracked ->
            val updated = activeById[tracked.instance.id]
            if (updated != null) {
                tracked.instance = updated
                tracked.ancestorChain = ownerPrefixChain(activeChain, updated.ownerNodeId)
                tracked.isActive = true
                tracked.visibleState.targetState = true
            } else {
                tracked.isActive = false
            }
        }

        // Add newly activated overlays
        val existingIds = trackedOverlays.mapTo(mutableSetOf()) { it.instance.id }
        activeOverlays.forEach { instance ->
            if (instance.id !in existingIds) {
                val owner = activeChain.firstOrNull { it.id == instance.ownerNodeId } ?: return@forEach
                val spec = controller.graph.findOverlaySpec(owner, instance.route::class) ?: return@forEach
                val prefixChain = ownerPrefixChain(activeChain, instance.ownerNodeId)
                trackedOverlays.add(TrackedOverlay(instance, spec, prefixChain))
            }
        }

        // Always keep strictly ordered by (timestamp, id) ascending so newer overlays sit on top
        trackedOverlays.sortWith(compareBy<TrackedOverlay> { it.instance.timestamp }.thenBy { it.instance.id })
        Unit
    }

    // Remove exiting overlays after both onRemove hook and AnimatedVisibility settle
    trackedOverlays.toList().forEach { tracked ->
        key(tracked.instance.id) {
            if (!tracked.isActive && tracked.instance.id !in activeIds) {
                LaunchedEffect(tracked.instance.id) {
                    tracked.onRemoveCallback?.invoke()
                    tracked.visibleState.targetState = false
                    snapshotFlow { tracked.visibleState.isIdle && !tracked.visibleState.currentState }
                        .first { it }
                    trackedOverlays.remove(tracked)
                }
            }
        }
    }

    val topDismissableOverlay = remember(activeOverlays, activeChain, controller.graph) {
        activeOverlays.lastOrNull { instance ->
            val owner = activeChain.firstOrNull { it.id == instance.ownerNodeId } ?: return@lastOrNull false
            controller.graph.findOverlaySpec(owner, instance.route::class)?.dismissOnBack == true
        }
    }

    // Registered after NavDisplay so LIFO precedence gives overlays back priority
    NavigationBackHandler(
        state = rememberNavigationEventState(OverlayNavEventInfo(topDismissableOverlay?.id)),
        isBackEnabled = topDismissableOverlay != null,
        onBackCompleted = { controller.transition { pop(includeAllOverlay = false) } },
    )

    val renderedOverlays = trackedOverlays.map { tracked ->
        RenderedOverlay(
            instance = tracked.instance,
            spec = tracked.spec,
            visible = tracked.isActive,
            content = {
                val scopeChain = rememberNavScopeChain(
                    nodeChainRootToLeaf = tracked.ancestorChain,
                    graph = controller.graph,
                    provider = vmProvider,
                    overlay = tracked.instance,
                )
                val lifecycleOwner = rememberLifecycleOwner(
                    maxLifecycle = if (tracked.isActive) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
                )
                CompositionLocalProvider(
                    LocalNavController provides controller,
                    LocalNavScopeChain provides scopeChain,
                    LocalViewModelStoreOwner provides scopeChain.first().viewModelStoreOwner,
                    LocalLifecycleOwner provides lifecycleOwner,
                ) {
                    AnimatedVisibility(
                        visibleState = tracked.visibleState,
                        enter = tracked.spec.enter,
                        exit = tracked.spec.exit,
                    ) {
                        val overlayScope = remember(tracked, this) {
                            OverlayScopeImpl(
                                tracked = tracked,
                                animatedVisibilityScope = this,
                                onDismiss = { controller.closeOverlayById(tracked.instance.id) },
                            )
                        }
                        tracked.spec.content(overlayScope, tracked.instance.route)
                    }
                }
            },
        )
    }

    overlayHost(renderedOverlays)
}

@Composable
public fun DefaultOverlayHost(overlays: List<RenderedOverlay>) {
    overlays.forEach { rendered ->
        key(rendered.instance.id) {
            Box(modifier = Modifier.fillMaxSize()) {
                rendered.content()
            }
        }
    }
}

private fun ownerPrefixChain(
    activeChain: List<NavNode>,
    ownerNodeId: String,
): List<NavNode> {
    val index = activeChain.indexOfFirst { it.id == ownerNodeId }
    return if (index >= 0) activeChain.subList(0, index + 1).toList() else activeChain
}
