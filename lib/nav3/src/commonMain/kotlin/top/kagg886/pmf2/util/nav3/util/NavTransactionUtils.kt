package top.kagg886.pmf2.util.nav3.util

import kotlin.reflect.KClass
import top.kagg886.pmf2.util.nav3.controller.NavTransactionScope
import top.kagg886.pmf2.util.nav3.controller.PopResult
import top.kagg886.pmf2.util.nav3.tree.DestinationNode
import top.kagg886.pmf2.util.nav3.tree.NavNode
import top.kagg886.pmf2.util.nav3.tree.NavigationNode
import top.kagg886.pmf2.util.nav3.tree.OverlayInstance

/** 返回当前活跃链（从根 NavigationNode 到当前叶子 DestinationNode） */
public fun NavTransactionScope.activeChain(): List<NavNode> {
    val root = current.firstOrNull() ?: return emptyList()
    val result = mutableListOf<NavNode>()
    var node: NavNode = root
    while (true) {
        result.add(node)
        when (node) {
            is DestinationNode -> return result
            is NavigationNode -> node = node.activeChild
        }
    }
}

/** 返回当前栈顶叶子节点 */
public fun NavTransactionScope.activeDestination(): DestinationNode =
    activeChain().last() as DestinationNode

/** 返回当前活跃链上所有生效的 overlay（按时间戳与 id 升序） */
public fun NavTransactionScope.activeOverlays(): List<OverlayInstance> =
    activeChain()
        .flatMap { it.overlays }
        .sortedWith(compareBy<OverlayInstance> { it.timestamp }.thenBy { it.id })

/**
 * 单顶压栈：
 * - 若 route 已是当前活跃链上的 overlay：若已在最顶层则忽略，否则关闭旧实例并重新压栈以置顶；
 * - 若 route 已是当前栈顶叶子节点：忽略；
 * - 其他情况直接 push(route)。
 */
public fun NavTransactionScope.pushSingleTop(route: Any) {
    val overlays = activeOverlays()
    if (overlays.any { it.route == route }) {
        if (overlays.last().route == route) return
        closeOverlay(route)
        push(route)
        return
    }
    if (activeDestination().route == route) return
    push(route)
}

/**
 * 弹出至匹配 routeClass 的最近节点（支持 DestinationNode 与 NavigationNode）。
 * 若栈中不存在匹配节点则返回 false 且不做修改。
 */
public fun NavTransactionScope.popUpTo(routeClass: KClass<*>, inclusive: Boolean = false): Boolean {
    val target = current.lastOrNull { it.route::class == routeClass } ?: return false
    return popUpToNodeId(target.id, isNavigation = target is NavigationNode, inclusive = inclusive)
}

public inline fun <reified R : Any> NavTransactionScope.popUpTo(inclusive: Boolean = false): Boolean =
    popUpTo(R::class, inclusive)

/**
 * 弹出至匹配具体 route 实例的最近节点。
 */
public fun NavTransactionScope.popUpToRoute(route: Any, inclusive: Boolean = false): Boolean {
    val target = current.lastOrNull { it.route == route } ?: return false
    return popUpToNodeId(target.id, isNavigation = target is NavigationNode, inclusive = inclusive)
}

/**
 * 只要当前栈顶叶子节点满足 predicate 就持续弹出。
 */
public fun NavTransactionScope.popWhile(
    includeAllOverlay: Boolean = true,
    predicate: (NavNode) -> Boolean,
): List<PopResult> {
    val popped = mutableListOf<PopResult>()
    while (predicate(activeDestination())) {
        val result = pop(includeAllOverlay = includeAllOverlay) ?: break
        popped.add(result)
        if (result.destination == null && includeAllOverlay) break
    }
    return popped
}

/**
 * 按类型关闭当前活跃链上匹配 routeClass 的最新 overlay（无视 dismissOnBack）。
 */
public fun NavTransactionScope.closeOverlayByClass(routeClass: KClass<*>): OverlayInstance? {
    val target = activeOverlays().lastOrNull { it.route::class == routeClass } ?: return null
    return closeOverlay(target.route)
}

public inline fun <reified R : Any> NavTransactionScope.closeOverlay(): OverlayInstance? =
    closeOverlayByClass(R::class)

/**
 * 清空当前活跃链（或仅当前叶子）上的所有 overlay，不会弹出任何页面节点。
 */
public fun NavTransactionScope.clearOverlays(leafOnly: Boolean = false): List<OverlayInstance> {
    val targets = if (leafOnly) {
        activeDestination().overlays.sortedWith(compareBy<OverlayInstance> { it.timestamp }.thenBy { it.id })
    } else {
        activeOverlays()
    }
    return targets.asReversed().mapNotNull { closeOverlay(it.route) }
}

/**
 * 替换当前栈顶叶子页面（若当前为唯一根页面则直接压入目标）。
 */
public fun NavTransactionScope.replace(route: Any) {
    pop(includeAllOverlay = true)
    push(route)
}

/**
 * 若栈中已存在指定 route 则回退至该节点；否则将其压入栈顶。
 */
public fun NavTransactionScope.navigateToOrPopUpTo(route: Any) {
    if (!popUpToRoute(route, inclusive = false)) {
        push(route)
    }
}

private fun NavTransactionScope.popUpToNodeId(
    targetId: String,
    isNavigation: Boolean,
    inclusive: Boolean,
): Boolean {
    if (inclusive) {
        while (current.any { it.id == targetId }) {
            val result = pop(includeAllOverlay = true) ?: break
            if (result.destination == null) break
        }
        return current.none { it.id == targetId }
    }

    if (isNavigation) {
        while (activeChain().none { it.id == targetId }) {
            val result = pop(includeAllOverlay = true) ?: return false
            if (result.destination == null) return false
        }
        return true
    }

    while (activeDestination().id != targetId) {
        val result = pop(includeAllOverlay = true) ?: return false
        if (result.destination == null) return false
    }
    return true
}
