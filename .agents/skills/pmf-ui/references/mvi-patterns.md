# Orbit MVI 与 Compose 状态管理规范

本文档定义 `Pixiv-MultiPlatform`（`:sharedUI`）中基于 **Orbit MVI 12** + **`BaseViewModel`** + **`:lib:nav3`** 的 MVI 架构契约、Compose 订阅方式、层级壳层 `SideEffect` 隔离红线、5 大标准状态建模模式与 `SideEffect` 边界。

- 目录树与文件职责见 [directory-and-files.md](directory-and-files.md)
- Overlay 弹窗/抽屉与链式作用域 `viewModel` 详解见 [overlays-and-scoped-vm.md](overlays-and-scoped-vm.md)

---

## 一、核心依赖与基础设施前提

- **MVI 基类**：`sharedUI/src/commonMain/kotlin/top/kagg886/pmf2/util/vm.kt` 中的 `BaseViewModel<State, Effect>`（基于 `orbit-core` + `orbit-viewmodel` 12.0.1）。
- **Compose 订阅扩展**：统一使用 `org.orbitmvi.orbit.compose.collectAsState` 与 `org.orbitmvi.orbit.compose.collectSideEffect`（若 `:sharedUI` 尚未引入 `org.orbit-mvi:orbit-compose`，先在 `gradle/libs.versions.toml` 与 `sharedUI/build.gradle.kts` 补齐同版本依赖）。
- **导航与作用域 VM**：统一使用 `:lib:nav3` 提供的 `LocalNavController`、`controller.transition { ... }`、`NavTransactionUtils` 及 `top.kagg886.pmf2.util.nav3.viewmodel.viewModel`（**严禁**误导为 `androidx.lifecycle.viewmodel.compose.viewModel`）。
- **依赖注入原则**：本项目**不使用第三方 DI 框架**（无 Koin / Hilt / Dagger）。ViewModel 所有依赖一律通过构造函数显式声明，由以下三种来源装配：
  1. **路由参数**：`@Serializable` 路由 `data class` 中的轻量字段（如 `illustId: Long`、`userId: Long`）；
  2. **`CompositionLocal` 全局基础设施**：如 `top.kagg886.pmf2.LocalDatabase`（`AppDatabase`）；
  3. **Kotlin `object` 单例**：如配置项 `top.kagg886.pmf2.backend.config.AppInitializeMMKV` 或网络/仓库单例。

---

## 二、MVI 契约与 `model.kt` 完整模板

### 1. 硬性约束

1. **统一继承 `BaseViewModel`**：
   - 签名：`BaseViewModel<State : Any, Effect : Any>(name = "XxxViewModel", initial = XxxState.Loading)`。
   - `name` 将作为 Kermit `logger = Logger.withTag(name)` 的日志标签，必须显式传入可读名称，禁止留空回落到匿名 UUID。
2. **初始化统一写在 `init()`**：
   - 必须覆写 `override suspend fun Syntax<XxxState, XxxEffect>.init()`。
   - `BaseViewModel` 会在 `orbitContainer` 启动时自动包裹 `ParentIntentElement("onCreate")` 调用 `init()`，**禁止**在 Kotlin `init { ... }` 构造块中再手动发起加载 intent。
3. **禁止单独定义 `sealed interface Intent`**：
   - 用户意图直接表现为 ViewModel 的 `public` 方法，内部调用带 `tag` 的扩展函数 `top.kagg886.pmf2.util.intent("tag") { ... }`。
   - 严禁调用不带 `tag` 的 Orbit 原生 `intent { ... }`，以保证单调时钟耗时、取消与异常全链路日志一致。
4. **长流程用 `subIntent("step")` 拆解**：
   - `top.kagg886.pmf2.util.subIntent("tag") { ... }` 会读取协程上下文中的 `ParentIntentElement`，自动拼接调用链日志（如 `onCreate -> load-illust`、`refresh -> fetch-related`）。
   - 适合在 `init()` 或复合操作中将多个独立步骤拆分为私有 `private suspend fun` 方法。
5. **状态读写必须加类型守卫**：
   - 依赖特定状态分支（如 `Success`）的操作，统一使用 Orbit 12 的 `runOn<XxxState.Success> { ... }`。当状态在执行期间离开 `Success` 时，Orbit 会自动取消该块，避免对过期状态执行非法 `reduce`。

### 2. 标准 `model.kt` 完整模板（Pixiv 插画详情页）

路径：`sharedUI/src/commonMain/kotlin/top/kagg886/pmf2/ui/pages/main/illust/detail/model.kt`

```kotlin
package top.kagg886.pmf2.ui.pages.main.illust.detail

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.backend.config.AppInitializeMMKV
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent
import top.kagg886.pmf2.util.subIntent

class IllustDetailViewModel(
    private val illustId: Long,
    private val database: AppDatabase,
    private val repository: IllustRepository = IllustRepository.Default,
) : BaseViewModel<IllustDetailState, IllustDetailEffect>(
    name = "IllustDetailViewModel($illustId)",
    initial = IllustDetailState.Loading,
) {
    override suspend fun Syntax<IllustDetailState, IllustDetailEffect>.init() {
        loadDetailInternal()
    }

    /** 用户意图直接作为公开方法暴露，不使用 sealed interface Intent */
    fun retry() = intent("retry") {
        reduce { IllustDetailState.Loading }
        loadDetailInternal()
    }

    fun toggleBookmark() = intent("toggle-bookmark") {
        // 仅当状态为 Success 时执行；若中途状态切换为 Loading/Failed 将自动取消
        runOn<IllustDetailState.Success> {
            val current = state
            if (current.bookmarkSubmitting) return@runOn
            val targetBookmarked = !current.illust.isBookmarked

            reduce {
                state.copy(bookmarkSubmitting = true)
            }
            try {
                repository.setBookmark(illustId = current.illust.id, bookmarked = targetBookmarked)
                reduce {
                    state.copy(
                        illust = state.illust.copy(isBookmarked = targetBookmarked),
                        bookmarkSubmitting = false,
                    )
                }
                postSideEffect(
                    IllustDetailEffect.ShowToast(
                        if (targetBookmarked) "已收藏作品" else "已取消收藏"
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.w(e) { "toggle bookmark failed for illust=$illustId" }
                reduce {
                    state.copy(bookmarkSubmitting = false)
                }
                postSideEffect(IllustDetailEffect.ShowToast("操作失败：${e.message ?: "网络异常"}"))
            }
        }
    }

    fun openAuthorProfile() = intent("open-author-profile") {
        runOn<IllustDetailState.Success> {
            postSideEffect(IllustDetailEffect.NavigateToAuthor(state.illust.authorId))
        }
    }

    fun openTagSearch(tag: String) = intent("open-tag-search") {
        postSideEffect(IllustDetailEffect.NavigateToSearch(tag))
    }

    /** 使用 subIntent 形成 `onCreate -> fetch-detail` 或 `retry -> fetch-detail` 链路日志 */
    private suspend fun loadDetailInternal() = subIntent("fetch-detail") {
        try {
            val detail = repository.fetchIllustDetail(illustId)
            val related = fetchRelatedInternal(illustId)
            val showR18Badge = AppInitializeMMKV.initialized.first()
            reduce {
                IllustDetailState.Success(
                    illust = detail,
                    related = related,
                    showR18Badge = showR18Badge,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            reduce {
                IllustDetailState.Failed(message = e.message ?: "作品加载失败")
            }
        }
    }

    private suspend fun fetchRelatedInternal(id: Long): List<IllustBrief> {
        var result: List<IllustBrief> = emptyList()
        subIntent("fetch-related") {
            result = runCatching { repository.fetchRelatedIllusts(id) }.getOrDefault(emptyList())
        }
        return result
    }
}

sealed interface IllustDetailState {
    data object Loading : IllustDetailState

    data class Success(
        val illust: IllustDetail,
        val related: List<IllustBrief>,
        val bookmarkSubmitting: Boolean = false,
        val showR18Badge: Boolean = false,
    ) : IllustDetailState

    data class Failed(val message: String) : IllustDetailState
}

sealed interface IllustDetailEffect {
    data class ShowToast(val message: String) : IllustDetailEffect
    data class NavigateToAuthor(val authorId: Long) : IllustDetailEffect
    data class NavigateToSearch(val keyword: String) : IllustDetailEffect
}

// 业务领域数据模型示意
data class IllustDetail(
    val id: Long,
    val title: String,
    val authorId: Long,
    val authorName: String,
    val tags: List<String>,
    val isBookmarked: Boolean,
)

data class IllustBrief(
    val id: Long,
    val title: String,
)

interface IllustRepository {
    suspend fun fetchIllustDetail(illustId: Long): IllustDetail
    suspend fun fetchRelatedIllusts(illustId: Long): List<IllustBrief>
    suspend fun setBookmark(illustId: Long, bookmarked: Boolean)

    companion object {
        lateinit var Default: IllustRepository
    }
}
```

