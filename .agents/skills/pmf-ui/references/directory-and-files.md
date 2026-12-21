# 目录组织与文件职责规范（路由树 = 目录树）

本文档定义 `Pixiv-MultiPlatform`（`:sharedUI`）中 UI 页面的目录结构、文件命名与职责划分、6 类标准目录模板、层级壳层嵌套与作用域 ViewModel 分层铁律，以及新建页面/子图/Overlay 的分步操作清单。

> 范围约定：本文档仅规范 **UI 页面编排与目录/文件结构**；不涉及后端 Room/Ktor/Pixko 实现、Gradle 构建脚本或配色/视觉规范。

---

## 一、包路径与路由树映射总览

### 1. 固定包路径

| 包路径 | 职责 |
|---|---|
| `top.kagg886.pmf2` | 应用入口 `App.kt`（提供 `LocalDatabase`、创建根 `NavGraph`/`NavController`、挂载 `NavHost`） |
| `top.kagg886.pmf2.util` | MVI 基类 `BaseViewModel<State, Effect>` 及带链路日志的 `intent(tag)` / `subIntent(tag)` |
| `top.kagg886.pmf2.ui.component` | 跨页面复用的通用 UI 组件与壳层（如自适应导航栏、通用空态/错误态、跨子图复用的纯 Stateless 展示面板） |
| `top.kagg886.pmf2.ui.pages` | **全部业务页面根包**，严格按 `:lib:nav3` 导航树层级映射子目录 |

### 2. 路由声明硬规范

1. **全量 `@Serializable` 并注册到 `navSavedStateConfiguration`**：所有 `Navigation`、`Destination`、Overlay 路由类统一标注 `@kotlinx.serialization.Serializable`，且必须在对应 `routes.kt` 的 `PolymorphicModuleBuilder<Any>.registerXxxRoutes()` 中通过 `subclass(XxxRoute::class)` 注册，最终汇总到根 `AppNavSavedStateConfiguration`（`NavRootRoute` 已由 `:lib:nav3` 自动内置，无需重复注册）。服务于 `SavedState` 持久化恢复与后续 DeepLink 透传 `NavDisplay`。
2. **轻量值参数**：无参路由使用 `data object`，有参路由使用 `data class` 且**只携带可序列化的轻量值类型**（`Long`、`String`、`Int`、`Boolean`、`enum` 等）；严禁携带实体大对象、Lambda 回调、ViewModel 或 `NavController`。
3. **全局唯一 `routeClass`**：同一 `NavGraph` 内，任意 `navigation<R>` 与 `destination<R>` 的 `routeClass` 必须全局唯一（`NavGraph` 初始化阶段会校验重复并抛 `IllegalArgumentException`）。容器级 Overlay 也不应在子 `destination` 上重复注册同名路由类。

### 3. 完整示例目录树

遵循**路由树 = 目录树、文件名统一小写（含连字符 `page-model.kt` / `page-screen.kt`）**：

```text
sharedUI/src/commonMain/kotlin/top/kagg886/pmf2/
├── App.kt                                    # 顶层入口：LocalDatabase、rememberNavController、NavHost
├── util/
│   └── vm.kt                                 # BaseViewModel、intent(tag)、subIntent(tag)
└── ui/
    ├── component/                            # 跨页复用组件与纯 Stateless 共享视图
    │   ├── adaptive-scaffold.kt              # 自适应底部栏/Rail/Drawer 壳层
    │   ├── illust-detail-content.kt          # 可被多子图复用的作品详情 Stateless 内容
    │   └── state-placeholder.kt              # 通用 Loading / Failed / Empty 展示件
    └── pages/                                # [类型1] 应用根导航目录（对应 NavRootRoute）
        ├── routes.kt                         # buildAppNavGraph() + AppNavSavedStateConfiguration + 全局 Overlay
        ├── model.kt                          # RootViewModel / RootState / RootEffect
        ├── screen.kt                         # RootScreen(content)：根壳层（SnackbarHost + RootEffect 消费）
        ├── login/                            # [类型3] 标准叶子页面（登录页，挂在 Root 下）
        │   ├── model.kt                      # LoginViewModel / LoginState / LoginEffect
        │   └── screen.kt                     # @Serializable LoginRoute + LoginScreen + LoginScreenContent
        └── main/                             # [类型2] 非叶子容器 / 主嵌套子图（MainRoute）
            ├── routes.kt                     # MainRoute + installMainGraph() + registerMainRoutes()
            ├── model.kt                      # MainViewModel / MainState / MainEffect
            ├── screen.kt                     # MainScreen(content)：主框架壳层 + MainEffect 消费
            ├── home/                         # [类型2] 嵌套子图（HomeRoute，主 Tab 容器）
            │   ├── routes.kt                 # HomeRoute + installHomeGraph() + registerHomeRoutes()
            │   ├── model.kt                  # HomeViewModel / HomeState / HomeEffect
            │   ├── screen.kt                 # HomeScreen(content)：首页 Tab 壳层 + HomeEffect 消费
            │   ├── summary/                  # [类型3] 首页推荐总览（叶子页）
            │   │   ├── model.kt
            │   │   └── screen.kt
            │   └── ranking/                  # [类型5] 带 HorizontalPager 的多子页目录（排行榜）
            │       ├── model.kt              # RankingViewModel（管理页签列表与选中状态）
            │       ├── screen.kt             # RankingRoute + RankingScreen + HorizontalPager
            │       ├── page-model.kt         # RankingPageViewModel（单个榜单页独立 VM）
            │       └── page-screen.kt        # RankingPageScreen（单个榜单页 UI）
            ├── illust/                       # [类型2] 作品列表与详情子图（IllustRoute）
            │   ├── routes.kt                 # IllustRoute + installIllustGraph() + 列表级筛选 Drawer
            │   ├── model.kt                  # IllustListViewModel（列表与筛选共享 VM）
            │   ├── screen.kt                 # IllustScreen(content)
            │   ├── content/                  # [类型3] 作品列表主视图（叶子页）
            │   │   ├── screen.kt             # 复用 IllustListViewModel 时可省略 model.kt
            │   │   └── util.kt               # 本页专属筛选枚举、展示映射与格式化函数
            │   ├── filter/                   # [类型4] MD3 Drawer 筛选抽屉（复用 IllustListViewModel）
            │   │   └── screen.kt             # IllustFilterDrawerRoute + DrawerSheetPageScaffoldScope
            │   ├── detail/                   # [类型3] 作品详情页（叶子页 + 页面私有 BottomSheet）
            │   │   ├── model.kt              # IllustDetailViewModel
            │   │   └── screen.kt             # IllustDetailRoute + IllustDetailScreen + IllustDetailContent
            │   └── tag_edit/                 # [类型4] MD3 BottomSheet 标签编辑（挂在 detail 下）
            │       ├── model.kt              # 有独立提交状态时保留 model.kt
            │       └── screen.kt             # IllustTagEditSheetRoute + BottomSheetPageScaffoldScope
            ├── search/                       # [类型6] 另一子图复用作品详情 UI 的示例目录
            │   ├── routes.kt                 # SearchRoute + installSearchGraph()
            │   ├── index/
            │   │   ├── model.kt
            │   │   └── screen.kt
            │   └── detail/
            │       └── screen.kt             # 独立 @Serializable SearchIllustDetailRoute 包装共享 UI
            └── settings/                     # [类型2] 设置子图（SettingsRoute）
                ├── routes.kt                 # SettingsRoute + installSettingsGraph() + LogoutConfirmRoute
                ├── index/                    # [类型3] 设置首页
                │   ├── model.kt
                │   └── screen.kt
                └── logout_confirm/           # [类型4] MD3 Dialog 退出确认弹窗（无独立 VM）
                    └── screen.kt             # LogoutConfirmRoute + OverlayScope + DialogPageScaffold
```

