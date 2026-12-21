package top.kagg886.pmf2.util.nav3.viewmodel

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.defaultViewModelCreationExtras
import androidx.lifecycle.defaultViewModelProviderFactory
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.reflect.KClass

@Composable
public inline fun <reified VM : ViewModel> viewModel(
    viewModelStoreOwner: ViewModelStoreOwner? = null,
    key: String? = null,
    factory: ViewModelProvider.Factory? = null,
    extras: CreationExtras? = null,
): VM = viewModel(
    modelClass = VM::class,
    viewModelStoreOwner = viewModelStoreOwner,
    key = key,
    factory = factory,
    extras = extras,
)

@Composable
public fun <VM : ViewModel> viewModel(
    modelClass: KClass<VM>,
    viewModelStoreOwner: ViewModelStoreOwner? = null,
    key: String? = null,
    factory: ViewModelProvider.Factory? = null,
    extras: CreationExtras? = null,
): VM {
    if (viewModelStoreOwner != null) {
        return createAndRegister(
            modelClass = modelClass,
            owner = viewModelStoreOwner,
            key = key,
            factory = factory ?: viewModelStoreOwner.defaultViewModelProviderFactory,
            extras = extras ?: viewModelStoreOwner.defaultViewModelCreationExtras,
        )
    }

    val chain = LocalNavScopeChain.current
    if (chain.isEmpty()) {
        val fallbackOwner = checkNotNull(LocalViewModelStoreOwner.current) {
            "No ViewModelStoreOwner was provided via LocalViewModelStoreOwner"
        }
        return createAndRegister(
            modelClass = modelClass,
            owner = fallbackOwner,
            key = key,
            factory = factory ?: fallbackOwner.defaultViewModelProviderFactory,
            extras = extras ?: fallbackOwner.defaultViewModelCreationExtras,
        )
    }

    // Pass 1: Reuse existing instance along the active chain (current -> parent -> root)
    for (entry in chain) {
        if (entry.viewModelStoreOwner.navScopeRegistry().contains(modelClass, key)) {
            val owner = entry.viewModelStoreOwner
            return createAndRegister(
                modelClass = modelClass,
                owner = owner,
                key = key,
                factory = factory ?: owner.defaultViewModelProviderFactory,
                extras = extras ?: owner.defaultViewModelCreationExtras,
            )
        }
    }

    // Pass 2: Check ancestor navigation() DSL declarations (closest-to-root)
    for (entry in chain) {
        val binding = entry.declaredViewModels[modelClass] ?: continue
        val owner = entry.viewModelStoreOwner
        val resolvedFactory = factory
            ?: binding.factory
            ?: binding.initializer?.let { init ->
                @Suppress("UNCHECKED_CAST")
                object : ViewModelProvider.Factory {
                    override fun <T : ViewModel> create(
                        modelClass: KClass<T>,
                        extras: CreationExtras,
                    ): T = init(extras, entry.route) as T
                }
            }
            ?: owner.defaultViewModelProviderFactory
        return createAndRegister(
            modelClass = modelClass,
            owner = owner,
            key = key,
            factory = resolvedFactory,
            extras = extras ?: owner.defaultViewModelCreationExtras,
        )
    }

    // Pass 3: Fallback to current entry
    val currentOwner = chain.first().viewModelStoreOwner
    return createAndRegister(
        modelClass = modelClass,
        owner = currentOwner,
        key = key,
        factory = factory ?: currentOwner.defaultViewModelProviderFactory,
        extras = extras ?: currentOwner.defaultViewModelCreationExtras,
    )
}

@Composable
public inline fun <reified VM : ViewModel> viewModel(
    viewModelStoreOwner: ViewModelStoreOwner? = null,
    key: String? = null,
    noinline initializer: CreationExtras.() -> VM,
): VM = viewModel(
    modelClass = VM::class,
    viewModelStoreOwner = viewModelStoreOwner,
    key = key,
    factory = viewModelFactory { initializer(initializer) },
    extras = null,
)

@Composable
public inline fun <reified VM : ViewModel> viewModel(
    scope: KClass<*>,
    key: String? = null,
    factory: ViewModelProvider.Factory? = null,
    extras: CreationExtras? = null,
): VM {
    val owner = findScopeOwner(scope)
    return viewModel(
        modelClass = VM::class,
        viewModelStoreOwner = owner,
        key = key,
        factory = factory,
        extras = extras,
    )
}

@Composable
public inline fun <reified VM : ViewModel> viewModel(
    scope: KClass<*>,
    key: String? = null,
    noinline initializer: CreationExtras.() -> VM,
): VM {
    val owner = findScopeOwner(scope)
    return viewModel(
        modelClass = VM::class,
        viewModelStoreOwner = owner,
        key = key,
        factory = viewModelFactory { initializer(initializer) },
        extras = null,
    )
}

@PublishedApi
@Composable
internal fun findScopeOwner(scope: KClass<*>): ViewModelStoreOwner {
    val chain = LocalNavScopeChain.current
    val entry = chain.firstOrNull { it.routeClass == scope }
        ?: throw IllegalArgumentException(
            "Scope route class $scope is not present in the current active navigation chain: " +
                chain.map { it.routeClass }
        )
    return entry.viewModelStoreOwner
}

private fun <VM : ViewModel> createAndRegister(
    modelClass: KClass<VM>,
    owner: ViewModelStoreOwner,
    key: String?,
    factory: ViewModelProvider.Factory,
    extras: CreationExtras,
): VM {
    val provider = ViewModelProvider.create(owner, factory, extras)
    val vm = if (key != null) {
        provider[key, modelClass]
    } else {
        provider[modelClass]
    }
    owner.navScopeRegistry().markPresent(modelClass, key)
    return vm
}
