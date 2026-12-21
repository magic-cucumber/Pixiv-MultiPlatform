package top.kagg886.pmf2.util.nav3.controller

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.savedstate.serialization.SavedStateConfiguration
import kotlin.time.Clock
import top.kagg886.pmf2.util.nav3.graph.DestinationSpec
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.NavRootRoute
import top.kagg886.pmf2.util.nav3.graph.NavigationSpec
import top.kagg886.pmf2.util.nav3.tree.DestinationNode
import top.kagg886.pmf2.util.nav3.tree.NavNode
import top.kagg886.pmf2.util.nav3.tree.NavTree
import top.kagg886.pmf2.util.nav3.tree.NavigationNode
import top.kagg886.pmf2.util.nav3.tree.OverlayInstance

internal val defaultClockMillis: () -> Long = {
    Clock.System.now().toEpochMilliseconds()
}

public class NavController internal constructor(
    public val graph: NavGraph,
    initialTree: NavTree,
    private val clock: () -> Long = defaultClockMillis,
) {
    private val _treeState = mutableStateOf(initialTree)
    private val onNodesRemovedListeners = mutableListOf<(Set<String>) -> Unit>()

    public val tree: NavTree
        get() = _treeState.value

    public val current: List<NavNode>
        get() = tree.flattenedStack()

    public val currentChain: List<NavNode>
        get() = tree.activeChain()

    public val currentDestination: DestinationNode
        get() = tree.activeDestination()

    public val activeOverlays: List<OverlayInstance>
        get() = tree.activeOverlays()

    public val canPop: Boolean
        get() {
            val overlays = activeOverlays
            if (overlays.any { instance ->
                    val owner = tree.findNodeById(instance.ownerNodeId) ?: return@any false
                    graph.findOverlaySpec(owner, instance.route::class)?.dismissOnBack == true
                }
            ) {
                return true
            }
            return canPopDestination(tree.root)
        }

    public fun <R> transition(block: NavTransactionScope.() -> R): R {
        val oldTree = _treeState.value
        val scope = NavTransactionScopeImpl(
            graph = graph,
            root = oldTree.root,
            nextId = oldTree.nextId,
            nextTimestamp = oldTree.nextTimestamp,
            clock = clock,
        )
        val result = scope.block()
        val newTree = scope.buildAndValidate()
        commit(oldTree, newTree)
        return result
    }

    internal fun closeOverlayById(overlayId: String): Boolean {
        val oldTree = _treeState.value
        val scope = NavTransactionScopeImpl(
            graph = graph,
            root = oldTree.root,
            nextId = oldTree.nextId,
            nextTimestamp = oldTree.nextTimestamp,
            clock = clock,
        )
        val removed = scope.closeOverlayById(overlayId)
        val newTree = scope.buildAndValidate()
        commit(oldTree, newTree)
        return removed
    }

    internal fun addOnNodesRemovedListener(listener: (Set<String>) -> Unit): () -> Unit {
        onNodesRemovedListeners.add(listener)
        return { onNodesRemovedListeners.remove(listener) }
    }

    private fun commit(oldTree: NavTree, newTree: NavTree) {
        if (newTree != oldTree) {
            val removedIds = oldTree.aliveIds() - newTree.aliveIds()
            _treeState.value = newTree
            if (removedIds.isNotEmpty()) {
                val snapshot = onNodesRemovedListeners.toList()
                snapshot.forEach { listener -> listener(removedIds) }
            }
        }
    }

    private fun canPopDestination(node: NavigationNode): Boolean {
        if (node.children.size > 1) return true
        val top = node.children.lastOrNull()
        return top is NavigationNode && canPopDestination(top)
    }
}

public fun createNavController(
    graph: NavGraph,
    clock: () -> Long = defaultClockMillis,
): NavController {
    var nextId = 1L
    fun allocateId(prefix: String): String = "$prefix:${nextId++}"

    fun instantiate(route: Any): NavNode {
        val spec = graph.findNodeSpec(route::class)
            ?: throw IllegalArgumentException("Route ${route::class} is not registered in NavGraph")
        return when (spec) {
            is DestinationSpec -> DestinationNode(id = allocateId("d"), route = route)
            is NavigationSpec -> {
                val startChild = instantiate(spec.startDestination)
                NavigationNode(
                    id = allocateId("n"),
                    route = route,
                    children = listOf(startChild),
                )
            }
        }
    }

    val rootChild = instantiate(graph.root.startDestination)
    val rootNode = NavigationNode(
        id = allocateId("n"),
        route = NavRootRoute,
        children = listOf(rootChild),
    )
    return NavController(
        graph = graph,
        initialTree = NavTree(root = rootNode, nextId = nextId, nextTimestamp = 1L),
        clock = clock,
    )
}

@Composable
public fun rememberNavController(
    graph: NavGraph,
    configuration: SavedStateConfiguration,
): NavController {
    val saver = remember(graph, configuration) {
        NavControllerSaver(graph = graph, configuration = configuration)
    }
    return rememberSaveable(graph, saver = saver) {
        createNavController(graph)
    }
}
