# 高频踩坑、反模式对照与自检清单

本文档汇总 `Pixiv-MultiPlatform`（`top.kagg886.pmf2.ui.pages`）在 `:lib:nav3` + Orbit MVI 页面编排中的 13 类高频踩坑（均附错误 vs 正确代码对照）、`:sharedUI` 首次接入依赖前置核对清单，以及 7 维度 PR 自检清单。

---

## 1. 高频踩坑与反模式清单（13 条）

### 坑 1：混用 `androidx.lifecycle.viewmodel.compose.viewModel` 导致作用域链断裂

**现象**：子页面或 Overlay 拿不到祖先 `navigation` 声明的共享 VM，或每次新建私有实例导致数据不同步。

```kotlin
// ❌ 错误：导入了 Jetpack Compose 默认 viewModel，完全绕过 LocalNavScopeChain 与 registerViewModel
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun IllustFilterDrawer() {
    val sectionVm: IllustSectionViewModel = viewModel() // 落到当前 Overlay 私有存储，拿不到祖先实例！
}
```

```kotlin
// ✅ 正确：强制导入 :lib:nav3 链式解析扩展
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
fun DrawerSheetPageScaffoldScope.IllustFilterDrawer() {
    val sectionVm: IllustSectionViewModel = viewModel() // 沿 LocalNavScopeChain 复用祖先实例
}
```

---

### 坑 2：在子页面 / Overlay 中收集或代管父级 ViewModel 的 `collectSideEffect`

**现象**：多个子页同时订阅同一父级 `SideEffect`，导致一次导航/弹窗事件被重复消费、误路由或被后台页面截走。

```kotlin
// ❌ 错误：叶子页或弹窗收集了祖先 MainViewModel 的 SideEffect
@Composable
fun SummaryScreen() = HomeScreen {
    val controller = LocalNavController.current
    val mainVm: MainViewModel = viewModel()
    mainVm.collectSideEffect { effect -> // 违反层级壳层隔离！
        if (effect is MainEffect.OpenLogoutDialog) {
            controller.transition { pushSingleTop(LogoutConfirmRoute(effect.accountName)) }
        }
    }
}
```

```kotlin
// ✅ 正确：祖先 VM 的 SideEffect 仅由对应的祖先壳层 MainScreen 独占消费
@Composable
fun MainScreen(content: @Composable () -> Unit) = RootScreen {
    val controller = LocalNavController.current
    val db = LocalDatabase.current
    val mainVm = viewModel<MainViewModel> { MainViewModel(db) }

    mainVm.collectSideEffect { effect ->
        when (effect) {
            is MainEffect.OpenLogoutDialog -> controller.transition {
                pushSingleTop(LogoutConfirmRoute(effect.accountName))
            }
        }
    }
    content()
}

// 子页面只读父 State 或调父 intent，绝不 collectSideEffect
@Composable
fun SummaryScreen() = HomeScreen {
    val mainVm: MainViewModel = viewModel()
    val mainState by mainVm.collectAsState()
    // ...
}
```

---

### 坑 3：忘记将新 `@Serializable` Route（含 Overlay）注册到 `navSavedStateConfiguration`，或在 Route 中塞入不可序列化对象 / Lambda

**现象**：界面进入后台或旋转/进程重建触发 `SavedState` 序列化时直接抛出 `SerializationException: Class '...' is not registered for polymorphic serialization in the scope of 'Any'`，或编译失败。

```kotlin
// ❌ 错误 1：路由携带 Lambda 或重量级实体对象
data class RenameFolderDialogRoute(
    val folder: BookmarkFolder, // 重对象
    val onConfirm: (String) -> Unit, // 不可序列化且破坏 MVI
)

// ❌ 错误 2：新增了 @Serializable 路由但忘了在 navSavedStateConfiguration 注册
@Serializable
data class IllustTagEditSheetRoute(val illustId: Long)
// AppNavSavedStateConfiguration 中漏写 subclass(IllustTagEditSheetRoute::class)
```