---

## 三、Compose 订阅规范与 Stateful / Stateless 分离

每个叶子页面在 `screen.kt` 中严格划分为两层：

1. **Stateful 入口函数 `XxxScreen(route: XxxRoute)`**（对外 `fun`）：
   - 负责**嵌套父级容器壳层**（如 `MainScreen { ... }`、`HomeScreen { ... }`）；
   - 通过 `top.kagg886.pmf2.util.nav3.viewmodel.viewModel` 获取本页 ViewModel（含参数时用 `key` 避免同节点复用串数据）；
   - 使用 `org.orbitmvi.orbit.compose.collectAsState` 订阅 `state`；
   - 使用 `org.orbitmvi.orbit.compose.collectSideEffect` 消费**本页专属** `SideEffect`，在此处调用 `LocalNavController.current.transition { ... }`、展示 Snackbar、打开外链或触发一次性动画；
   - 将纯状态与事件 lambda 透传给 Stateless 内容函数。
2. **Stateless 内容函数 `XxxScreenContent(...)`**（`private fun`）：
   - **不持有 `ViewModel`、不访问 `LocalNavController`、不调用 `collectSideEffect`**；
   - 只接收不可变 `state`、`modifier` 与具名回调（`onRetry`、`onBookmarkClick`、`onAuthorClick` 等）；
   - 同文件就近拆分私有子组件（如 `IllustHeader`、`IllustTagFlow`、`RelatedIllustRow`），保持预览友好与纯函数可测性。

### 完整 `screen.kt` 示例

路径：`sharedUI/src/commonMain/kotlin/top/kagg886/pmf2/ui/pages/main/illust/detail/screen.kt`

```kotlin
package top.kagg886.pmf2.ui.pages.main.illust.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import org.orbitmvi.orbit.compose.collectSideEffect
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.ui.pages.main.MainScreen
import top.kagg886.pmf2.ui.pages.main.author.AuthorDetailRoute
import top.kagg886.pmf2.ui.pages.main.search.SearchRoute
import top.kagg886.pmf2.util.nav3.util.pushSingleTop
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data class IllustDetailRoute(val illustId: Long)

@Composable
fun IllustDetailScreen(route: IllustDetailRoute) = MainScreen {
    val navController = LocalNavController.current
    val db = LocalDatabase.current
    val snackbarHostState = remember { SnackbarHostState() }

    val model = viewModel(key = "illust-detail-${route.illustId}") {
        IllustDetailViewModel(illustId = route.illustId, database = db)
    }
    val state by model.collectAsState()

    model.collectSideEffect { effect ->
        when (effect) {
            is IllustDetailEffect.ShowToast -> snackbarHostState.showSnackbar(effect.message)
            is IllustDetailEffect.NavigateToAuthor -> navController.transition {
                pushSingleTop(AuthorDetailRoute(effect.authorId))
            }
            is IllustDetailEffect.NavigateToSearch -> navController.transition {
                pushSingleTop(SearchRoute(initialKeyword = effect.keyword))
            }
        }
    }

    IllustDetailScreenContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = { navController.transition { pop(includeAllOverlay = true) } },
        onRetry = model::retry,
        onToggleBookmark = model::toggleBookmark,
        onAuthorClick = model::openAuthorProfile,
        onTagClick = model::openTagSearch,
        onRelatedClick = { relatedId ->
            navController.transition {
                push(IllustDetailRoute(relatedId))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IllustDetailScreenContent(
    state: IllustDetailState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggleBookmark: () -> Unit,
    onAuthorClick: () -> Unit,
    onTagClick: (String) -> Unit,
    onRelatedClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    val title = (state as? IllustDetailState.Success)?.illust?.title ?: "作品详情"
                    Text(title)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Text("返回") }
                },
            )
        },
    ) { padding ->
        when (state) {
            IllustDetailState.Loading -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            is IllustDetailState.Failed -> IllustErrorBody(
                message = state.message,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize().padding(padding),
            )

            is IllustDetailState.Success -> IllustSuccessBody(
                state = state,
                onToggleBookmark = onToggleBookmark,
                onAuthorClick = onAuthorClick,
                onTagClick = onTagClick,
                onRelatedClick = onRelatedClick,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IllustSuccessBody(
    state: IllustDetailState.Success,
    onToggleBookmark: () -> Unit,
    onAuthorClick: () -> Unit,
    onTagClick: (String) -> Unit,
    onRelatedClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.clickable(onClick = onAuthorClick)) {
                    Text(state.illust.title, style = MaterialTheme.typography.titleLarge)
                    Text(state.illust.authorName, style = MaterialTheme.typography.bodyMedium)
                }
                FilledTonalButton(
                    enabled = !state.bookmarkSubmitting,
                    onClick = onToggleBookmark,
                ) {
                    Text(if (state.illust.isBookmarked) "已收藏" else "收藏")
                }
            }
        }
        item(key = "tags") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.illust.tags.forEach { tag ->
                    AssistChip(onClick = { onTagClick(tag) }, label = { Text("#$tag") })
                }
            }
        }
        items(items = state.related, key = { it.id }) { brief ->
            Text(
                text = brief.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onRelatedClick(brief.id) }
                    .padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun IllustErrorBody(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) {
            Text("重试")
        }
    }
}
```

