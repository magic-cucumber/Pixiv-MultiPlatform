# Overlay 路由化弹窗与链式作用域 ViewModel 规范

本文档定义 `Pixiv-MultiPlatform`（`top.kagg886.pmf2.ui.pages`）中基于 `:lib:nav3` 的 Overlay 分层挂载、4 类标准 Overlay 实现、链式作用域 `ViewModel` 解析规则，以及符合 Orbit MVI 单向数据流的跨页 / Overlay 返回值传递范式。

---

## 1. Overlay 分层挂载规则与选型

在 `:lib:nav3` 中，所有弹窗、底部表单、侧滑抽屉与全局浮层均作为 **Overlay 路由** 注册在导航树节点上，而非在页面内用 `var showDialog by remember { mutableStateOf(false) }` 局部控制。所有 Overlay 路由类必须标注 `@Serializable`。

### 1.1 容器级挂载 vs 页面私有挂载

`NavGraphBuilder`（对应 `navGraph` 根与 `navigation<R>`）和 `DestinationBuilder`（对应 `destination<R>`）均继承自 `OverlayGraphBuilder`，可按生命周期归属选择挂载层级：

| 维度 | 容器级（`navGraph` Root / `navigation<MainRoute>`） | 页面私有级（`destination<IllustDetailRoute>`） |
|---|---|---|
| **可见范围** | 只要该容器仍在当前活跃链 `activeChain()` 上，跨子页面切换持续可见 | 仅在当前叶子页面处于栈顶时可见；被新页面压栈时临时隐藏（`visible = false`），返回后自动恢复 |
| **销毁时机** | 仅当所属容器出栈或显式关闭时销毁 | 所属 `destination` 出栈时同步销毁并清理其私有 VM |
| **`LocalNavScopeChain`** | `[Overlay自身, 容器节点, ..., NavRootRoute]`（**不含**当前叶子页面） | `[Overlay自身, 叶子节点, ..., 容器节点, NavRootRoute]`（可直接复用叶子页 VM） |
| **典型 Pixiv 场景** | 退出登录确认框（`LogoutConfirmRoute`）、主列表筛选抽屉（`IllustFilterDrawerRoute`）、跨页下载进度条（`DownloadBannerRoute`） | 插画详情标签编辑面板（`IllustTagEditSheetRoute`）、详情页单页确认弹窗 |

> **源码依据**：`OverlayHost.kt` 通过 `ownerPrefixChain(activeChain, instance.ownerNodeId)` 为 Overlay 构建作用域链，因此挂载在 `MainRoute` 的 Overlay 无法通过链式查找访问某个叶子 `destination` 的私有 VM。

### 1.2 `push(overlayRoute)` 挂载查找机制与禁止重复注册红线

- **最近祖先匹配**：执行 `controller.transition { push(overlayRoute) }` 时，`NavGraph.findOverlayOwnerInChain(chain, route::class)` 会从当前 `activeChain()` 的叶子向根倒序查找，将 Overlay **恒定挂载到最近一个注册了该 `route::class` 的节点**。
- **不支持定向指定 Owner**：`NavTransactionScope.push(route: Any)` 不提供 `ownerNodeId` 参数。
- **架构红线**：已在 `navGraph` Root 或 `navigation<ParentRoute>` 注册的容器级 Overlay 路由类，**严禁**在任何子 `destination` 上重复注册同名路由类；否则在子页调用 `push` 时会被子页截胡，导致容器级 Overlay 退化为页面私有并随子页出栈意外销毁。
- **叠放顺序**：活跃链上所有 Overlay 统一按 `(timestamp, id)` 升序渲染，后压入的 Overlay 始终显示在最顶层。

### 1.3 `pushSingleTop(overlayRoute)` 的置顶重建语义

优先使用 `top.kagg886.pmf2.util.nav3.util.pushSingleTop` 打开 Overlay 防止连点重复弹窗，但必须了解其精确行为（`NavTransactionUtils.kt`）：

1. **已在最顶层**（`activeOverlays().last().route == route`）：幂等忽略，不做任何变更。
2. **已存在但非最顶层**（下方被其他 Overlay 遮挡）：内部先执行 `closeOverlay(route)`，再执行 `push(route)` 以置顶。
   - **副作用**：会生成全新的 `OverlayInstance.id` 与 `timestamp`，`NavController.commit` 会同步对旧 `id` 调用 `vmProvider.clearKey(oldId)`，**触发旧 Overlay 私有 VM 的 `onCleared()` 并重建新实例**。
   - **规范要求**：常驻或可能被其他弹窗盖住的 Overlay，不可依赖其私有 VM 持久保存不可丢失的业务状态；应将共享状态托管给所属容器的共享 `BaseViewModel`。

---

## 2. 4 种标准 Overlay 完整代码示例

内置的 `dialog`、`bottomSheet`、`drawer` 扩展均位于 `top.kagg886.pmf2.util.nav3.util`（`NavRouteUtils.kt`），对应 MD3 脚手架组件位于 `top.kagg886.pmf2.util.nav3.components`。

### 2.1 MD3 Dialog（以退出登录确认框为例）

适用于短流程二次确认、轻量提示。`dialog<R>()` 内部自动包裹 `DialogOverlayContainer`，统一接管半透明遮罩（`alpha = 0.32f`）、`0.92f -> 1f` 缩放淡入淡出、点击外部关闭、预测性返回手势与 320ms 退场动画。

**1) 路由与注册（`ui/pages/main/routes.kt`）**

```kotlin
package top.kagg886.pmf2.ui.pages.main

import kotlinx.serialization.Serializable
import top.kagg886.pmf2.ui.pages.main.logout_confirm.LogoutConfirmDialog
import top.kagg886.pmf2.ui.pages.main.logout_confirm.LogoutConfirmRoute
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder
import top.kagg886.pmf2.util.nav3.util.dialog

@Serializable
data object MainRoute

fun NavGraphBuilder.installMainGraph() {
    navigation<MainRoute>(startDestination = HomeRoute) {
        registerViewModel<MainViewModel>()

        dialog<LogoutConfirmRoute>(
            dismissOnBack = true,
            dismissOnClickOutside = true,
        ) { route ->
            LogoutConfirmDialog(route)
        }

        // 其他子图与页面注册...
    }
}
```

