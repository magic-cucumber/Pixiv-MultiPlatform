# `:lib:nav3` 导航编排与多平台自适应规范

本文档定义 `Pixiv-MultiPlatform`（`:sharedUI`）中基于内部导航库 **`:lib:nav3`** 的根入口装配、`SavedState` 路由持久化、模块化 `NavGraph` 拼装、`controller.transition { ... }` 全量操作范式、Tab 嵌套子图编排以及自适应多栏与多平台安全区实践。

- 目录树与文件职责见 [directory-and-files.md](directory-and-files.md)
- Orbit MVI 契约与层级壳层 `SideEffect` 隔离见 [mvi-patterns.md](mvi-patterns.md)
- MD3 Dialog / BottomSheet / Drawer 与作用域 `viewModel` 见 [overlays-and-scoped-vm.md](overlays-and-scoped-vm.md)
- 高频踩坑与 PR 自检清单见 [pitfalls-and-checklist.md](pitfalls-and-checklist.md)

> **API 底线**：`:lib:nav3` 已全面收敛为**嵌套线性树栈 + `controller.transition { ... }` + `SavedState` 显式持久化**。所有导航变更一律通过 `controller.transition { ... }` 与 `NavTransactionUtils` 完成；**严禁**使用已删除旧 API（`transaction`、`switchBranch`、`closeBranch`、`pushOverlay`、`NavTreeNode`、`.key`、无参 `rememberNavController(graph)`）。

---

## 一、Root `App()` 入口与 `SavedState` 持久化装配

### 1. 核心公开 API 速查（`top.kagg886.pmf2.util.nav3.controller`）

| API | 精确签名 | 说明 |
|---|---|---|
| `rememberNavController` | `fun rememberNavController(graph: NavGraph, configuration: SavedStateConfiguration): NavController` | 唯一 Compose 创建入口（**无无参重载**）。内部使用 `rememberSaveable(graph, saver = NavControllerSaver(graph, configuration))`；`configuration` 刻意不进入 `rememberSaveable` inputs，避免内联构造在重组时误重置导航栈 |
| `navSavedStateConfiguration` | `fun navSavedStateConfiguration(from: SavedStateConfiguration = SavedStateConfiguration.DEFAULT, builderAction: PolymorphicModuleBuilder<Any>.() -> Unit): SavedStateConfiguration` | 推荐配置工厂。自动通过 `InternalNavSerializersModule.overwriteWith(...)` 内置注册 `NavRootRoute`（调用方无需手动注册，重复注册也不报错） |
| `NavTree.encodeToSavedState` | `fun NavTree.encodeToSavedState(configuration: SavedStateConfiguration): SavedState` | 将整棵 `NavTree`（含节点 `id`、`overlays`、`nextId`、`nextTimestamp`）编码为 `SavedState` |
| `decodeNavTreeFromSavedState` | `fun decodeNavTreeFromSavedState(savedState: SavedState, configuration: SavedStateConfiguration): NavTree` | 从 `SavedState` 解码 `NavTree`，用于 DeepLink / 后台进程恢复扩展 |
| `NavController.saveState` | `fun NavController.saveState(configuration: SavedStateConfiguration): SavedState` | 手动导出当前控制器快照（委托 `tree.encodeToSavedState(configuration)`） |
| `restoreNavController` | `fun restoreNavController(graph: NavGraph, savedState: SavedState, configuration: SavedStateConfiguration, clock: () -> Long = defaultClockMillis): NavController` | 解码并执行 `validateRestoredTree(graph, restoredTree)`（校验根节点、所有节点/Overlay 已注册且 ID 唯一）后重建 `NavController` |
| `NavControllerSaver` | `fun NavControllerSaver(graph: NavGraph, configuration: SavedStateConfiguration, clock: () -> Long = defaultClockMillis): Saver<NavController, SavedState>` | Compose `Saver` 实现，供自定义持久化容器复用 |

### 2. Root `App()` 标准装配模板

路径：`sharedUI/src/commonMain/kotlin/top/kagg886/pmf2/App.kt`