---

## 四、层级壳层嵌套与 `SideEffect` 隔离专章（核心红线）

在 `:lib:nav3` 中，`NavHost` 直接渲染的是**叶子 `destination`**，非叶子 `NavigationSpec` 节点只提供作用域与图结构，不自带容器 UI。为了保持每一层作用域的 UI 壳层与副作用处理高度内聚，项目强制采用**逐层嵌套壳层（Slot Shell）模式**。

### 1. 不可逾越的两条铁律

1. **`SideEffect` 单点归属红线**：
   - 每个非叶子 `NavigationSpec`（含根 `navGraph`）对应唯一的容器壳层 `XxxScreen(content: @Composable () -> Unit)`。
   - **该层 ViewModel 的 `collectSideEffect { ... }` 只能且必须写在对应的 `XxxScreen` 中**。
   - 子页面或下级壳层允许通过 `viewModel<ParentViewModel>()` **读取父级 `State`** 或 **调用父级 `intent` 方法**，但**严禁**在子页面或 Overlay 中对父级 ViewModel 调用 `collectSideEffect` 或接管其副作用。
   - 原因：Orbit `SideEffect` 为一次性消费流；若多处收集会导致事件竞争丢弃、重复导航、重复弹 Toast 或弹窗多次打开。
2. **ViewModel 作用域分层铁律**：
   - **非叶子层（`navGraph` / `navigation`）**：在同目录 `routes.kt` 中使用 `registerViewModel<XxxViewModel>()`（需 `CompositionLocal` 依赖时占位声明，由本层 `XxxScreen` 首次调用 `viewModel<XxxViewModel> { XxxViewModel(db) }` 完成实例化并挂入祖先 `ViewModelStoreOwner`）或 `registerViewModel<XxxViewModel> { route -> ... }`（纯路由/单例依赖时直接声明工厂）。
   - **叶子层（`destination`）**：`DestinationBuilder` 无 `registerViewModel`，直接在叶子 `screen.kt` 中调用 `viewModel(key = ...) { SummaryViewModel(...) }`，实例自动归属于当前 `DestinationNode` 并在页面出栈时自动 `onCleared()`。

### 2. 四层完整可串联代码示范

调用链：`SummaryScreen`（叶子） → `HomeScreen`（首页壳层） → `MainScreen`（主框架壳层） → `RootScreen`（全局根壳层）

#### （1）导航图注册串联（各层 `routes.kt` 关键片段）

```kotlin
// 1) ui/pages/routes.kt —— 根导航图（NavRootRoute）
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

val AppNavSavedStateConfiguration: SavedStateConfiguration = navSavedStateConfiguration {
    subclass(LoginRoute::class)
    registerMainRoutes()
}

fun buildAppNavGraph(startDestination: Any = MainRoute): NavGraph = navGraph(
    startDestination = startDestination,
) {
    // 非叶子根作用域声明 RootViewModel（由 RootScreen 首次传 db 初始化）
    registerViewModel<RootViewModel>()

    destination<LoginRoute> {
        content { LoginScreen() }
    }
    installMainGraph()
}
```

```kotlin
// 2) ui/pages/main/routes.kt —— 主框架子图（MainRoute）
package top.kagg886.pmf2.ui.pages.main

import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.PolymorphicModuleBuilder
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.ui.pages.main.home.HomeRoute
import top.kagg886.pmf2.ui.pages.main.home.installHomeGraph
import top.kagg886.pmf2.ui.pages.main.home.registerHomeRoutes
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailRoute
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailScreen
import top.kagg886.pmf2.ui.pages.main.settings.LogoutConfirmRoute
import top.kagg886.pmf2.ui.pages.main.settings.LogoutConfirmDialog
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder
import top.kagg886.pmf2.util.nav3.util.dialog

@Serializable
data object MainRoute

fun PolymorphicModuleBuilder<Any>.registerMainRoutes() {
    subclass(MainRoute::class)
    subclass(LogoutConfirmRoute::class)
    subclass(IllustDetailRoute::class)
    registerHomeRoutes()
}

fun NavGraphBuilder.installMainGraph() {
    navigation<MainRoute>(startDestination = HomeRoute) {
        // 非叶子 Main 作用域声明 MainViewModel
        registerViewModel<MainViewModel>()

        // 容器级 Overlay：主框架内任意子页均可触发打开
        dialog<LogoutConfirmRoute> { LogoutConfirmDialog() }

        installHomeGraph()
        destination<IllustDetailRoute> {
            content { route -> IllustDetailScreen(route) }
        }
    }
}
```

```kotlin
// 3) ui/pages/main/home/routes.kt —— 首页子图（HomeRoute）
package top.kagg886.pmf2.ui.pages.main.home

import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.PolymorphicModuleBuilder
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.ui.pages.main.home.summary.SummaryRoute
import top.kagg886.pmf2.ui.pages.main.home.summary.SummaryScreen
import top.kagg886.pmf2.util.nav3.graph.NavGraphBuilder

@Serializable
data object HomeRoute

fun PolymorphicModuleBuilder<Any>.registerHomeRoutes() {
    subclass(HomeRoute::class)
    subclass(SummaryRoute::class)
}

fun NavGraphBuilder.installHomeGraph() {
    navigation<HomeRoute>(startDestination = SummaryRoute) {
        // 非叶子 Home 作用域声明 HomeViewModel（纯无参/单例构造可直接传 initializer）
        registerViewModel<HomeViewModel> { HomeViewModel() }

        // 叶子页面：不调用 registerViewModel
        destination<SummaryRoute> {
            content { route -> SummaryScreen(route) }
        }
    }
}
```

#### （2）第 1 层：`RootScreen`（`ui/pages/screen.kt`）—— 独占 `RootViewModel` 的 `SideEffect`

