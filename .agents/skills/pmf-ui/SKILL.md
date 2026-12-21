---
name: pmf-ui
description: "Pixiv-MultiPlatform (`:sharedUI`) Compose Multiplatform UI 页面编排规范与脚手架指南。当需要在 `top.kagg886.pmf2.ui.pages` 下新建或重构页面目录、编写 `routes.kt`/`model.kt`/`screen.kt`、配置 `:lib:nav3` 导航图与 `SavedState` 路由序列化、编排层级壳层嵌套与 `SideEffect` 隔离、落地 Orbit 12 MVI (`BaseViewModel`) 状态流、使用内置 MD3 Dialog/BottomSheet/Drawer Overlay 或链式作用域 ViewModel 时加载本技能。不涉及后端网络/Room/Pixko 实现、Gradle 构建脚本或视觉配色规范。"
---

# `pmf-ui`：Pixiv-MultiPlatform UI 页面编排规范

本技能规定 `Pixiv-MultiPlatform`（`:sharedUI`）中 **UI 页面目录组织、Orbit 12 MVI 状态编排与 `:lib:nav3` 树形导航落地标准**，承接统一 MVI 工程范式并完整适配 `:lib:nav3` 嵌套栈、内置 MD3 Overlay 与 `SavedState` 持久化能力。

## 1. 适用范围与边界

- **适用范围**：`top.kagg886.pmf2.ui.pages.*` 页面与子图目录创建、`routes.kt`/`model.kt`/`screen.kt`/`util.kt`/`page-model.kt`/`page-screen.kt` 编写、`:lib:nav3` 导航图与 `navSavedStateConfiguration` 装配、`BaseViewModel`（Orbit 12）+ `orbit-compose` 订阅、层级壳层嵌套与 `SideEffect` 隔离、MD3 Dialog/BottomSheet/Drawer/自定义 Overlay 及作用域 ViewModel。
- **非范围（不处理）**：后端 Room DAO/Migration、Ktor/Pixko 接口实现、Gradle 构建脚本改造、品牌配色/视觉主题规范。

---

## 2. 核心架构适配速查（MVI 标准 × `:lib:nav3`）

| 维度 | `Pixiv-MultiPlatform` 统一标准 |
|---|---|
| **页面与组件包路径** | 页面根包 `top.kagg886.pmf2.ui.pages`（路由树 = 目录树，文件全小写）；跨页复用壳层与纯 Stateless 视图放 `top.kagg886.pmf2.ui.component`。 |
| **路由声明与持久化** | 全部 `Navigation` / `Destination` / Overlay 路由统一标注 `@Serializable`（仅携轻量值参数），并在 `routes.kt` 中注册进 `navSavedStateConfiguration { subclass(...) }`；`App.kt` 必须传 `rememberNavController(graph, AppNavSavedStateConfiguration)`（无无参重载，`NavRootRoute` 已内置自动注册）。 |
| **导航与状态变更** | 唯一变异入口 `controller.transition { ... }`，配合 `NavTransactionUtils`（`pushSingleTop` / `popUpTo` / `replace` / `navigateToOrPopUpTo` / `closeOverlay` / `clearOverlays`）。严禁出现已删除旧 API（`transaction`、`switchBranch`、`closeBranch`、`pushOverlay`、`NavTreeNode`、`.key`）。 |
| **MVI 与 Compose 订阅** | 继承 `top.kagg886.pmf2.util.BaseViewModel<State, Effect>`，使用带 tag 的 `intent("tag")` / `subIntent("tag")` 与 `runOn<State.Success>`；无独立 `sealed interface Intent`；UI 侧统一使用 `org.orbitmvi.orbit.compose.collectAsState` 与 `collectSideEffect`。 |
| **作用域 ViewModel 分层** | 强制导入 `top.kagg886.pmf2.util.nav3.viewmodel.viewModel`。<br>- **非叶子层（`navGraph`/`navigation`）**：在 `routes.kt` 声明 `registerViewModel<VM>()`（有 `CompositionLocal` 依赖时由本层 `XxxScreen` 首次 `viewModel<VM> { ... }` 初始化）或 `registerViewModel<VM> { route -> ... }`。<br>- **叶子层（`destination`）**：无 `registerViewModel`，直接在 `screen.kt` 中 `viewModel(key = ...) { ... }`。 |
| **依赖装配** | **无第三方 DI 框架**（无 Koin/Hilt/Dagger）；通过 `CompositionLocal`（`LocalDatabase`、`LocalNavController`）、单例 `object` 与 ViewModel 构造函数显式装配。 |
| **Overlay 路由化** | 弹窗/抽屉/底栏全量路由化，直接使用 `NavRouteUtils` 的 `dialog<R>` / `bottomSheet<R>` / `drawer<R>`（内置 MD3 样式、拖拽与预测性返回）或裸 `overlay<R>`（非模态浮层）。 |

