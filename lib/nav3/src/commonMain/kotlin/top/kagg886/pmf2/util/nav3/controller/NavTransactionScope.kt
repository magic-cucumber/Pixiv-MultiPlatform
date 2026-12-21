package top.kagg886.pmf2.util.nav3.controller

import androidx.compose.runtime.Immutable
import top.kagg886.pmf2.util.nav3.graph.DestinationSpec
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.NavigationSpec
import top.kagg886.pmf2.util.nav3.tree.DestinationNode
import top.kagg886.pmf2.util.nav3.tree.NavNode
import top.kagg886.pmf2.util.nav3.tree.NavTree
import top.kagg886.pmf2.util.nav3.tree.NavigationNode
import top.kagg886.pmf2.util.nav3.tree.OverlayInstance

@Immutable
public sealed interface PopResult {
    public val destination: DestinationNode?
    public val route: Any? get() = destination?.route
    public val overlays: List<OverlayInstance>
    public val overlayRoutes: List<Any> get() = overlays.map { it.route }

    @Immutable
    public data class Overlay(
        public val overlay: OverlayInstance,
    ) : PopResult {
        override val destination: DestinationNode? get() = null
        override val overlays: List<OverlayInstance> get() = listOf(overlay)
    }

    @Immutable
    public data class Destination(
        public override val destination: DestinationNode,
    ) : PopResult {
        override val overlays: List<OverlayInstance> get() = destination.overlays
    }

    @Immutable
    public data class ClearedOverlays(
        public override val overlays: List<OverlayInstance>,
    ) : PopResult {
        override val destination: DestinationNode? get() = null
    }
}

public interface NavTransactionScope {
    public val current: List<NavNode>

    public fun push(route: Any)

    public fun pop(includeAllOverlay: Boolean = false): PopResult?

    public fun closeOverlay(route: Any): OverlayInstance?
}