```kotlin
package top.kagg886.pmf2.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import org.orbitmvi.orbit.compose.collectSideEffect
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.ui.pages.login.LoginRoute
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent
import top.kagg886.pmf2.util.nav3.util.clearOverlays
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

val LocalGlobalSnackbarHost = compositionLocalOf<SnackbarHostState> {
    error("SnackbarHostState not provided by RootScreen")
}

class RootViewModel(
    private val db: AppDatabase,
) : BaseViewModel<RootState, RootEffect>(
    name = "RootViewModel",
    initial = RootState(),
) {
    override suspend fun Syntax<RootState, RootEffect>.init() {
        // 检查全局登录态、初始化配置等
    }

    fun showGlobalMessage(msg: String) = intent("show-global-message") {
        postSideEffect(RootEffect.GlobalToast(msg))
    }

    fun openExternalUrl(url: String) = intent("open-external-url") {
        postSideEffect(RootEffect.OpenUri(url))
    }

    fun forceLogout(reason: String) = intent("force-logout") {
        postSideEffect(RootEffect.GlobalToast(reason))
        postSideEffect(RootEffect.NavigateToLogin)
    }
}

data class RootState(
    val isDarkTheme: Boolean = false,
)

sealed interface RootEffect {
    data class GlobalToast(val message: String) : RootEffect
    data class OpenUri(val url: String) : RootEffect
    data object NavigateToLogin : RootEffect
}

@Composable
fun RootScreen(content: @Composable () -> Unit) {
    val db = LocalDatabase.current
    val navController = LocalNavController.current
    val uriHandler = LocalUriHandler.current
    val snackbarHostState = remember { SnackbarHostState() }

    // 命中 navGraph 中 registerViewModel<RootViewModel>()，挂入 NavRootRoute 作用域
    val rootModel = viewModel<RootViewModel> { RootViewModel(db) }

    // 唯一合法消费 RootViewModel SideEffect 的位置
    rootModel.collectSideEffect { effect ->
        when (effect) {
            is RootEffect.GlobalToast -> snackbarHostState.showSnackbar(effect.message)
            is RootEffect.OpenUri -> uriHandler.openUri(effect.url)
            RootEffect.NavigateToLogin -> navController.transition {
                clearOverlays()
                navigateToOrPopUpTo(LoginRoute)
            }
        }
    }

    CompositionLocalProvider(LocalGlobalSnackbarHost provides snackbarHostState) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
```

#### （3）第 2 层：`MainScreen`（`ui/pages/main/screen.kt`）—— 嵌套 `RootScreen`，独占 `MainViewModel` 的 `SideEffect`

```kotlin
package top.kagg886.pmf2.ui.pages.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import org.orbitmvi.orbit.compose.collectAsState
import org.orbitmvi.orbit.compose.collectSideEffect
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.ui.pages.RootScreen
import top.kagg886.pmf2.ui.pages.main.home.HomeRoute
import top.kagg886.pmf2.ui.pages.main.settings.LogoutConfirmRoute
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.util.pushSingleTop
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

enum class MainTab { HOME, RANKING, SETTINGS }

class MainViewModel(
    private val db: AppDatabase,
) : BaseViewModel<MainState, MainEffect>(
    name = "MainViewModel",
    initial = MainState(),
) {
    override suspend fun Syntax<MainState, MainEffect>.init() {
        // 加载当前登录用户资料与未读动态计数
    }

    fun selectTab(tab: MainTab) = intent("select-tab") {
        reduce { state.copy(selectedTab = tab) }
        postSideEffect(MainEffect.SwitchTab(tab))
    }

    fun requestLogoutConfirm() = intent("request-logout-confirm") {
        postSideEffect(MainEffect.OpenLogoutDialog)
    }
}

data class MainState(
    val selectedTab: MainTab = MainTab.HOME,
    val accountName: String = "Pixiv User",
)

sealed interface MainEffect {
    data class SwitchTab(val tab: MainTab) : MainEffect
    data object OpenLogoutDialog : MainEffect
}

@Composable
fun MainScreen(content: @Composable () -> Unit) = RootScreen {
    val db = LocalDatabase.current
    val navController = LocalNavController.current

    // 命中 navigation<MainRoute> 中 registerViewModel<MainViewModel>()
    val mainModel = viewModel<MainViewModel> { MainViewModel(db) }
    val mainState by mainModel.collectAsState()

    // 唯一合法消费 MainViewModel SideEffect 的位置
    mainModel.collectSideEffect { effect ->
        when (effect) {
            is MainEffect.SwitchTab -> navController.transition {
                when (effect.tab) {
                    MainTab.HOME -> navigateToOrPopUpTo(HomeRoute)
                    MainTab.RANKING -> navigateToOrPopUpTo(RankingTabRoute)
                    MainTab.SETTINGS -> navigateToOrPopUpTo(SettingsTabRoute)
                }
            }
            MainEffect.OpenLogoutDialog -> navController.transition {
                pushSingleTop(LogoutConfirmRoute)
            }
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = mainState.selectedTab == tab,
                        onClick = { mainModel.selectTab(tab) },
                        icon = { Text(tab.name.take(1)) },
                        label = { Text(tab.name) },
                    )
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            content()
        }
    }
}
```

#### （4）第 3 层：`HomeScreen`（`ui/pages/main/home/screen.kt`）—— 嵌套 `MainScreen`，独占 `HomeViewModel` 的 `SideEffect`

```kotlin
package top.kagg886.pmf2.ui.pages.main.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import org.orbitmvi.orbit.compose.collectAsState
import org.orbitmvi.orbit.compose.collectSideEffect
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.ui.pages.main.MainScreen
import top.kagg886.pmf2.ui.pages.main.home.summary.SummaryRoute
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

enum class HomeFeedCategory(val label: String) {
    RECOMMEND("推荐"),
    FOLLOWING("关注动态"),
}

class HomeViewModel : BaseViewModel<HomeState, HomeEffect>(
    name = "HomeViewModel",
    initial = HomeState(),
) {
    override suspend fun Syntax<HomeState, HomeEffect>.init() = Unit

    fun selectCategory(category: HomeFeedCategory) = intent("select-category") {
        reduce { state.copy(category = category) }
        postSideEffect(HomeEffect.SwitchCategory(category))
    }
}

data class HomeState(
    val category: HomeFeedCategory = HomeFeedCategory.RECOMMEND,
)

sealed interface HomeEffect {
    data class SwitchCategory(val category: HomeFeedCategory) : HomeEffect
}

@Composable
fun HomeScreen(content: @Composable () -> Unit) = MainScreen {
    val navController = LocalNavController.current

    // 命中 navigation<HomeRoute> 中 registerViewModel<HomeViewModel> { HomeViewModel() }
    val homeModel = viewModel<HomeViewModel>()
    val homeState by homeModel.collectAsState()

    // 唯一合法消费 HomeViewModel SideEffect 的位置
    homeModel.collectSideEffect { effect ->
        when (effect) {
            is HomeEffect.SwitchCategory -> navController.transition {
                when (effect.category) {
                    HomeFeedCategory.RECOMMEND -> navigateToOrPopUpTo(SummaryRoute)
                    HomeFeedCategory.FOLLOWING -> navigateToOrPopUpTo(FollowingFeedRoute)
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SecondaryTabRow(selectedTabIndex = homeState.category.ordinal) {
            HomeFeedCategory.entries.forEach { category ->
                Tab(
                    selected = homeState.category == category,
                    onClick = { homeModel.selectCategory(category) },
                    text = { Text(category.label) },
                )
            }
        }
        content()
    }
}
```