---

## 3. 层级壳层嵌套与 `SideEffect` 隔离铁律

`:lib:nav3` 在 `NavHost` 中按叶子 `DestinationNode` 独立组合每个 `NavEntry`。每个非叶子 `NavigationSpec` 对应唯一的容器壳层 `XxxScreen(content: @Composable () -> Unit)`，叶子页面必须逐层向上嵌套全部祖先壳层：

```text
SummaryScreen()
  └── HomeScreen {           // 独占 HomeViewModel 的 collectSideEffect + 首页 Tab 壳层
        └── MainScreen {     // 独占 MainViewModel 的 collectSideEffect + 主框架壳层
              └── RootScreen { // 独占 RootViewModel 的 collectSideEffect + 全局 SnackbarHost
                    // SummaryScreenContent(...)
                  }
            }
      }
```

- **独占消费**：本层 scoped ViewModel 的 `collectSideEffect { ... }` **只能且必须**写在对应的 `XxxScreen` 中。
- **单向越层访问**：子页面与 Overlay 可以读取祖先 VM 的 `State`（`collectAsState()`）或调用祖先 VM 的 `intent` 方法，**严禁在子页面/Overlay 中收集或代管祖先 VM 的 `collectSideEffect`**。

---

## 4. 新建页面 / 子图 / Overlay 快速决策树与极简 SOP

### 目录类型决策

- **应用根导航**（`ui/pages/`）→ `routes.kt`（`buildAppNavGraph()` + `AppNavSavedStateConfiguration`）+ `model.kt` + `screen.kt`（`RootScreen`）。
- **嵌套子图 / 非叶子容器** → `routes.kt`（`@Serializable` 容器路由 + `installXxxGraph()` + `registerXxxRoutes()` + `registerViewModel<VM>` + 容器级 Overlay）+ 可选 `model.kt` + `screen.kt`（`XxxScreen(content)` 壳层）。
- **标准叶子页面** → `screen.kt`（顶部 `@Serializable` Route + Stateful `XxxScreen` 嵌套父壳层 + Stateless `private fun XxxScreenContent`）+ 可选 `model.kt` + 可选 `util.kt`。
- **带 `HorizontalPager` 多独立子页** → 外层 `model.kt` + `screen.kt` + 单子页 `page-model.kt` + `page-screen.kt`（子页用 `viewModel(key = ...)` 隔离）。
- **MD3 Dialog / BottomSheet / Drawer / 自定义 Overlay** → `screen.kt`（顶部 `@Serializable` Route + 对应 Scope 接收者函数）；复用祖先 VM 时省略 `model.kt`。
- **多子图复用同一 UI** → 各子图声明独立 `@Serializable` Route 类包装 `ui/component/` 共享 Stateless Content，严禁复用同一 `routeClass`。

### 极简新建核对流（每次新增必走 4 步）

1. **按路由树建小写目录** → 放置对应 `routes.kt` / `model.kt` / `screen.kt`（无独立状态省略 `model.kt`）。
2. **声明 `@Serializable` Route 并双处注册** → 在父级 `routes.kt` 注册到 `navigation`/`destination`/`dialog`/`bottomSheet`/`drawer`/`overlay`，同时将 `subclass(NewRoute::class)` 加入 `register<Parent>Routes()` 汇入 `AppNavSavedStateConfiguration`。
3. **对齐壳层与 VM 作用域** → 非叶子层用 `registerViewModel` + `XxxScreen(content)` 独占 `collectSideEffect`；叶子页嵌套直接父壳层并用 `nav3.viewmodel.viewModel` 创建自身 VM；Overlay 复用父 `Destination` VM 且需冷恢复稳定时显式传 `scope = ParentRoute::class`。
4. **纯 MVI 单向流** → 表单草稿放 UI 层、一次性动作走 `SideEffect`、跨页/弹窗回传走祖先 VM `intent`（共享态或 `CompletableDeferred`），导航统一走 `controller.transition { ... }`。