```kotlin
// ✅ 正确：仅携带轻量可序列化值参数，并在对应模块注册到 navSavedStateConfiguration
@Serializable
data class IllustTagEditSheetRoute(val illustId: Long)

@Serializable
data class RenameFolderDialogRoute(
    val requestId: String,
    val currentName: String,
)

fun PolymorphicModuleBuilder<Any>.registerIllustRoutes() {
    subclass(IllustDetailRoute::class)
    subclass(IllustTagEditSheetRoute::class) // Overlay 路由同样必须注册
}
// 注：NavRootRoute 已由 :lib:nav3 内置自动注册，调用方无需手动添加
```

---

### 坑 4：冷恢复同帧中 Overlay 仅依赖 Pass 1，或带参父 VM 漏传初始化 lambda

**现象**：进程重建恢复包含活跃 Overlay 的导航树时，Overlay 与父 `Destination` 在首帧同时进入组合；若 Overlay 仅靠无参 Pass 1 探测且先于父页调用 `viewModel()`，会落入 Pass 3 在 Overlay 私有槽新建隔离实例；而若仅传 `scope = ParentRoute::class` 却省略必选构造参数 lambda，在 KMP 下 `defaultViewModelProviderFactory` 无法反射创建带参 VM 会直接运行时崩溃。

```kotlin
// ❌ 风险写法 1：依赖 Pass 1 探测顺序，冷恢复首帧可能落到 Overlay 私有槽
@Composable
fun OverlayScope.RenameFolderDialog(route: RenameFolderDialogRoute) {
    val parentVm: BookmarkManageViewModel = viewModel()
}

// ❌ 风险写法 2：父 VM 有必选构造参数（db），但未传初始化 lambda，冷恢复首帧先初始化时崩溃
@Composable
fun OverlayScope.RenameFolderDialog(route: RenameFolderDialogRoute) {
    val parentVm: BookmarkManageViewModel = viewModel(scope = BookmarkManageRoute::class)
}
```

```kotlin
// ✅ 正确：显式锚定父 Destination 作用域，并为带参父 VM 补齐一致的初始化 lambda
// （仅当目标 VM 无参，或已在祖先 navigation 节点通过 registerViewModel 提供工厂时才可省略 lambda）
@Composable
fun OverlayScope.RenameFolderDialog(route: RenameFolderDialogRoute) {
    val db = LocalDatabase.current
    val parentVm: BookmarkManageViewModel = viewModel(scope = BookmarkManageRoute::class) {
        BookmarkManageViewModel(db)
    }
}
```

---

### 坑 5：未用 `remember { buildAppNavGraph() }` 缓存 `NavGraph`，导致重组重置 `NavController`

**现象**：顶层 `App()` 发生重组时重建 `NavGraph` 新实例，触发 `rememberSaveable(graph, ...)` key 变化，导致导航栈被重置回初始页。

```kotlin
// ❌ 错误：每次重组都生成新的 NavGraph 实例，导致 rememberNavController 重置
@Composable
fun App() {
    val controller = rememberNavController(
        graph = buildAppNavGraph(), // 引用每次重组都变化！
        configuration = navSavedStateConfiguration { /* 每次重组重建 SerializersModule */ },
    )
    NavHost(controller = controller)
}
```

```kotlin
// ✅ 正确：用 remember 稳定缓存 graph，并将 configuration 提取为顶层 val 常量
// 注：rememberNavController 内部已刻意不将 configuration 纳入 rememberSaveable inputs，
// 但定义为顶层 val 仍可避免每次重组重复构造 SerializersModule。
val AppNavSavedStateConfiguration: SavedStateConfiguration = navSavedStateConfiguration {
    registerMainRoutes()
    registerIllustRoutes()
}

@Composable
fun App() {
    val graph = remember { buildAppNavGraph() }
    val controller = rememberNavController(
        graph = graph,
        configuration = AppNavSavedStateConfiguration,
    )
    NavHost(controller = controller, modifier = Modifier.fillMaxSize())
}
```

