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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import top.kagg886.pmf2.util.nav3.demo.ComponentBottomSheet
import top.kagg886.pmf2.util.nav3.demo.ComponentDialog
import top.kagg886.pmf2.util.nav3.demo.KeyedCounterViewModel
import top.kagg886.pmf2.util.nav3.demo.LargeOverlayDialog
import top.kagg886.pmf2.util.nav3.demo.LeftDrawer
import top.kagg886.pmf2.util.nav3.demo.MainGraph
import top.kagg886.pmf2.util.nav3.demo.MainTabScaffold
import top.kagg886.pmf2.util.nav3.demo.OverlayTab
import top.kagg886.pmf2.util.nav3.demo.PinnedOverlayCard
import top.kagg886.pmf2.util.nav3.demo.RightDrawer
import top.kagg886.pmf2.util.nav3.demo.ScopedCounterViewModel
import top.kagg886.pmf2.util.nav3.demo.SmallOverlayDialog
import top.kagg886.pmf2.util.nav3.demo.VmLifecycleTracker
import top.kagg886.pmf2.util.nav3.util.closeOverlay
import top.kagg886.pmf2.util.nav3.util.pushSingleTop
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavScopeChain
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
internal fun OverlayDemoPageScreen(tracker: VmLifecycleTracker) {
    val controller = LocalNavController.current
    val scopeChain = LocalNavScopeChain.current

    val mainScopedVm = viewModel<ScopedCounterViewModel>(scope = MainGraph::class) {
        ScopedCounterViewModel(label = "scope=MainGraph", tracker = tracker)
    }
    val localScopedVm = viewModel<ScopedCounterViewModel>(
        viewModelStoreOwner = scopeChain.first().viewModelStoreOwner,
    ) {
        ScopedCounterViewModel(label = "scope=OverlayDemoPage", tracker = tracker)
    }

    val keyAVm = viewModel<KeyedCounterViewModel>(key = "A") {
        KeyedCounterViewModel(slot = "A", tracker = tracker)
    }
    val keyBVm = viewModel<KeyedCounterViewModel>(key = "B") {
        KeyedCounterViewModel(slot = "B", tracker = tracker)
    }

    MainTabScaffold(title = "叠层与作用域", activeTab = OverlayTab) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("overlay_demo_page"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("内置组件：Dialog / BottomSheet / Drawer", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "使用 NavRouteUtils 中的 dialog()、bottomSheet()、drawer() 注册，由组件内部统一驱动动画、遮罩与 onRemove 退场。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { controller.transition { pushSingleTop(ComponentDialog) } },
                                modifier = Modifier.testTag("open_component_dialog"),
                            ) {
                                Text("居中 Dialog")
                            }
                            FilledTonalButton(
                                onClick = { controller.transition { pushSingleTop(ComponentBottomSheet) } },
                                modifier = Modifier.testTag("open_component_bottom_sheet"),
                            ) {
                                Text("拖拽 BottomSheet")
                            }
                            OutlinedButton(
                                onClick = { controller.transition { pushSingleTop(LeftDrawer) } },
                                modifier = Modifier.testTag("open_left_drawer"),
                            ) {
                                Text("左侧 Drawer")
                            }
                            OutlinedButton(
                                onClick = { controller.transition { pushSingleTop(RightDrawer) } },
                                modifier = Modifier.testTag("open_right_drawer"),
                            ) {
                                Text("右侧 Drawer")
                            }
                        }
                    }
                }
            }

            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("多弹窗叠放、大小对比与返回优先级", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Overlay 按 (timestamp, id) 升序叠放。点击一键叠开后，大弹窗在底、小弹窗在中、常驻条在顶；此时 pop() 会跳过常驻条，先关掉小弹窗。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                controller.transition {
                                    pushSingleTop(LargeOverlayDialog)
                                    pushSingleTop(SmallOverlayDialog)
                                    pushSingleTop(PinnedOverlayCard)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("open_stacked_overlays"),
                        ) {
                            Text("一键叠开：大弹窗 → 小弹窗 → 常驻条")
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(onClick = { controller.transition { pushSingleTop(LargeOverlayDialog) } }) {
                                Text("大弹窗 (440dp)")
                            }
                            FilledTonalButton(onClick = { controller.transition { pushSingleTop(SmallOverlayDialog) } }) {
                                Text("小弹窗 (280dp)")
                            }
                            OutlinedButton(onClick = { controller.transition { pushSingleTop(PinnedOverlayCard) } }) {
                                Text("底部常驻条")
                            }
                            OutlinedButton(onClick = { controller.transition { pop(includeAllOverlay = false) } }) {
                                Text("模拟返回 pop(false)")
                            }
                            OutlinedButton(onClick = { controller.transition { closeOverlay<PinnedOverlayCard>() } }) {
                                Text("关闭常驻条")
                            }
                        }
                    }
                }
            }

            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("显式 scope 与 Keyed ViewModel", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "前两行是同类型 VM 分别绑定在 MainGraph 与当前页；后两行在同一页通过不同 key 隔离出两个独立实例。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("scope = MainGraph · #${mainScopedVm.instanceId}: ${mainScopedVm.count}", style = MaterialTheme.typography.labelLarge)
                            FilledTonalButton(onClick = mainScopedVm::increment) { Text("+1") }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("当前页默认 · #${localScopedVm.instanceId}: ${localScopedVm.count}", style = MaterialTheme.typography.labelLarge)
                            FilledTonalButton(onClick = localScopedVm::increment) { Text("+1") }
                        }
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("key = \"A\" · #${keyAVm.instanceId}: ${keyAVm.count}", style = MaterialTheme.typography.labelLarge)
                            FilledTonalButton(onClick = keyAVm::increment) { Text("+1") }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("key = \"B\" · #${keyBVm.instanceId}: ${keyBVm.count}", style = MaterialTheme.typography.labelLarge)
                            FilledTonalButton(onClick = keyBVm::increment) { Text("+1") }
                        }
                    }
                }
            }

            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("最近生命周期事件", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = tracker::clearLogs) { Text("清空") }
                        }
                        val logs = tracker.recentLogs.take(6)
                        if (logs.isEmpty()) {
                            Text(
                                "暂无记录",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            logs.forEach { line ->
                                Text(
                                    line,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