---

## 二、标准文件职责矩阵与命名规范

每个目录按需包含以下 6 种标准小写文件，严禁随意发明 `viewmodel.kt`、`ui.kt`、`fragment.kt`、`contract.kt` 等别名：

| 文件名 | 适用目录 | 核心内容与职责 | 命名规范 | 可省略条件 |
|---|---|---|---|---|
| `routes.kt` | 仅**应用根目录**与**非叶子容器目录** | 声明本层 `@Serializable` 容器路由（根图用内置 `NavRootRoute`），编写 `NavGraphBuilder.installXxxGraph()`（根目录为 `buildAppNavGraph()`），暴露 `PolymorphicModuleBuilder<Any>.registerXxxRoutes()` 注册本子图全部路由（根目录聚合为 `AppNavSavedStateConfiguration`），声明本层 `registerViewModel<VM>`，挂载子图、子页面与本层 `dialog` / `bottomSheet` / `drawer` / `overlay` | 图装配函数 `NavGraphBuilder.install<Name>Graph()`；序列化注册函数 `PolymorphicModuleBuilder<Any>.register<Name>Routes()`；容器路由 `<Name>Route` | 叶子页面与 Overlay 目录**禁止**创建 `routes.kt`（其路由类直接声明在自身 `screen.kt` 顶部，由父目录 `routes.kt` 注册到导航图与 `register<Name>Routes()`） |
| `model.kt` | 需要独立状态管理的容器目录、叶子页面、复杂 Overlay | 同文件集中定义：`XxxViewModel : BaseViewModel<XxxState, XxxEffect>`、`sealed interface XxxState`、`sealed interface XxxEffect`（无独立 `sealed interface Intent`，意图即 VM 公开方法） | `<Name>ViewModel`、`<Name>State`、`<Name>Effect`（同目录唯一） | 纯静态页面、或完全复用祖先作用域 VM 的子页/弹窗（如 `logout_confirm/`、`filter/`）省略 `model.kt` |
| `screen.kt` | **几乎所有目录必备**（纯分组透传容器除外） | - **容器目录**：声明 `XxxScreen(content: @Composable () -> Unit)` 壳层，嵌套父壳层、获取并独占本层 scoped VM 的 `collectSideEffect`。<br>- **叶子目录**：顶部声明 `@Serializable` Route + Stateful `XxxScreen(route)` + Stateless `private fun XxxScreenContent(...)` + 私有子组件。<br>- **Overlay 目录**：顶部声明 `@Serializable` Route + 对应 Scope 接收者函数（`OverlayScope` / `BottomSheetPageScaffoldScope` / `DrawerSheetPageScaffoldScope`） | Stateful 入口 `<Name>Screen`，Stateless 内容 `private fun <Name>ScreenContent` | 纯路由分组子图（无共享壳层 UI、无共享 VM、无本层 SideEffect，如 `settings/`）可省略 `screen.kt` |
| `util.kt` | 任意页面目录（按需） | 仅服务于**当前页面**的展示模型映射、筛选/排序枚举、格式化工具函数、小型纯计算辅助 | 按领域含义命名函数/类型；尽量标记 `internal` | 无本页专属辅助逻辑时省略；若被跨页复用，立即提升至 `ui/component/` 或对应工具包 |
| `page-model.kt` | 仅带 `HorizontalPager` 的多子页目录 | 承载单个 Pager 子页的独立 `XxxPageViewModel`、`XxxPageState`、`XxxPageEffect` | `<Name>PageViewModel` / `<Name>PageState` / `<Name>PageEffect` | 非 Pager 目录不使用 |
| `page-screen.kt` | 仅带 `HorizontalPager` 的多子页目录 | 承载单个 Pager 子页的 Stateful `XxxPageScreen(pageKey, ...)`（使用 `viewModel(key = ...)`）与 Stateless `private fun XxxPageScreenContent(...)` | `<Name>PageScreen` / `<Name>PageScreenContent` | 非 Pager 目录不使用 |

---

## 三、两大架构铁律（编写代码前必读）

### 铁律 1：层级壳层嵌套与 `SideEffect` 独占

在 `:lib:nav3` 中，每个被渲染的叶子页面都在 `NavHost` 的 `NavEntry` 内独立组合。为了保证每一层容器的脚手架与副作用监听准确挂载，**叶子页面必须逐层嵌套所有祖先壳层**：

```text
SummaryScreen()
  └── HomeScreen {           // 绑定 HomeViewModel，独占 HomeEffect 消费 + 首页 Tab 栏
        └── MainScreen {     // 绑定 MainViewModel，独占 MainEffect 消费 + 主导航框架
              └── RootScreen { // 绑定 RootViewModel，独占 RootEffect 消费 + 全局 SnackbarHost
                    // SummaryScreenContent(...)
                  }
            }
      }
```

严格红线：
1. **每层 `XxxScreen(content)` 唯一对应一个非叶子 `NavigationSpec`**，并且必须在内部先嵌套直接父层的 `ParentScreen { ... }`（直到 `RootScreen`）。
2. **本层 scoped ViewModel 的 `collectSideEffect { ... }` 只能且必须写在对应的 `XxxScreen` 中**。
3. **子页面与 Overlay 严禁收集父级 VM 的 `collectSideEffect`**（否则会导致同一副作用被多层重复消费或抢占导航事件）；子页面只允许读取父级 `State`（`collectAsState()`）或调用父级 `intent` 方法。