---

### 坑 6：在 `dialog()` / `bottomSheet()` / `drawer()` 内容中再次调用 `onRemove { ... }`

**现象**：内置 MD3 组件的 320ms 缩放/滑动退场动画失效、弹窗闪灭或卡死。原因在于三个内置组件内部已通过 `SideEffect { onRemove { ... } }` 注册退场动画，而 `OverlayScopeImpl.onRemove` 是单槽覆盖赋值。

```kotlin
// ❌ 错误：二次调用 onRemove 覆盖了 DialogOverlayContainer 内置的 320ms 退场动画
dialog<LogoutConfirmRoute> { route ->
    SideEffect {
        onRemove { delay(100) } // 直接破坏内置动画与预测性返回收尾！
    }
    LogoutConfirmDialog(route)
}
```

```kotlin
// ✅ 正确：内置 dialog / bottomSheet / drawer 严禁再调用 onRemove，交由组件自行驱动动画
dialog<LogoutConfirmRoute> { route ->
    LogoutConfirmDialog(route)
}
```

---

### 坑 7：违反 `BottomSheetPageScaffold` 三项参数硬约束

**现象**：打开 BottomSheet 瞬间触发 `require(...)` 抛出 `IllegalArgumentException` 崩溃。

```kotlin
// ❌ 错误：触发 bottomsheet.md3.kt 的三项运行时 require 断言之一
bottomSheet<IllustTagEditSheetRoute>(
    maxExpandedHeight = 0.dp, // ❌ 必须 > 0.dp 或 Dp.Unspecified
    initialPopupType = SheetPosition.Hidden, // ❌ 不可为 Hidden
    popupTypeChangeRequest = { target -> target == SheetPosition.PartiallyExpanded }, // ❌ Expanded 返回 false
) { route ->
    IllustTagEditSheet(route)
}
```

```kotlin
// ✅ 正确：严格满足三项约束（动态拦截提交中关闭时使用 overlay + BottomSheetPageScaffold）
bottomSheet<IllustTagEditSheetRoute>(
    maxExpandedHeight = 640.dp,
    initialPopupType = SheetPosition.PartiallyExpanded,
    popupTypeChangeRequest = { target ->
        // SheetPosition.Expanded 必须始终返回 true
        target == SheetPosition.Expanded || target == SheetPosition.PartiallyExpanded || target == SheetPosition.Hidden
    },
) { route ->
    IllustTagEditSheet(route)
}
```

---

### 坑 8：自定义 `overlay` 退场期 `onRemove` 依赖私有 VM `viewModelScope`，或误以为 `pushSingleTop` 不会重建非顶层 Overlay

**现象**：
1. `NavController.commit` 同步执行 `vmProvider.clearKey(overlay.id)`，此时 `onRemove` 还没开始，私有 VM 的 `viewModelScope` 已取消；
2. 非顶层 Overlay 调用 `pushSingleTop` 时内部执行 `closeOverlay(route); push(route)`，会产生新 `id` 并清空旧私有 VM。

```kotlin
// ❌ 错误 1：在自定义 overlay 的 onRemove 中依赖私有 VM 的协程
overlay<DownloadBannerRoute> { route ->
    val privateVm = viewModel { BannerPrivateViewModel() }
    SideEffect {
        onRemove {
            privateVm.playExitAndSave() // 私有 VM 已被 clearKey，viewModelScope 已取消！
        }
    }
}

// ❌ 错误 2：把跨弹窗持续进度存在可能被盖住的 Overlay 私有 VM 中，再反复 pushSingleTop 置顶
```

```kotlin
// ✅ 正确：onRemove 仅驱动 Compose 本地 Animatable；需持久保留的状态托管到所属容器共享 VM
overlay<DownloadBannerRoute>(
    dismissOnBack = false,
    enter = slideInVertically { -it } + fadeIn(),
    exit = slideOutVertically { -it } + fadeOut(),
) { route ->
    val rootVm: RootViewModel = viewModel() // 归属 NavRootRoute，不受 Overlay 重建影响
    DownloadBannerOverlay(route = route, rootVm = rootVm)
}
```

