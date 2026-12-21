package top.kagg886.pmf2.util.nav3.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import top.kagg886.pmf2.util.nav3.components.BottomSheetPageScaffoldScope
import top.kagg886.pmf2.util.nav3.components.DialogPageScaffold
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPageScaffoldScope
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPopupDirection
import top.kagg886.pmf2.util.nav3.demo.AppSharedViewModel
import top.kagg886.pmf2.util.nav3.demo.BranchTab
import top.kagg886.pmf2.util.nav3.demo.DetailPage
import top.kagg886.pmf2.util.nav3.demo.DetailPageViewModel
import top.kagg886.pmf2.util.nav3.demo.GlobalBanner
import top.kagg886.pmf2.util.nav3.demo.HomePage
import top.kagg886.pmf2.util.nav3.demo.HomePageViewModel
import top.kagg886.pmf2.util.nav3.demo.HomeTab
import top.kagg886.pmf2.util.nav3.demo.HomeTabViewModel
import top.kagg886.pmf2.util.nav3.demo.LargeOverlayDialog
import top.kagg886.pmf2.util.nav3.demo.MainGraph
import top.kagg886.pmf2.util.nav3.demo.OverlayPrivateViewModel
import top.kagg886.pmf2.util.nav3.demo.OverlayTab
import top.kagg886.pmf2.util.nav3.demo.PinnedOverlayCard
import top.kagg886.pmf2.util.nav3.demo.ScopedNoteDialog
import top.kagg886.pmf2.util.nav3.demo.SmallOverlayDialog
import top.kagg886.pmf2.util.nav3.demo.VmLifecycleTracker
import top.kagg886.pmf2.util.nav3.demo.WizardViewModel
import top.kagg886.pmf2.util.nav3.ui.OverlayScope
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.util.pushSingleTop
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavScopeChain
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
private fun ModalScrim(onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    )
}

@Composable
private fun DialogHeader(
    title: String,
    subtitle: String? = null,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Default.Close, contentDescription = "关闭")
        }
    }
}

@Composable
internal fun OverlayScope.GlobalDialogContent() {
    Box(modifier = Modifier.fillMaxSize()) {
        ModalScrim(onDismiss = ::dismiss)
        ElevatedCard(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .testTag("global_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DialogHeader(
                    title = "全局全屏弹窗",
                    subtitle = "挂载在 NavHost 根节点",
                    onClose = ::dismiss,
                )
                Text(
                    "因为 NavHost 就是根布局，这个弹窗的遮罩会覆盖整个窗口，包括顶部栏和底部导航栏。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(onClick = ::dismiss) {
                        Text("关闭")
                    }
                }
            }
        }
    }
}

@Composable
internal fun OverlayScope.GlobalBannerContent(route: GlobalBanner) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        ElevatedCard(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 440.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DialogHeader(
                    title = "全局顶部横幅",
                    subtitle = route.text,
                    onClose = ::dismiss,
                )
                Text(
                    "非模态且 dismissOnBack = false：下方页面照常可点，返回键不会关闭它。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun OverlayScope.SharedSheetOverlayContent() {
    val controller = LocalNavController.current
    val sharedVm = viewModel<AppSharedViewModel>()
    val currentTab = LocalNavScopeChain.current.firstOrNull { it.routeClass == HomeTab::class || it.routeClass == BranchTab::class }?.routeClass

    Box(modifier = Modifier.fillMaxSize()) {
        ModalScrim(onDismiss = ::dismiss)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .testTag("shared_sheet_overlay"),
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DialogHeader(
                    title = "跨 Tab 共享底部面板",
                    subtitle = "挂载在 MainGraph，切换 Tab 时不会关闭",
                    onClose = ::dismiss,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "全局共享计数 (#${sharedVm.instanceId}): ${sharedVm.count}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FilledTonalButton(onClick = sharedVm::increment) {
                        Text("+1")
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val target = if (currentTab == HomeTab::class) BranchTab else HomeTab
                            controller.transition { navigateToOrPopUpTo(target) }
                        },
                    ) {
                        Text(if (currentTab == HomeTab::class) "切到「分支」Tab（验证不关闭）" else "切到「首页」Tab（验证不关闭）")
                    }
                    Button(onClick = ::dismiss) {
                        Text("关闭")
                    }
                }
            }
        }
    }
}