```kotlin
package top.kagg886.pmf2

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import top.kagg886.pmf2.ui.pages.AppNavSavedStateConfiguration
import top.kagg886.pmf2.ui.pages.buildAppNavGraph
import top.kagg886.pmf2.util.nav3.controller.rememberNavController
import top.kagg886.pmf2.util.nav3.ui.NavHost

@Composable
fun App() {
    // 1. 必须 remember 保持 NavGraph 引用稳定！否则重组生成新对象会触发 rememberSaveable(graph) 重置整棵导航栈
    val graph = remember { buildAppNavGraph() }

    // 2. 必须传入聚合了全部业务 @Serializable 路由的 SavedStateConfiguration
    //    （NavRootRoute 已内置自动注册，无需手动添加）
    val controller = rememberNavController(
        graph = graph,
        configuration = AppNavSavedStateConfiguration,
    )

    MaterialTheme {
        // 3. NavHost 位于窗口最外层，保证内置 OverlayHost 遮罩能够覆盖 TopAppBar / NavigationBar 全窗口区域
        NavHost(
            controller = controller,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
```

### 3. `NavHost` 完整参数与默认过渡说明

`top.kagg886.pmf2.util.nav3.ui.NavHost` 完整签名与职责：

```kotlin
@Composable
public fun NavHost(
    controller: NavController,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    sceneStrategies: List<SceneStrategy<Any>> = listOf(SinglePaneSceneStrategy()),
    sceneDecoratorStrategies: List<SceneDecoratorStrategy<Any>> = emptyList(),
    sharedTransitionScope: SharedTransitionScope? = null,
    sizeTransform: SizeTransform? = null,
    transitionSpec: AnimatedContentTransitionScope<Scene<Any>>.() -> ContentTransform =
        defaultNavTransitionSpec(),
    popTransitionSpec: AnimatedContentTransitionScope<Scene<Any>>.() -> ContentTransform =
        defaultNavPopTransitionSpec(),
    predictivePopTransitionSpec:
        AnimatedContentTransitionScope<Scene<Any>>.(@NavigationEvent.SwipeEdge Int) -> ContentTransform =
        defaultNavPredictivePopTransitionSpec(),
    overlayHost: @Composable (List<RenderedOverlay>) -> Unit = { DefaultOverlayHost(it) },
)
```

- **默认过渡**：`defaultNavTransitionSpec` / `defaultNavPopTransitionSpec` / `defaultNavPredictivePopTransitionSpec` 均为 `500ms` 淡入淡出（`fadeIn(tween(500)) togetherWith fadeOut(tween(500))`），日常页面无需重复覆写。
- **状态自动衔接**：`NavHost` 内置 `rememberSaveableStateHolderNavEntryDecorator()`，并以 `path.destination.id` 为 `NavEntry.contentKey`；由于 `SavedState` 恢复会完整保留节点 `id` 与 `nextId`，页面级 `rememberSaveable`、`ViewModelStoreProvider` 与 `OverlayHost` 均在恢复后自动无缝衔接。
- **返回键分工**：
  - `OverlayHost` 拦截返回键，执行 `controller.transition { pop(includeAllOverlay = false) }`（优先关闭顶层 `dismissOnBack == true` 的 Overlay）；
  - `NavDisplay.onBack` 执行 `controller.transition { pop(includeAllOverlay = true) }`（弹出当前叶页面及其附属 Overlay）。

---

## 二、模块化导航图拼装与路由序列化注册（`routes.kt`）

### 1. `@Serializable` 路由契约

1. **全量标注 `@Serializable`**：所有 `Navigation`、`Destination`、`dialog` / `bottomSheet` / `drawer` / `overlay` 路由类必须标注 `kotlinx.serialization.Serializable`，且使用 `data object` 或 `data class`。
2. **仅携带轻量可序列化值参数**：只放 `Long` / `Int` / `String` / `Boolean` / `enum`（如 `illustId: Long`、`initialKeyword: String`），严禁塞入大列表、`Bitmap`、DAO 或 Lambda 回调；该契约同时服务于 `SavedState` 恢复与后续 DeepLink 透传 `NavDisplay`。
3. **全局唯一性**：同一 `NavGraph` 内所有 `navigation<R>` 与 `destination<R>` 的 `routeClass` 必须**全局唯一**（注册冲突在构建 `NavGraph` 时立即抛 `IllegalArgumentException`）。
4. **模块化序列化聚合**：每个子图目录在自己的 `routes.kt` 中同时维护两件事：
   - `NavGraphBuilder.installXxxGraph()`（拼装节点、非叶子 `registerViewModel`、Overlay）；
   - `PolymorphicModuleBuilder<Any>.registerXxxRoutes()`（注册本子图下全部 `@Serializable` 路由，包括子 `navigation`、叶子 `destination` 与全部 Overlay 路由），由根 `ui/pages/routes.kt` 统一汇总进 `AppNavSavedStateConfiguration`。

### 2. 多层级模块化 `routes.kt` 完整示例

#### （1）根导航图：`ui/pages/routes.kt`