---

### 坑 9：直接 `push` 父级 `NavigationNode` 不在活跃链上的子页面

**现象**：抛出 `IllegalStateException: Parent navigation ... is not active; push it first before pushing ...`。

```kotlin
// ❌ 错误：当前在 LoginRoute，MainRoute 尚未压栈，直接 push MainRoute 下的 IllustDetailRoute
controller.transition {
    push(IllustDetailRoute(illustId = 12345L)) // 抛 IllegalStateException
}
```

```kotlin
// ✅ 正确：先在同一原子事务中压入父容器，再压入目标子页（若目标就是 startDestination 则只需 push 父容器）
controller.transition {
    popUpTo<LoginRoute>(inclusive = true)
    push(MainRoute) // 自动实例化 MainRoute 及其 startDestination
    push(IllustDetailRoute(illustId = 12345L))
}
```

---

### 坑 10：跨子图重复注册同一 `Destination`/`Navigation` `routeClass`，或在子页重复注册容器级同名 Overlay 路由类

**现象**：
- `Destination` / `Navigation` 重复注册同一 `routeClass`：建图时 `NavGraph` 立即抛 `IllegalArgumentException: Duplicate route class registered in NavGraph`；
- 子 `destination` 重复注册与父 `navigation` 同名的 Overlay 路由类：建图不报错，但 `push(overlayRoute)` 会被最近的子 `destination` 截胡，变成页面私有并在子页出栈时被意外销毁。

```kotlin
// ❌ 错误 1：两个子图注册同一个 Destination 路由类
navigation<HomeRoute>(startDestination = SummaryRoute) {
    destination<IllustDetailRoute> { content { IllustDetailScreen(it) } }
}
navigation<SearchRoute>(startDestination = SearchResultRoute) {
    destination<IllustDetailRoute> { content { IllustDetailScreen(it) } } // 建图崩溃！
}

// ❌ 错误 2：父容器与子页同时注册同名 Overlay 路由类
navigation<MainRoute>(startDestination = HomeRoute) {
    dialog<LogoutConfirmRoute> { LogoutConfirmDialog(it) }
    destination<SettingsRoute> {
        dialog<LogoutConfirmRoute> { LogoutConfirmDialog(it) } // 截胡容器级挂载！
        content { SettingsScreen() }
    }
}
```

```kotlin
// ✅ 正确：跨子图复用 UI 时定义不同 @Serializable 路由类包装同一 Stateless Content；容器级 Overlay 只在容器节点注册一次
@Serializable data class HomeIllustDetailRoute(val illustId: Long)
@Serializable data class SearchIllustDetailRoute(val illustId: Long)

navigation<MainRoute>(startDestination = HomeRoute) {
    dialog<LogoutConfirmRoute> { LogoutConfirmDialog(it) } // 唯一注册点
    destination<SettingsRoute> {
        content { SettingsScreen() }
    }
}
```

---

### 坑 11：祖先已存在同类型 VM 时，子页 `viewModel<T> { ... }` 被 Pass 1 静默复用

**现象**：子页想为自己创建一个独立的 `TagPickerViewModel`，但因为祖先已存在同类型实例，Pass 1 直接返回了祖先实例，子页传入的初始化 lambda 根本不会执行。

```kotlin
// ❌ 错误：祖先已有 TagPickerViewModel 时，Pass 1 直接复用祖先实例，新 lambda 被忽略
@Composable
fun OverlayScope.SubTagPickerDialog(route: SubTagPickerRoute) {
    val vm = viewModel<TagPickerViewModel> { TagPickerViewModel(route.seedTags) }
}
```

