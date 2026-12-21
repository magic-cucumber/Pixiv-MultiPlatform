package top.kagg886.pmf2.util.nav3.graph

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import kotlin.reflect.KClass
import kotlinx.serialization.Serializable
import top.kagg886.pmf2.util.nav3.tree.NavNode
import top.kagg886.pmf2.util.nav3.ui.OverlayScope

@DslMarker
public annotation class Nav3Dsl

@Serializable
public data object NavRootRoute

public class NavViewModelBinding<VM : ViewModel> internal constructor(
    public val modelClass: KClass<VM>,
    public val factory: ViewModelProvider.Factory? = null,
    public val initializer: (CreationExtras.(route: Any) -> VM)? = null,
)

public class OverlaySpec internal constructor(
    public val routeClass: KClass<*>,
    public val dismissOnBack: Boolean = true,
    public val enter: EnterTransition = EnterTransition.None,
    public val exit: ExitTransition = ExitTransition.None,
    public val metadata: Map<String, Any> = emptyMap(),
    public val content: @Composable OverlayScope.(Any) -> Unit,
)

public sealed interface NavNodeSpec {
    public val routeClass: KClass<*>
    public val overlays: Map<KClass<*>, OverlaySpec>
}

public class DestinationSpec internal constructor(
    public override val routeClass: KClass<*>,
    public val metadata: Map<String, Any>,
    public override val overlays: Map<KClass<*>, OverlaySpec>,
    public val content: @Composable (Any) -> Unit,
) : NavNodeSpec

public class NavigationSpec internal constructor(
    public override val routeClass: KClass<*>,
    public val startDestination: Any,
    public val children: Map<KClass<*>, NavNodeSpec>,
    public override val overlays: Map<KClass<*>, OverlaySpec>,
    public val declaredViewModels: Map<KClass<out ViewModel>, NavViewModelBinding<*>>,
) : NavNodeSpec

public class NavGraph internal constructor(
    public val root: NavigationSpec,
) {
    private val nodeByClass: Map<KClass<*>, NavNodeSpec>
    private val parentChainByClass: Map<KClass<*>, List<NavigationSpec>>
    private val knownOverlayClasses: Set<KClass<*>>

    init {
        val nodes = mutableMapOf<KClass<*>, NavNodeSpec>()
        val parentChains = mutableMapOf<KClass<*>, List<NavigationSpec>>()
        val overlayClasses = mutableSetOf<KClass<*>>()

        fun index(spec: NavNodeSpec, ancestors: List<NavigationSpec>) {
            val previous = nodes.put(spec.routeClass, spec)
            require(previous == null) {
                "Duplicate route class registered in NavGraph: ${spec.routeClass}"
            }
            parentChains[spec.routeClass] = ancestors
            overlayClasses.addAll(spec.overlays.keys)

            if (spec is NavigationSpec) {
                require(spec.children.containsKey(spec.startDestination::class)) {
                    "startDestination ${spec.startDestination::class} is not registered inside navigation ${spec.routeClass}"
                }
                val nextAncestors = ancestors + spec
                spec.children.values.forEach { child ->
                    index(child, nextAncestors)
                }
            }
        }

        index(root, emptyList())
        nodeByClass = nodes
        parentChainByClass = parentChains
        knownOverlayClasses = overlayClasses
    }

    public fun findNodeSpec(routeClass: KClass<*>): NavNodeSpec? = nodeByClass[routeClass]

    public fun parentChainOf(routeClass: KClass<*>): List<NavigationSpec> =
        parentChainByClass[routeClass]
            ?: throw IllegalArgumentException("Route class $routeClass is not registered in NavGraph")

    public fun isKnownOverlay(routeClass: KClass<*>): Boolean = routeClass in knownOverlayClasses

    public fun findOverlayOwnerInChain(
        chain: List<NavNode>,
        overlayRouteClass: KClass<*>,
    ): Pair<NavNode, OverlaySpec>? {
        for (i in chain.lastIndex downTo 0) {
            val node = chain[i]
            val spec = nodeByClass[node.route::class] ?: continue
            val overlaySpec = spec.overlays[overlayRouteClass]
            if (overlaySpec != null) {
                return node to overlaySpec
            }
        }
        return null
    }

    public fun findOverlaySpec(ownerNode: NavNode, overlayRouteClass: KClass<*>): OverlaySpec? {
        val ownerSpec = nodeByClass[ownerNode.route::class] ?: return null
        return ownerSpec.overlays[overlayRouteClass]
    }
}
