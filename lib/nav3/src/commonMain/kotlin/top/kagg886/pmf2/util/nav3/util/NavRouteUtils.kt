package top.kagg886.pmf2.util.nav3.util

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import kotlin.reflect.KClass
import top.kagg886.pmf2.util.nav3.components.BottomSheetPageScaffold
import top.kagg886.pmf2.util.nav3.components.BottomSheetPageScaffoldScope
import top.kagg886.pmf2.util.nav3.components.DialogOverlayContainer
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPageScaffold
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPageScaffoldScope
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPopupDirection
import top.kagg886.pmf2.util.nav3.components.SheetPosition
import top.kagg886.pmf2.util.nav3.graph.OverlayGraphBuilder
import top.kagg886.pmf2.util.nav3.ui.OverlayScope

public fun <R : Any> OverlayGraphBuilder.dialog(
    routeClass: KClass<R>,
    dismissOnBack: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    metadata: Map<String, Any> = emptyMap(),
    content: @Composable OverlayScope.(R) -> Unit,
) {
    overlay(
        routeClass = routeClass,
        dismissOnBack = dismissOnBack,
        enter = EnterTransition.None,
        exit = ExitTransition.None,
        metadata = metadata,
    ) { route ->
        DialogOverlayContainer(
            dismissOnBack = dismissOnBack,
            dismissOnClickOutside = dismissOnClickOutside,
        ) {
            content(route)
        }
    }
}

public inline fun <reified R : Any> OverlayGraphBuilder.dialog(
    dismissOnBack: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    metadata: Map<String, Any> = emptyMap(),
    noinline content: @Composable OverlayScope.(R) -> Unit,
) {
    dialog(
        routeClass = R::class,
        dismissOnBack = dismissOnBack,
        dismissOnClickOutside = dismissOnClickOutside,
        metadata = metadata,
        content = content,
    )
}

public fun <R : Any> OverlayGraphBuilder.bottomSheet(
    routeClass: KClass<R>,
    dismissOnBack: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    maxExpandedHeight: Dp = Dp.Unspecified,
    initialPopupType: SheetPosition = SheetPosition.PartiallyExpanded,
    popupTypeChangeRequest: (SheetPosition) -> Boolean = { true },
    metadata: Map<String, Any> = emptyMap(),
    content: @Composable BottomSheetPageScaffoldScope.(R) -> Unit,
) {
    overlay(
        routeClass = routeClass,
        dismissOnBack = dismissOnBack,
        enter = EnterTransition.None,
        exit = ExitTransition.None,
        metadata = metadata,
    ) { route ->
        BottomSheetPageScaffold(
            maxExpandedHeight = maxExpandedHeight,
            initialPopupType = initialPopupType,
            dismissOnBack = dismissOnBack,
            dismissOnClickOutside = dismissOnClickOutside,
            popupTypeChangeRequest = popupTypeChangeRequest,
        ) {
            content(route)
        }
    }
}

public inline fun <reified R : Any> OverlayGraphBuilder.bottomSheet(
    dismissOnBack: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    maxExpandedHeight: Dp = Dp.Unspecified,
    initialPopupType: SheetPosition = SheetPosition.PartiallyExpanded,
    noinline popupTypeChangeRequest: (SheetPosition) -> Boolean = { true },
    metadata: Map<String, Any> = emptyMap(),
    noinline content: @Composable BottomSheetPageScaffoldScope.(R) -> Unit,
) {
    bottomSheet(
        routeClass = R::class,
        dismissOnBack = dismissOnBack,
        dismissOnClickOutside = dismissOnClickOutside,
        maxExpandedHeight = maxExpandedHeight,
        initialPopupType = initialPopupType,
        popupTypeChangeRequest = popupTypeChangeRequest,
        metadata = metadata,
        content = content,
    )
}

public fun <R : Any> OverlayGraphBuilder.drawer(
    routeClass: KClass<R>,
    direction: DrawerSheetPopupDirection = DrawerSheetPopupDirection.LEFT,
    dismissOnBack: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    metadata: Map<String, Any> = emptyMap(),
    content: @Composable DrawerSheetPageScaffoldScope.(R) -> Unit,
) {
    overlay(
        routeClass = routeClass,
        dismissOnBack = dismissOnBack,
        enter = EnterTransition.None,
        exit = ExitTransition.None,
        metadata = metadata,
    ) { route ->
        DrawerSheetPageScaffold(
            direction = direction,
            dismissOnBack = dismissOnBack,
            dismissOnClickOutside = dismissOnClickOutside,
        ) {
            content(route)
        }
    }
}

public inline fun <reified R : Any> OverlayGraphBuilder.drawer(
    direction: DrawerSheetPopupDirection = DrawerSheetPopupDirection.LEFT,
    dismissOnBack: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    metadata: Map<String, Any> = emptyMap(),
    noinline content: @Composable DrawerSheetPageScaffoldScope.(R) -> Unit,
) {
    drawer(
        routeClass = R::class,
        direction = direction,
        dismissOnBack = dismissOnBack,
        dismissOnClickOutside = dismissOnClickOutside,
        metadata = metadata,
        content = content,
    )
}
