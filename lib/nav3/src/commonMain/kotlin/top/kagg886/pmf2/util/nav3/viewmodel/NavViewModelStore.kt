package top.kagg886.pmf2.util.nav3.viewmodel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import kotlin.reflect.KClass
import top.kagg886.pmf2.util.nav3.controller.NavController
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.NavViewModelBinding
import top.kagg886.pmf2.util.nav3.graph.NavigationSpec
import top.kagg886.pmf2.util.nav3.tree.NavNode
import top.kagg886.pmf2.util.nav3.tree.OverlayInstance

private data class VmRegistryKey(
    val modelClass: KClass<out ViewModel>,
    val key: String?,
)

internal class NavScopeRegistryViewModel : ViewModel() {
    private val registered = mutableSetOf<VmRegistryKey>()

    fun markPresent(modelClass: KClass<out ViewModel>, key: String?) {
        registered.add(VmRegistryKey(modelClass, key))
    }

    fun contains(modelClass: KClass<out ViewModel>, key: String?): Boolean =
        VmRegistryKey(modelClass, key) in registered
}

private val RegistryFactory: ViewModelProvider.Factory = viewModelFactory {
    initializer { NavScopeRegistryViewModel() }
}

internal fun ViewModelStoreOwner.navScopeRegistry(): NavScopeRegistryViewModel =
    ViewModelProvider.create(this, RegistryFactory)[NavScopeRegistryViewModel::class]

@ConsistentCopyVisibility
public data class NavScopeEntry internal constructor(
    public val nodeId: String,
    public val route: Any,
    public val routeClass: KClass<*>,
    public val viewModelStoreOwner: ViewModelStoreOwner,
    public val declaredViewModels: Map<KClass<out ViewModel>, NavViewModelBinding<*>>,
)

public val LocalNavScopeChain: ProvidableCompositionLocal<List<NavScopeEntry>> =
    compositionLocalOf { emptyList() }

public val LocalNavController: ProvidableCompositionLocal<NavController> =
    compositionLocalOf {
        error("No NavController was provided via LocalNavController. Must be called inside NavHost.")
    }

@Composable
internal fun rememberNavScopeChain(
    nodeChainRootToLeaf: List<NavNode>,
    graph: NavGraph,
    provider: ViewModelStoreProvider,
    overlay: OverlayInstance? = null,
): List<NavScopeEntry> {
    val savedStateRegistryOwner = LocalSavedStateRegistryOwner.current
    val ids = remember(nodeChainRootToLeaf, overlay?.id) {
        buildList {
            nodeChainRootToLeaf.forEach { add(it.id) }
            if (overlay != null) add(overlay.id)
        }
    }

    val chain = remember(nodeChainRootToLeaf, overlay?.id, graph, provider, savedStateRegistryOwner) {
        buildList {
            if (overlay != null) {
                val overlayOwner = provider.getOrCreateOwner(overlay.id, savedStateRegistryOwner)
                add(
                    NavScopeEntry(
                        nodeId = overlay.id,
                        route = overlay.route,
                        routeClass = overlay.route::class,
                        viewModelStoreOwner = overlayOwner,
                        declaredViewModels = emptyMap(),
                    )
                )
            }
            for (i in nodeChainRootToLeaf.lastIndex downTo 0) {
                val node = nodeChainRootToLeaf[i]
                val owner = provider.getOrCreateOwner(node.id, savedStateRegistryOwner)
                val spec = graph.findNodeSpec(node.route::class)
                val declared = (spec as? NavigationSpec)?.declaredViewModels ?: emptyMap()
                add(
                    NavScopeEntry(
                        nodeId = node.id,
                        route = node.route,
                        routeClass = node.route::class,
                        viewModelStoreOwner = owner,
                        declaredViewModels = declared,
                    )
                )
            }
        }
    }

    DisposableEffect(ids, provider) {
        val tokens = ids.map { id -> provider.acquireToken(id) }
        onDispose {
            for (i in tokens.lastIndex downTo 0) {
                tokens[i].close()
            }
        }
    }

    return chain
}