@Composable
internal fun OverlayScope.HomePageDialogContent(tracker: VmLifecycleTracker) {
    val controller = LocalNavController.current
    val homeVm = viewModel<HomePageViewModel>(scope = HomePage::class) {
        HomePageViewModel(tracker)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ModalScrim(onDismiss = ::dismiss)
        ElevatedCard(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .testTag("home_page_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DialogHeader(
                    title = "首页对话框",
                    subtitle = "挂载在 HomePage · 自动复用本页 VM",
                    onClose = ::dismiss,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "本页计数 (#${homeVm.instanceId}): ${homeVm.count}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FilledTonalButton(onClick = homeVm::increment) {
                        Text("+1")
                    }
                }
                Text(
                    "进入详情子页后，这个对话框会随首页暂时隐藏；返回首页时会原样恢复。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { controller.transition { push(DetailPage(1, "示例条目")) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("保持弹窗并进入详情子页")
                    }
                    Button(
                        onClick = ::dismiss,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("关闭")
                    }
                }
            }
        }
    }
}

@Composable
internal fun OverlayScope.BranchFloatingCardContent() {
    val homeTabVm = viewModel<HomeTabViewModel>()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
    ) {
        ElevatedCard(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DialogHeader(
                    title = "分支悬浮条 (HomeTab)",
                    subtitle = "进入详情子页仍可见；切到其他 Tab 自动隐藏",
                    onClose = ::dismiss,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "HomeTab 分支计数 (#${homeTabVm.instanceId}): ${homeTabVm.count}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    FilledTonalButton(onClick = homeTabVm::increment) {
                        Text("+1")
                    }
                }
            }
        }
    }
}

