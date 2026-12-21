package top.kagg886.pmf2.util.nav3.tree

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Polymorphic
import kotlinx.serialization.Serializable

@Immutable
@Serializable
public data class OverlayInstance(
    public val id: String,
    @Polymorphic
    public val route: Any,
    public val timestamp: Long,
    public val ownerNodeId: String,
)

@Serializable
public sealed interface NavNode {
    public val id: String
    public val route: Any
    public val overlays: List<OverlayInstance>
}

@Immutable
@Serializable
public data class DestinationNode(
    public override val id: String,
    @Polymorphic
    public override val route: Any,
    public override val overlays: List<OverlayInstance> = emptyList(),
) : NavNode

@Immutable
@Serializable
public data class NavigationNode(
    public override val id: String,
    @Polymorphic
    public override val route: Any,
    public val children: List<NavNode>,
    public override val overlays: List<OverlayInstance> = emptyList(),
) : NavNode {
    public val activeChild: NavNode get() = children.last()

    internal fun withChildren(newChildren: List<NavNode>): NavigationNode =
        copy(children = newChildren)

    internal fun replaceActiveChild(newTop: NavNode): NavigationNode =
        copy(children = children.dropLast(1) + newTop)
}

@Immutable
public data class ActiveDestinationPath(
    public val destination: DestinationNode,
    public val ancestorChain: List<NavNode>,
)

@Immutable
@Serializable
public data class NavTree(
    public val root: NavigationNode,
    public val nextId: Long = 1L,
    public val nextTimestamp: Long = 1L,
) {
    public fun activeChain(): List<NavNode> {
        val result = mutableListOf<NavNode>()
        var current: NavNode = root
        while (true) {
            result.add(current)
            when (current) {
                is DestinationNode -> return result
                is NavigationNode -> {
                    current = current.activeChild
                }
            }
        }
    }

    public fun activeDestination(): DestinationNode = activeChain().last() as DestinationNode

    public fun activeOverlays(): List<OverlayInstance> =
        activeChain()
            .flatMap { it.overlays }
            .sortedWith(compareBy<OverlayInstance> { it.timestamp }.thenBy { it.id })

    public fun flattenedStack(): List<NavNode> {
        val result = mutableListOf<NavNode>()
        collectFlattened(root, result)
        return result
    }

    public fun activeDestinationPaths(): List<ActiveDestinationPath> {
        val result = mutableListOf<ActiveDestinationPath>()
        collectDestinationPaths(root, emptyList(), result)
        return result
    }

    public fun aliveIds(): Set<String> {
        val ids = mutableSetOf<String>()
        collectAliveIds(root, ids)
        return ids
    }

    public fun findNodeById(id: String): NavNode? = findNode(root, id)

    private fun collectFlattened(node: NavNode, out: MutableList<NavNode>) {
        out.add(node)
        if (node is NavigationNode) {
            node.children.forEach { child ->
                collectFlattened(child, out)
            }
        }
    }

    private fun collectDestinationPaths(
        node: NavNode,
        ancestors: List<NavNode>,
        out: MutableList<ActiveDestinationPath>,
    ) {
        val chain = ancestors + node
        when (node) {
            is DestinationNode -> out.add(ActiveDestinationPath(node, chain))
            is NavigationNode -> {
                node.children.forEach { child ->
                    collectDestinationPaths(child, chain, out)
                }
            }
        }
    }

    private fun collectAliveIds(node: NavNode, out: MutableSet<String>) {
        out.add(node.id)
        node.overlays.forEach { out.add(it.id) }
        if (node is NavigationNode) {
            node.children.forEach { child ->
                collectAliveIds(child, out)
            }
        }
    }

    private fun findNode(node: NavNode, id: String): NavNode? {
        if (node.id == id) return node
        if (node is NavigationNode) {
            for (child in node.children) {
                val found = findNode(child, id)
                if (found != null) return found
            }
        }
        return null
    }
}