#### （5）第 4 层（叶子）：`SummaryScreen`（`ui/pages/main/home/summary/screen.kt`）—— 嵌套 `HomeScreen`，仅消费自身 `SideEffect`

```kotlin
package top.kagg886.pmf2.ui.pages.main.home.summary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import org.orbitmvi.orbit.compose.collectSideEffect
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.ui.pages.RootViewModel
import top.kagg886.pmf2.ui.pages.main.MainViewModel
import top.kagg886.pmf2.ui.pages.main.home.HomeScreen
import top.kagg886.pmf2.ui.pages.main.home.HomeViewModel
import top.kagg886.pmf2.ui.pages.main.illust.detail.IllustDetailRoute
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data object SummaryRoute

class SummaryViewModel(
    private val db: AppDatabase,
) : BaseViewModel<SummaryState, SummaryEffect>(
    name = "SummaryViewModel",
    initial = SummaryState.Loading,
) {
    override suspend fun Syntax<SummaryState, SummaryEffect>.init() {
        reduce {
            SummaryState.Success(
                illusts = listOf(
                    SummaryIllust(id = 10001L, title = "星空下的旅人"),
                    SummaryIllust(id = 10002L, title = "夏日海风与向日葵"),
                )
            )
        }
    }

    fun openIllust(illustId: Long) = intent("open-illust") {
        postSideEffect(SummaryEffect.NavigateToDetail(illustId))
    }
}

data class SummaryIllust(val id: Long, val title: String)

sealed interface SummaryState {
    data object Loading : SummaryState
    data class Success(val illusts: List<SummaryIllust>) : SummaryState
    data class Failed(val message: String) : SummaryState
}

sealed interface SummaryEffect {
    data class NavigateToDetail(val illustId: Long) : SummaryEffect
}

@Composable
fun SummaryScreen(route: SummaryRoute) = HomeScreen {
    val navController = LocalNavController.current
    val db = LocalDatabase.current

    // 1. 合法：通过 Pass 1 复用祖先共享 VM，仅读取父级 State 或调用父级 intent
    val rootModel = viewModel<RootViewModel>()
    val mainModel = viewModel<MainViewModel>()
    val homeModel = viewModel<HomeViewModel>()
    val mainState by mainModel.collectAsState()
    val homeState by homeModel.collectAsState()

    // 严禁在此处调用 rootModel.collectSideEffect / mainModel.collectSideEffect / homeModel.collectSideEffect！

    // 2. 叶子节点独占 ViewModel：直接通过 viewModel { ... } 创建（无 registerViewModel）
    val summaryModel = viewModel { SummaryViewModel(db) }
    val summaryState by summaryModel.collectAsState()

    // 3. 仅消费本叶子页面自己的 SideEffect
    summaryModel.collectSideEffect { effect ->
        when (effect) {
            is SummaryEffect.NavigateToDetail -> navController.transition {
                push(IllustDetailRoute(effect.illustId))
            }
        }
    }

    SummaryScreenContent(
        accountName = mainState.accountName,
        categoryLabel = homeState.category.label,
        state = summaryState,
        onIllustClick = summaryModel::openIllust,
        onNotifyGlobal = { rootModel.showGlobalMessage("已刷新推荐列表") },
    )
}

@Composable
private fun SummaryScreenContent(
    accountName: String,
    categoryLabel: String,
    state: SummaryState,
    onIllustClick: (Long) -> Unit,
    onNotifyGlobal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Text(
            text = "$accountName · $categoryLabel",
            style = MaterialTheme.typography.titleMedium,
        )
        Button(onClick = onNotifyGlobal, modifier = Modifier.padding(vertical = 8.dp)) {
            Text("触发全局提示")
        }
        when (state) {
            SummaryState.Loading -> Text("加载推荐中...")
            is SummaryState.Failed -> Text("加载失败：${state.message}")
            is SummaryState.Success -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = state.illusts, key = { it.id }) { item ->
                    Text(
                        text = item.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onIllustClick(item.id) }
                            .padding(vertical = 12.dp),
                    )
                }
            }
        }
    }
}
```

---

## 五、状态建模 5 大标准模式

### 模式 1：离散状态机（`sealed interface` + `DataAccessible` 公共子接口）

适用于页面存在明确互斥阶段（加载中 / 成功 / 失败 / 特殊业务终态），且多个非 `Loading` 变体共享公共业务数据的场景（例如：排行榜展示、支持“离线缓存降级态”与“正常在线态”共存）。

```kotlin
package top.kagg886.pmf2.ui.pages.main.ranking

import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent

data class RankingIllust(val id: Long, val title: String, val rank: Int)

sealed interface RankingState {
    data object Loading : RankingState

    data class Failed(val message: String) : RankingState

    /** 多变体共享数据子接口：允许 runOn<DataAccessible> 与 UI 公共区域无分支读取 */
    sealed interface DataAccessible : RankingState {
        val mode: String
        val items: List<RankingIllust>
    }

    data class Success(
        override val mode: String,
        override val items: List<RankingIllust>,
    ) : DataAccessible

    /** 例如离线或限流时保留旧榜单并给出横幅提示，仍属于 DataAccessible */
    data class StaleCache(
        override val mode: String,
        override val items: List<RankingIllust>,
        val staleReason: String,
    ) : DataAccessible
}

sealed interface RankingEffect {
    data class OpenIllust(val illustId: Long) : RankingEffect
}

class RankingViewModel : BaseViewModel<RankingState, RankingEffect>(
    name = "RankingViewModel",
    initial = RankingState.Loading,
) {
    override suspend fun Syntax<RankingState, RankingEffect>.init() {
        reduce {
            RankingState.Success(
                mode = "daily",
                items = listOf(RankingIllust(1L, "日榜第一", rank = 1)),
            )
        }
    }

    fun openByIndex(index: Int) = intent("open-by-index") {
        // 同时兼容 Success 与 StaleCache，自动排除 Loading / Failed
        runOn<RankingState.DataAccessible> {
            val target = state.items.getOrNull(index) ?: return@runOn
            postSideEffect(RankingEffect.OpenIllust(target.id))
        }
    }
}
```

---

### 模式 2：骨架屏复用模式（`Success? = null` 传入同一 `Content`）

