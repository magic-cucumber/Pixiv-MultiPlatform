package top.kagg886.pmf2.util.nav3.demo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import top.kagg886.pmf2.util.nav3.demo.AppSharedViewModel
import top.kagg886.pmf2.util.nav3.demo.BranchFloatingCard
import top.kagg886.pmf2.util.nav3.demo.ComponentBottomSheet
import top.kagg886.pmf2.util.nav3.demo.ComponentDialog
import top.kagg886.pmf2.util.nav3.demo.DetailLargeDialog
import top.kagg886.pmf2.util.nav3.demo.DetailPage
import top.kagg886.pmf2.util.nav3.demo.DetailPageViewModel
import top.kagg886.pmf2.util.nav3.demo.GlobalBanner
import top.kagg886.pmf2.util.nav3.demo.GlobalDialog
import top.kagg886.pmf2.util.nav3.demo.HomePage
import top.kagg886.pmf2.util.nav3.demo.HomePageDialog
import top.kagg886.pmf2.util.nav3.demo.HomePageViewModel
import top.kagg886.pmf2.util.nav3.demo.HomeTab
import top.kagg886.pmf2.util.nav3.demo.HomeTabViewModel
import top.kagg886.pmf2.util.nav3.demo.LeftDrawer
import top.kagg886.pmf2.util.nav3.demo.MainGraph
import top.kagg886.pmf2.util.nav3.demo.MainTabScaffold
import top.kagg886.pmf2.util.nav3.demo.RightDrawer
import top.kagg886.pmf2.util.nav3.demo.ScopedNoteDialog
import top.kagg886.pmf2.util.nav3.demo.SharedSheetOverlay
import top.kagg886.pmf2.util.nav3.demo.SubPageScaffold
import top.kagg886.pmf2.util.nav3.demo.VmLifecycleTracker
import top.kagg886.pmf2.util.nav3.demo.WizardFlow
import top.kagg886.pmf2.util.nav3.demo.WizardOverlay
import top.kagg886.pmf2.util.nav3.demo.WizardStep2
import top.kagg886.pmf2.util.nav3.demo.WizardViewModel
import top.kagg886.pmf2.util.nav3.util.popUpTo
import top.kagg886.pmf2.util.nav3.util.pushSingleTop
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
private fun DemoCard(
    title: String,
    hint: String? = null,
    content: @Composable () -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (hint != null) {
                    Text(
                        hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun CounterRow(
    label: String,
    description: String,
    count: Int,
    onIncrement: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("$count", style = MaterialTheme.typography.titleMedium)
            FilledTonalButton(onClick = onIncrement) {
                Text("+1")
            }
        }
    }
}

@Composable
internal fun HomePageScreen(tracker: VmLifecycleTracker) {
    val controller = LocalNavController.current
    val sharedVm = viewModel<AppSharedViewModel>()
    val branchVm = viewModel<HomeTabViewModel>()
    val homeVm = viewModel<HomePageViewModel> { HomePageViewModel(tracker) }
    var draft by rememberSaveable { mutableStateOf("") }
    val lastClearedWizard = tracker.clearedRecords.firstOrNull { it.name == "WizardViewModel" }

    MainTabScaffold(title = "首页", activeTab = HomeTab) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("home_page"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                DemoCard(
                    title = "ViewModel 计数",
                    hint = "比较全局、分支与本页三种作用域。数字旁的 #编号 相同即代表同一个实例。",
                ) {
                    CounterRow(
                        label = "全局计数 · #${sharedVm.instanceId}",
                        description = "绑定在 MainGraph，三个 Tab 共享",
                        count = sharedVm.count,
                        onIncrement = sharedVm::increment,
                    )
                    HorizontalDivider()
                    CounterRow(
                        label = "分支计数 · #${branchVm.instanceId}",
                        description = "绑定在 HomeTab，子页与分支悬浮条共享",
                        count = branchVm.count,
                        onIncrement = branchVm::increment,
                    )
                    HorizontalDivider()
                    CounterRow(
                        label = "本页计数 · #${homeVm.instanceId}",
                        description = "绑定在 HomePage，打开首页对话框时自动复用",
                        count = homeVm.count,
                        onIncrement = homeVm::increment,
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = { Text("rememberSaveable 草稿（跳转或切 Tab 后保留）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item {
                DemoCard(
                    title = "弹窗与悬浮层",
                    hint = "NavHost 位于根部，模态弹窗遮罩会盖住顶部栏与底部导航栏。",
                ) {
                    Button(
                        onClick = { controller.transition { push(HomePageDialog) } },
                        modifier = Modifier.fillMaxWidth().testTag("open_home_dialog"),
                    ) {
                        Text("打开首页对话框（共享本页计数）")
                    }
                    FilledTonalButton(
                        onClick = { controller.transition { pushSingleTop(BranchFloatingCard) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("开启容器悬浮条（子页仍可见，退出容器销毁）")
                    }
                    OutlinedButton(
                        onClick = { controller.transition { push(GlobalDialog) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("打开全局全屏弹窗（覆盖整个窗口）")
                    }
                    OutlinedButton(
                        onClick = { controller.transition { pushSingleTop(GlobalBanner("来自首页的顶部通知")) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("开启顶部横幅（非模态，返回键不关闭）")
                    }
                    HorizontalDivider()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(onClick = { controller.transition { pushSingleTop(ComponentDialog) } }) {
                            Text("内置 Dialog")
                        }
                        FilledTonalButton(onClick = { controller.transition { pushSingleTop(ComponentBottomSheet) } }) {
                            Text("内置 BottomSheet")
                        }
                        OutlinedButton(onClick = { controller.transition { pushSingleTop(LeftDrawer) } }) {
                            Text("左抽屉")
                        }
                        OutlinedButton(onClick = { controller.transition { pushSingleTop(RightDrawer) } }) {
                            Text("右抽屉")
                        }
                    }
                }
            }

            item {
                DemoCard(
                    title = "页面跳转",
                    hint = if (lastClearedWizard != null) {
                        "上次退出向导已销毁: ${lastClearedWizard.name}#${lastClearedWizard.id}"
                    } else {
                        "进入子页体验父子 VM 与双弹窗，或进入嵌套向导体验子图 VM 自动销毁。"
                    },
                ) {
                    Button(
                        onClick = { controller.transition { push(DetailPage(1, "示例条目")) } },
                        modifier = Modifier.fillMaxWidth().testTag("go_detail_page"),
                    ) {
                        Text("进入详情子页（双弹窗 + 父子 VM）")
                    }
                    FilledTonalButton(
                        onClick = { controller.transition { push(WizardFlow(draftId = 1)) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("进入嵌套向导 WizardFlow（两步共享 VM）")
                    }
                }
            }
        }
    }
}

@Composable
internal fun DetailPageScreen(route: DetailPage, tracker: VmLifecycleTracker) {
    val controller = LocalNavController.current
    val sharedVm = viewModel<AppSharedViewModel>()
    val branchVm = viewModel<HomeTabViewModel>()
    val detailVm = viewModel<DetailPageViewModel> {
        DetailPageViewModel(itemId = route.itemId, tracker = tracker)
    }

    SubPageScaffold(
        title = "详情子页 #${route.itemId}",
        onBack = { controller.transition { pop(includeAllOverlay = true) } },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("detail_page"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                DemoCard(
                    title = "父子 ViewModel 对比",
                    hint = "全局与分支计数与首页同步；本页计数仅属于 #${route.itemId}。",
                ) {
                    CounterRow(
                        label = "全局计数 (MainGraph) · #${sharedVm.instanceId}",
                        description = "与首页、分支页均共享",
                        count = sharedVm.count,
                        onIncrement = sharedVm::increment,
                    )
                    HorizontalDivider()
                    CounterRow(
                        label = "父级分支计数 (HomeTab) · #${branchVm.instanceId}",
                        description = "与首页共享，返回首页可见最新值",
                        count = branchVm.count,
                        onIncrement = branchVm::increment,
                    )
                    HorizontalDivider()
                    CounterRow(
                        label = "本页私有计数 (DetailPage) · #${detailVm.instanceId}",
                        description = "打开大号详情对话框时共享同一实例",
                        count = detailVm.count,
                        onIncrement = detailVm::increment,
                    )
                }
            }

            item {
                DemoCard(
                    title = "两个大小不一的对话框 & 定向挂载",
                    hint = "同一个 ScopedNoteDialog 同时注册在当前页和 MainGraph，点击可对比挂载节点差异。",
                ) {
                    Button(
                        onClick = { controller.transition { push(DetailLargeDialog) } },
                        modifier = Modifier.fillMaxWidth().testTag("open_detail_large_dialog"),
                    ) {
                        Text("打开大号对话框 440dp（共享父 VM + 私有 VM + onRemove）")
                    }
                    FilledTonalButton(
                        onClick = {
                            controller.transition {
                                push(ScopedNoteDialog("挂载在 DetailPage#${route.itemId}，压入新子页后会暂时隐藏，返回时恢复。"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("打开小号便签 300dp · 挂当前页")
                    }
                    OutlinedButton(
                        onClick = {
                            controller.transition {
                                push(SharedSheetOverlay)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("open_shared_sheet_main"),
                    ) {
                        Text("打开底部面板 · 挂在非叶子 MainGraph")
                    }
                }
            }

            item {
                DemoCard(
                    title = "栈操作",
                    hint = "singleTop=true 对栈顶相同路由为 no-op，不会重复创建页面。",
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { controller.transition { pushSingleTop(route) } }) {
                            Text("pushSingleTop 相同页")
                        }
                        FilledTonalButton(onClick = { controller.transition { push(DetailPage(route.itemId + 1, "下一篇")) } }) {
                            Text("push #${route.itemId + 1}")
                        }
                        OutlinedButton(onClick = { controller.transition { popUpTo<HomePage>(inclusive = false) } }) {
                            Text("popUpTo 回首页")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WizardStep1Screen(tracker: VmLifecycleTracker) {
    val controller = LocalNavController.current
    val wizardVm = viewModel<WizardViewModel>()

    SubPageScaffold(
        title = "编辑向导 · 1/2",
        onBack = { controller.transition { pop(includeAllOverlay = true) } },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                DemoCard(
                    title = "共享子图状态 · WizardViewModel#${wizardVm.instanceId}",
                    hint = "步骤 1、步骤 2 与向导弹窗共享同一实例；退出向导后立即销毁。",
                ) {
                    OutlinedTextField(
                        value = wizardVm.title,
                        onValueChange = { wizardVm.title = it },
                        label = { Text("草稿标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("已完成步骤 1 确认", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = wizardVm.step1Confirmed,
                            onCheckedChange = { wizardVm.step1Confirmed = it },
                        )
                    }
                    FilledTonalButton(
                        onClick = { controller.transition { push(WizardOverlay) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("打开向导弹窗（同步编辑标题）")
                    }
                    Button(
                        onClick = { controller.transition { push(WizardStep2) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("下一步（共享同一 VM）")
                    }
                    OutlinedButton(
                        onClick = {
                            controller.transition { popUpTo<WizardFlow>(inclusive = true) }
                            tracker.log("退出 WizardFlow")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("退出整个向导并销毁 VM")
                    }
                }
            }
        }
    }
}

@Composable
internal fun WizardStep2Screen(tracker: VmLifecycleTracker) {
    val controller = LocalNavController.current
    val wizardVm = viewModel<WizardViewModel>()

    SubPageScaffold(
        title = "编辑向导 · 2/2",
        onBack = { controller.transition { pop(includeAllOverlay = true) } },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                DemoCard(
                    title = "复用 WizardViewModel#${wizardVm.instanceId}",
                    hint = "标题：${wizardVm.title} · 步骤 1 已确认：${if (wizardVm.step1Confirmed) "是" else "否"}",
                ) {
                    OutlinedTextField(
                        value = wizardVm.note,
                        onValueChange = { wizardVm.note = it },
                        label = { Text("补充说明") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FilledTonalButton(
                        onClick = { controller.transition { push(WizardOverlay) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("打开向导弹窗（同步编辑标题）")
                    }
                    Button(
                        onClick = {
                            controller.transition { popUpTo<WizardFlow>(inclusive = true) }
                            tracker.log("完成并退出 WizardFlow")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("完成并退出向导（popUpTo inclusive=true）")
                    }
                }
            }
        }
    }
}