```kotlin
package top.kagg886.pmf2.ui.pages

import androidx.savedstate.serialization.SavedStateConfiguration
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.ui.pages.login.LoginRoute
import top.kagg886.pmf2.ui.pages.login.LoginScreen
import top.kagg886.pmf2.ui.pages.main.MainRoute
import top.kagg886.pmf2.ui.pages.main.installMainGraph
import top.kagg886.pmf2.ui.pages.main.registerMainRoutes
import top.kagg886.pmf2.util.nav3.controller.navSavedStateConfiguration
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.navGraph
import top.kagg886.pmf2.util.nav3.util.dialog

/**
 * 顶层 val 保存全局 SavedStateConfiguration，汇总所有子图路由。
 * 新增任何 Route（Navigation / Destination / Overlay）都必须同步补入对应 registerXxxRoutes()。
 */
val AppNavSavedStateConfiguration: SavedStateConfiguration = navSavedStateConfiguration {
    // 根级直属页面与全局 Overlay
    subclass(LoginRoute::class)
    subclass(GlobalNoticeDialogRoute::class)

    // 模块化聚合各子图路由
    registerMainRoutes()
}

fun buildAppNavGraph(startDestination: Any = MainRoute): NavGraph = navGraph(
    startDestination = startDestination,
) {
    // 非叶子根作用域：声明 RootViewModel（由 RootScreen 首次传 LocalDatabase 完成实例化）
    registerViewModel<RootViewModel>()

    // 根级全局 Overlay：应用内任意页面均可触发
    dialog<GlobalNoticeDialogRoute> { route ->
        GlobalNoticeDialog(route)
    }

    // 叶子页面：DestinationBuilder 无 registerViewModel，VM 在 LoginScreen 中按需创建
    destination<LoginRoute> {
        content { LoginScreen() }
    }

    // 挂载主业务子图
    installMainGraph()
}
```

#### （2）主框架子图：`ui/pages/main/routes.kt`

```kotlin
package top.kagg886.pmf2.ui.pages.main

import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.PolymorphicModuleBuilder
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.ui.pages.main.home.HomeRoute
import top.kagg886.pmf2.ui.pages.main.home.installHomeGraph
import top.kagg886.pmf2.ui.pages.main.home.registerHomeRoutes
import top.kagg886.pmf2.ui.pages.main.illust.installIllustGraph
import top.kagg886.pmf2.ui.pages.main.illust.registerIllustRoutes
import top.kagg886.pmf2.ui.pages.main.ranking.RankingRoute
import top.kagg886.pmf2.ui.pages.main.ranking.RankingScreen
import top.kagg886.pmf2.ui.pages.main.settings.LogoutConfirmDialog
import top.kagg886.pmf2.ui.pages.main.settings.LogoutConfirmRoute
import top.kagg886.pmf2.ui.pages.main.settings.SettingsRoute
import top.kagg886.pmf2.ui.pages.main.settings.SettingsScreen
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPopupDirection
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder
import top.kagg886.pmf2.util.nav3.util.dialog
import top.kagg886.pmf2.util.nav3.util.drawer

@Serializable
data object MainRoute

fun PolymorphicModuleBuilder<Any>.registerMainRoutes() {
    subclass(MainRoute::class)
    subclass(RankingRoute::class)
    subclass(SettingsRoute::class)
    subclass(LogoutConfirmRoute::class)
    subclass(AccountDrawerRoute::class)

    registerHomeRoutes()
    registerIllustRoutes()
}

fun NavGraphBuilder.installMainGraph() {
    navigation<MainRoute>(startDestination = HomeRoute) {
        // 非叶子层声明 MainViewModel（需 LocalDatabase 时占位注册）
        registerViewModel<MainViewModel>()

        // 容器级 Overlay：MainRoute 下所有子页共享，切勿在子 destination 重复注册同名类
        dialog<LogoutConfirmRoute> { LogoutConfirmDialog() }
        drawer<AccountDrawerRoute>(direction = DrawerSheetPopupDirection.LEFT) {
            AccountDrawerContent()
        }

        installHomeGraph()
        installIllustGraph()

        destination<RankingRoute> {
            content { RankingScreen() }
        }
        destination<SettingsRoute> {
            content { SettingsScreen() }
        }
    }
}
```

#### （3）首页子图与作品子图：`ui/pages/main/home/routes.kt` & `ui/pages/main/illust/routes.kt`