避免为 `Loading` 单独编写一套结构重复的占位页面：将 `Success?` 传入同一个 `XxxScreenContent`，当状态为 `Loading` 时传 `data = null`，列表内部以 `List(6) { null }` 驱动骨架占位样式，切换至 `Success` 后零跳变平滑过渡。

```kotlin
package top.kagg886.pmf2.ui.pages.main.home.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

data class FeedIllust(val id: Long, val title: String, val author: String)

sealed interface FeedState {
    data object Loading : FeedState
    data class Success(val items: List<FeedIllust>) : FeedState
    data class Failed(val message: String) : FeedState
}

@Composable
private fun FeedScreenContent(
    state: FeedState,
    onRetry: () -> Unit,
    onItemClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        is FeedState.Failed -> Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(state.message)
                Button(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) {
                    Text("重试")
                }
            }
        }

        // Loading 与 Success 复用同一套 FeedListBody，Loading 时传 null
        FeedState.Loading -> FeedListBody(
            data = null,
            onItemClick = onItemClick,
            modifier = modifier,
        )

        is FeedState.Success -> FeedListBody(
            data = state,
            onItemClick = onItemClick,
            modifier = modifier,
        )
    }
}

@Composable
private fun FeedListBody(
    data: FeedState.Success?,
    onItemClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val displayItems: List<FeedIllust?> = data?.items ?: List(6) { null }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(
            items = displayItems,
            key = { index, item -> item?.id ?: "skeleton-$index" },
        ) { _, item ->
            FeedIllustCard(
                item = item,
                onClick = { item?.let { onItemClick(it.id) } },
            )
        }
    }
}

@Composable
private fun FeedIllustCard(
    item: FeedIllust?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLoading = item == null
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !isLoading, onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 封面骨架 / 实图区域（后续引入 shimmer 库后可直接替换为 Modifier.placeholder(visible = isLoading)）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (isLoading) MaterialTheme.colorScheme.surfaceVariant
                    else MaterialTheme.colorScheme.secondaryContainer
                )
        )
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(20.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
        } else {
            Text(item.title, style = MaterialTheme.typography.titleMedium)
            Text(item.author, style = MaterialTheme.typography.bodySmall)
        }
    }
}
```

---

### 模式 3：高频 / 局部独立状态（不可变 `State` 内嵌 `MutableStateFlow<T>`）

对于手势缩放比例、视频/动图（Ugoira）播放进度、下载百分比等高频变化字段，若直接放在顶层 `data class` 中反复 `reduce { state.copy(...) }`，会导致整页状态树高频重组。标准做法是在不可变 `State` 中持有 `MutableStateFlow<T>`（对外暴露为 `StateFlow<T>`），仅在真正展示该值的最小子组件内 `collectAsState()`。

```kotlin
package top.kagg886.pmf2.ui.pages.main.illust.viewer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent

sealed interface IllustViewerState {
    data object Loading : IllustViewerState

    data class Success(
        val illustId: Long,
        val pageUrls: List<String>,
        /** 高频独立字段：局部订阅，不触发整棵 Success 重组 */
        val zoomScale: MutableStateFlow<Float> = MutableStateFlow(1f),
        val downloadProgress: MutableStateFlow<Float> = MutableStateFlow(0f),
    ) : IllustViewerState
}

sealed interface IllustViewerEffect {
    data class ShowMessage(val text: String) : IllustViewerEffect
}

class IllustViewerViewModel(
    private val illustId: Long,
) : BaseViewModel<IllustViewerState, IllustViewerEffect>(
    name = "IllustViewerViewModel($illustId)",
    initial = IllustViewerState.Loading,
) {
    override suspend fun Syntax<IllustViewerState, IllustViewerEffect>.init() {
        reduce {
            IllustViewerState.Success(
                illustId = illustId,
                pageUrls = listOf("https://i.pximg.net/img-original/img/${illustId}_p0.png"),
            )
        }
    }

    fun updateZoom(scale: Float) = intent("update-zoom") {
        runOn<IllustViewerState.Success> {
            state.zoomScale.value = scale.coerceIn(1f, 5f)
        }
    }

    fun updateDownloadProgress(progress: Float) = intent("update-download-progress") {
        runOn<IllustViewerState.Success> {
            state.downloadProgress.value = progress.coerceIn(0f, 1f)
        }
    }
}

/** 仅此叶子组件在 zoomScale / downloadProgress 变化时重组，外层大图列表不重组 */
@Composable
private fun ViewerHudOverlay(
    zoomScaleFlow: StateFlow<Float>,
    downloadProgressFlow: StateFlow<Float>,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val zoomScale by zoomScaleFlow.collectAsState()
    val downloadProgress by downloadProgressFlow.collectAsState()

    Column(modifier = modifier.fillMaxWidth()) {
        Text("当前缩放：${(zoomScale * 100).toInt()}%")
        Slider(
            value = zoomScale,
            onValueChange = onZoomChange,
            valueRange = 1f..5f,
        )
        if (downloadProgress in 0.01f..0.99f) {
            LinearProgressIndicator(
                progress = { downloadProgress },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
```

---

### 模式 4：表单草稿与实时搜索输入（UI 局部持有 + `snapshotFlow`）

输入框文本、光标、下拉菜单展开态等瞬时草稿状态**留在 UI 层**（`rememberSaveable` / `remember`），不把每次击键同步回 Orbit `reduce`（避免异步回写造成输入法组合态/光标跳动）。通过两种方式桥接到 ViewModel：
- **显式提交**：点击“搜索/保存”按钮时调用 `model.submitSearch(keyword)`；
- **实时联想 / 实时筛选**：在 `LaunchedEffect` 中使用 `snapshotFlow { keyword }.drop(1).debounce(300).distinctUntilChanged().collectLatest { model.fetchSuggestions(it) }`。

