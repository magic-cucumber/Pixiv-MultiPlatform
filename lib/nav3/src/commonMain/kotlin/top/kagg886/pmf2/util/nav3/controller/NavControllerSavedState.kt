package top.kagg886.pmf2.util.nav3.controller

import androidx.compose.runtime.saveable.Saver
import androidx.savedstate.SavedState
import androidx.savedstate.serialization.SavedStateConfiguration
import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import kotlinx.serialization.modules.PolymorphicModuleBuilder
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.overwriteWith
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.util.nav3.graph.DestinationSpec
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.NavRootRoute
import top.kagg886.pmf2.util.nav3.graph.NavigationSpec
import top.kagg886.pmf2.util.nav3.tree.DestinationNode
import top.kagg886.pmf2.util.nav3.tree.NavNode
import top.kagg886.pmf2.util.nav3.tree.NavTree
import top.kagg886.pmf2.util.nav3.tree.NavigationNode

private val InternalNavSerializersModule: SerializersModule = SerializersModule {
    polymorphic(Any::class) {
        subclass(NavRootRoute::class, NavRootRoute.serializer())
    }
}

internal fun SavedStateConfiguration.withNav3Builtins(): SavedStateConfiguration =
    SavedStateConfiguration(from = this) {
        serializersModule = InternalNavSerializersModule.overwriteWith(this@withNav3Builtins.serializersModule)
    }

public fun navSavedStateConfiguration(
    from: SavedStateConfiguration = SavedStateConfiguration.DEFAULT,
    builderAction: PolymorphicModuleBuilder<Any>.() -> Unit,
): SavedStateConfiguration = SavedStateConfiguration(from = from) {
    val userModule = SerializersModule {
        polymorphic(Any::class, builderAction = builderAction)
    }
    serializersModule = InternalNavSerializersModule
        .overwriteWith(from.serializersModule)
        .overwriteWith(userModule)
}

public fun NavTree.encodeToSavedState(
    configuration: SavedStateConfiguration,
): SavedState = encodeToSavedState(
    serializer = NavTree.serializer(),
    value = this,
    configuration = configuration.withNav3Builtins(),
)

public fun decodeNavTreeFromSavedState(
    savedState: SavedState,
    configuration: SavedStateConfiguration,
): NavTree = decodeFromSavedState(
    deserializer = NavTree.serializer(),
    savedState = savedState,
    configuration = configuration.withNav3Builtins(),
)

public fun NavController.saveState(
    configuration: SavedStateConfiguration,
): SavedState = tree.encodeToSavedState(configuration)

public fun restoreNavController(
    graph: NavGraph,
    savedState: SavedState,
    configuration: SavedStateConfiguration,
    clock: () -> Long = defaultClockMillis,
): NavController {
    val restoredTree = decodeNavTreeFromSavedState(savedState, configuration)
    validateRestoredTree(graph, restoredTree)
    return NavController(
        graph = graph,
        initialTree = restoredTree,
        clock = clock,
    )
}

public fun NavControllerSaver(
    graph: NavGraph,
    configuration: SavedStateConfiguration,
    clock: () -> Long = defaultClockMillis,
): Saver<NavController, SavedState> = Saver(
    save = { controller -> controller.saveState(configuration) },
    restore = { savedState ->
        restoreNavController(
            graph = graph,
            savedState = savedState,
            configuration = configuration,
            clock = clock,
        )
    },
)

private fun validateRestoredTree(graph: NavGraph, tree: NavTree) {
    require(tree.root.route == NavRootRoute) {
        "Restored NavTree root route must be NavRootRoute, but was ${tree.root.route}"
    }
    require(tree.nextId >= 1L) {
        "Restored NavTree nextId must be >= 1, but was ${tree.nextId}"
    }
    require(tree.nextTimestamp >= 1L) {
        "Restored NavTree nextTimestamp must be >= 1, but was ${tree.nextTimestamp}"
    }

    val seenIds = mutableSetOf<String>()

    fun validateOverlays(node: NavNode) {
        node.overlays.forEach { overlay ->
            require(seenIds.add(overlay.id)) {
                "Duplicate overlay id '${overlay.id}' in restored NavTree"
            }
            require(overlay.ownerNodeId == node.id) {
                "Restored overlay '${overlay.id}' has ownerNodeId '${overlay.ownerNodeId}', expected '${node.id}'"
            }
            require(graph.findOverlaySpec(node, overlay.route::class) != null) {
                "Restored overlay route ${overlay.route::class} is not registered on node ${node.route::class}"
            }
        }
    }

    fun validateNode(node: NavNode, expectedParentSpec: NavigationSpec?) {
        require(seenIds.add(node.id)) {
            "Duplicate node id '${node.id}' in restored NavTree"
        }
        if (expectedParentSpec != null) {
            require(node.route::class in expectedParentSpec.children) {
                "Restored node route ${node.route::class} is not registered as a child of ${expectedParentSpec.routeClass}"
            }
        }
        when (node) {
            is DestinationNode -> {
                val spec = graph.findNodeSpec(node.route::class)
                require(spec is DestinationSpec) {
                    "Restored DestinationNode route ${node.route::class} is not registered as a destination in NavGraph"
                }
                validateOverlays(node)
            }
            is NavigationNode -> {
                val spec = graph.findNodeSpec(node.route::class)
                require(spec is NavigationSpec) {
                    "Restored NavigationNode route ${node.route::class} is not registered as a navigation in NavGraph"
                }
                require(node.children.isNotEmpty()) {
                    "Restored NavigationNode ${node.route::class} (${node.id}) must have at least one child"
                }
                validateOverlays(node)
                node.children.forEach { child ->
                    validateNode(child, expectedParentSpec = spec)
                }
            }
        }
    }

    validateNode(tree.root, expectedParentSpec = null)
}