```kotlin
// ui/pages/main/home/routes.kt
package top.kagg886.pmf2.ui.pages.main.home

import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.PolymorphicModuleBuilder
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.ui.component.adaptive.TwoPaneSceneStrategy
import top.kagg886.pmf2.ui.pages.main.home.following.FollowingRoute
import top.kagg886.pmf2.ui.pages.main.home.following.FollowingScreen
import top.kagg886.pmf2.ui.pages.main.home.summary.SummaryRoute
import top.kagg886.pmf2.ui.pages.main.home.summary.SummaryScreen
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder

@Serializable
data object HomeRoute

fun PolymorphicModuleBuilder<Any>.registerHomeRoutes() {
    subclass(HomeRoute::class)
    subclass(SummaryRoute::class)
    subclass(FollowingRoute::class)
}

fun NavGraphBuilder.installHomeGraph() {
    navigation<HomeRoute>(startDestination = SummaryRoute) {
        // 纯无参/单例构造的共享 VM 可直接在 registerViewModel 中提供 initializer
        registerViewModel<HomeViewModel> { HomeViewModel() }

        destination<SummaryRoute>(metadata = TwoPaneSceneStrategy.listPane()) {
            content { route -> SummaryScreen(route) }
        }
        destination<FollowingRoute>(metadata = TwoPaneSceneStrategy.listPane()) {
            content { FollowingScreen() }
        }
    }
}
```

```kotlin
// ui/pages/main/illust/routes.kt
package top.kagg886.pmf2.ui.pages.main.illust

import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.PolymorphicModuleBuilder
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.ui.component.adaptive.TwoPaneSceneStrategy
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailRoute
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailScreen
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustTagEditSheet
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustTagEditSheetRoute
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder
import top.kagg886.pmf2.util.nav3.util.bottomSheet

@Serializable
data class IllustFlowRoute(val entryIllustId: Long)

fun PolymorphicModuleBuilder<Any>.registerIllustRoutes() {
    subclass(IllustFlowRoute::class)
    subclass(IllustDetailRoute::class)
    subclass(IllustTagEditSheetRoute::class)
}

fun NavGraphBuilder.installIllustGraph() {
    navigation<IllustFlowRoute>(startDestination = IllustDetailRoute(illustId = 0L)) {
        // 非叶子层可根据 route 参数直接初始化共享 VM
        registerViewModel<IllustFlowViewModel> { route ->
            IllustFlowViewModel(route as IllustFlowRoute)
        }

        // 叶子层：无 registerViewModel；通过 metadata 参与双栏场景匹配，并可挂载页面私有 Overlay
        destination<IllustDetailRoute>(metadata = TwoPaneSceneStrategy.detailPane()) {
            bottomSheet<IllustTagEditSheetRoute> { sheetRoute ->
                IllustTagEditSheet(sheetRoute)
            }
            content { route -> IllustDetailScreen(route) }
        }
    }
}
```

---

## 三、`controller.transition { ... }` 全量操作范式

所有栈变更都必须写在 `controller.transition { ... }` 事务块内：
- **原子提交与失败回滚**：块内所有修改作用于临时副本，结束时执行 `buildAndValidate()`（校验活跃链末端必为 `DestinationNode`）后才原子提交；若中途抛出异常，原 `NavTree` 保持不变。
- **单次销毁通知**：即使同一事务中连续弹出多个页面与子图，`commit()` 仅汇总 `oldTree.aliveIds() - newTree.aliveIds()` 并触发一次 `onNodesRemoved` 清理对应 `ViewModelStore`。
- **泛型返回值**：`transition<R>` 可直接把 `PopResult` 或布尔状态返回给调用方。

### 1. `NavTransactionScope` 4 大原语与 `NavTransactionUtils` 全量扩展

#### （1）压栈：`push(route)` 与 `pushSingleTop(route)`

```kotlin
import top.kagg886.pmf2.util.nav3.util.pushSingleTop

// 普通压栈：允许连续压入多个不同参数的详情页（如相关推荐作品跳转）
navController.transition {
    push(IllustDetailRoute(illustId = 123456L))
}

// 单顶压栈：
// - 若目标已是当前栈顶叶子：no-op（防连点重复压栈）
// - 若目标已是活跃 Overlay 且在最顶层：no-op
// - 若目标已是活跃 Overlay 但不在最顶层：先 closeOverlay 再 push 置顶（会重建该 Overlay 私有 VM）
navController.transition {
    pushSingleTop(LogoutConfirmRoute)
}
```

#### （2）出栈：`pop(includeAllOverlay = false)` vs `pop(includeAllOverlay = true)` 与 `PopResult`