**2) 弹窗实现（`ui/pages/main/logout_confirm/screen.kt`）**

```kotlin
package top.kagg886.pmf2.ui.pages.main.logout_confirm

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.serialization.Serializable
import top.kagg886.pmf2.ui.pages.main.MainViewModel
import top.kagg886.pmf2.util.nav3.components.DialogPageScaffold
import top.kagg886.pmf2.util.nav3.ui.OverlayScope
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data class LogoutConfirmRoute(val accountName: String)

@Composable
fun OverlayScope.LogoutConfirmDialog(route: LogoutConfirmRoute) {
    // 复用祖先 MainRoute 作用域的 MainViewModel，不收集其 SideEffect
    val mainVm: MainViewModel = viewModel()

    DialogPageScaffold(
        icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
        title = { Text("退出当前 Pixiv 账号") },
        text = { Text("确定退出账号「${route.accountName}」？本地离线缓存不会自动删除。") },
        dismissButton = {
            TextButton(onClick = ::dismiss) {
                Text("取消")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    mainVm.logout()
                    dismiss()
                },
            ) {
                Text("确认退出")
            }
        },
    )
}
```

**3) 触发打开（在 `MainScreen` 的 `collectSideEffect` 或设置页操作中）**

```kotlin
val controller = LocalNavController.current
controller.transition {
    pushSingleTop(LogoutConfirmRoute(accountName = user.name))
}
```

---

### 2.2 MD3 BottomSheet（以插画标签编辑面板为例）

适用于含列表/表单/多档展开需求的底部操作面板。`BottomSheetPageScaffoldScope` 提供三个核心能力：
- `Modifier.matchContent()`：动态测量容器高度以匹配当前**实时可见区域**（半展与全展过渡期间自动随拖拽高度伸缩），**强烈建议加在含 `LazyColumn` 与底部操作栏的内容根 `Column` 上**，避免半展态时底部按钮被推出屏幕外；
- `close()`：**逐档收起**（`Expanded -> PartiallyExpanded -> Hidden`），仅到达 `Hidden` 时才触发 `dismiss()`，且受 `popupTypeChangeRequest` 约束；
- `dismiss()`：**立即关闭**，无视当前档位直接播放 320ms 收起动画并移除 Overlay。

#### 参数硬约束（违反会直接抛出 `IllegalArgumentException`）

依据 `bottomsheet.md3.kt` 运行时 `require` 校验：
1. `initialPopupType != SheetPosition.Hidden`（严禁传入 `Hidden`）；
2. `popupTypeChangeRequest(SheetPosition.Expanded)` **必须始终返回 `true`**；
3. `maxExpandedHeight == Dp.Unspecified || maxExpandedHeight > 0.dp`；
4. 若内容最大高度 `<= 屏幕高度的一半`，系统自动省略 `PartiallyExpanded` 锚点并直接回落到 `Expanded`。

#### 用法 A：标准静态档位注册（`bottomSheet<R>()`）

当档位策略在建图期即可确定（如默认全允许，或静态禁止停留在半展态 `{ it != SheetPosition.PartiallyExpanded }`）时，直接使用 `bottomSheet<R>()`：

```kotlin
// ui/pages/main/illust/routes.kt
package top.kagg886.pmf2.ui.pages.main.illust

import androidx.compose.ui.unit.dp
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailRoute
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailScreen
import top.kagg886.pmf2.ui.pages.main.illust.detail.tag_edit.IllustTagEditSheet
import top.kagg886.pmf2.ui.pages.main.illust.detail.tag_edit.IllustTagEditSheetRoute
import top.kagg886.pmf2.util.nav3.components.SheetPosition
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder
import top.kagg886.pmf2.util.nav3.util.bottomSheet

fun NavGraphBuilder.installIllustDetailDestination() {
    destination<IllustDetailRoute> {
        // 挂载在叶子 destination 上：页面私有，可直接复用 IllustDetailViewModel
        bottomSheet<IllustTagEditSheetRoute>(
            maxExpandedHeight = 640.dp,
            initialPopupType = SheetPosition.PartiallyExpanded,
            popupTypeChangeRequest = { target ->
                // 静态约束示例：允许 Expanded / PartiallyExpanded / Hidden（必须保证 Expanded 为 true）
                target == SheetPosition.Expanded ||
                    target == SheetPosition.PartiallyExpanded ||
                    target == SheetPosition.Hidden
            },
        ) { route ->
            IllustTagEditSheet(route)
        }

        content { route ->
            IllustDetailScreen(route)
        }
    }
}
```

#### 用法 B：提交中动态拦截关闭与降档（读取 VM 动态状态）

> **关键机制说明**：`bottomSheet<R>()` 的 `popupTypeChangeRequest` 在建图期传入，不在 `@Composable` 作用域内，无法读取 `collectAsState()`；若使用 `overlay(dismissOnBack = true)`，当 `BottomSheetPageScaffold` 拦截返回键（`closeTarget() == null`）时，返回事件会穿透到 `OverlayHost` 兜底处理器；而若仅将 `overlay(dismissOnBack = false)` 且在提交中禁用 `BottomSheetPageScaffold` 的 `dismissOnBack`，此时 `BottomSheetPageScaffold` 与 `OverlayHost` 的 `NavigationBackHandler` 均处于禁用态，系统返回事件会继续穿透到 `NavDisplay.onBack`（`pop(includeAllOverlay = true)`），导致在非根叶页面（如 `IllustDetailRoute`）上直接弹出宿主页面并销毁正在提交的 BottomSheet。
>
> 因此，当需要依据 VM 动态状态（如 `state.isSubmitting`）**实时拦截拖拽关闭、点击遮罩、降档和系统返回键**时，应在 `routes.kt` 中使用 `overlay<R>(dismissOnBack = false)`，在 `screen.kt` 中直接调用公开的 `OverlayScope.BottomSheetPageScaffold(...)`（其内部已用 `rememberUpdatedState(popupTypeChangeRequest)` 支持响应式更新），并补充一个 `isBackEnabled = visible && isSubmitting` 的空操作 `NavigationBackHandler` 吞噬提交期返回事件：

**1) `routes.kt` 注册**

