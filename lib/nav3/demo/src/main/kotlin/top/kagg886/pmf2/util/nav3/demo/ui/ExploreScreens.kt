package top.kagg886.pmf2.util.nav3.demo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import top.kagg886.pmf2.util.nav3.demo.AppSharedViewModel
import top.kagg886.pmf2.util.nav3.demo.BranchPage
import top.kagg886.pmf2.util.nav3.demo.BranchSubPage
import top.kagg886.pmf2.util.nav3.demo.BranchTab
import top.kagg886.pmf2.util.nav3.demo.BranchTabViewModel
import top.kagg886.pmf2.util.nav3.demo.DetailLargeDialog
import top.kagg886.pmf2.util.nav3.demo.DetailPage
import top.kagg886.pmf2.util.nav3.demo.HomePage
import top.kagg886.pmf2.util.nav3.demo.HomeTab
import top.kagg886.pmf2.util.nav3.demo.MainTabScaffold
import top.kagg886.pmf2.util.nav3.demo.SharedSheetOverlay
import top.kagg886.pmf2.util.nav3.demo.SubPageScaffold
import top.kagg886.pmf2.util.nav3.demo.VmLifecycleTracker
import top.kagg886.pmf2.util.nav3.tree.DestinationNode
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.util.popUpTo
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@Composable
internal fun BranchPageScreen(tracker: VmLifecycleTracker) {
    val controller = LocalNavController.current
    val sharedVm = viewModel<AppSharedViewModel>()
    val branchVm = viewModel<BranchTabViewModel>()
    var feedback by remember { mutableStateOf<String?>(null) }

    val pageCount = controller.current.filterIsInstance<DestinationNode>().size

    MainTabScaffold(title = "嵌套栈与事务", activeTab = BranchTab) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("branch_page"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("共享作用域与栈内状态保留", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "当前导航栈深度：$pageCount。压入新页面后旧页状态与 overlay 保留在栈中，pop 返回时自动恢复。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("全局计数 (MainGraph) · #${sharedVm.instanceId}: ${sharedVm.count}", style = MaterialTheme.typography.labelLarge)
                            FilledTonalButton(onClick = sharedVm::increment) { Text("+1") }
                        }
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("容器计数 (BranchTab) · #${branchVm.instanceId}: ${branchVm.count}", style = MaterialTheme.typography.labelLarge)
                            FilledTonalButton(onClick = branchVm::increment) { Text("+1") }
                        }
                        FilledTonalButton(
                            onClick = { controller.transition { push(SharedSheetOverlay) } },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("打开容器级底部面板（退回首页继续显示）")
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
                        Text("原子事务 transition", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "多步操作合并为一次提交；中途抛异常时整笔事务自动回滚，不会留下脏页面。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                controller.transition {
                                    navigateToOrPopUpTo(HomeTab)
                                    push(DetailPage(99, "事务直达"))
                                    push(DetailLargeDialog)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("atomic_tx_button"),
                        ) {
                            Text("原子跳转：回到首页 → 详情 #99 → 大号弹窗")
                        }
                        OutlinedButton(
                            onClick = {
                                val result = runCatching {
                                    controller.transition {
                                        push(BranchSubPage("临时页"))
                                        error("模拟异常回滚")
                                    }
                                }
                                feedback = "事务已回滚（${result.exceptionOrNull()?.message}），当前仍停留在分支页。"
                                tracker.log("事务回滚: ${result.exceptionOrNull()?.message}")
                            },
                            modifier = Modifier.fillMaxWidth().testTag("rollback_tx_button"),
                        ) {
                            Text("模拟事务异常回滚（预期页面不变）")
                        }
                        if (feedback != null) {
                            Text(
                                feedback!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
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
                        Text("子页与 popUpTo", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "进入子页后，底部「分支」图标会显示栈深度角标；再次点击当前 Tab 会通过 popUpTo 回到本页。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = { controller.transition { push(BranchSubPage("专题 A")) } },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("进入分支子页")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BranchSubPageScreen(route: BranchSubPage) {
    val controller = LocalNavController.current

    SubPageScaffold(
        title = "分支子页 · ${route.name}",
        onBack = { controller.transition { pop(includeAllOverlay = true) } },
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("当前位于 ${route.name}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "可使用 popUpTo 返回根页或首页。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(
                        onClick = { controller.transition { popUpTo<BranchPage>(inclusive = false) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("popUpTo 回到分支页")
                    }
                    Button(
                        onClick = { controller.transition { popUpTo<HomePage>(inclusive = false) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("popUpTo 回到首页")
                    }
                }
            }
        }
    }
}
