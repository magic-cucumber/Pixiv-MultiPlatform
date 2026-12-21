package top.kagg886.pmf2.util.nav3.demo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import top.kagg886.pmf2.util.nav3.controller.NavController
import top.kagg886.pmf2.util.nav3.controller.rememberNavController
import top.kagg886.pmf2.util.nav3.tree.NavigationNode
import top.kagg886.pmf2.util.nav3.ui.NavHost
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.util.popUpTo
import top.kagg886.pmf2.util.nav3.viewmodel.LocalNavController

@Composable
internal fun DemoApp(
    tracker: VmLifecycleTracker = remember { VmLifecycleTracker() },
    externalController: NavController? = null,
) {
    val graph = remember(tracker) { buildDemoNavGraph(tracker) }
    val controller = externalController ?: rememberNavController(graph, DemoNavSavedStateConfiguration)

    MaterialTheme {
        // Root composable is NavHost so overlays cover the entire window (TopAppBar + NavigationBar).
        NavHost(
            controller = controller,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainTabScaffold(
    title: String,
    activeTab: Any,
    topBarActions: @Composable RowScope.() -> Unit = {
        val controller = LocalNavController.current
        IconButton(onClick = { controller.transition { push(GlobalDialog) } }) {
            Icon(Icons.Default.Info, contentDescription = "全局弹窗")
        }
    },
    content: @Composable (PaddingValues) -> Unit,
) {
    val controller = LocalNavController.current
    val mainNode = controller.currentChain.filterIsInstance<NavigationNode>()
        .firstOrNull { it.route == MainGraph }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                actions = topBarActions,
            )
        },
        bottomBar = {
            NavigationBar {
                val tabs = listOf(
                    Triple(HomeTab, "首页", Icons.Default.Home),
                    Triple(BranchTab, "分支", Icons.Default.Search),
                    Triple(OverlayTab, "叠层", Icons.Default.Settings),
                )
                tabs.forEach { (route, label, icon) ->
                    val selected = activeTab == route
                    val depth = mainNode?.children
                        ?.filterIsInstance<NavigationNode>()
                        ?.lastOrNull { it.route == route }
                        ?.children?.size ?: 0
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            controller.transition {
                                if (selected) {
                                    when (route) {
                                        HomeTab -> popUpTo<HomePage>(inclusive = false)
                                        BranchTab -> popUpTo<BranchPage>(inclusive = false)
                                        OverlayTab -> popUpTo<OverlayDemoPage>(inclusive = false)
                                    }
                                } else {
                                    navigateToOrPopUpTo(route)
                                }
                            }
                        },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (depth > 1) {
                                        Badge { Text("$depth") }
                                    }
                                },
                            ) {
                                Icon(icon, contentDescription = label)
                            }
                        },
                        label = { Text(label) },
                        modifier = Modifier.testTag("tab_${route::class.simpleName}"),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            content(PaddingValues())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubPageScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("subpage_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            content()
        }
    }
}