```kotlin
destination<IllustDetailRoute> {
    overlay<IllustTagEditSheetRoute>(
        dismissOnBack = false, // 交由内部 BottomSheetPageScaffold 按 isSubmitting 动态控制返回键
        enter = EnterTransition.None,
        exit = ExitTransition.None,
    ) { route ->
        IllustTagEditSheetHost(route)
    }

    content { route ->
        IllustDetailScreen(route)
    }
}
```

**2) `screen.kt` 实现（`ui/pages/main/illust/detail/tag_edit/screen.kt`）**

```kotlin
package top.kagg886.pmf2.ui.pages.main.illust.detail.tag_edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import org.orbitmvi.orbit.compose.collectSideEffect
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.util.nav3.components.BottomSheetPageScaffold
import top.kagg886.pmf2.util.nav3.components.BottomSheetPageScaffoldScope
import top.kagg886.pmf2.util.nav3.components.SheetPosition
import top.kagg886.pmf2.util.nav3.ui.OverlayScope
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data class IllustTagEditSheetRoute(val illustId: Long)

// 对应用法 A（bottomSheet<R>）：直接以 BottomSheetPageScaffoldScope 为接收者
@Composable
fun BottomSheetPageScaffoldScope.IllustTagEditSheet(route: IllustTagEditSheetRoute) {
    val db = LocalDatabase.current
    val vm = viewModel(key = "tag-edit:${route.illustId}") {
        IllustTagEditViewModel(route.illustId, db)
    }
    val state by vm.collectAsState()
    vm.collectSideEffect { effect ->
        when (effect) {
            IllustTagEditEffect.Saved -> dismiss()
        }
    }
    IllustTagEditSheetContent(state = state, onSave = vm::saveTags)
}

private data class SubmittingSheetBackInfo(val overlayId: String) : NavigationEventInfo()

// 对应用法 B（overlay<R>(dismissOnBack = false)）：按动态提交态拦截关闭、降档与系统返回键
@Composable
fun OverlayScope.IllustTagEditSheetHost(route: IllustTagEditSheetRoute) {
    val db = LocalDatabase.current
    // 面板私有 VM（收集自身 SideEffect）
    val vm = viewModel(key = "tag-edit:${route.illustId}") {
        IllustTagEditViewModel(route.illustId, db)
    }
    val state by vm.collectAsState()
    val isSubmitting = state is IllustTagEditState.Submitting

    // 提交期间吞噬系统返回事件，防止穿透到 NavDisplay.onBack 误弹宿主页面
    NavigationBackHandler(
        state = rememberNavigationEventState(SubmittingSheetBackInfo(overlayId)),
        isBackEnabled = visible && isSubmitting,
        onBackCompleted = {},
    )

    BottomSheetPageScaffold(
        maxExpandedHeight = 640.dp,
        initialPopupType = SheetPosition.PartiallyExpanded,
        dismissOnBack = !isSubmitting,
        dismissOnClickOutside = !isSubmitting,
        popupTypeChangeRequest = { target ->
            // 硬约束：SheetPosition.Expanded 必须恒返回 true
            if (isSubmitting) target == SheetPosition.Expanded else true
        },
    ) {
        vm.collectSideEffect { effect ->
            when (effect) {
                IllustTagEditEffect.Saved -> dismiss() // 提交成功后立即关闭（无视当前档位）
            }
        }
        IllustTagEditSheetContent(
            state = state,
            onSave = vm::saveTags,
        )
    }
}

@Composable
private fun BottomSheetPageScaffoldScope.IllustTagEditSheetContent(
    state: IllustTagEditState,
    onSave: (List<String>) -> Unit,
) {
    val isSubmitting = state is IllustTagEditState.Submitting
    val selected = remember(state.availableTags) {
        mutableStateListOf<String>().apply { addAll(state.initialSelectedTags) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .matchContent() // 始终贴合当前可见高度，半展态不裁切底部按钮
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("编辑收藏标签", style = MaterialTheme.typography.titleMedium)

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(state.availableTags, key = { it }) { tag ->
                val checked = tag in selected
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = checked,
                        enabled = !isSubmitting,
                        onCheckedChange = { if (it) selected.add(tag) else selected.remove(tag) },
                    )
                    Text(tag, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            OutlinedButton(
                enabled = !isSubmitting,
                onClick = ::close, // 逐档收起：Expanded -> PartiallyExpanded -> Hidden
            ) {
                Text("收起")
            }
            OutlinedButton(
                enabled = !isSubmitting,
                onClick = ::dismiss, // 直接关闭，不经过中间档位
            ) {
                Text("取消")
            }
            Button(
                enabled = !isSubmitting,
                onClick = { onSave(selected.toList()) },
            ) {
                Text(if (isSubmitting) "保存中..." else "保存")
            }
        }
    }
}
```

**3) 触发打开（在 `IllustDetailScreen` 中）**

```kotlin
val controller = LocalNavController.current
controller.transition {
    pushSingleTop(IllustTagEditSheetRoute(illustId = route.illustId))
}
```

---

### 2.3 MD3 Drawer（以右侧插画筛选抽屉为例）

适用于侧滑导航面板或右侧筛选面板。`drawer<R>()` 宽度自动限制在 `240.dp..360.dp`，支持水平滑动关闭、点击外部遮罩关闭、预测性返回与贴边安全区适配；`DrawerSheetPageScaffoldScope` 提供 `close()` 方法触发平滑收起。

**1) 路由与注册（`ui/pages/main/illust/routes.kt`）**

```kotlin
package top.kagg886.pmf2.ui.pages.main.illust

import kotlinx.serialization.Serializable
import top.kagg886.pmf2.ui.pages.main.illust.filter.IllustFilterDrawer
import top.kagg886.pmf2.ui.pages.main.illust.filter.IllustFilterDrawerRoute
import top.kagg886.pmf2.ui.pages.main.illust.list.IllustListRoute
import top.kagg886.pmf2.ui.pages.main.illust.list.IllustListScreen
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPopupDirection
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder
import top.kagg886.pmf2.util.nav3.util.drawer

@Serializable
data object IllustSectionRoute

fun NavGraphBuilder.installIllustSectionGraph() {
    navigation<IllustSectionRoute>(startDestination = IllustListRoute) {
        registerViewModel<IllustSectionViewModel>()

        drawer<IllustFilterDrawerRoute>(
            direction = DrawerSheetPopupDirection.RIGHT,
            dismissOnBack = true,
            dismissOnClickOutside = true,
        ) {
            IllustFilterDrawer()
        }

        destination<IllustListRoute> {
            content { IllustListScreen() }
        }
    }
}
```