@Composable
internal fun OverlayScope.DetailLargeDialogContent(tracker: VmLifecycleTracker) {
    val detailRoute = LocalNavScopeChain.current
        .firstOrNull { it.routeClass == DetailPage::class }?.route as? DetailPage
    val detailVm = viewModel<DetailPageViewModel>(scope = DetailPage::class) {
        DetailPageViewModel(itemId = detailRoute?.itemId ?: -1, tracker = tracker)
    }
    val privateVm = viewModel<OverlayPrivateViewModel> {
        OverlayPrivateViewModel(tag = overlayId, tracker = tracker)
    }

    LaunchedEffect(overlayId) {
        onRemove {
            tracker.log("onRemove 开始: $overlayId")
            delay(180)
            tracker.log("onRemove 完成: $overlayId")
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ModalScrim(onDismiss = ::dismiss)
        ElevatedCard(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .testTag("detail_large_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                DialogHeader(
                    title = "大号详情对话框 (440dp)",
                    subtitle = "父页 VM 与弹窗私有 VM 对比 + onRemove 钩子",
                    onClose = ::dismiss,
                )
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("父页 VM (#${detailVm.instanceId}): ${detailVm.count}", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "关闭弹窗后保留，与详情页同步",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(onClick = detailVm::increment) {
                        Text("+1")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("弹窗私有 VM (#${privateVm.instanceId}): ${privateVm.count}", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "关闭弹窗后立即触发 onCleared()",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(onClick = privateVm::increment) {
                        Text("+1")
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(onClick = ::dismiss, modifier = Modifier.testTag("close_detail_large_dialog")) {
                        Text("关闭并触发 onRemove")
                    }
                }
            }
        }
    }
}

@Composable
internal fun OverlayScope.ScopedNoteDialogContent(route: ScopedNoteDialog) {
    val controller = LocalNavController.current
    val ownerEntry = LocalNavScopeChain.current.getOrNull(1)
    val mountedOnMain = ownerEntry?.routeClass == MainGraph::class

    Box(modifier = Modifier.fillMaxSize()) {
        ModalScrim(onDismiss = ::dismiss)
        ElevatedCard(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
                .widthIn(max = 300.dp)
                .fillMaxWidth()
                .testTag("scoped_note_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DialogHeader(
                    title = "小号便签弹窗 (300dp)",
                    subtitle = if (mountedOnMain) "当前挂载: MainGraph" else "当前挂载: DetailPage",
                    onClose = ::dismiss,
                )
                Text(
                    route.from,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (mountedOnMain) {
                    FilledTonalButton(
                        onClick = { controller.transition { navigateToOrPopUpTo(BranchTab) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("切到「分支」Tab（验证不隐藏）")
                    }
                } else {
                    FilledTonalButton(
                        onClick = { controller.transition { push(DetailPage(2, "下一个子页")) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("压入下一个子页（验证暂隐）")
                    }
                }
                Button(onClick = ::dismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("关闭")
                }
            }
        }
    }
}

@Composable
internal fun OverlayScope.WizardOverlayContent() {
    val wizardVm = viewModel<WizardViewModel>()
    Box(modifier = Modifier.fillMaxSize()) {
        ModalScrim(onDismiss = ::dismiss)
        ElevatedCard(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
                .widthIn(max = 340.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DialogHeader(
                    title = "向导子图弹窗",
                    subtitle = "共享 WizardViewModel#${wizardVm.instanceId}",
                    onClose = ::dismiss,
                )
                OutlinedTextField(
                    value = wizardVm.title,
                    onValueChange = { wizardVm.title = it },
                    label = { Text("草稿标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(onClick = ::dismiss) {
                        Text("完成")
                    }
                }
            }
        }
    }
}

@Composable
internal fun OverlayScope.LargeOverlayDialogContent() {
    val controller = LocalNavController.current
    Box(modifier = Modifier.fillMaxSize()) {
        ModalScrim(onDismiss = ::dismiss)
        ElevatedCard(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
                .widthIn(max = 440.dp)
                .heightIn(min = 280.dp)
                .fillMaxWidth()
                .testTag("large_overlay_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DialogHeader(
                    title = "大弹窗 (440dp)",
                    subtitle = "时间戳 ts = $timestamp",
                    onClose = ::dismiss,
                )
                Text(
                    "叠开小弹窗后，小弹窗会压在上方；用 singleTop 置顶后大弹窗会重新浮到最前。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.heightIn(min = 12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { controller.transition { push(SmallOverlayDialog) } },
                    ) {
                        Text("在上方叠开小弹窗 (280dp)")
                    }
                    OutlinedButton(
                        onClick = { controller.transition { pushSingleTop(PinnedOverlayCard) } },
                    ) {
                        Text("开启底部常驻条")
                    }
                    OutlinedButton(onClick = { controller.transition { pop(includeAllOverlay = false) } }) {
                        Text("模拟返回 pop(false)")
                    }
                    Button(onClick = ::dismiss) {
                        Text("关闭")
                    }
                }
            }
        }
    }
}

@Composable
internal fun OverlayScope.SmallOverlayDialogContent() {
    val controller = LocalNavController.current
    Box(modifier = Modifier.fillMaxSize()) {
        ModalScrim(onDismiss = ::dismiss)
        ElevatedCard(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 40.dp, start = 24.dp, end = 24.dp)
                .widthIn(max = 280.dp)
                .fillMaxWidth()
                .testTag("small_overlay_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DialogHeader(
                    title = "小弹窗 (280dp)",
                    subtitle = "时间戳 ts = $timestamp",
                    onClose = ::dismiss,
                )
                Text(
                    "下移 40dp 以便看清与大弹窗的叠放关系。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { controller.transition { pushSingleTop(LargeOverlayDialog) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("pushSingleTop 将大弹窗置顶")
                    }
                    OutlinedButton(
                        onClick = { controller.transition { pop(includeAllOverlay = false) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("模拟返回 pop(false)")
                    }
                    Button(onClick = ::dismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("关闭")
                    }
                }
            }
        }
    }
}

@Composable
internal fun OverlayScope.PinnedOverlayCardContent() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
    ) {
        ElevatedCard(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .testTag("pinned_overlay_card"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("底部常驻条 (dismissOnBack = false)", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "执行 pop() 会跳过此条，先关闭下方可返回的弹窗。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = ::dismiss) {
                    Text("手动关闭")
                }
            }
        }
    }
}

@Composable
internal fun OverlayScope.ComponentDialogContent() {
    DialogPageScaffold(
        modifier = Modifier.testTag("component_dialog"),
        icon = { Icon(Icons.Default.Info, contentDescription = null) },
        title = { Text("内置 Dialog 组件") },
        text = {
            Text("通过 OverlayGraphBuilder.dialog() 注册，由 DialogOverlayContainer 统一驱动缩放、淡入淡出、遮罩透明度与 onRemove 收起动画。")
        },
        dismissButton = {
            TextButton(onClick = ::dismiss) {
                Text("取消")
            }
        },
        confirmButton = {
            Button(
                onClick = ::dismiss,
                modifier = Modifier.testTag("confirm_component_dialog"),
            ) {
                Text("确定")
            }
        },
    )
}

@Composable
internal fun BottomSheetPageScaffoldScope.ComponentBottomSheetContent() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .matchContent()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("component_bottom_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DialogHeader(
            title = "内置 BottomSheet 组件",
            subtitle = "支持拖拽手柄在半展 / 全展 / 关闭之间切换",
            onClose = ::dismiss,
        )
        Text(
            "通过 OverlayGraphBuilder.bottomSheet() 注册，初始处于 PartiallyExpanded 档位；向上拖拽可完全展开，点击遮罩或调用 close() 会逐档收起。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(12) { index ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "列表条目 #${index + 1}（向上拖拽顶部手柄可展开查看更多）",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            OutlinedButton(
                onClick = ::close,
                modifier = Modifier.testTag("step_close_bottom_sheet"),
            ) {
                Text("收起一档")
            }
            Button(
                onClick = ::dismiss,
                modifier = Modifier.testTag("dismiss_bottom_sheet"),
            ) {
                Text("直接关闭")
            }
        }
    }
}