| 参数 | 语义 | 返回 `PopResult` |
|---|---|---|
| `pop(includeAllOverlay = false)`（默认） | 优先倒序关闭活跃链上首个 `dismissOnBack == true` 的 Overlay；若无可关闭 Overlay，则弹出最深叶子页面（若所在子图仅剩 1 叶则连同容器一并裁剪）；已在根叶时返回 `null` | `PopResult.Overlay(overlay)` / `PopResult.Destination(destination)` / `null` |
| `pop(includeAllOverlay = true)` | **跳过 Overlay 检查直接弹出当前叶子页面**（连同该叶节点上所有 Overlay，含 `dismissOnBack = false`，但**保留非叶祖先节点上的容器级 Overlay**）；若已在根叶且根叶有 Overlay，则清空根叶 Overlay 并返回 `ClearedOverlays` | `PopResult.Destination(destination)` / `PopResult.ClearedOverlays(overlays)` / `null` |

```kotlin
import top.kagg886.pmf2.util.nav3.controller.PopResult

// 1) 系统返回键 / 通用“后退一步”：优先关可返回 Overlay，否则退页
val backResult: PopResult? = navController.transition {
    pop(includeAllOverlay = false)
}
when (backResult) {
    is PopResult.Overlay -> { /* 关闭了顶层弹窗：backResult.overlay.route */ }
    is PopResult.Destination -> { /* 退出了页面：backResult.route */ }
    is PopResult.ClearedOverlays -> { /* 根叶清空了挂靠浮层：backResult.overlayRoutes */ }
    null -> { /* 已到达根叶且无可关闭 Overlay，可交由宿主退出应用 */ }
}

// 2) 页面 TopAppBar 返回按钮：明确退出当前叶页面，无视页面上挂载的浮层
navController.transition {
    pop(includeAllOverlay = true)
}
```

#### （3）回退指定节点：`popUpTo<R>`、`popUpToRoute`、`popWhile`

```kotlin
import top.kagg886.pmf2.util.nav3.util.popUpTo
import top.kagg886.pmf2.util.nav3.util.popUpToRoute
import top.kagg886.pmf2.util.nav3.util.popWhile

// 按类型回退至目标页面（inclusive = false 保留目标本身；不存在返回 false 且不改栈）
navController.transition {
    popUpTo<SummaryRoute>(inclusive = false)
}

// 按具体 Route 实例（含参数）回退至某指定插画详情页
navController.transition {
    popUpToRoute(IllustDetailRoute(illustId = 10001L), inclusive = false)
}

// 条件弹出：只要当前栈顶叶子满足 predicate 就持续弹出（返回全部 PopResult）
navController.transition {
    popWhile(includeAllOverlay = true) { topNode ->
        topNode.route is IllustDetailRoute
    }
}
```

#### （4）替换页与登录切主页：`replace(route)` 与 `popUpTo + push`

```kotlin
import top.kagg886.pmf2.util.nav3.util.clearOverlays
import top.kagg886.pmf2.util.nav3.util.popUpTo
import top.kagg886.pmf2.util.nav3.util.replace

// 内置 replace(route)：等价于 pop(includeAllOverlay = true); push(route)
// 适用于同一父子图内的页面替换（如向导步骤 1 替换为步骤 2）
navController.transition {
    replace(WizardStep2Route)
}

// 登录完成切主页：先弹出 LoginRoute 及其上的全部验证步骤，再压入 MainRoute
// 注意：NavRootRoute 永远至少保留 1 个子节点——
// - 当 LoginRoute 位于其他节点之上（如 Splash -> Login 或 Main -> Login）时，inclusive = true 会彻底移除 LoginRoute；
// - 当 LoginRoute 是根下唯一节点时，popUpTo 保持根非空，随后 push(MainRoute) 压栈成功。
navController.transition {
    clearOverlays()
    popUpTo<LoginRoute>(inclusive = true)
    push(MainRoute)
}
```

#### （5）切入或复用节点：`navigateToOrPopUpTo(route)`

```kotlin
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo

// 若栈中已存在 targetRoute（支持 DestinationNode 与 NavigationNode）则回退至该节点；
// 否则压入栈顶。这是 Tab 切换与全局唯一页跳转的首选扩展。
navController.transition {
    navigateToOrPopUpTo(RankingRoute)
}
```

#### （6）Overlay 精准关闭与清空：`closeOverlay`、`closeOverlay<R>`、`clearOverlays`