**2) 抽屉实现（`ui/pages/main/illust/filter/screen.kt`）**

```kotlin
package top.kagg886.pmf2.ui.pages.main.illust.filter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import top.kagg886.pmf2.ui.pages.main.illust.IllustFilter
import top.kagg886.pmf2.ui.pages.main.illust.IllustSectionViewModel
import top.kagg886.pmf2.ui.pages.main.illust.IllustSortMode
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPageScaffoldScope
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data object IllustFilterDrawerRoute

@Composable
fun DrawerSheetPageScaffoldScope.IllustFilterDrawer() {
    val sectionVm: IllustSectionViewModel = viewModel()
    val state by sectionVm.collectAsState()

    // 表单草稿留在 UI 层；祖先筛选项变更时同步重置草稿
    var draft by remember(state.filter) { mutableStateOf(state.filter) }

    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("插画筛选", style = MaterialTheme.typography.titleMedium)
        HorizontalDivider()

        Text("排序方式", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IllustSortMode.entries.forEach { mode ->
                FilterChip(
                    selected = draft.sortMode == mode,
                    onClick = { draft = draft.copy(sortMode = mode) },
                    label = { Text(mode.label) },
                )
            }
        }

        FilterChip(
            selected = draft.hideAiGenerated,
            onClick = { draft = draft.copy(hideAiGenerated = !draft.hideAiGenerated) },
            label = { Text("隐藏 AI 作品") },
        )

        Spacer(modifier = Modifier.weight(1f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = ::close,
                modifier = Modifier.weight(1f),
            ) {
                Text("取消")
            }
            Button(
                onClick = { sectionVm.applyFilter(draft) }, // 由祖先 VM 决定状态刷新与关闭抽屉
                modifier = Modifier.weight(1f),
            ) {
                Text("应用")
            }
        }
    }
}
```

**3) 触发打开**

```kotlin
controller.transition {
    pushSingleTop(IllustFilterDrawerRoute)
}
```

---

### 2.4 自定义非模态浮层 / Banner（以下载进度横幅为例）

当浮层**不应阻断底层页面交互**（例如顶部下载进度横幅、画中画迷你播放器、全局网络异常条）时，裸用 `overlay<R>(dismissOnBack = false, enter = ..., exit = ...)`，**切勿**在全屏 `Box` 上添加 `clickable` / `pointerInput` 拦截事件。

**1) 路由与注册（`ui/pages/routes.kt`）**

```kotlin
package top.kagg886.pmf2.ui.pages

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import top.kagg886.pmf2.ui.pages.download_banner.DownloadBannerOverlay
import top.kagg886.pmf2.ui.pages.download_banner.DownloadBannerRoute
import top.kagg886.pmf2.ui.pages.main.MainRoute
import top.kagg886.pmf2.ui.pages.main.installMainGraph
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.navGraph

fun buildAppNavGraph(): NavGraph = navGraph(startDestination = MainRoute) {
    registerViewModel<RootViewModel>()

    // 挂载在 navGraph Root：跨所有子图常驻，不截获返回键
    overlay<DownloadBannerRoute>(
        dismissOnBack = false,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
    ) { route ->
        DownloadBannerOverlay(route)
    }

    installMainGraph()
}
```

**2) 浮层实现（`ui/pages/download_banner/screen.kt`）**

```kotlin
package top.kagg886.pmf2.ui.pages.download_banner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import top.kagg886.pmf2.ui.pages.RootViewModel
import top.kagg886.pmf2.util.nav3.ui.OverlayScope
import top.kagg886.pmf2.util.nav3.util.closeOverlay
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data class DownloadBannerRoute(val taskId: String)

@Composable
fun OverlayScope.DownloadBannerOverlay(route: DownloadBannerRoute) {
    val controller = LocalNavController.current
    // 进度状态托管在 RootViewModel，避免非模态 Overlay 重建丢状态
    val rootVm: RootViewModel = viewModel()
    val state by rootVm.collectAsState()
    val progress = state.downloadTasks[route.taskId] ?: 0f

    // 关键：外层 Box 不铺遮罩、不加 clickable/pointerInput，所有空白区触摸直接穿透到底层页面
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            tonalElevation = 6.dp,
            shadowElevation = 4.dp,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("正在导出原图 #${route.taskId}", style = MaterialTheme.typography.labelLarge)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(
                    onClick = {
                        // 既可在浮层内部也可在任意外部壳层通过 closeOverlay<R>() 关闭
                        controller.transition { closeOverlay<DownloadBannerRoute>() }
                    },
                ) {
                    Text("隐藏")
                }
            }
        }
    }
}
```

**3) 触发打开与外部关闭**

```kotlin
// 打开（不阻断底层操作）
controller.transition {
    pushSingleTop(DownloadBannerRoute(taskId = "illust-12345"))
}

// 任务完成后由 RootScreen 的 SideEffect 从外部关闭（无视 dismissOnBack = false）
controller.transition {
    closeOverlay<DownloadBannerRoute>()
}
```

---

### 2.5 `onRemove` 与退场期生命周期红线（必读）

1. **内置 MD3 组件严禁再次调用 `onRemove { ... }`**
   - `dialog()`、`bottomSheet()`、`drawer()` 内部均已通过 `SideEffect { onRemove { ... } }` 接管 320ms 收起动画与预测性返回衔接。
   - `OverlayScopeImpl.onRemove` 为单回调槽覆盖写入（`tracked.onRemoveCallback = block`），若在业务内容中再次调用 `onRemove`，会**直接覆盖内置收起动画**，造成弹窗瞬间闪灭或动画卡死。
2. **自定义 `overlay()` 的 `onRemove` 严禁依赖 Overlay 私有 VM**
   - 当 Overlay 被关闭时，`NavController.commit` 会**立即同步**执行 `vmProvider.clearKey(overlay.id)`，随后 `OverlayHostContainer` 才在 `LaunchedEffect` 中依次等待 `onRemove()` 与 `AnimatedVisibility` 退场完成。
   - 这意味着 `onRemove { ... }` 执行时，该 Overlay 私有 VM 的 `viewModelScope` **已被取消**。
   - 若自定义 `overlay()` 需要编写 `onRemove { ... }`，挂起块内只能驱动 Compose 本地动画状态（如 `Animatable`），严禁启动私有 VM 协程或调用依赖私有 `viewModelScope` 的方法。