@Composable
internal fun DrawerSheetPageScaffoldScope.ComponentDrawerContent(
    direction: DrawerSheetPopupDirection,
) {
    val controller = LocalNavController.current
    val isLeft = direction == DrawerSheetPopupDirection.LEFT
    val drawerTag = if (isLeft) "component_left_drawer" else "component_right_drawer"
    val closeTag = if (isLeft) "close_left_drawer" else "close_right_drawer"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            .testTag(drawerTag),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DialogHeader(
            title = if (isLeft) "左侧抽屉 (LEFT)" else "右侧抽屉 (RIGHT)",
            subtitle = "通过 OverlayGraphBuilder.drawer() 注册",
            onClose = ::close,
        )
        Text(
            if (isLeft) {
                "支持向左滑动手势关闭、点击外部遮罩关闭与返回键平滑收起。"
            } else {
                "支持向右滑动手势关闭、点击外部遮罩关闭与返回键平滑收起。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()
        Text("快速跳转 Tab", style = MaterialTheme.typography.labelLarge)
        FilledTonalButton(
            onClick = {
                close()
                controller.transition { navigateToOrPopUpTo(HomeTab) }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("前往首页")
        }
        FilledTonalButton(
            onClick = {
                close()
                controller.transition { navigateToOrPopUpTo(BranchTab) }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("前往分支页")
        }
        FilledTonalButton(
            onClick = {
                close()
                controller.transition { navigateToOrPopUpTo(OverlayTab) }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("前往叠层页")
        }
        Spacer(modifier = Modifier.weight(1f))
        Button(
            onClick = ::close,
            modifier = Modifier.fillMaxWidth().testTag(closeTag),
        ) {
            Text("关闭抽屉")
        }
    }
}
