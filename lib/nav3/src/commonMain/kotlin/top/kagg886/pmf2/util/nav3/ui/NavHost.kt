package top.kagg886.pmf2.util.nav3.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreProvider
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneDecoratorStrategy
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import top.kagg886.pmf2.util.nav3.controller.NavController
import top.kagg886.pmf2.util.nav3.graph.DestinationSpec
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavScopeChain
import top.kagg886.pmf2.util.nav3.viewmodel.rememberNavScopeChain

private const val DefaultTransitionDurationMs = 500

public fun defaultNavTransitionSpec(): AnimatedContentTransitionScope<Scene<Any>>.() -> ContentTransform = {
    fadeIn(animationSpec = tween(DefaultTransitionDurationMs)) togetherWith
        fadeOut(animationSpec = tween(DefaultTransitionDurationMs))
}

public fun defaultNavPopTransitionSpec(): AnimatedContentTransitionScope<Scene<Any>>.() -> ContentTransform = {
    fadeIn(animationSpec = tween(DefaultTransitionDurationMs)) togetherWith
        fadeOut(animationSpec = tween(DefaultTransitionDurationMs))
}

public fun defaultNavPredictivePopTransitionSpec(): AnimatedContentTransitionScope<Scene<Any>>.(@NavigationEvent.SwipeEdge Int) -> ContentTransform = { _ ->
    fadeIn(animationSpec = tween(DefaultTransitionDurationMs)) togetherWith
        fadeOut(animationSpec = tween(DefaultTransitionDurationMs))
}

@Composable
public fun NavHost(
    controller: NavController,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    sceneStrategies: List<SceneStrategy<Any>> = listOf(SinglePaneSceneStrategy()),
    sceneDecoratorStrategies: List<SceneDecoratorStrategy<Any>> = emptyList(),
    sharedTransitionScope: SharedTransitionScope? = null,
    sizeTransform: SizeTransform? = null,
    transitionSpec: AnimatedContentTransitionScope<Scene<Any>>.() -> ContentTransform =
        defaultNavTransitionSpec(),
    popTransitionSpec: AnimatedContentTransitionScope<Scene<Any>>.() -> ContentTransform =
        defaultNavPopTransitionSpec(),
    predictivePopTransitionSpec:
        AnimatedContentTransitionScope<Scene<Any>>.(@NavigationEvent.SwipeEdge Int) -> ContentTransform =
        defaultNavPredictivePopTransitionSpec(),
    overlayHost: @Composable (List<RenderedOverlay>) -> Unit = { DefaultOverlayHost(it) },
) {
    val parentVmOwner = LocalViewModelStoreOwner.current
    val vmProvider = rememberViewModelStoreProvider(parent = parentVmOwner)

    DisposableEffect(controller, vmProvider) {
        val unregister = controller.addOnNodesRemovedListener { removedIds ->
            removedIds.forEach { id -> vmProvider.clearKey(id) }
        }
        onDispose { unregister() }
    }

    val existingDispatcherOwner = LocalNavigationEventDispatcherOwner.current
    val fallbackDispatcherOwner = if (existingDispatcherOwner == null) {
        rememberNavigationEventDispatcherOwner(parent = null)
    } else {
        null
    }
    val dispatcherOwner = existingDispatcherOwner ?: fallbackDispatcherOwner!!

    val destinationPaths = controller.tree.activeDestinationPaths()
    val rawEntries = remember(destinationPaths, controller, vmProvider) {
        destinationPaths.map { path ->
            val spec = controller.graph.findNodeSpec(path.destination.route::class) as DestinationSpec
            NavEntry(
                key = path.destination.route,
                contentKey = path.destination.id,
                metadata = spec.metadata,
            ) {
                val scopeChain = rememberNavScopeChain(
                    nodeChainRootToLeaf = path.ancestorChain,
                    graph = controller.graph,
                    provider = vmProvider,
                )
                CompositionLocalProvider(
                    LocalNavController provides controller,
                    LocalNavScopeChain provides scopeChain,
                    LocalViewModelStoreOwner provides scopeChain.first().viewModelStoreOwner,
                ) {
                    spec.content(path.destination.route)
                }
            }
        }
    }

    val decoratedEntries = rememberDecoratedNavEntries(
        entries = rawEntries,
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
    )

    CompositionLocalProvider(
        LocalNavigationEventDispatcherOwner provides dispatcherOwner,
        LocalNavController provides controller,
    ) {
        Box(modifier = modifier) {
            NavDisplay(
                entries = decoratedEntries,
                modifier = Modifier.fillMaxSize(),
                contentAlignment = contentAlignment,
                sceneStrategies = sceneStrategies,
                sceneDecoratorStrategies = sceneDecoratorStrategies,
                sharedTransitionScope = sharedTransitionScope,
                sizeTransform = sizeTransform,
                transitionSpec = transitionSpec,
                popTransitionSpec = popTransitionSpec,
                predictivePopTransitionSpec = predictivePopTransitionSpec,
                onBack = { controller.transition { pop(includeAllOverlay = true) } },
            )
            OverlayHostContainer(
                controller = controller,
                vmProvider = vmProvider,
                overlayHost = overlayHost,
            )
        }
    }
}