---

## 3. 链式作用域 ViewModel 完整指南

### 3.1 强制导入规则

在所有页面与 Overlay 中，获取 `ViewModel` **必须**使用 `:lib:nav3` 提供的链式解析扩展：

```kotlin
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel
```

**严禁**导入 `androidx.lifecycle.viewmodel.compose.viewModel`，否则只会读到单一 `LocalViewModelStoreOwner`，完全绕过 `LocalNavScopeChain` 与 `registerViewModel` 声明绑定。

### 3.2 3 阶段解析机制图解

当调用 `viewModel<VM>(key = ...)` 且未显式指定 `viewModelStoreOwner` / `scope` 时，`NavViewModel.kt` 沿 `LocalNavScopeChain.current`（顺序：**当前节点 -> 父容器 -> ... -> `NavRootRoute`**；若当前为 Overlay，则 `chain[0]` 是 Overlay 自身，`chain[1]` 是其 owner 节点）依次执行三阶段解析：

```mermaid
flowchart TD
    A["调用 nav3.viewmodel.viewModel(key)"] --> B{"是否显式传入 viewModelStoreOwner 或 scope"}
    B -- "是" --> Direct["直接在该指定 Owner 上 getOrCreate 并 markPresent"]
    B -- "否" --> P1["Pass 1: 沿 LocalNavScopeChain 由近及远查 navScopeRegistry.contains(modelClass, key)"]
    P1 -- "命中" --> R1["复用该节点已有实例（自动共享祖先 VM）"]
    P1 -- "未命中" --> P2["Pass 2: 沿 LocalNavScopeChain 由近及远查 entry.declaredViewModels[modelClass]"]
    P2 -- "命中" --> R2["在声明该 VM 的祖先 Owner 上创建并 markPresent（优先级: 调用处 factory > 声明 factory > 声明 initializer > 默认工厂）"]
    P2 -- "未命中" --> P3["Pass 3: 兜底落到 chain.first().viewModelStoreOwner（当前页面或 Overlay 私有存储）"]
```

### 3.3 非叶子层 vs 叶子层明确分工

#### A. 非叶子层（`navGraph` / `navigation`）：必须在 `routes.kt` 用 `registerViewModel` 声明

非叶子层本身没有 `content {}`，其共享 `ViewModel` 必须通过 `NavGraphBuilder.registerViewModel` 绑定到对应的容器节点，按依赖来源分两种标准写法：

**写法 ①：仅依赖路由参数或全局单例（无需 `CompositionLocal`）**

直接在 `routes.kt` 注册 `initializer` lambda，子页面或容器壳层只需无参调用 `viewModel<VM>()` 即可在 Pass 2 懒创建、后续 Pass 1 自动复用：

```kotlin
// ui/pages/main/upload_wizard/routes.kt
package top.kagg886.pmf2.ui.pages.main.upload_wizard

import kotlinx.serialization.Serializable
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder

@Serializable
data class IllustUploadWizardRoute(val draftId: Long)

@Serializable
data object UploadSelectRoute

@Serializable
data object UploadMetaRoute

fun NavGraphBuilder.installUploadWizardGraph() {
    navigation<IllustUploadWizardRoute>(startDestination = UploadSelectRoute) {
        // 纯路由参数构造：entry.route 即当前 IllustUploadWizardRoute 实例
        registerViewModel<IllustUploadWizardViewModel> { route ->
            IllustUploadWizardViewModel(route as IllustUploadWizardRoute)
        }

        destination<UploadSelectRoute> {
            content { UploadSelectScreen() }
        }
        destination<UploadMetaRoute> {
            content { UploadMetaScreen() }
        }
    }
}
```

子页面内直接获取（无需传工厂）：

```kotlin
val wizardVm: IllustUploadWizardViewModel = viewModel()
```

**写法 ②：需要 `CompositionLocal`（如 `LocalDatabase`）—— 占位声明 + 容器壳层首次初始化**

`routes.kt` 不在 `@Composable` 作用域内，无法读取 `LocalDatabase.current`。此时使用**无参占位声明 `registerViewModel<MainViewModel>()`** 锚定归属节点，再在对应容器壳层 `MainScreen` 中首次传入构造 lambda：

```kotlin
// 1) ui/pages/main/routes.kt —— 占位声明，将 MainViewModel 归属权锚定到 MainRoute
navigation<MainRoute>(startDestination = HomeRoute) {
    registerViewModel<MainViewModel>()
    // ...
}
```

```kotlin
// 2) ui/pages/main/screen.kt —— 容器壳层首次调用，传入依赖并独占本层 SideEffect
package top.kagg886.pmf2.ui.pages.main

import androidx.compose.runtime.Composable
import org.orbitmvi.orbit.compose.collectSideEffect
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.util.nav3.util.pushSingleTop
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
fun MainScreen(content: @Composable () -> Unit) {
    val controller = LocalNavController.current
    val db = LocalDatabase.current

    // 首次解析：Pass 1 未命中 -> Pass 2 命中 MainRoute 占位声明 -> 用下方 lambda 在 MainRoute Owner 上创建
    // 后续子页重组：Pass 1 直接复用 MainRoute 上的同一实例
    val vm = viewModel<MainViewModel> { MainViewModel(db) }

    vm.collectSideEffect { effect ->
        when (effect) {
            is MainEffect.OpenLogoutDialog -> controller.transition {
                pushSingleTop(LogoutConfirmRoute(effect.accountName))
            }
        }
    }

    content()
}
```

之后，`MainRoute` 下的任意子页面与容器级 Overlay 只需无参调用 `val mainVm: MainViewModel = viewModel()` 即可复用该实例。

#### B. 叶子层（`destination`）与附属 Overlay

- `DestinationBuilder` **不提供** `registerViewModel` 方法；叶子页私有 VM 直接在 `screen.kt` 中通过 `viewModel(key = ...) { ... }` 创建（走 Pass 3 落到当前 `DestinationNode` 私有存储）：