---

## 5. 10 条硬性纪律

1. **包与命名不可破**：页面全部位于 `top.kagg886.pmf2.ui.pages.*`，路由树 = 目录树，文件名仅限小写标准名（`routes.kt`、`model.kt`、`screen.kt`、`util.kt`、`page-model.kt`、`page-screen.kt`）。
2. **全量 `@Serializable` 且必入 `navSavedStateConfiguration`**：漏注册任意活跃 Route（含 Overlay）会在 `SavedState` 保存/恢复时抛序列化异常；Route 禁止携带大对象、Lambda 或 VM。
3. **`routeClass` 全局唯一**：同一 `NavGraph` 内不得重复注册同一 `Navigation`/`Destination` 路由类；容器级 Overlay 切勿在子 `destination` 上重复注册同名路由类。
4. **`NavGraph` 必须 `remember` 稳定化**：`App.kt` 中必须 `val graph = remember { buildAppNavGraph() }` 并传入 `rememberNavController(graph, AppNavSavedStateConfiguration)`，防止重组重置栈。
5. **严禁误导 `androidx` `viewModel`**：全项目页面/Overlay 一律导入 `top.kagg886.pmf2.util.nav3.viewmodel.viewModel`。
6. **严禁跨层收集 `SideEffect`**：每层 `XxxScreen(content)` 独占本层 scoped VM 的 `collectSideEffect`，子页/Overlay 绝不监听父级 `SideEffect`。
7. **非叶子与叶子 VM 分层明确**：非叶子在 `routes.kt` 声明 `registerViewModel`，叶子无 `registerViewModel` 直接在 `screen.kt` 用 `viewModel { ... }`。
8. **严禁在内置 MD3 Overlay 中覆写 `onRemove`**：`dialog()`/`bottomSheet()`/`drawer()` 已内置 320ms 收起动画；自定义 `overlay()` 的 `onRemove` 不得依赖已被同步清理的私有 VM `viewModelScope`。
9. **遵守 `BottomSheetPageScaffold` 参数硬约束**：`initialPopupType != SheetPosition.Hidden`、`maxExpandedHeight > 0.dp`（或 `Unspecified`）、`popupTypeChangeRequest(SheetPosition.Expanded)` 必须返回 `true`；高内容/列表使用 `Modifier.matchContent()`。
10. **所有导航与返回值严格合规**：导航一律在 `controller.transition { ... }` 中调用现行 `:lib:nav3` API；跨页/Overlay 返回值必须经公共祖先 VM `intent` 回传，严禁 UI 直改共享态或路由透传裸回调。

---

## 6. 参考文档索引（按需加载）

| 文档 | 内容说明 |
|---|---|
| [directory-and-files.md](./references/directory-and-files.md) | 完整示例目录树、6 类标准文件职责矩阵、6 类目录完整 Kotlin 模板、壳层嵌套与 VM 分层规范、分步新建 SOP。 |
| [mvi-patterns.md](./references/mvi-patterns.md) | `BaseViewModel`（Orbit 12）模板、Stateful/Stateless 分离、四层壳层与 `SideEffect` 隔离全链路代码、5 大状态建模模式与 `SideEffect` 边界。 |
| [nav3-orchestration.md](./references/nav3-orchestration.md) | `App()` 与 `SavedState` 持久化完整装配、模块化 `routes.kt`、`controller.transition` 与 `NavTransactionUtils` 全量范式、Tab 线性栈与自适应布局。 |
| [overlays-and-scoped-vm.md](./references/overlays-and-scoped-vm.md) | Overlay 分层挂载与 4 种完整示例（Dialog/BottomSheet/Drawer/自定义浮层）、链式作用域 VM 三阶段解析与冷恢复绑定、MVI 跨页/弹窗返回值双模式。 |
| [pitfalls-and-checklist.md](./references/pitfalls-and-checklist.md) | 13 项高频踩坑正反例对照、`:sharedUI` 首次接入依赖核对清单、7 维度 PR 自检清单。 |