```kotlin
// ✅ 正确：显式指定当前节点 ViewModelStoreOwner，绕过 Pass 1/Pass 2，确保随当前节点创建与销毁
@Composable
fun OverlayScope.SubTagPickerDialog(route: SubTagPickerRoute) {
    val localOwner = LocalNavScopeChain.current.first().viewModelStoreOwner
    val vm = viewModel<TagPickerViewModel>(viewModelStoreOwner = localOwner) {
        TagPickerViewModel(route.seedTags)
    }
}
```

---

### 坑 12：混淆 `pop(includeAllOverlay = false)` 与 `pop(includeAllOverlay = true)`

**语义差异**（见 `NavTransactionScope.kt`）：
- `pop(includeAllOverlay = false)`（默认，对应返回键）：优先倒序关闭一个 `dismissOnBack == true` 的 Overlay；只有没有可返回关闭的 Overlay 时才弹出当前叶子页面。
- `pop(includeAllOverlay = true)`（对应页面返回按钮 / 强制退页）：跳过 Overlay 优先检查，直接弹出当前叶子页面（连同挂在该叶子上的所有 Overlay，含 `dismissOnBack = false`，但**保留**挂在非叶祖先上的 Overlay）；若已在根叶且根叶有 Overlay，则清空根叶 Overlay 并返回 `PopResult.ClearedOverlays`。

```kotlin
// ❌ 错误：详情页左上角返回箭头用了默认 pop()，若页面上挂着可关闭浮层，点返回箭头只关了浮层没退出详情页
IconButton(onClick = { controller.transition { pop() } }) {
    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
}
```

```kotlin
// ✅ 正确：页面顶部返回按钮明确传 includeAllOverlay = true；关闭弹窗用 dismiss() 或 closeOverlay<R>()
IconButton(onClick = { controller.transition { pop(includeAllOverlay = true) } }) {
    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
}
```

---

### 坑 13：跨页 / 弹窗返回值绕过 MVI 直接改共享态，或 `CompletableDeferred` 未兜底取消导致永久挂起

**现象**：UI 直接改外部可变状态破坏日志追踪与单向数据流；或者用户点击遮罩/按系统返回键关闭输入弹窗时，父级 `intent` 卡死在 `deferred.await()` 永不恢复。

```kotlin
// ❌ 错误：弹窗只在点击"取消"按钮时 cancel，未处理点击遮罩 / 系统返回键 / 父页销毁
@Composable
fun OverlayScope.RenameFolderDialog(route: RenameFolderDialogRoute) {
    val db = LocalDatabase.current
    val parentVm: BookmarkManageViewModel = viewModel(scope = BookmarkManageRoute::class) {
        BookmarkManageViewModel(db)
    }
    DialogPageScaffold(
        dismissButton = {
            TextButton(onClick = {
                parentVm.cancelRenameResult(route.requestId)
                dismiss()
            }) { Text("取消") }
        },
        confirmButton = { /* ... */ },
    )
    // 点遮罩关闭后未调 cancelRenameResult -> 父 VM 的 deferred.await() 永久挂起！
}
```

```kotlin
// ✅ 正确：用 DisposableEffect(route.requestId) 兜底取消 + 父 VM 的 onCleared() 兜底 complete(null)
@Composable
fun OverlayScope.RenameFolderDialog(route: RenameFolderDialogRoute) {
    val db = LocalDatabase.current
    val parentVm: BookmarkManageViewModel = viewModel(scope = BookmarkManageRoute::class) {
        BookmarkManageViewModel(db)
    }
    DisposableEffect(route.requestId) {
        onDispose { parentVm.cancelRenameResult(route.requestId) }
    }
    // 确认时调用 parentVm.submitRenameResult(route.requestId, trimmed)
    // 取消时调用 parentVm.cancelRenameResult(route.requestId) 并 dismiss()
}
```

---

## 2. `:sharedUI` 首次接入页面编排的依赖前置核对清单

开始在 `:sharedUI` 编写首批业务页面前，请先核对以下构建依赖（基于当前 `sharedUI/build.gradle.kts`、`lib/nav3/build.gradle.kts`、`gradle/libs.versions.toml` 实核）：