```kotlin
import top.kagg886.pmf2.util.nav3.util.clearOverlays
import top.kagg886.pmf2.util.nav3.util.closeOverlay

// 按精确实例关闭（无视 dismissOnBack）
navController.transition {
    closeOverlay(LogoutConfirmRoute)
}

// 按路由类型关闭活跃链上最新匹配的 Overlay（适合带参数的 Overlay）
navController.transition {
    closeOverlay<IllustTagEditSheetRoute>()
}

// 仅清空当前叶节点的全部 Overlay（保留 MainRoute/Root 上的容器级 Overlay）
navController.transition {
    clearOverlays(leafOnly = true)
}

// 清空整条活跃链上的全部 Overlay，但不弹出任何页面节点
navController.transition {
    clearOverlays(leafOnly = false)
}
```

#### （7）原子多步事务跳转与查询辅助

当目标叶子位于尚未激活的子图（例如当前在 `HomeRoute`，要进入 `IllustFlowRoute` 下的 `IllustDetailRoute(999L)`）时，**严禁**直接 `push(IllustDetailRoute(999L))`（父级 `IllustFlowRoute` 未在活跃链上会抛 `IllegalStateException`）。必须在同一 `transition` 中先压入父容器再压入目标页，利用原子提交与失败回滚保证栈一致性：

```kotlin
import top.kagg886.pmf2.util.nav3.controller.NavController
import top.kagg886.pmf2.util.nav3.util.activeChain
import top.kagg886.pmf2.util.nav3.util.activeDestination
import top.kagg886.pmf2.util.nav3.util.activeOverlays
import top.kagg886.pmf2.util.nav3.util.clearOverlays
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.util.replace

// 示例：从任意页面原子跳转到指定作品流中的具体作品详情
fun NavController.openIllustFlowAtomically(illustId: Long) = transition {
    // 事务内可实时查询当前活跃链、当前叶节点、当前活跃 Overlay
    val currentLeaf = activeDestination()
    if (currentLeaf.route == IllustDetailRoute(illustId)) return@transition

    // 1. 清空旧页临时浮层
    clearOverlays(leafOnly = true)
    // 2. 确保父级 MainRoute 处于活跃链
    navigateToOrPopUpTo(MainRoute)
    // 3. 若 IllustFlowRoute 尚未激活，先压入父子图（会自动实例化其 startDestination）
    if (activeChain().none { it.route is IllustFlowRoute }) {
        push(IllustFlowRoute(entryIllustId = illustId))
    }
    // 4. 将自动实例化的占位起点替换为目标作品详情
    replace(IllustDetailRoute(illustId = illustId))
}
```

---

## 四、Tab 与嵌套子图编排模式

### 1. 线性嵌套栈语义与状态归属

`:lib:nav3` 的核心树模型是**线性嵌套栈**（`NavigationNode.children: List<NavNode>`，无独立多分支 `branches`）：
- 假设 `MainRoute.children` 当前为 `[HomeRoute(Summary, Detail), RankingRoute]`；
- 当用户从 `RankingRoute` 切回 `HomeRoute` 并执行 `navigateToOrPopUpTo(HomeRoute)` 时，`RankingRoute` 会被**弹出并销毁其子图及叶子的 `ViewModel`**；
- **架构推论**：凡是需要跨 Tab 持久保留的状态（当前登录用户资料、未读通知计数、跨 Tab 共享的筛选条件或缓存列表），必须提升至公共祖先 `MainRoute` 的 `registerViewModel<MainViewModel>()` 中，**不要**寄望于被切走的 Tab 叶子 VM 常驻内存。

### 2. 结合层级壳层与 `controller.currentChain` 的 Tab 编排范例

参考 `lib/nav3/demo/DemoApp.kt`，在 `MainScreen` 壳层中直接读取 `controller.currentChain` 判定当前高亮 Tab 与子栈深度，并区分“再次点击当前 Tab 回顶”与“切换其他 Tab”：