```kotlin
package top.kagg886.pmf2.ui.pages.main.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import org.orbitmvi.orbit.compose.collectSideEffect
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.ui.pages.main.MainScreen
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data class SearchRoute(val initialKeyword: String = "")

data class SearchState(
    val submittedKeyword: String = "",
    val suggestions: List<String> = emptyList(),
    val inputError: String? = null,
)

sealed interface SearchEffect {
    data class NavigateToResult(val keyword: String) : SearchEffect
}

class SearchViewModel(
    private val initialKeyword: String,
) : BaseViewModel<SearchState, SearchEffect>(
    name = "SearchViewModel",
    initial = SearchState(submittedKeyword = initialKeyword),
) {
    override suspend fun Syntax<SearchState, SearchEffect>.init() {
        if (initialKeyword.isNotBlank()) {
            loadSuggestionsInternal(initialKeyword)
        }
    }

    fun fetchSuggestions(keyword: String) = intent("fetch-suggestions") {
        loadSuggestionsInternal(keyword)
    }

    fun submitSearch(keyword: String) = intent("submit-search") {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) {
            reduce { state.copy(inputError = "请输入插画标签或作者关键词") }
            return@intent
        }
        reduce { state.copy(submittedKeyword = trimmed, inputError = null) }
        postSideEffect(SearchEffect.NavigateToResult(trimmed))
    }

    private suspend fun Syntax<SearchState, SearchEffect>.loadSuggestionsInternal(keyword: String) {
        val trimmed = keyword.trim()
        val hits = if (trimmed.isEmpty()) emptyList() else listOf(trimmed, "$trimmed 10000users入り")
        reduce { state.copy(suggestions = hits, inputError = null) }
    }
}

@OptIn(FlowPreview::class)
@Composable
fun SearchScreen(route: SearchRoute) = MainScreen {
    val navController = LocalNavController.current
    val model = viewModel(key = "search-${route.initialKeyword}") {
        SearchViewModel(route.initialKeyword)
    }
    val state by model.collectAsState()

    // 草稿输入留在 UI 层，不进 MVI State
    var keyword by rememberSaveable(route.initialKeyword) {
        mutableStateOf(route.initialKeyword)
    }

    // 实时联想：drop(1) 跳过初始值，debounce + collectLatest 自动取消过期请求
    LaunchedEffect(model) {
        snapshotFlow { keyword }
            .drop(1)
            .debounce(300)
            .distinctUntilChanged()
            .collectLatest { draft ->
                model.fetchSuggestions(draft)
            }
    }

    model.collectSideEffect { effect ->
        when (effect) {
            is SearchEffect.NavigateToResult -> navController.transition {
                push(SearchResultRoute(keyword = effect.keyword))
            }
        }
    }

    SearchScreenContent(
        keyword = keyword,
        state = state,
        onKeywordChange = { keyword = it },
        onSubmit = { model.submitSearch(keyword) },
        onSuggestionClick = { tag ->
            keyword = tag
            model.submitSearch(tag)
        },
    )
}

@Composable
private fun SearchScreenContent(
    keyword: String,
    state: SearchState,
    onKeywordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = keyword,
                onValueChange = onKeywordChange,
                isError = state.inputError != null,
                supportingText = state.inputError?.let { msg -> { Text(msg) } },
                label = { Text("搜索 Pixiv 标签") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = onSubmit, modifier = Modifier.padding(start = 8.dp)) {
                Text("搜索")
            }
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(items = state.suggestions, key = { it }) { tag ->
                Text(
                    text = tag,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSuggestionClick(tag) }
                        .padding(vertical = 12.dp),
                )
            }
        }
    }
}
```

---

### 模式 5：列表与分页（普通列表 + Paging 3）

#### 5A. 普通列表：`List<T>` + `LazyListState`（筛选变更自动回顶）

适用于条目数有限、支持本地筛选/排序的列表（如“收藏夹标签列表”“离线已下载作品”）。将 `LazyListState` 存入 `State.Success`，当筛选条件变化时在 `reduce` 中新建 `LazyListState()`，列表即自动回到顶部且不产生额外 `SideEffect`。

```kotlin
package top.kagg886.pmf2.ui.pages.main.bookmark

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent

enum class BookmarkVisibility { PUBLIC, PRIVATE }

data class BookmarkIllust(val id: Long, val title: String, val visibility: BookmarkVisibility)

sealed interface BookmarkListState {
    data object Loading : BookmarkListState

    data class Success(
        val visibility: BookmarkVisibility,
        val items: List<BookmarkIllust>,
        val listState: LazyListState = LazyListState(),
    ) : BookmarkListState
}

class BookmarkListViewModel : BaseViewModel<BookmarkListState, Unit>(
    name = "BookmarkListViewModel",
    initial = BookmarkListState.Loading,
) {
    private var allItems: List<BookmarkIllust> = emptyList()

    override suspend fun Syntax<BookmarkListState, Unit>.init() {
        allItems = listOf(
            BookmarkIllust(1L, "公开收藏 A", BookmarkVisibility.PUBLIC),
            BookmarkIllust(2L, "私密收藏 B", BookmarkVisibility.PRIVATE),
        )
        reduce {
            BookmarkListState.Success(
                visibility = BookmarkVisibility.PUBLIC,
                items = allItems.filter { it.visibility == BookmarkVisibility.PUBLIC },
            )
        }
    }

    fun switchVisibility(target: BookmarkVisibility) = intent("switch-visibility") {
        runOn<BookmarkListState.Success> {
            if (state.visibility == target) return@runOn
            reduce {
                state.copy(
                    visibility = target,
                    items = allItems.filter { it.visibility == target },
                    // 筛选条件改变时重建 LazyListState，自动滚动回顶部
                    listState = LazyListState(),
                )
            }
        }
    }
}

@Composable
private fun BookmarkListBody(state: BookmarkListState.Success) {
    LazyColumn(state = state.listState) {
        items(items = state.items, key = { it.id }) { item ->
            Text(item.title)
        }
    }
}
```

#### 5B. Paging 3 分页列表：`Pager(...).flow.cachedIn(viewModelScope + Dispatchers.IO)`

适用于无限流列表（如 Pixiv 推荐流、搜索结果、或基于 Room3 的 `AppDatabase.appLogDao().getLogsByPage(level)` 日志流）。
- `Pager` 与 `cachedIn(viewModelScope + Dispatchers.IO)` 必须创建在 ViewModel 内并保存在 `State.Success` 中，**严禁**在 `@Composable` 每次重组时创建 `Pager`；
- UI 层使用 `androidx.paging.compose.collectAsLazyPagingItems()` 与 `itemKey { ... }` 渲染（若 `:sharedUI` 尚未添加 `androidx.paging:paging-compose`，需与 `androidx-paging-common` 同版本补齐）。