1. **必须接入 `:lib:nav3`**：
   - 在 `sharedUI/build.gradle.kts` 的 `commonMain.dependencies` 中加入 `api(project(":lib:nav3"))`（或 `implementation`）。
   - 接入后将**一次性传递获得**以下完整基建，无需在 `sharedUI` 重复声明：
     - `compose-runtime`、`compose-ui`、`compose-foundation`、`compose-animation`、`compose-material3`（`1.13.0`）
     - `compose-nav3`（`1.2.0`，同时传递 `androidx.savedstate` / `savedstate-compose`）
     - `kotlinx-serialization-core`（`1.13.0`，且 `sharedUI` 已启用 `alias(libs.plugins.kotlinx.serialization)`）
     - `androidx-lifecycle-viewmodel`、`androidx-lifecycle-viewmodel-compose`、`androidx-lifecycle-runtime-compose`（`2.11.0`）
     - 内置 MD3 `dialog()` / `bottomSheet()` / `drawer()` Overlay 组件与 `rememberNavController` `SavedState` 持久化 API。
2. **必须补齐 `orbit-compose`**：
   - 当前 `sharedUI` 已有 `orbit-core` 与 `orbit-viewmodel`（`orbit = "12.0.1"`），但尚未引入 `orbit-compose`。
   - 在 `gradle/libs.versions.toml` `[libraries]` 中补充：
     ```toml
     orbit-compose = { module = "org.orbit-mvi:orbit-compose", version.ref = "orbit" }
     ```
   - 在 `sharedUI/build.gradle.kts` 的 `commonMain.dependencies` 中加入 `api(libs.orbit.compose)`，即可使用标准 `org.orbitmvi.orbit.compose.collectAsState` 与 `collectSideEffect`。
3. **按需补充的 UI 扩展依赖**：
   - **图标库**：`libs.versions.toml` 已声明 `compose-material-icons-core`（`1.7.3`），需要 Material 图标时直接在 `sharedUI` 加入 `api(libs.compose.material.icons.core)`；
   - **分页 UI**：`libs.versions.toml` 已有 `paging = "3.5.3"` 与 `androidx-paging-common`，若页面需要 `collectAsLazyPagingItems()`，在 toml 补齐 `androidx-paging-compose = { module = "androidx.paging:paging-compose", version.ref = "paging" }` 并接入 `sharedUI`；
   - **资源与自适应布局**：按实际页面需求决定是否引入 Compose Resources 或 Material3 Adaptive / NavigationSuite。

---

## 3. 页面编排 PR 自检清单（7 维度）

提交或评审 UI 页面编排改动前，逐项核对：

### 维度 1：目录与命名
- [ ] 页面位于 `top.kagg886.pmf2.ui.pages` 下，目录树与导航路由树一一对应，复用组件放在 `top.kagg886.pmf2.ui.component`。
- [ ] 文件名全部小写且严格遵守职责分工：`routes.kt`（仅容器/子图目录）、`model.kt`、`screen.kt`、`util.kt`（可选）、`page-model.kt` / `page-screen.kt`（仅 Pager 多子页）。
- [ ] Stateful `XxxScreen` 与 Stateless `private fun XxxScreenContent` 职责分离清晰，命名贴合 Pixiv 业务域且无无关模块命名残留。

### 维度 2：路由与 `SavedState` 序列化
- [ ] 所有 `Navigation`、`Destination` 与 Overlay 路由均为 `@Serializable` 的 `data object` / `data class`，仅携带轻量可序列化值参数（无大对象、无 Lambda）。
- [ ] 新增的全部 `@Serializable` 路由（含 Overlay 路由）均已注册到 `navSavedStateConfiguration` 的对应 `registerXxxRoutes()` 模块中。
- [ ] 同 `NavGraph` 内 `Destination` / `Navigation` 的 `routeClass` 全局唯一；容器级 Overlay 未在子 `destination` 重复注册同名路由类。
- [ ] `App()` 中已用 `remember { buildAppNavGraph() }` 缓存 `NavGraph`，且 `rememberNavController(graph, configuration)` 传入稳定的顶层 `SavedStateConfiguration`。