```kotlin
// ui/pages/main/illust/detail/screen.kt
@Composable
fun IllustDetailScreen(route: IllustDetailRoute) {
    val db = LocalDatabase.current
    val vm = viewModel(key = "illust:${route.illustId}") {
        IllustDetailViewModel(route.illustId, db)
    }
    // ...
}
```

- 挂载在该 `destination<IllustDetailRoute>` 上的附属 Overlay 获取所属叶子页 VM：
  1. **链式自动复用（Pass 1）**：`val detailVm: IllustDetailViewModel = viewModel(key = "illust:${route.illustId}")`（注意：Pass 1 同时校验 `modelClass` 与 `key`，若叶子页指定了自定义 `key`，Overlay 必须传一致的 `key`，否则会漏到 Pass 3 新建一份私有实例）。
  2. **显式指定作用域（冷恢复与强约束推荐）**：
     ```kotlin
     val db = LocalDatabase.current
     val detailVm: IllustDetailViewModel = viewModel(
         scope = IllustDetailRoute::class,
         key = "illust:${route.illustId}",
     ) {
         // 带必选构造参数的父 Destination VM 必须补充一致的初始化 lambda，
         // 防止冷恢复首帧 Overlay 先于父页组合时因 KMP 默认工厂无法反射构造而崩溃；
         // 仅当目标 VM 无参或已在祖先 navigation 上通过 registerViewModel 提供工厂时才可省略。
         IllustDetailViewModel(route.illustId, db)
     }
     ```
     若 `IllustDetailRoute` 不在当前活跃链中，会立即抛出 `IllegalArgumentException`，防止静默降级到 Overlay 私有槽。

- **`SavedState` 冷恢复同帧绑定最佳实践**：
  - 当应用经历进程重建并通过 `rememberNavController(graph, configuration)` 恢复包含活跃 Overlay 的导航树时，父 `Destination` 与其附属 `Overlay` 会在首帧并发进入组合。若 Overlay 仅依赖 Pass 1 探测，在父页尚未完成首次 `viewModel(...)` 注册的同帧时序下，可能误落入 Pass 3 在 Overlay 自身私有槽中新建一份重复实例。
  - 因此，**凡期望在冷恢复场景下稳定绑定父 `Destination` VM 的 Overlay，必须显式传入 `scope = ParentRoute::class`**（若父页 VM 需要构造参数且存在首帧并发初始化可能，同时传入一致的 `key` 与初始化 lambda，或将该共享态上提至容器级 `registerViewModel`）；
  - 同时，**所有 `@Serializable` Overlay 路由类必须注册到 `navSavedStateConfiguration { subclass(XxxOverlayRoute::class) }`**，否则触发 `SavedState` 保存或恢复时会抛出多态序列化异常（`NavRootRoute` 已由框架内置自动注册，无需手动添加）。

#### C. 打破祖先复用：同类型 VM 强制创建独立实例

当祖先节点已经存在某个类型 `TagPickerViewModel`（或在祖先上声明过 `registerViewModel<TagPickerViewModel>()`），而当前子页或 Overlay 确需**完全独立的私有实例**时：

- **推荐方式（显式绑定当前节点 Owner）**：直接绕过 Pass 1 与 Pass 2，保证实例严格归属当前节点并随当前节点出栈销毁：

```kotlin
val currentOwner = LocalNavScopeChain.current.first().viewModelStoreOwner
val localPickerVm = viewModel<TagPickerViewModel>(
    viewModelStoreOwner = currentOwner,
) {
    TagPickerViewModel(initialTags = route.seedTags)
}
```

- **使用独立 `key` 的注意事项**：若仅传 `viewModel<TagPickerViewModel>(key = "dialog-${route.id}") { ... }`：
  - 当祖先**未**通过 `registerViewModel<TagPickerViewModel>` 声明该类型时，Pass 1 未命中该 `key`、Pass 2 未命中，会落到 Pass 3 在当前节点创建独立实例；
  - 但若祖先**已**声明 `registerViewModel<TagPickerViewModel>()`，Pass 2 仅按 `modelClass` 匹配，仍会把带新 `key` 的实例建在**祖先 Owner** 上（生命周期被拉长到祖先存活期）。因此只要想强制“随当前节点销毁的独立实例”，首选传入 `viewModelStoreOwner = LocalNavScopeChain.current.first().viewModelStoreOwner`。

---

## 4. 符合 MVI 标准的跨页 / Overlay 返回值传递

### 核心红线

1. **严禁 UI 直接改写共享态**：Overlay 或子页不得直接修改外部 `MutableState` / `MutableStateFlow`，一切状态变更必须调用目标 `BaseViewModel` 的 `intent("tag")`。
2. **严禁跨路由透传裸回调**：`@Serializable` 路由只能携带轻量值参数（`Long`、`String`、`enum` 等），不得持有 Lambda 或对象引用。
3. **严禁跨层收集 `SideEffect`**：子页面与 Overlay **严禁**调用祖先 VM 的 `collectSideEffect`；祖先 VM 的 `SideEffect` 只能由对应的祖先容器壳层 `XxxScreen` 独占消费。

---

### 模式 A：共享态更新型（筛选抽屉 -> 列表页）

**适用场景**：筛选面板、排序选项、全局设置开关等直接驱动公共祖先状态的交互。

**数据流**：
`列表页点击筛选` -> `sectionVm.openFilter()` -> `祖先壳层 SideEffect 打开抽屉` -> `抽屉只读 sectionVm State` -> `抽屉点击应用调用 sectionVm.applyFilter(draft)` -> `祖先 VM reduce 更新筛选并重载数据 + postSideEffect(CloseFilterDrawer)` -> `祖先壳层关闭抽屉` + `列表页响应新 State`。

#### 1) 公共祖先 ViewModel（`ui/pages/main/illust/model.kt`）