```kotlin
package top.kagg886.pmf2.ui.pages.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.ui.pages.RootScreen
import top.kagg886.pmf2.ui.pages.main.home.HomeRoute
import top.kagg886.pmf2.ui.pages.main.home.summary.SummaryRoute
import top.kagg886.pmf2.ui.pages.main.ranking.RankingRoute
import top.kagg886.pmf2.ui.pages.main.settings.SettingsRoute
import top.kagg886.pmf2.util.nav3.tree.NavigationNode
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.util.popUpTo
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

private data class MainTabSpec(
    val route: Any,
    val label: String,
)

private val MainTabs = listOf(
    MainTabSpec(route = HomeRoute, label = "首页"),
    MainTabSpec(route = RankingRoute, label = "排行"),
    MainTabSpec(route = SettingsRoute, label = "设置"),
)

@Composable
fun MainScreen(content: @Composable () -> Unit) = RootScreen {
    val db = LocalDatabase.current
    val controller = LocalNavController.current

    // 跨 Tab 共享状态：绑定在 MainRoute 的 NavigationNode 作用域中
    val mainModel = viewModel<MainViewModel> { MainViewModel(db) }
    // （此处按 mvi-patterns.md 规范独占 mainModel.collectSideEffect { ... }）

    // 从活跃链读取当前 MainRoute 节点与直接激活的子 Tab 路由
    val mainNode = controller.currentChain
        .filterIsInstance<NavigationNode>()
        .firstOrNull { it.route == MainRoute }
    val activeTabRoute = mainNode?.activeChild?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                MainTabs.forEach { tab ->
                    val selected = activeTabRoute == tab.route
                    // 若该 Tab 是嵌套子图（如 HomeRoute），读取其当前栈深度以决定是否显示角标
                    val tabStackDepth = mainNode?.children
                        ?.filterIsInstance<NavigationNode>()
                        ?.lastOrNull { it.route == tab.route }
                        ?.children?.size ?: 0

                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            controller.transition {
                                if (selected) {
                                    // 再次点击当前已选中 Tab：回退至该 Tab 的根首页
                                    when (tab.route) {
                                        HomeRoute -> popUpTo<SummaryRoute>(inclusive = false)
                                        RankingRoute -> popUpTo<RankingRoute>(inclusive = false)
                                        SettingsRoute -> popUpTo<SettingsRoute>(inclusive = false)
                                    }
                                } else {
                                    // 切换至其他 Tab：栈内已有则回退，否则压入
                                    navigateToOrPopUpTo(tab.route)
                                }
                            }
                        },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (tabStackDepth > 1) {
                                        Badge { Text("$tabStackDepth") }
                                    }
                                },
                            ) {
                                Text(tab.label.take(1))
                            }
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            content()
        }
    }
}
```

> 子页面遵循层级壳层嵌套：`SummaryScreen` 内部调用 `HomeScreen { ... }` → `HomeScreen` 内部调用 `MainScreen { ... }` → `MainScreen` 内部调用 `RootScreen { ... }`。每层 `XxxScreen` 仅消费自身 ViewModel 的 `SideEffect`。

---

## 五、自适应多栏布局与多平台安全区

### 1. 基于 `NavHost(sceneStrategies)` + `destination(metadata)` 的双栏场景扩展

`NavHost` 会把 `destination<R>(metadata = ...)` 透传至 `NavEntry.metadata`，并将 `sceneStrategies` 列表直接交给底层 `NavDisplay`。在平板/桌面宽屏下，只需实现自定义 `SceneStrategy<Any>` 并置于 `SinglePaneSceneStrategy()` 之前，即可在不改动页面内部导航调用的前提下自动呈现**列表-详情双栏**：

```kotlin
package top.kagg886.pmf2.ui.component.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope

class TwoPaneSceneStrategy(
    private val windowWidth: Dp,
    private val breakpoint: Dp = 840.dp,
) : SceneStrategy<Any> {

    override fun SceneStrategyScope<Any>.calculateScene(
        entries: List<NavEntry<Any>>,
    ): Scene<Any>? {
        if (windowWidth < breakpoint || entries.size < 2) return null

        val detailEntry = entries.last()
        val listEntry = entries[entries.lastIndex - 1]

        val isDetail = detailEntry.metadata[ROLE_KEY] == ROLE_DETAIL
        val isList = listEntry.metadata[ROLE_KEY] == ROLE_LIST
        if (!isList || !isDetail) return null

        return TwoPaneScene(
            key = listEntry.contentKey to detailEntry.contentKey,
            listEntry = listEntry,
            detailEntry = detailEntry,
            previousEntries = entries.dropLast(1),
        )
    }

    companion object {
        private const val ROLE_KEY = "pmf.pane.role"
        private const val ROLE_LIST = "list"
        private const val ROLE_DETAIL = "detail"

        fun listPane(): Map<String, Any> = mapOf(ROLE_KEY to ROLE_LIST)
        fun detailPane(): Map<String, Any> = mapOf(ROLE_KEY to ROLE_DETAIL)
    }
}

private class TwoPaneScene(
    override val key: Any,
    private val listEntry: NavEntry<Any>,
    private val detailEntry: NavEntry<Any>,
    override val previousEntries: List<NavEntry<Any>>,
) : Scene<Any> {
    override val entries: List<NavEntry<Any>> = listOf(listEntry, detailEntry)

    override val content: @Composable () -> Unit = {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(0.42f).fillMaxHeight()) {
                listEntry.Content()
            }
            VerticalDivider()
            Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
                detailEntry.Content()
            }
        }
    }
}
```