### 铁律 2：作用域 ViewModel 分层与导入规范

`:lib:nav3` 的 `viewModel(...)` 通过 `LocalNavScopeChain` 按 **Pass 1（沿活跃链复用已有实例）→ Pass 2（查非叶子节点 `registerViewModel` 声明）→ Pass 3（落到当前节点 `ViewModelStoreOwner`）** 三阶段解析。

| 层级 | `routes.kt` 中是否调用 `registerViewModel` | `screen.kt` 中如何获取 / 创建 | 生命周期 |
|---|---|---|---|
| **非叶子层**（`navGraph` 根图 / `navigation<R>` 容器） | **必须调用** `registerViewModel<VM>()` 或 `registerViewModel<VM> { route -> ... }` | - 纯路由构造：容器壳层与子页直接调用 `viewModel<VM>()`。<br>- 需 `CompositionLocal`（如 `LocalDatabase`）：`routes.kt` 占位声明 `registerViewModel<VM>()`，对应容器壳层 `XxxScreen` 首次调用 `viewModel<VM> { XxxViewModel(db) }` 锚定到容器节点，后续子页/Overlay 直接调用 `viewModel<VM>()` 复用。 | 绑定对应 `NavigationNode`，仅当该子图整体出栈时 `onCleared()` |
| **叶子层**（`destination<R>`） | **禁止/不支持**（`DestinationBuilder` 无此 API） | 直接在叶子 `XxxScreen` 中调用 `viewModel { XxxViewModel(route.id, db) }`（如需按条件重建或 Pager 子页隔离，显式传 `key = ...`） | 绑定当前 `DestinationNode`，该页出栈即 `onCleared()` |
| **Overlay 层**（`dialog`/`bottomSheet`/`drawer`/`overlay`） | 无 `registerViewModel` | - 复用祖先 VM：直接 `viewModel<ParentViewModel>()`（命中 Pass 1）。<br>- 私有 VM：`viewModel { OverlayViewModel(...) }`（命中 Pass 3，绑定 `OverlayInstance.id`）。 | 私有 VM 随 Overlay 关闭同步清理 |

**强制导入检查**：
- **必须**导入 `top.kagg886.pmf2.util.nav3.viewmodel.viewModel`（**严禁**误导 `androidx.lifecycle.viewmodel.compose.viewModel`）。
- **必须**导入 `org.orbitmvi.orbit.compose.collectAsState` 与 `org.orbitmvi.orbit.compose.collectSideEffect`。
- **无第三方 DI 框架**（无 Koin / Hilt / Dagger）：依赖通过 `CompositionLocal`（如 `LocalDatabase`、`LocalNavController`）、单例 `object` 与 ViewModel 构造函数显式装配。

---

## 四、6 类标准目录详解与完整代码示例

### 类型 1：应用根导航目录（`top.kagg886.pmf2.ui.pages`）

根导航目录对应 `:lib:nav3` 内置的 `NavRootRoute`，放置根图装配 `routes.kt`、应用级 `model.kt`、根壳层 `screen.kt`，并由 `App.kt` 统一启动。

#### 1.1 `App.kt` 装配入口（`top.kagg886.pmf2`）

```kotlin
package top.kagg886.pmf2

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import top.kagg886.pmf2.ui.pages.AppNavSavedStateConfiguration
import top.kagg886.pmf2.ui.pages.buildAppNavGraph
import top.kagg886.pmf2.util.nav3.controller.rememberNavController
import top.kagg886.pmf2.util.nav3.ui.NavHost

@Composable
fun App() {
    // 必须用 remember 固定 graph 引用，避免重组重置 NavController
    val graph = remember { buildAppNavGraph() }
    // :lib:nav3 已移除无参 rememberNavController(graph)，必须显式传入 SavedStateConfiguration
    val controller = rememberNavController(
        graph = graph,
        configuration = AppNavSavedStateConfiguration,
    )

    NavHost(
        controller = controller,
        modifier = Modifier.fillMaxSize(),
    )
}
```

#### 1.2 `ui/pages/routes.kt`（根 `navGraph` 与 `AppNavSavedStateConfiguration` 聚合）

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

/**
 * 聚合全应用 @Serializable 路由（含 Navigation / Destination / Overlay）。
 * NavRootRoute 已由 :lib:nav3 内置注册，调用方无需重复注册。
 */
val AppNavSavedStateConfiguration: SavedStateConfiguration = navSavedStateConfiguration {
    subclass(LoginRoute::class)
    registerMainRoutes()
}

fun buildAppNavGraph(
    startDestination: Any = MainRoute,
): NavGraph = navGraph(startDestination = startDestination) {
    // 非叶子根图：声明应用级作用域 VM（在 RootScreen 中注入 LocalDatabase 创建）
    registerViewModel<RootViewModel>()

    // 根级登录页
    destination<LoginRoute> {
        content { route -> LoginScreen(route) }
    }

    // 挂载主业务子图
    installMainGraph()
}
```

#### 1.3 `ui/pages/model.kt`（应用级 `RootViewModel`）

```kotlin
package top.kagg886.pmf2.ui.pages

import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent

class RootViewModel(
    private val db: AppDatabase,
) : BaseViewModel<RootState, RootEffect>(
    name = "RootViewModel",
    initial = RootState(),
) {
    override suspend fun Syntax<RootState, RootEffect>.init() {
        // 读取全局会话/基础配置
    }

    fun showToast(message: String) = intent("show-toast") {
        postSideEffect(RootEffect.ShowSnackbar(message))
    }

    fun requireReLogin() = intent("require-relogin") {
        postSideEffect(RootEffect.NavigateToLogin)
    }
}

data class RootState(
    val isOfflineMode: Boolean = false,
)