```kotlin
package top.kagg886.pmf2.ui.pages.main.illust

import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent
import top.kagg886.pmf2.util.subIntent

enum class IllustSortMode(val label: String) {
    LATEST("最新"),
    POPULAR("热门"),
}

data class IllustFilter(
    val sortMode: IllustSortMode = IllustSortMode.LATEST,
    val hideAiGenerated: Boolean = true,
)

data class IllustSectionState(
    val filter: IllustFilter = IllustFilter(),
    val items: List<IllustBrief> = emptyList(),
    val isRefreshing: Boolean = false,
)

sealed interface IllustSectionEffect {
    data object OpenFilterDrawer : IllustSectionEffect
    data object CloseFilterDrawer : IllustSectionEffect
}

class IllustSectionViewModel(
    private val db: AppDatabase,
) : BaseViewModel<IllustSectionState, IllustSectionEffect>(
    name = "IllustSectionViewModel",
    initial = IllustSectionState(),
) {
    override suspend fun Syntax<IllustSectionState, IllustSectionEffect>.init() {
        reloadList(state.filter)
    }

    fun openFilter() = intent("open-filter") {
        postSideEffect(IllustSectionEffect.OpenFilterDrawer)
    }

    fun applyFilter(newFilter: IllustFilter) = intent("apply-filter") {
        reduce { state.copy(filter = newFilter, isRefreshing = true) }
        postSideEffect(IllustSectionEffect.CloseFilterDrawer)
        reloadList(newFilter)
    }

    private suspend fun reloadList(filter: IllustFilter) = subIntent("reload-list") {
        val loaded = loadIllustsFromRepo(db, filter)
        reduce { state.copy(items = loaded, isRefreshing = false) }
    }
}
```

#### 2) 祖先壳层独占 `SideEffect`（`ui/pages/main/illust/screen.kt`）

```kotlin
package top.kagg886.pmf2.ui.pages.main.illust

import androidx.compose.runtime.Composable
import org.orbitmvi.orbit.compose.collectSideEffect
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.ui.pages.main.MainScreen
import top.kagg886.pmf2.ui.pages.main.illust.filter.IllustFilterDrawerRoute
import top.kagg886.pmf2.util.nav3.util.closeOverlay
import top.kagg886.pmf2.util.nav3.util.pushSingleTop
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
fun IllustSectionScreen(content: @Composable () -> Unit) = MainScreen {
    val controller = LocalNavController.current
    val db = LocalDatabase.current
    val vm = viewModel<IllustSectionViewModel> { IllustSectionViewModel(db) }

    // 仅在祖先壳层消费 IllustSectionEffect
    vm.collectSideEffect { effect ->
        when (effect) {
            IllustSectionEffect.OpenFilterDrawer -> controller.transition {
                pushSingleTop(IllustFilterDrawerRoute)
            }
            IllustSectionEffect.CloseFilterDrawer -> controller.transition {
                closeOverlay<IllustFilterDrawerRoute>()
            }
        }
    }

    content()
}
```

#### 3) 列表页与筛选抽屉协作

- **列表页（`ui/pages/main/illust/list/screen.kt`）**：包裹 `IllustSectionScreen`，仅读取 `state` 并调用 `sectionVm.openFilter()`；
- **筛选抽屉（见 2.3 节 `IllustFilterDrawer`）**：仅读取 `sectionVm.collectAsState()` 初始化草稿，确认时调用 `sectionVm.applyFilter(draft)`，**不收集** `sectionVm.collectSideEffect`（抽屉关闭由 `IllustSectionScreen` 响应 `CloseFilterDrawer` 统一驱动；用户点“取消”直接调 `close()` 即可）。

---

### 模式 B：请求-响应型（确认弹窗 / 输入弹窗回传一次性结果）

**适用场景**：父级业务流程执行到中途，需要弹出确认框或输入框等待用户回传一个一次性结果（如新名称、二次确认布尔值、验证码字符串），拿到结果后再继续后续异步逻辑。

**核心设计**：
- 由所属作用域的 `BaseViewModel` 持有受管的 `CompletableDeferred<T?>` 与 `requestId`（防并发/乱序误完成），并在 `onCleared()` 中兜底 `complete(null)`；
- 父级 `intent` 发出打开弹窗的 `SideEffect` 后挂起 `deferred.await()`；
- 弹窗确认时调用 `submitResult(requestId, value)` intent，取消或任何方式销毁时通过 `DisposableEffect(route.requestId)` 兜底调用 `cancelResult(requestId)` intent，保证**单向数据流且永不永久挂起泄漏**。

#### 1) 祖先 ViewModel（`ui/pages/main/bookmark/model.kt`）

```kotlin
package top.kagg886.pmf2.ui.pages.main.bookmark

import kotlinx.coroutines.CompletableDeferred
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent
import top.kagg886.pmf2.util.subIntent
import kotlin.uuid.Uuid

data class BookmarkFolder(val id: String, val name: String)

data class BookmarkManageState(
    val folders: List<BookmarkFolder> = emptyList(),
    val isBusy: Boolean = false,
)

sealed interface BookmarkManageEffect {
    data class OpenRenameDialog(val requestId: String, val currentName: String) : BookmarkManageEffect
    data object CloseRenameDialog : BookmarkManageEffect
    data class Toast(val message: String) : BookmarkManageEffect
}

class BookmarkManageViewModel(
    private val db: AppDatabase,
) : BaseViewModel<BookmarkManageState, BookmarkManageEffect>(
    name = "BookmarkManageViewModel",
    initial = BookmarkManageState(),
) {
    private data class PendingRename(
        val requestId: String,
        val deferred: CompletableDeferred<String?>,
    )

    private var pendingRename: PendingRename? = null

    override suspend fun Syntax<BookmarkManageState, BookmarkManageEffect>.init() {
        val folders = loadBookmarkFolders(db)
        reduce { state.copy(folders = folders) }
    }

    fun requestRenameFolder(folder: BookmarkFolder) = intent("request-rename-folder") {
        // 若存在未完结的旧请求，先以 null 结束避免悬挂
        pendingRename?.deferred?.complete(null)

        val requestId = Uuid.random().toString()
        val deferred = CompletableDeferred<String?>()
        pendingRename = PendingRename(requestId = requestId, deferred = deferred)

        postSideEffect(BookmarkManageEffect.OpenRenameDialog(requestId, folder.name))

        val confirmedName = try {
            deferred.await()
        } finally {
            if (pendingRename?.requestId == requestId) {
                pendingRename = null
            }
        } ?: return@intent // 用户取消或弹窗被外部关闭，安全结束

        commitRename(folder.id, confirmedName)
    }

    fun submitRenameResult(requestId: String, newName: String) = intent("submit-rename-result") {
        val current = pendingRename ?: return@intent
        if (current.requestId != requestId) return@intent
        pendingRename = null
        current.deferred.complete(newName)
        postSideEffect(BookmarkManageEffect.CloseRenameDialog)
    }

    fun cancelRenameResult(requestId: String) = intent("cancel-rename-result") {
        val current = pendingRename ?: return@intent
        if (current.requestId != requestId) return@intent
        pendingRename = null
        current.deferred.complete(null)
    }

    private suspend fun commitRename(folderId: String, newName: String) = subIntent("commit-rename") {
        reduce { state.copy(isBusy = true) }
        renameFolderInRepo(db, folderId, newName)
        reduce {
            state.copy(
                isBusy = false,
                folders = state.folders.map { if (it.id == folderId) it.copy(name = newName) else it },
            )
        }
        postSideEffect(BookmarkManageEffect.Toast("已重命名为「$newName」"))
    }

    override fun onCleared() {
        pendingRename?.deferred?.complete(null)
        pendingRename = null
        super.onCleared()
    }
}
```

