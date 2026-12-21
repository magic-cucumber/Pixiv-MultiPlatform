package top.kagg886.pmf2.util.nav3.graph

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import kotlin.reflect.KClass
import top.kagg886.pmf2.util.nav3.ui.OverlayScope

@Nav3Dsl
public open class OverlayGraphBuilder {
    protected val overlays: MutableMap<KClass<*>, OverlaySpec> = linkedMapOf()

    public fun <R : Any> overlay(
        routeClass: KClass<R>,
        dismissOnBack: Boolean = true,
        enter: EnterTransition = EnterTransition.None,
        exit: ExitTransition = ExitTransition.None,
        metadata: Map<String, Any> = emptyMap(),
        content: @Composable OverlayScope.(R) -> Unit,
    ) {
        require(!overlays.containsKey(routeClass)) {
            "Duplicate overlay route class registered on the same node: $routeClass"
        }
        @Suppress("UNCHECKED_CAST")
        overlays[routeClass] = OverlaySpec(
            routeClass = routeClass,
            dismissOnBack = dismissOnBack,
            enter = enter,
            exit = exit,
            metadata = metadata,
            content = { route -> content(route as R) },
        )
    }

    public inline fun <reified R : Any> overlay(
        dismissOnBack: Boolean = true,
        enter: EnterTransition = EnterTransition.None,
        exit: ExitTransition = ExitTransition.None,
        metadata: Map<String, Any> = emptyMap(),
        noinline content: @Composable OverlayScope.(R) -> Unit,
    ) {
        overlay(
            routeClass = R::class,
            dismissOnBack = dismissOnBack,
            enter = enter,
            exit = exit,
            metadata = metadata,
            content = content,
        )
    }
}

@Nav3Dsl
public class DestinationBuilder<R : Any> : OverlayGraphBuilder() {
    private var contentBlock: (@Composable (R) -> Unit)? = null

    public fun content(block: @Composable (R) -> Unit) {
        require(contentBlock == null) {
            "content { ... } has already been declared for this destination"
        }
        contentBlock = block
    }

    internal fun build(
        routeClass: KClass<R>,
        metadata: Map<String, Any>,
    ): DestinationSpec {
        val block = requireNotNull(contentBlock) {
            "Destination $routeClass must declare a content { ... } block"
        }
        @Suppress("UNCHECKED_CAST")
        return DestinationSpec(
            routeClass = routeClass,
            metadata = metadata,
            overlays = overlays.toMap(),
            content = { route -> block(route as R) },
        )
    }
}

@Nav3Dsl
public class NavGraphBuilder(
    private val routeClass: KClass<*>,
    private val startDestination: Any,
) : OverlayGraphBuilder() {
    private val children = linkedMapOf<KClass<*>, NavNodeSpec>()
    private val declaredViewModels = linkedMapOf<KClass<out ViewModel>, NavViewModelBinding<*>>()

    public fun <R : Any> navigation(
        routeClass: KClass<R>,
        startDestination: Any,
        builder: NavGraphBuilder.() -> Unit,
    ) {
        require(!children.containsKey(routeClass)) {
            "Duplicate navigation route class registered inside ${this.routeClass}: $routeClass"
        }
        children[routeClass] = NavGraphBuilder(routeClass, startDestination).apply(builder).build()
    }

    public inline fun <reified R : Any> navigation(
        startDestination: Any,
        noinline builder: NavGraphBuilder.() -> Unit,
    ) {
        navigation(R::class, startDestination, builder)
    }

    public fun <R : Any> destination(
        routeClass: KClass<R>,
        metadata: Map<String, Any> = emptyMap(),
        builder: DestinationBuilder<R>.() -> Unit,
    ) {
        require(!children.containsKey(routeClass)) {
            "Duplicate destination route class registered inside ${this.routeClass}: $routeClass"
        }
        children[routeClass] = DestinationBuilder<R>().apply(builder).build(routeClass, metadata)
    }

    public inline fun <reified R : Any> destination(
        metadata: Map<String, Any> = emptyMap(),
        noinline builder: DestinationBuilder<R>.() -> Unit,
    ) {
        destination(R::class, metadata, builder)
    }

    public fun <VM : ViewModel> registerViewModel(
        modelClass: KClass<VM>,
        factory: ViewModelProvider.Factory? = null,
    ) {
        declaredViewModels[modelClass] = NavViewModelBinding(
            modelClass = modelClass,
            factory = factory,
            initializer = null,
        )
    }

    public inline fun <reified VM : ViewModel> registerViewModel(
        factory: ViewModelProvider.Factory? = null,
    ) {
        registerViewModel(VM::class, factory)
    }

    public inline fun <reified VM : ViewModel> registerViewModel(
        noinline initializer: CreationExtras.(route: Any) -> VM,
    ) {
        registerViewModelInitializer(VM::class, initializer)
    }

    @PublishedApi
    internal fun <VM : ViewModel> registerViewModelInitializer(
        modelClass: KClass<VM>,
        initializer: CreationExtras.(route: Any) -> VM,
    ) {
        declaredViewModels[modelClass] = NavViewModelBinding(
            modelClass = modelClass,
            factory = null,
            initializer = initializer,
        )
    }

    internal fun build(): NavigationSpec {
        return NavigationSpec(
            routeClass = routeClass,
            startDestination = startDestination,
            children = children.toMap(),
            overlays = overlays.toMap(),
            declaredViewModels = declaredViewModels.toMap(),
        )
    }
}

public fun navGraph(
    startDestination: Any,
    builder: NavGraphBuilder.() -> Unit,
): NavGraph {
    val rootSpec = NavGraphBuilder(NavRootRoute::class, startDestination).apply(builder).build()
    return NavGraph(rootSpec)
}