internal class NavTransactionScopeImpl(
    private val graph: NavGraph,
    private var root: NavigationNode,
    private var nextId: Long,
    private var nextTimestamp: Long,
    private val clock: () -> Long,
) : NavTransactionScope {
    private val currentTree: NavTree
        get() = NavTree(root, nextId, nextTimestamp)

    override val current: List<NavNode>
        get() = currentTree.flattenedStack()

    override fun push(route: Any) {
        val chain = currentTree.activeChain()
        val overlayMatch = graph.findOverlayOwnerInChain(chain, route::class)
        if (overlayMatch != null) {
            val ownerNode = overlayMatch.first
            val instance = OverlayInstance(
                id = allocateId("o"),
                route = route,
                timestamp = allocateTimestamp(),
                ownerNodeId = ownerNode.id,
            )
            root = updateNodeById(root, ownerNode.id) { node ->
                node.withOverlays(node.overlays + instance)
            } as NavigationNode
            return
        }

        graph.findNodeSpec(route::class)
            ?: throw IllegalArgumentException(
                "Route ${route::class} is not registered in NavGraph (or not a valid overlay in the current active chain)"
            )

        val parentChain = graph.parentChainOf(route::class)
        require(parentChain.isNotEmpty()) {
            "Cannot push root navigation node ${route::class}"
        }

        var lcaParentIdx = -1
        var lcaChainIdx = -1
        for (pIdx in parentChain.lastIndex downTo 0) {
            val targetClass = parentChain[pIdx].routeClass
            val cIdx = chain.indexOfLast { it is NavigationNode && it.route::class == targetClass }
            if (cIdx >= 0) {
                lcaParentIdx = pIdx
                lcaChainIdx = cIdx
                break
            }
        }
        check(lcaParentIdx >= 0) {
            "No common ancestor found in active chain for route $route"
        }

        if (lcaParentIdx != parentChain.lastIndex) {
            throw IllegalStateException(
                "Parent navigation ${parentChain[lcaParentIdx + 1].routeClass} is not active; push it first before pushing $route"
            )
        }

        val parentNav = chain[lcaChainIdx] as NavigationNode
        val newChild = instantiateNode(route)
        root = updateNodeById(root, parentNav.id) { node ->
            val nav = node as NavigationNode
            nav.withChildren(nav.children + newChild)
        } as NavigationNode
    }

    override fun pop(includeAllOverlay: Boolean): PopResult? {
        if (!includeAllOverlay) {
            val tree = currentTree
            val overlays = tree.activeOverlays()
            for (i in overlays.lastIndex downTo 0) {
                val instance = overlays[i]
                val owner = tree.findNodeById(instance.ownerNodeId) ?: continue
                val spec = graph.findOverlaySpec(owner, instance.route::class) ?: continue
                if (spec.dismissOnBack) {
                    removeOverlayByIdInternal(instance.id)
                    return PopResult.Overlay(instance)
                }
            }
            val poppedLeaf = popActiveDestination() ?: return null
            return PopResult.Destination(poppedLeaf)
        }

        val poppedLeaf = popActiveDestination()
        if (poppedLeaf != null) {
            return PopResult.Destination(poppedLeaf)
        }

        val leaf = currentTree.activeDestination()
        if (leaf.overlays.isEmpty()) {
            return null
        }
        val cleared = leaf.overlays
        root = updateNodeById(root, leaf.id) { node ->
            node.withOverlays(emptyList())
        } as NavigationNode
        return PopResult.ClearedOverlays(cleared)
    }

    override fun closeOverlay(route: Any): OverlayInstance? {
        val target = currentTree.activeOverlays().lastOrNull { it.route == route } ?: return null
        return if (removeOverlayByIdInternal(target.id)) target else null
    }

    internal fun closeOverlayById(overlayId: String): Boolean = removeOverlayByIdInternal(overlayId)

    internal fun buildAndValidate(): NavTree {
        val tree = NavTree(root, nextId, nextTimestamp)
        val chain = tree.activeChain()
        check(chain.lastOrNull() is DestinationNode) {
            "NavTree must terminate at an active DestinationNode, but ended at ${chain.lastOrNull()}"
        }
        return tree
    }

    private fun instantiateNode(route: Any): NavNode {
        val spec = graph.findNodeSpec(route::class)
            ?: throw IllegalArgumentException("Route ${route::class} is not registered in NavGraph")
        return when (spec) {
            is DestinationSpec -> DestinationNode(id = allocateId("d"), route = route)
            is NavigationSpec -> {
                val child = instantiateNode(spec.startDestination)
                NavigationNode(
                    id = allocateId("n"),
                    route = route,
                    children = listOf(child),
                )
            }
        }
    }

    private fun popActiveDestination(): DestinationNode? {
        return when (val result = popDestinationIn(root)) {
            is InternalPopResult.Updated -> {
                root = result.node
                result.removedDestination
            }
            is InternalPopResult.PopSelf -> null
        }
    }

    private fun popDestinationIn(node: NavigationNode): InternalPopResult {
        val children = node.children
        val top = children.last()
        return when (top) {
            is DestinationNode -> {
                if (children.size > 1) {
                    InternalPopResult.Updated(
                        node = node.withChildren(children.dropLast(1)),
                        removedDestination = top,
                    )
                } else {
                    InternalPopResult.PopSelf(removedDestination = top)
                }
            }
            is NavigationNode -> {
                when (val nested = popDestinationIn(top)) {
                    is InternalPopResult.Updated -> InternalPopResult.Updated(
                        node = node.replaceActiveChild(nested.node),
                        removedDestination = nested.removedDestination,
                    )
                    is InternalPopResult.PopSelf -> {
                        if (children.size > 1) {
                            InternalPopResult.Updated(
                                node = node.withChildren(children.dropLast(1)),
                                removedDestination = nested.removedDestination,
                            )
                        } else {
                            nested
                        }
                    }
                }
            }
        }
    }

    private fun removeOverlayByIdInternal(overlayId: String): Boolean {
        var removed = false
        root = removeOverlayById(root, overlayId) { removed = true }
        return removed
    }

    private fun updateNodeById(
        current: NavNode,
        targetId: String,
        transform: (NavNode) -> NavNode,
    ): NavNode {
        if (current.id == targetId) return transform(current)
        if (current is NavigationNode) {
            var changed = false
            val nextChildren = current.children.map { child ->
                val updatedChild = updateNodeById(child, targetId, transform)
                if (updatedChild !== child) changed = true
                updatedChild
            }
            return if (changed) current.withChildren(nextChildren) else current
        }
        return current
    }

    private fun removeOverlayById(
        current: NavigationNode,
        overlayId: String,
        onRemoved: () -> Unit,
    ): NavigationNode {
        val filteredOverlays = current.overlays.filterNot { it.id == overlayId }
        var updatedNav = if (filteredOverlays.size != current.overlays.size) {
            onRemoved()
            current.copy(overlays = filteredOverlays)
        } else {
            current
        }

        var changed = false
        val nextChildren = updatedNav.children.map { child ->
            when (child) {
                is DestinationNode -> {
                    val filtered = child.overlays.filterNot { it.id == overlayId }
                    if (filtered.size != child.overlays.size) {
                        changed = true
                        onRemoved()
                        child.copy(overlays = filtered)
                    } else {
                        child
                    }
                }
                is NavigationNode -> {
                    val updatedChild = removeOverlayById(child, overlayId, onRemoved)
                    if (updatedChild !== child) changed = true
                    updatedChild
                }
            }
        }
        if (changed) {
            updatedNav = updatedNav.withChildren(nextChildren)
        }
        return updatedNav
    }

    private fun NavNode.withOverlays(newOverlays: List<OverlayInstance>): NavNode =
        when (this) {
            is DestinationNode -> copy(overlays = newOverlays)
            is NavigationNode -> copy(overlays = newOverlays)
        }

    private fun allocateId(prefix: String): String = "$prefix:${nextId++}"

    private fun allocateTimestamp(): Long {
        val ts = maxOf(clock(), nextTimestamp)
        nextTimestamp = ts + 1L
        return ts
    }

    private sealed interface InternalPopResult {
        data class Updated(
            val node: NavigationNode,
            val removedDestination: DestinationNode,
        ) : InternalPopResult

        data class PopSelf(
            val removedDestination: DestinationNode,
        ) : InternalPopResult
    }
}