```kotlin
package top.kagg886.pmf2.ui.pages.main.settings.logcat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.paging.LoadState
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import co.touchlab.kermit.Severity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.plus
import kotlinx.serialization.Serializable
import org.orbitmvi.orbit.compose.collectAsState
import org.orbitmvi.orbit.syntax.Syntax
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.backend.database.dao.AppLog
import top.kagg886.pmf2.ui.pages.main.MainScreen
import top.kagg886.pmf2.util.BaseViewModel
import top.kagg886.pmf2.util.intent
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Serializable
data object LogcatRoute

sealed interface LogcatState {
    data object Loading : LogcatState

    data class Success(
        val minLevel: Severity?,
        val pagingFlow: Flow<PagingData<AppLog>>,
    ) : LogcatState
}

class LogcatViewModel(
    private val database: AppDatabase,
) : BaseViewModel<LogcatState, Unit>(
    name = "LogcatViewModel",
    initial = LogcatState.Loading,
) {
    override suspend fun Syntax<LogcatState, Unit>.init() {
        applyFilterInternal(level = null)
    }

    fun selectMinLevel(level: Severity?) = intent("select-min-level") {
        applyFilterInternal(level)
    }

    private suspend fun Syntax<LogcatState, Unit>.applyFilterInternal(level: Severity?) {
        val flow = Pager(
            config = PagingConfig(pageSize = 30, enablePlaceholders = false),
            pagingSourceFactory = { database.appLogDao().getLogsByPage(level?.ordinal) },
        ).flow.cachedIn(viewModelScope + Dispatchers.IO)

        reduce {
            LogcatState.Success(minLevel = level, pagingFlow = flow)
        }
    }
}

@Composable
fun LogcatScreen() = MainScreen {
    val db = LocalDatabase.current
    val model = viewModel { LogcatViewModel(db) }
    val state by model.collectAsState()

    when (val s = state) {
        LogcatState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is LogcatState.Success -> {
            val lazyItems = s.pagingFlow.collectAsLazyPagingItems()
            LogcatPagingContent(lazyItems = lazyItems)
        }
    }
}

@Composable
private fun LogcatPagingContent(
    lazyItems: LazyPagingItems<AppLog>,
    modifier: Modifier = Modifier,
) {
    when (val refreshState = lazyItems.loadState.refresh) {
        is LoadState.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is LoadState.Error -> Column(
            modifier = modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("日志加载失败：${refreshState.error.message}")
            Button(onClick = { lazyItems.retry() }) { Text("重试") }
        }
        is LoadState.NotLoading -> {
            if (lazyItems.itemCount == 0 && lazyItems.loadState.isIdle) {
                Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无日志记录")
                }
            } else {
                LazyColumn(modifier = modifier.fillMaxSize()) {
                    items(
                        count = lazyItems.itemCount,
                        key = lazyItems.itemKey { it.id },
                    ) { index ->
                        val item = lazyItems[index] ?: return@items
                        Text(
                            text = "[${item.level}] ${item.tag}: ${item.message}",
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    when (val appendState = lazyItems.loadState.append) {
                        is LoadState.Loading -> item(key = "footer-loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                        is LoadState.Error -> item(key = "footer-error") {
                            Button(onClick = { lazyItems.retry() }) {
                                Text("加载更多失败（${appendState.error.message}），点击重试")
                            }
                        }
                        is LoadState.NotLoading -> Unit
                    }
                }
            }
        }
    }
}
```

---

## 六、`SideEffect` 严格边界对照表

判断准则：**屏幕旋转、前后台切换或配置变更后，该表现是否应该继续保持？**
- **不应该再次触发**（一次性瞬时动作）→ 放 **`SideEffect`**；
- **应该保持可见或可恢复**（持续性界面状态）→ 放 **`State`** 或 **`:lib:nav3` 路由/Overlay 栈**。

| 场景 | 归属位置 | 规范说明 | 反模式（禁止） |
|---|---|---|---|
| 页面跳转 / 替换 / 返回 | `SideEffect` | 在本层 `XxxScreen` 的 `collectSideEffect` 内调用 `navController.transition { ... }` | 在 ViewModel 内直接持有 `NavController` |
| 打开 Dialog / BottomSheet / Drawer | 触发放 `SideEffect`，持续态归 `:lib:nav3` 路由栈 | `postSideEffect(OpenFilterDrawer)` → `navController.transition { pushSingleTop(FilterDrawerRoute) }` | 在 `State` 中写 `val showDialog: Boolean` 手动控制弹窗 |
| Toast / Snackbar 短提示 | `SideEffect` | 一次性弹出，消费后即结束（如操作成功/网络错误） | 把 `toastMessage: String?` 放进 `State` 再手动清空 |
| 打开外部浏览器 / 系统分享 / 剪贴板复制 | `SideEffect` | 交给 UI 层的 `LocalUriHandler` / `LocalClipboard` 等平台能力执行 | 在 ViewModel 中静默忽略平台 UI 上下文 |
| 一次性滚动 / Pager 翻页动画 | `SideEffect` | 如 `ScrollToTop` / `AnimateToPage(page)`，由 UI 协程执行 `listState.animateScrollToItem(0)` | 把“触发动画事件”编码为布尔标志塞进 `State` |
| 表单校验错误 / 提交中按钮禁用 | `State` | 如 `inputError: String?`、`isSubmitting: Boolean`，旋转屏幕后必须继续展示 | 通过 `SideEffect` 仅闪一下表单错误提示 |
| 加载态 / 空态 / 失败态 / 业务数据 | `State` | 用 `sealed interface XxxState` 显式建模（`Loading` / `Success` / `Failed`） | 把列表数据或加载态拆散到 UI 层 `remember` |
| 当前选中 Tab / 筛选条件 / 持久化 Banner | `State` | 属于持续 UI 状态，必须在重组与状态恢复时保持一致 | 仅发 `SideEffect` 切换视觉而不更新 `State` |
| 输入框草稿 / 下拉菜单展开态 | UI 局部状态（`remember` / `rememberSaveable`） | 避免每次击键经由 MVI 异步 `reduce` 导致光标抖动，提交或防抖后再触发 `intent` | 为每个字符输入发一次 `intent` + `reduce` |

---

## 七、快速自检清单

编写完任意页面的 `model.kt` 与 `screen.kt` 后，逐项核对：

- [ ] ViewModel 继承 `BaseViewModel<S, SE>(name = "...", initial = ...)`，初始化逻辑写在 `override suspend fun Syntax<S, SE>.init()`。
- [ ] 无 `sealed interface Intent`；所有公开动作均调用 `top.kagg886.pmf2.util.intent("tag")`，子步骤调用 `subIntent("tag")`，依赖特定状态时用 `runOn<State.Success>`。
- [ ] 无第三方 DI；依赖通过构造函数显式传入（路由参数、`LocalDatabase.current`、单例配置）。
- [ ] `screen.kt` 导入 `org.orbitmvi.orbit.compose.collectAsState`、`collectSideEffect` 与 `top.kagg886.pmf2.util.nav3.viewmodel.viewModel`。
- [ ] Stateful `XxxScreen` 与 Stateless `private fun XxxScreenContent` 职责清晰分离。
- [ ] 每个非叶子 `NavigationSpec` 仅在其对应 `XxxScreen(content)` 中消费自身 `collectSideEffect`；子页面未收集任何祖先 VM 的 `SideEffect`。
- [ ] 所有 Route（含容器、叶子、Overlay）均标注 `@Serializable` 并同步注册到所属子图的 `registerXxxRoutes()` 与根 `AppNavSavedStateConfiguration`（`navSavedStateConfiguration`）；所有导航均写在 `controller.transition { ... }` 中并使用 `NavTransactionUtils`。