### 维度 3：层级壳层与 `SideEffect` 隔离
- [ ] 所有子页面均通过壳层嵌套链包裹（如 `SummaryScreen` -> `HomeScreen` -> `MainScreen` -> `RootScreen`）。
- [ ] 每个非叶子容器的 `SideEffect` 仅且只在对应 `XxxScreen(content)` 中通过 `collectSideEffect` 消费；子页面与 Overlay 严禁收集祖先 `SideEffect`。

### 维度 4：MVI 状态与跨页回传
- [ ] 所有 ViewModel 均继承 `top.kagg886.pmf2.util.BaseViewModel<State, Effect>`，实现 `Syntax.init()`，用户意图使用带业务 tag 的 `intent("tag")` / `subIntent("tag")` 公开方法（不额外定义 `sealed interface Intent`）。
- [ ] 列表分页使用 `cachedIn(viewModelScope + Dispatchers.IO)`，表单草稿留 UI 层，高频独立字段按需使用内嵌 `MutableStateFlow` 避免整树重组。
- [ ] 跨页/弹窗返回值严格遵守模式 A（祖先 `intent` 更新共享 `State`）或模式 B（受管 `CompletableDeferred` + `requestId` + `DisposableEffect` 取消兜底 + `onCleared` 清理），无裸回调、无 UI 直接改共享态。

### 维度 5：Overlay 与退场动画
- [ ] 全部导航操作均在 `controller.transition { ... }` 内完成，未出现已删除旧 API（`transaction`、`switchBranch`、`closeBranch`、`pushOverlay`、`NavTreeNode`、`.key`）。
- [ ] 内置 `dialog()` / `bottomSheet()` / `drawer()` 内容中未再次调用 `onRemove { ... }`；自定义 `overlay()` 若使用 `onRemove`，未依赖私有 VM 的 `viewModelScope`。
- [ ] `BottomSheetPageScaffold` 满足三项硬约束（`initialPopupType != Hidden`、`maxExpandedHeight` 合法、`popupTypeChangeRequest(Expanded) == true`），长列表内容使用了 `Modifier.matchContent()`。
- [ ] 页面返回按钮区分 `pop(includeAllOverlay = true)` 与默认 `pop(includeAllOverlay = false)`。

### 维度 6：作用域 ViewModel
- [ ] 全部页面与 Overlay 均导入 `top.kagg886.pmf2.util.nav3.viewmodel.viewModel`（零误导 `androidx.lifecycle.viewmodel.compose.viewModel`）。
- [ ] 非叶子层共享 VM 在 `routes.kt` 使用 `registerViewModel` 声明（纯路由参数直传工厂，需 `CompositionLocal` 时占位声明并在对应壳层首次初始化）；叶子层 VM 直接在 `screen.kt` 中 `viewModel(key = ...) { ... }` 创建。
- [ ] 需在冷恢复同帧稳定复用父页面 VM 的 Overlay 显式传入了 `scope = ParentRoute::class`（若父 VM 带必选构造参数则一并传入一致的初始化 lambda）；需打破祖先复用创建独立实例时显式传入了 `viewModelStoreOwner = LocalNavScopeChain.current.first().viewModelStoreOwner`。

### 维度 7：多平台安全区与响应式布局
- [ ] 页面正确适配 Android `enableEdgeToEdge()` 与 iOS `.ignoresSafeArea(.all)` 下的 `WindowInsets`（状态栏、导航栏、软键盘 `imePadding()`），不与内置 `DialogPageScaffold` / `BottomSheetPageScaffold` / `DrawerSheetPageScaffold` 的安全区重复叠加造成双倍留白。
- [ ] 在 Desktop 最小窗口 `350x600` 下无内容溢出、按钮裁切或不可滚动死区；宽屏/窄屏分栏通过 `NavHost(sceneStrategies = ...)` 或宽度断点响应。