sealed interface RootEffect {
    data class ShowSnackbar(val message: String) : RootEffect
    data object NavigateToLogin : RootEffect
}
```

#### 1.4 `ui/pages/screen.kt`（根壳层 `RootScreen`）

```kotlin
package top.kagg886.pmf2.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import org.orbitmvi.orbit.compose.collectSideEffect
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.ui.pages.login.LoginRoute
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
fun RootScreen(
    content: @Composable () -> Unit,
) {
    val db = LocalDatabase.current
    val navController = LocalNavController.current
    // 命中 NavRootRoute 的 registerViewModel<RootViewModel>()，锚定到根作用域
    val vm = viewModel<RootViewModel> { RootViewModel(db) }
    val snackbarHostState = remember { SnackbarHostState() }

    // 独占 RootViewModel 的 SideEffect 消费
    vm.collectSideEffect { effect ->
        when (effect) {
            is RootEffect.ShowSnackbar -> snackbarHostState.showSnackbar(effect.message)
            RootEffect.NavigateToLogin -> navController.transition {
                navigateToOrPopUpTo(LoginRoute)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            content()
        }
    }
}
```

---

### 类型 2：非叶子容器 / 嵌套子图目录（以 `ui/pages/main/` 与 `ui/pages/main/home/` 为例）

非叶子目录负责把一组强关联的页面、子图与共享 Overlay 聚合成一个 `navigation<XxxRoute>` 作用域节点。

#### 2.1 `ui/pages/main/routes.kt`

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
import top.kagg886.pmf2.ui.pages.main.settings.installSettingsGraph
import top.kagg886.pmf2.ui.pages.main.settings.logout_confirm.LogoutConfirmDialog
import top.kagg886.pmf2.ui.pages.main.settings.logout_confirm.LogoutConfirmRoute
import top.kagg886.pmf2.ui.pages.main.settings.registerSettingsRoutes
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder
import top.kagg886.pmf2.util.nav3.util.dialog

@Serializable
data object MainRoute

fun PolymorphicModuleBuilder<Any>.registerMainRoutes() {
    subclass(MainRoute::class)
    subclass(LogoutConfirmRoute::class)
    registerHomeRoutes()
    registerIllustRoutes()
    registerSettingsRoutes()
}

fun NavGraphBuilder.installMainGraph() {
    navigation<MainRoute>(startDestination = HomeRoute) {
        // 1. 声明容器级共享 ViewModel
        registerViewModel<MainViewModel>()

        // 2. 注册容器级共享 Overlay（整个 MainRoute 子图下任意子页均可呼起）
        dialog<LogoutConfirmRoute>(
            dismissOnBack = true,
            dismissOnClickOutside = true,
        ) { route ->
            LogoutConfirmDialog(route)
        }

        // 3. 挂载下级子图
        installHomeGraph()
        installIllustGraph()
        installSettingsGraph()
    }
}
```

#### 2.2 `ui/pages/main/model.kt`

```kotlin
package top.kagg886.pmf2.ui.pages.main

import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent

class MainViewModel(
    private val db: AppDatabase,
) : BaseViewModel<MainState, MainEffect>(
    name = "MainViewModel",
    initial = MainState(),
) {
    override suspend fun Syntax<MainState, MainEffect>.init() {
        // 加载当前账号摘要信息
    }

    fun requestLogout() = intent("request-logout") {
        postSideEffect(MainEffect.OpenLogoutConfirm)
    }

    fun confirmLogout() = intent("confirm-logout") {
        // 清理本地会话并通知切回登录页
        postSideEffect(MainEffect.LoggedOut)
    }
}

data class MainState(
    val userName: String = "",
    val unreadNoticeCount: Int = 0,
)

sealed interface MainEffect {
    data object OpenLogoutConfirm : MainEffect
    data object LoggedOut : MainEffect
}
```

#### 2.3 `ui/pages/main/screen.kt`（容器壳层 `MainScreen`）

```kotlin
package top.kagg886.pmf2.ui.pages.main

import androidx.compose.runtime.Composable
import org.orbitmvi.orbit.compose.collectSideEffect
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.ui.pages.RootScreen
import top.kagg886.pmf2.ui.pages.RootViewModel
import top.kagg886.pmf2.ui.pages.main.settings.logout_confirm.LogoutConfirmRoute
import top.kagg886.pmf2.util.nav3.util.closeOverlay
import top.kagg886.pmf2.util.nav3.util.pushSingleTop
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
fun MainScreen(
    content: @Composable () -> Unit,
) {
    RootScreen {
        val db = LocalDatabase.current
        val navController = LocalNavController.current
        val rootVm = viewModel<RootViewModel>()
        // 命中 MainRoute 的 registerViewModel<MainViewModel>()
        val mainVm = viewModel<MainViewModel> { MainViewModel(db) }

        // 独占 MainViewModel 的 SideEffect 消费
        mainVm.collectSideEffect { effect ->
            when (effect) {
                MainEffect.OpenLogoutConfirm -> navController.transition {
                    pushSingleTop(LogoutConfirmRoute)
                }
                MainEffect.LoggedOut -> {
                    navController.transition { closeOverlay<LogoutConfirmRoute>() }
                    rootVm.requireReLogin()
                }
            }
        }

        content()
    }
}
```

#### 2.4 下级嵌套容器示例：`ui/pages/main/home/routes.kt` 与 `screen.kt`

```kotlin
// ui/pages/main/home/routes.kt
package top.kagg886.pmf2.ui.pages.main.home

import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.PolymorphicModuleBuilder
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.ui.pages.main.home.ranking.RankingRoute
import top.kagg886.pmf2.ui.pages.main.home.ranking.RankingScreen
import top.kagg886.pmf2.ui.pages.main.home.summary.SummaryRoute
import top.kagg886.pmf2.ui.pages.main.home.summary.SummaryScreen
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder

@Serializable
data object HomeRoute

fun PolymorphicModuleBuilder<Any>.registerHomeRoutes() {
    subclass(HomeRoute::class)
    subclass(SummaryRoute::class)
    subclass(RankingRoute::class)
}

fun NavGraphBuilder.installHomeGraph() {
    navigation<HomeRoute>(startDestination = SummaryRoute) {
        // 无 CompositionLocal 依赖时可直接在 routes.kt 的 initializer 中构造（有参容器可读取 route as XxxRoute）
        registerViewModel<HomeViewModel> { _ -> HomeViewModel() }

        destination<SummaryRoute> {
            content { SummaryScreen() }
        }
        destination<RankingRoute> {
            content { route -> RankingScreen(route) }
        }
    }
}
```

```kotlin
// ui/pages/main/home/screen.kt
package top.kagg886.pmf2.ui.pages.main.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import org.orbitmvi.orbit.compose.collectAsState
import org.orbitmvi.orbit.compose.collectSideEffect
import top.kagg886.pmf2.ui.component.AdaptiveHomeScaffold
import top.kagg886.pmf2.ui.pages.main.MainScreen
import top.kagg886.pmf2.ui.pages.main.home.ranking.RankingRoute
import top.kagg886.pmf2.ui.pages.main.home.summary.SummaryRoute
import top.kagg886.pmf2.util.nav3.util.activeDestination
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.util.popUpTo
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
fun HomeScreen(
    content: @Composable () -> Unit,
) {
    MainScreen {
        val navController = LocalNavController.current
        // 无 CompositionLocal 依赖，已由 routes.kt 的 registerViewModel<HomeViewModel> { ... } 构造
        val homeVm = viewModel<HomeViewModel>()
        val state by homeVm.collectAsState()

        homeVm.collectSideEffect { effect ->
            when (effect) {
                is HomeEffect.SwitchTab -> navController.transition {
                    val target = when (effect.tab) {
                        HomeTab.SUMMARY -> SummaryRoute
                        HomeTab.RANKING -> RankingRoute()
                    }
                    if (activeDestination().route == target) {
                        popUpTo(target::class, inclusive = false)
                    } else {
                        navigateToOrPopUpTo(target)
                    }
                }
            }
        }

        AdaptiveHomeScaffold(
            selectedTab = state.selectedTab,
            onTabSelected = homeVm::selectTab,
            content = content,
        )
    }
}
```

---

### 类型 3：标准叶子页面目录（以 `ui/pages/main/illust/detail/` 为例）

标准叶子页面由 `model.kt` + `screen.kt`（可选 `util.kt`）组成，在父级 `routes.kt` 中以 `destination<XxxRoute>` 注册。若叶子页带有页面私有 Overlay（如作品详情页底部的标签编辑 BottomSheet），直接挂在父级 `routes.kt` 的 `destination<IllustDetailRoute> { ... }` 代码块内。

#### 3.1 `ui/pages/main/illust/detail/model.kt`

```kotlin
package top.kagg886.pmf2.ui.pages.main.illust.detail

import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent

class IllustDetailViewModel(
    private val illustId: Long,
    private val db: AppDatabase,
) : BaseViewModel<IllustDetailState, IllustDetailEffect>(
    name = "IllustDetailViewModel:$illustId",
    initial = IllustDetailState.Loading,
) {
    override suspend fun Syntax<IllustDetailState, IllustDetailEffect>.init() {
        loadDetail()
    }

    fun reload() = intent("reload") { loadDetail() }

    fun openTagEditor() = intent("open-tag-editor") {
        runOn<IllustDetailState.Success> {
            postSideEffect(IllustDetailEffect.OpenTagEditSheet(illustId, state.tags))
        }
    }

    fun updateTags(newTags: List<String>) = intent("update-tags") {
        runOn<IllustDetailState.Success> {
            reduce { state.copy(tags = newTags) }
        }
    }

    private suspend fun Syntax<IllustDetailState, IllustDetailEffect>.loadDetail() {
        reduce { IllustDetailState.Loading }
        // 调用仓库/服务拉取作品详情并 reduce 到 Success 或 Failed
        reduce {
            IllustDetailState.Success(
                illustId = illustId,
                title = "Sample Illust #$illustId",
                authorName = "Artist",
                tags = listOf("original", "landscape"),
            )
        }
    }
}

sealed interface IllustDetailState {
    data object Loading : IllustDetailState
    data class Success(
        val illustId: Long,
        val title: String,
        val authorName: String,
        val tags: List<String>,
    ) : IllustDetailState
    data class Failed(val message: String) : IllustDetailState
}

sealed interface IllustDetailEffect {
    data class OpenTagEditSheet(val illustId: Long, val currentTags: List<String>) : IllustDetailEffect
    data object NavigateBack : IllustDetailEffect
}
```

#### 3.2 `ui/pages/main/illust/detail/screen.kt`

```kotlin
package top.kagg886.pmf2.ui.pages.main.illust.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import org.orbitmvi.orbit.compose.collectSideEffect
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.ui.pages.main.illust.IllustScreen
import top.kagg886.pmf2.ui.pages.main.illust.tag_edit.IllustTagEditSheetRoute
import top.kagg886.pmf2.util.nav3.util.pushSingleTop
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

// 1. 叶子路由声明在 screen.kt 顶部，必须标注 @Serializable
@Serializable
data class IllustDetailRoute(
    val illustId: Long,
)

// 2. Stateful 入口：嵌套直接父壳层 + 创建叶子作用域 VM + 收集状态与副作用
@Composable
fun IllustDetailScreen(route: IllustDetailRoute) {
    IllustScreen {
        val db = LocalDatabase.current
        val navController = LocalNavController.current
        // 叶子层无 registerViewModel，直接由 Pass 3 落到当前 DestinationNode（每个 DestinationNode 已有独立 Store）
        val vm = viewModel {
            IllustDetailViewModel(illustId = route.illustId, db = db)
        }
        val state by vm.collectAsState()

        vm.collectSideEffect { effect ->
            when (effect) {
                is IllustDetailEffect.OpenTagEditSheet -> navController.transition {
                    pushSingleTop(IllustTagEditSheetRoute(effect.illustId))
                }
                IllustDetailEffect.NavigateBack -> navController.transition {
                    pop(includeAllOverlay = true)
                }
            }
        }

        IllustDetailScreenContent(
            state = state,
            onRetry = vm::reload,
            onEditTags = vm::openTagEditor,
        )
    }
}

// 3. Stateless 内容：仅接收 State 与事件回调，便于预览、测试与多子图复用
@Composable
private fun IllustDetailScreenContent(
    state: IllustDetailState,
    onRetry: () -> Unit,
    onEditTags: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        IllustDetailState.Loading -> IllustDetailBody(data = null, onEditTags = onEditTags, modifier = modifier)
        is IllustDetailState.Failed -> IllustDetailError(message = state.message, onRetry = onRetry, modifier = modifier)
        is IllustDetailState.Success -> IllustDetailBody(data = state, onEditTags = onEditTags, modifier = modifier)
    }
}

// 4. 私有子组件就近拆分在同一 screen.kt 底部
@Composable
private fun IllustDetailBody(
    data: IllustDetailState.Success?,
    onEditTags: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Text(text = data?.title ?: "Loading...")
        Button(onClick = onEditTags, enabled = data != null) {
            Text(text = "编辑标签")
        }
    }
}

@Composable
private fun IllustDetailError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Text(text = message)
        Button(onClick = onRetry) { Text(text = "重试") }
    }
}
```

> 若叶子页面同时需要领域格式化/枚举映射（如 `ui/pages/main/illust/content/util.kt`），将其放入同目录 `util.kt`，保持 `screen.kt` 仅做 UI 编排、`model.kt` 仅做状态流转。

---

### 类型 4：MD3 Dialog / BottomSheet / Drawer 与自定义 Overlay 目录

Overlay 同样以独立目录存在（路由树 = 目录树）。**当 Overlay 仅读取并操作祖先容器或宿主页面的共享 ViewModel 时，省略 `model.kt`，只保留 `screen.kt`**。

> 内置 `dialog()` / `bottomSheet()` / `drawer()` 均已在内部通过 `OverlayScope.onRemove` 驱动 320ms 收起动画，业务代码中**严禁再次调用 `onRemove { ... }`**。

#### 4.1 MD3 Dialog（省略 `model.kt`，复用 `MainViewModel`）

```kotlin
// ui/pages/main/settings/logout_confirm/screen.kt
package top.kagg886.pmf2.ui.pages.main.settings.logout_confirm

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.serialization.Serializable
import top.kagg886.pmf2.ui.pages.main.MainViewModel
import top.kagg886.pmf2.util.nav3.components.DialogPageScaffold
import top.kagg886.pmf2.util.nav3.ui.OverlayScope
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data object LogoutConfirmRoute

@Composable
fun OverlayScope.LogoutConfirmDialog(route: LogoutConfirmRoute) {
    // 命中 Pass 1：直接复用活跃链上的 MainViewModel（严禁收集 MainViewModel 的 SideEffect）
    val mainVm = viewModel<MainViewModel>()

    DialogPageScaffold(
        title = { Text("退出登录") },
        text = { Text("确定要退出当前 Pixiv 账号吗？") },
        confirmButton = {
            TextButton(onClick = { mainVm.confirmLogout() }) {
                Text("确认退出")
            }
        },
        dismissButton = {
            TextButton(onClick = { dismiss() }) {
                Text("取消")
            }
        },
    )
}
```

#### 4.2 MD3 Drawer（复用祖先 `IllustListViewModel`，省略 `model.kt`）

```kotlin
// ui/pages/main/illust/filter/screen.kt
package top.kagg886.pmf2.ui.pages.main.illust.filter

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import top.kagg886.pmf2.ui.pages.main.illust.IllustListViewModel
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPageScaffoldScope
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data object IllustFilterDrawerRoute

@Composable
fun DrawerSheetPageScaffoldScope.IllustFilterDrawer(route: IllustFilterDrawerRoute) {
    val listVm = viewModel<IllustListViewModel>()
    val state by listVm.collectAsState()

    Column(modifier = Modifier.padding(16.dp)) {
        Text(text = "当前筛选：${state.sortOrder}")
        Button(
            onClick = {
                listVm.toggleR18Filter()
                close()
            },
        ) {
            Text("应用并关闭")
        }
    }
}
```

注册方式（在父目录 `ui/pages/main/illust/routes.kt` 中）：

```kotlin
drawer<IllustFilterDrawerRoute>(
    direction = DrawerSheetPopupDirection.RIGHT,
) { route ->
    IllustFilterDrawer(route)
}
```

#### 4.3 MD3 BottomSheet（挂在 `destination<IllustDetailRoute>` 内，复用宿主 VM 或配私有 VM）

```kotlin
// ui/pages/main/illust/tag_edit/screen.kt
package top.kagg886.pmf2.ui.pages.main.illust.tag_edit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailRoute
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailViewModel
import top.kagg886.pmf2.util.nav3.components.BottomSheetPageScaffoldScope
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data class IllustTagEditSheetRoute(
    val illustId: Long,
)

@Composable
fun BottomSheetPageScaffoldScope.IllustTagEditSheet(route: IllustTagEditSheetRoute) {
    val db = LocalDatabase.current
    // 显式指定 scope = IllustDetailRoute::class 并传初始化 lambda：
    // 确保 SavedState 进程重建同帧冷恢复时，即便 Overlay 先于父页初始化也能稳定创建并绑定到父页 VM（非叶子容器已 registerViewModel 或无参 VM 时可省略 lambda）
    val detailVm = viewModel<IllustDetailViewModel>(scope = IllustDetailRoute::class) {
        IllustDetailViewModel(illustId = route.illustId, db = db)
    }
    var draftTag by rememberSaveable { mutableStateOf("") }

    // 列表或高内容建议配合 Modifier.matchContent() 贴合实时可见高度
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .matchContent()
            .padding(16.dp),
    ) {
        Text(text = "编辑作品 #${route.illustId} 标签")
        Button(
            onClick = {
                if (draftTag.isNotBlank()) {
                    detailVm.updateTags(listOf(draftTag))
                }
                dismiss()
            },
        ) {
            Text("保存")
        }
    }
}
```

注册方式（在 `ui/pages/main/illust/routes.kt` 的 `destination<IllustDetailRoute>` 内）：

```kotlin
destination<IllustDetailRoute> {
    content { route -> IllustDetailScreen(route) }
    bottomSheet<IllustTagEditSheetRoute>(
        initialPopupType = SheetPosition.PartiallyExpanded,
    ) { route ->
        IllustTagEditSheet(route)
    }
}
```

#### 4.4 自定义非模态 Overlay（裸用 `overlay<R>`）

当需要不遮挡底层交互的悬浮条/下载进度 Banner 时，在对应层级 `routes.kt` 中直接使用 `overlay<R>(dismissOnBack = false, enter = ..., exit = ...)`，目标 `screen.kt` 接收 `OverlayScope` 并由业务显式调用 `dismiss()` 或 `controller.transition { closeOverlay<R>() }` 关闭。

---

### 类型 5：带 `HorizontalPager` 的多子页目录（以 `ui/pages/main/home/ranking/` 为例）

当单页面内部包含多个横向滑动子页（如排行榜的日榜/周榜/月榜）且**每个子页拥有独立的加载状态与滚动列表**时，在同一目录内拆出四文件：
- `model.kt` + `screen.kt`：外层容器（`TabRow` + `HorizontalPager` + 页签切换联动）；
- `page-model.kt` + `page-screen.kt`：单个子页的独立 ViewModel 与 UI，通过 `viewModel(key = ...)` 按子页键隔离实例（均绑定在当前 `DestinationNode` 作用域下，离开排行榜页时统一释放）。

#### 5.1 外层 `model.kt` 与 `screen.kt`

```kotlin
// ui/pages/main/home/ranking/model.kt
package top.kagg886.pmf2.ui.pages.main.home.ranking

import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent

@Serializable
enum class RankingMode { DAILY, WEEKLY, MONTHLY }

class RankingViewModel(
    initialMode: RankingMode,
) : BaseViewModel<RankingState, RankingEffect>(
    name = "RankingViewModel",
    initial = RankingState(modes = RankingMode.entries, selectedMode = initialMode),
) {
    override suspend fun Syntax<RankingState, RankingEffect>.init() = Unit

    fun selectMode(mode: RankingMode) = intent("select-mode") {
        val index = state.modes.indexOf(mode).coerceAtLeast(0)
        reduce { state.copy(selectedMode = mode) }
        postSideEffect(RankingEffect.ScrollToPage(index))
    }
}

data class RankingState(
    val modes: List<RankingMode>,
    val selectedMode: RankingMode,
)

sealed interface RankingEffect {
    data class ScrollToPage(val pageIndex: Int) : RankingEffect
}
```

```kotlin
// ui/pages/main/home/ranking/screen.kt
package top.kagg886.pmf2.ui.pages.main.home.ranking

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import org.orbitmvi.orbit.compose.collectSideEffect
import top.kagg886.pmf2.ui.pages.main.home.HomeScreen
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data class RankingRoute(
    val initialMode: RankingMode = RankingMode.DAILY,
)

@Composable
fun RankingScreen(route: RankingRoute) {
    HomeScreen {
        val vm = viewModel { RankingViewModel(route.initialMode) }
        val state by vm.collectAsState()
        val pagerState = rememberPagerState(
            initialPage = state.modes.indexOf(state.selectedMode).coerceAtLeast(0),
            pageCount = { state.modes.size },
        )
        val scope = rememberCoroutineScope()

        vm.collectSideEffect { effect ->
            when (effect) {
                is RankingEffect.ScrollToPage -> scope.launch {
                    pagerState.animateScrollToPage(effect.pageIndex)
                }
            }
        }

        RankingScreenContent(
            modes = state.modes,
            currentPage = pagerState.currentPage,
            onSelectMode = vm::selectMode,
            pagerContent = {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    RankingPageScreen(mode = state.modes[page])
                }
            },
        )
    }
}

@Composable
private fun RankingScreenContent(
    modes: List<RankingMode>,
    currentPage: Int,
    onSelectMode: (RankingMode) -> Unit,
    pagerContent: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = currentPage) {
            modes.forEachIndexed { index, mode ->
                Tab(
                    selected = currentPage == index,
                    onClick = { onSelectMode(mode) },
                    text = { Text(mode.name) },
                )
            }
        }
        pagerContent()
    }
}
```

#### 5.2 单子页 `page-model.kt` 与 `page-screen.kt`

```kotlin
// ui/pages/main/home/ranking/page-model.kt
package top.kagg886.pmf2.ui.pages.main.home.ranking

import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent

class RankingPageViewModel(
    private val mode: RankingMode,
    private val db: AppDatabase,
) : BaseViewModel<RankingPageState, RankingPageEffect>(
    name = "RankingPageViewModel:${mode.name}",
    initial = RankingPageState.Loading,
) {
    override suspend fun Syntax<RankingPageState, RankingPageEffect>.init() {
        refresh()
    }

    fun refresh() = intent("refresh") {
        reduce { RankingPageState.Success(items = emptyList()) }
    }
}

sealed interface RankingPageState {
    data object Loading : RankingPageState
    data class Success(val items: List<Long>) : RankingPageState
    data class Failed(val message: String) : RankingPageState
}

sealed interface RankingPageEffect
```

```kotlin
// ui/pages/main/home/ranking/page-screen.kt
package top.kagg886.pmf2.ui.pages.main.home.ranking

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import org.orbitmvi.orbit.compose.collectAsState
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
fun RankingPageScreen(mode: RankingMode) {
    val db = LocalDatabase.current
    // 关键：必须传入唯一 key，使每个 Pager 子页在当前 DestinationNode 下拥有独立 VM 实例
    val vm = viewModel(key = "ranking-page:${mode.name}") {
        RankingPageViewModel(mode = mode, db = db)
    }
    val state by vm.collectAsState()

    RankingPageScreenContent(mode = mode, state = state)
}

@Composable
private fun RankingPageScreenContent(
    mode: RankingMode,
    state: RankingPageState,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Text(text = "${mode.name}: $state")
    }
}
```

---

### 类型 6：多子图复用同一 UI 的场景（遵守 `routeClass` 全局唯一）

由于 `:lib:nav3` 强制整个 `NavGraph` 内每个 `Navigation` / `Destination` 的 `routeClass` 全局唯一，**切勿在两个不同子图中注册同一个 `Destination` 路由类**。

当两个不同子图（例如 `illust/` 与 `search/`）都需要各自独立的详情页面节点（各自嵌套各自的父壳层、各自独立入栈）但展示相同的 UI 布局时，采用**独立 `@Serializable` 路由 + 复用 `ui/component/` Stateless 组件（及按需复用 ViewModel 类）**的方案：

```kotlin
// ui/component/illust-detail-content.kt（跨子图复用的纯 Stateless UI）
package top.kagg886.pmf2.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun SharedIllustDetailContent(
    title: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 跨子图复用的纯 UI 编排
}
```

```kotlin
// ui/pages/main/search/detail/screen.kt（Search 子图专属路由，不与 IllustDetailRoute 冲突）
package top.kagg886.pmf2.ui.pages.main.search.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.ui.component.SharedIllustDetailContent
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailState
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailViewModel
import top.kagg886.pmf2.ui.pages.main.search.SearchScreen
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data class SearchIllustDetailRoute(
    val illustId: Long,
)

@Composable
fun SearchIllustDetailScreen(route: SearchIllustDetailRoute) {
    SearchScreen {
        val db = LocalDatabase.current
        val navController = LocalNavController.current
        val vm = viewModel(key = "search-illust-detail:${route.illustId}") {
            IllustDetailViewModel(illustId = route.illustId, db = db)
        }
        val state by vm.collectAsState()

        SharedIllustDetailContent(
            title = (state as? IllustDetailState.Success)?.title,
            onBack = { navController.transition { pop(includeAllOverlay = true) } },
        )
    }
}
```

> 决策原则：若业务上只需要**全局唯一的单个详情目的地**（从任意页面进入同一详情子图），直接把 `IllustDetailRoute` 放在公共祖先（如 `MainRoute` 下）并用 `controller.transition { push(IllustDetailRoute(id)) }` 跳转，无需复制路由类；仅当不同子图需要保留各自独立的父壳层/子图作用域时，才采用类型 6 的双路由包装模式。

---

## 五、分步操作清单（SOP）

### SOP 1：新建嵌套子图（非叶子容器）

1. 在父容器对应目录下新建小写子目录（如 `ui/pages/main/bookmark/`）。
2. 创建 `routes.kt`：
   - 定义 `@Serializable data object BookmarkRoute`（或 `data class`）；
   - 编写 `fun PolymorphicModuleBuilder<Any>.registerBookmarkRoutes()`，注册 `BookmarkRoute` 及本子图内所有下级路由（含叶子页、子图与 Overlay）；
   - 编写 `fun NavGraphBuilder.installBookmarkGraph()`，内部调用 `navigation<BookmarkRoute>(startDestination = ...)`；
   - 如本子图有共享 ViewModel，在 `navigation` 块内调用 `registerViewModel<BookmarkViewModel>()`（或带 initializer 重载）；
   - 挂载容器级 `dialog` / `bottomSheet` / `drawer` / `overlay` 与下级叶子页/子图。
3. 如需容器级共享状态或副作用：创建 `model.kt`（继承 `BaseViewModel`）与 `screen.kt`（编写 `BookmarkScreen(content)`，先嵌套直接父壳层 `MainScreen { ... }`，再初始化/获取本层 VM 并独占 `collectSideEffect`）。
4. 在父目录的 `routes.kt` 中同时调用 `installBookmarkGraph()` 与 `registerBookmarkRoutes()`（确保路由汇入根 `AppNavSavedStateConfiguration` 的 `navSavedStateConfiguration`）。

### SOP 2：新建标准叶子页面

1. 在所属容器目录下新建小写子目录（如 `ui/pages/main/bookmark/detail/`）。
2. 判断是否需要独立状态：
   - 需要：创建 `model.kt`，定义 `XxxViewModel : BaseViewModel<XxxState, XxxEffect>`、`sealed interface XxxState`、`sealed interface XxxEffect`；
   - 完全复用祖先 VM 或纯静态：省略 `model.kt`。
3. 创建 `screen.kt`：
   - 文件顶部声明 `@Serializable` 路由类（确保全图 `routeClass` 唯一）；
   - 编写 Stateful `XxxScreen(route)`：最外层嵌套直接父容器壳层（如 `BookmarkScreen { ... }`）→ 使用 `top.kagg886.pmf2.util.nav3.viewmodel.viewModel { ... }` 获取叶子 VM → 使用 `org.orbitmvi.orbit.compose.collectAsState` 与 `collectSideEffect` → 导航全部经 `LocalNavController.current.transition { ... }`；
   - 编写 Stateless `private fun XxxScreenContent(state, ...)` 及私有子组件。
4. 如存在本页专属枚举/格式化逻辑，补充 `util.kt`；如内部包含多独立状态 `HorizontalPager`，同步拆分 `page-model.kt` 与 `page-screen.kt` 并为每个子页传唯一 `key`。
5. 在父目录 `routes.kt` 中完成两处注册：
   - 在 `navigation` 块内调用 `destination<XxxRoute> { content { route -> XxxScreen(route) } }`（若有页面私有 Overlay，同步写在该 `destination` 块内）；
   - 在 `register<Parent>Routes()` 中添加 `subclass(XxxRoute::class)`，确保进入 `navSavedStateConfiguration`。

### SOP 3：新建 Overlay（Dialog / BottomSheet / Drawer / 自定义浮层）

1. 确定挂载层级与目录归属：
   - 跨多子页共享 → 建目录在对应非叶子容器目录下，并在该容器 `routes.kt` 的 `navigation`（或根 `navGraph`）中注册；
   - 仅单页面私有 → 建目录在所属页面同级/父容器下，并在该页面的 `destination<HostRoute>` 块内注册；
   - 切勿在容器和子 `destination` 上重复注册同名 Overlay 路由类。
2. 如 Overlay 仅操作祖先/宿主共享 VM，省略 `model.kt`；仅当 Overlay 自身具备独立异步提交流程时才新建 `model.kt`。
3. 创建 `screen.kt`：
   - 顶部声明 `@Serializable` Overlay 路由类；
   - 按形态声明对应 Scope 接收者函数：`OverlayScope.XxxDialog`（内配 `DialogPageScaffold`）、`BottomSheetPageScaffoldScope.XxxSheet`（列表内容配合 `Modifier.matchContent()`）、`DrawerSheetPageScaffoldScope.XxxDrawer` 或自定义 `OverlayScope.XxxBanner`；
   - 复用祖先 VM 时仅读 `State` 或调 `intent`（若需在 `SavedState` 冷恢复时稳定绑定带参父 `Destination` VM，显式传 `viewModel<ParentVm>(scope = ParentRoute::class) { ParentVm(...) }`），严禁收集祖先 `collectSideEffect`；内置 MD3 组件严禁再次调用 `onRemove`。
4. 在对应 `routes.kt` 中完成两处注册：
   - 使用 `NavRouteUtils` 的 `dialog<R>` / `bottomSheet<R>` / `drawer<R>`（或 `overlay<R>`）注册 UI；
   - 在 `register<Parent>Routes()` 中添加 `subclass(XxxOverlayRoute::class)`，确保进入 `navSavedStateConfiguration`。
5. 触发方通过 `controller.transition { pushSingleTop(XxxOverlayRoute(...)) }` 打开，通过 Scope 的 `dismiss()` / `close()` 或 `controller.transition { closeOverlay<XxxOverlayRoute>() }` 关闭。

---

## 六、提交前自检清单

- [ ] 包路径是否在 `top.kagg886.pmf2.ui.pages.*` 下，目录树是否与 `:lib:nav3` 路由树一一对应，文件名全部小写。
- [ ] 所有 `Navigation`、`Destination`、Overlay 路由类是否全部标注 `@Serializable`、仅携轻量值参数，且全部通过 `subclass(...)` 注册进 `AppNavSavedStateConfiguration`（`navSavedStateConfiguration`）。
- [ ] `App.kt` 是否使用 `remember { buildAppNavGraph() }` + `rememberNavController(graph = graph, configuration = AppNavSavedStateConfiguration)`。
- [ ] 全图所有 `Navigation`/`Destination` 的 `routeClass` 是否全局唯一。
- [ ] 非叶子层是否在 `routes.kt` 调用 `registerViewModel`，叶子层是否直接用 `top.kagg886.pmf2.util.nav3.viewmodel.viewModel`（未误导 `androidx` 版本）。
- [ ] 叶子页是否按层级嵌套祖先 `XxxScreen { ... }`，且每层 `collectSideEffect` 仅由对应层 `XxxScreen` 独占消费。
- [ ] 是否全部使用 `org.orbitmvi.orbit.compose.collectAsState` / `collectSideEffect` 以及 `controller.transition { ... }` / `NavTransactionUtils` / `NavRouteUtils`（无旧版 `transaction` / `switchBranch` / `pushOverlay`）。