在 `App()` 中结合容器可用宽度接入 `NavHost`：

```kotlin
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation3.scene.SinglePaneSceneStrategy
import top.kagg886.pmf2.ui.component.adaptive.TwoPaneSceneStrategy
import top.kagg886.pmf2.util.nav3.ui.NavHost

BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val strategies = remember(maxWidth) {
        listOf(
            TwoPaneSceneStrategy(windowWidth = maxWidth),
            SinglePaneSceneStrategy(),
        )
    }
    NavHost(
        controller = controller,
        sceneStrategies = strategies,
        modifier = Modifier.fillMaxSize(),
    )
}
```

### 2. 多平台窗口约束、安全区（`WindowInsets`）与响应式断点

当前三端宿主的硬性窗口前提：
- **Android**：已开启 `enableEdgeToEdge()`，内容默认延伸至状态栏与手势导航条之下；
- **iOS**：`ComposeView().ignoresSafeArea(.all)`，内容默认铺满刘海屏与底部 Home Indicator 区域；
- **Desktop（JVM）**：支持自由缩放窗口，最小窗口尺寸 **`350.dp × 600.dp`**。

#### 必须遵守的 4 条布局准则

1. **以窗口宽度断点为主，`Platform.current` 仅做平台微调**：
   - 桌面端窗口缩窄至 `350.dp` 时必须自动退化为单栏紧凑模式（底栏 `NavigationBar`），**禁止**用 `Platform.current is Platform.Desktop` 硬编码强行展开固定宽度侧边抽屉导致内容区被挤爆。
   - 推荐宽度断点：
     - `< 600.dp`（Compact）：底部 `NavigationBar` + 单栏；
     - `600.dp ..< 840.dp`（Medium）：左侧 `NavigationRail` + 单栏；
     - `>= 840.dp`（Expanded）：左侧 `NavigationRail` 或 `PermanentNavigationDrawer` + `TwoPaneSceneStrategy` 双栏。
2. **`WindowInsets` 默认透传与单次消费**：
   - 使用 Material3 `Scaffold` 时，外层壳层与内层页面避免重复叠加 `statusBarsPadding()` / `navigationBarsPadding()`；
   - 嵌套 `Scaffold` 场景下，内层 `Scaffold` 显式传 `contentWindowInsets = WindowInsets(0, 0, 0, 0)`，或把外层 `innerPadding` 传给列表的 `contentPadding`（而非外层容器硬裁切），确保列表滚动可自然穿过透明导航条。
3. **输入法与全屏页面**：
   - 含表单输入框的页面/底部弹层统一附加 `Modifier.imePadding()`；
   - 大图浏览器等脱离 `Scaffold` 的全屏页，HUD 工具栏必须手动施加 `Modifier.statusBarsPadding()` 与 `Modifier.navigationBarsPadding()`（或 `Modifier.safeDrawingPadding()`），避免与 iOS 刘海或 Android 手势条重叠。
4. **平台差异分支仅通过 `top.kagg886.pmf2.util.Platform.current`**：

```kotlin
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.kagg886.pmf2.util.Platform
import top.kagg886.pmf2.util.current

enum class WindowWidthClass { COMPACT, MEDIUM, EXPANDED }

@Composable
fun AdaptiveMainChrome(
    bottomBar: @Composable () -> Unit,
    railBar: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val widthClass = when {
            maxWidth >= 840.dp -> WindowWidthClass.EXPANDED
            maxWidth >= 600.dp -> WindowWidthClass.MEDIUM
            else -> WindowWidthClass.COMPACT
        }
        // 示例：仅在桌面端且非极窄窗下微调交互（如启用右键/悬浮工具条），布局结构仍由 widthClass 驱动
        val isDesktopHost = Platform.current is Platform.Desktop

        when (widthClass) {
            WindowWidthClass.COMPACT -> {
                // Android Phone / iPhone / Desktop 缩窄至 350x600 均走此分支
                CompactScaffold(bottomBar = bottomBar, content = content)
            }
            WindowWidthClass.MEDIUM, WindowWidthClass.EXPANDED -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    railBar()
                    // isDesktopHost 可按需控制桌面端快捷键提示或常驻滚动条
                    ExpandedContentHost(enableDesktopScrollbar = isDesktopHost, content = content)
                }
            }
        }
    }
}
```