#### 2) 路由注册与祖先壳层（`ui/pages/main/bookmark/routes.kt` & `screen.kt`）

```kotlin
// ui/pages/main/bookmark/routes.kt
package top.kagg886.pmf2.ui.pages.main.bookmark

import kotlinx.serialization.Serializable
import top.kagg886.pmf2.ui.pages.main.bookmark.rename.RenameFolderDialog
import top.kagg886.pmf2.ui.pages.main.bookmark.rename.RenameFolderDialogRoute
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder
import top.kagg886.pmf2.util.nav3.util.dialog

@Serializable
data object BookmarkManageRoute

fun NavGraphBuilder.installBookmarkManageDestination() {
    destination<BookmarkManageRoute> {
        dialog<RenameFolderDialogRoute>(
            dismissOnBack = true,
            dismissOnClickOutside = true,
        ) { route ->
            RenameFolderDialog(route)
        }

        content {
            BookmarkManageScreen()
        }
    }
}
```

```kotlin
// ui/pages/main/bookmark/screen.kt（页面侧收集本层 SideEffect 开关弹窗）
@Composable
fun BookmarkManageScreen() = MainScreen {
    val controller = LocalNavController.current
    val db = LocalDatabase.current
    val vm = viewModel { BookmarkManageViewModel(db) }
    val state by vm.collectAsState()

    vm.collectSideEffect { effect ->
        when (effect) {
            is BookmarkManageEffect.OpenRenameDialog -> controller.transition {
                pushSingleTop(RenameFolderDialogRoute(effect.requestId, effect.currentName))
            }
            BookmarkManageEffect.CloseRenameDialog -> controller.transition {
                closeOverlay<RenameFolderDialogRoute>()
            }
            is BookmarkManageEffect.Toast -> { /* 展示 Snackbar / Toast */ }
        }
    }

    BookmarkManageScreenContent(
        state = state,
        onRenameClick = vm::requestRenameFolder,
    )
}
```

#### 3) 弹窗侧回传结果与 `DisposableEffect` 兜底（`ui/pages/main/bookmark/rename/screen.kt`）

```kotlin
package top.kagg886.pmf2.ui.pages.main.bookmark.rename

import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.ui.pages.main.bookmark.BookmarkManageRoute
import top.kagg886.pmf2.ui.pages.main.bookmark.BookmarkManageViewModel
import top.kagg886.pmf2.util.nav3.components.DialogPageScaffold
import top.kagg886.pmf2.util.nav3.ui.OverlayScope
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data class RenameFolderDialogRoute(
    val requestId: String,
    val currentName: String,
)

@Composable
fun OverlayScope.RenameFolderDialog(route: RenameFolderDialogRoute) {
    // 显式锚定到 BookmarkManageRoute 作用域并传入一致的初始化 lambda（应对冷恢复首帧 Overlay 先于父页组合）；
    // 仅无参 VM 或祖先 navigation 已 registerViewModel 声明工厂时才可省略 lambda；绝不调用 parentVm.collectSideEffect
    val db = LocalDatabase.current
    val parentVm: BookmarkManageViewModel = viewModel(scope = BookmarkManageRoute::class) {
        BookmarkManageViewModel(db)
    }
    var draft by rememberSaveable(route.requestId) { mutableStateOf(route.currentName) }

    // 关键兜底：无论是点遮罩、系统返回键还是页面出栈销毁，未提交时必定通知取消，杜绝 deferred 永久挂起
    DisposableEffect(route.requestId) {
        onDispose {
            parentVm.cancelRenameResult(route.requestId)
        }
    }

    val trimmed = draft.trim()
    DialogPageScaffold(
        title = { Text("重命名收藏夹") },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                label = { Text("收藏夹名称") },
            )
        },
        dismissButton = {
            TextButton(
                onClick = {
                    parentVm.cancelRenameResult(route.requestId)
                    dismiss()
                },
            ) {
                Text("取消")
            }
        },
        confirmButton = {
            Button(
                enabled = trimmed.isNotEmpty(),
                onClick = {
                    parentVm.submitRenameResult(route.requestId, trimmed)
                },
            ) {
                Text("确定")
            }
        },
    )
}
```

### 模式 A vs 模式 B 选型速查

| 特征 | 模式 A（共享态更新型） | 模式 B（请求-响应型） |
|---|---|---|
| **典型场景** | 筛选抽屉、排序面板、多步骤共享草稿 | 二次确认弹窗、单字段输入弹窗、一次性校验弹窗 |
| **祖先 VM 状态** | 将目标字段直接建模进祖先 `State` | 内部受管 `CompletableDeferred<T?>` + `requestId` 槽 |
| **弹窗职责** | 只读祖先 `State` + 确认时调用祖先 `intent` | 本地表单草稿 + 确认调 `submitResult` + `DisposableEffect` 兜底 `cancelResult` |
| **关闭驱动方** | 确认路径由祖先壳层 `SideEffect` 关闭；纯取消可直接 `close()` / `dismiss()` | 确认路径由祖先壳层 `SideEffect` 关闭；取消/返回/点外部通过 `dismiss()` + `onDispose` 兜底 |
