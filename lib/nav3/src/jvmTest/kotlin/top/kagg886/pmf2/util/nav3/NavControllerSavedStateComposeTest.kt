package top.kagg886.pmf2.util.nav3

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.lifecycle.ViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.util.nav3.controller.NavController
import top.kagg886.pmf2.util.nav3.controller.navSavedStateConfiguration
import top.kagg886.pmf2.util.nav3.controller.rememberNavController
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.navGraph
import top.kagg886.pmf2.util.nav3.ui.NavHost
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@OptIn(ExperimentalTestApi::class)
class NavControllerSavedStateComposeTest {
    @Serializable private data object MainGraph
    @Serializable private data object HomeFeed
    @Serializable private data class Detail(val itemId: Int, val title: String)
    @Serializable private data object NavOverlay
    @Serializable private data class DestOverlay(val message: String)

    private class ScreenViewModel(val origin: String) : ViewModel()

    private val config = navSavedStateConfiguration {
        subclass(MainGraph::class)
        subclass(HomeFeed::class)
        subclass(Detail::class)
        subclass(NavOverlay::class)
        subclass(DestOverlay::class)
    }

    private fun buildTestGraph(
        onDetailVm: (ScreenViewModel) -> Unit = {},
        onOverlayVm: (ScreenViewModel) -> Unit = {},
    ): NavGraph = navGraph(startDestination = MainGraph) {
        navigation<MainGraph>(startDestination = HomeFeed) {
            overlay<NavOverlay> {
                Column(modifier = Modifier.testTag("nav_overlay")) {
                    Text("NavOverlay")
                    Button(
                        onClick = { dismiss() },
                        modifier = Modifier.testTag("dismiss_nav_overlay"),
                    ) {
                        Text("Close NavOverlay")
                    }
                }
            }

            destination<HomeFeed> {
                content {
                    Column(modifier = Modifier.fillMaxSize().testTag("home_feed")) {
                        Text("Home")
                    }
                }
            }

            destination<Detail> {
                overlay<DestOverlay> { route ->
                    val sharedVm = viewModel<ScreenViewModel>(scope = Detail::class) {
                        ScreenViewModel("overlay")
                    }
                    onOverlayVm(sharedVm)
                    Column(modifier = Modifier.testTag("dest_overlay")) {
                        Text(route.message, modifier = Modifier.testTag("dest_overlay_msg"))
                        Button(
                            onClick = { dismiss() },
                            modifier = Modifier.testTag("dismiss_dest_overlay"),
                        ) {
                            Text("Close DestOverlay")
                        }
                    }
                }

                content { route ->
                    val vm = viewModel<ScreenViewModel> { ScreenViewModel("detail-${route.itemId}") }
                    onDetailVm(vm)
                    var localCount by rememberSaveable { mutableIntStateOf(0) }
                    Column(modifier = Modifier.fillMaxSize().testTag("detail_screen")) {
                        Text(route.title, modifier = Modifier.testTag("detail_title"))
                        Text("count=$localCount", modifier = Modifier.testTag("detail_count"))
                        Button(
                            onClick = { localCount++ },
                            modifier = Modifier.testTag("increment_count"),
                        ) {
                            Text("+1")
                        }
                    }
                }
            }
        }
    }

    @Test
    fun rememberNavControllerRestoresTreeOverlaysAndSaveableEntryState() = runComposeUiTest {
        var registry by mutableStateOf(SaveableStateRegistry(restoredValues = null, canBeSaved = { true }))
        var emitContent by mutableStateOf(true)
        var activeController: NavController? = null
        var detailVmAfter: ScreenViewModel? = null
        var overlayVmAfter: ScreenViewModel? = null
        var phase = 0

        setContent {
            CompositionLocalProvider(
                LocalSaveableStateRegistry provides registry,
            ) {
                if (emitContent) {
                    val graph = remember {
                        buildTestGraph(
                            onDetailVm = { vm ->
                                if (phase > 0) detailVmAfter = vm
                            },
                            onOverlayVm = { vm ->
                                if (phase > 0) overlayVmAfter = vm
                            },
                        )
                    }
                    val controller = rememberNavController(graph, config)
                    activeController = controller
                    NavHost(controller = controller, modifier = Modifier.fillMaxSize())
                }
            }
        }
        waitForIdle()
        onNodeWithTag("home_feed").assertIsDisplayed()

        // Navigate to Detail, mutate rememberSaveable screen state, and push two-level overlays
        runOnIdle {
            activeController!!.transition {
                push(Detail(itemId = 42, title = "Saved Detail"))
            }
        }
        waitForIdle()
        onNodeWithTag("detail_screen").assertIsDisplayed()
        onNodeWithTag("increment_count").performClick()
        onNodeWithTag("increment_count").performClick()
        waitForIdle()
        onNodeWithTag("detail_count").assertTextEquals("count=2")

        runOnIdle {
            activeController!!.transition {
                push(NavOverlay)
                push(DestOverlay("hello-restored"))
            }
        }
        waitForIdle()
        onNodeWithTag("nav_overlay").assertIsDisplayed()
        onNodeWithTag("dest_overlay").assertIsDisplayed()
        onNodeWithTag("dest_overlay_msg").assertTextEquals("hello-restored")

        val treeBeforeSave = activeController!!.tree
        val aliveIdsBefore = treeBeforeSave.aliveIds()
        val saved = runOnIdle { registry.performSave() }

        // Emulate configuration change restoration (dispose subtree, swap registry, re-emit with surviving VM store)
        phase = 1
        runOnIdle { emitContent = false }
        waitForIdle()
        runOnIdle {
            registry = SaveableStateRegistry(restoredValues = saved, canBeSaved = { true })
            emitContent = true
        }
        waitForIdle()

        val restoredController = requireNotNull(activeController)
        assertEquals(treeBeforeSave, restoredController.tree)
        onNodeWithTag("detail_screen").assertIsDisplayed()
        onNodeWithTag("detail_title").assertTextEquals("Saved Detail")
        // Per-screen rememberSaveable state survives because DestinationNode.id (contentKey) was preserved
        onNodeWithTag("detail_count").assertTextEquals("count=2")
        onNodeWithTag("nav_overlay").assertIsDisplayed()
        onNodeWithTag("dest_overlay").assertIsDisplayed()
        onNodeWithTag("dest_overlay_msg").assertTextEquals("hello-restored")

        // Restored Detail and DestOverlay share the same scoped ViewModel instance cleanly
        assertNotNull(detailVmAfter)
        assertSame(detailVmAfter, overlayVmAfter)

        // Dismiss restored overlay via OverlayScope.dismiss() and push a new route without ID conflicts
        onNodeWithTag("dismiss_dest_overlay").performClick()
        waitForIdle()
        assertEquals(listOf<Any>(NavOverlay), restoredController.activeOverlays.map { it.route })

        runOnIdle {
            restoredController.transition {
                push(Detail(itemId = 43, title = "Next Detail"))
            }
        }
        waitForIdle()
        onNodeWithTag("detail_title").assertTextEquals("Next Detail")
        assertFalse(restoredController.currentDestination.id in aliveIdsBefore)
    }

    @Test
    fun rememberNavControllerDoesNotResetWhenConfigurationInstanceChangesOnRecomposition() = runComposeUiTest {
        var recomposeTrigger by mutableIntStateOf(0)
        var capturedController: NavController? = null

        setContent {
            val tick = recomposeTrigger
            val graph = remember { buildTestGraph() }
            // Intentionally construct a fresh SavedStateConfiguration instance on every recomposition
            val inlineConfig = navSavedStateConfiguration {
                subclass(MainGraph::class)
                subclass(HomeFeed::class)
                subclass(Detail::class)
                subclass(NavOverlay::class)
                subclass(DestOverlay::class)
            }
            val controller = rememberNavController(graph, inlineConfig)
            capturedController = controller
            NavHost(controller = controller, modifier = Modifier.fillMaxSize())
            Text("tick=$tick")
        }
        waitForIdle()

        runOnIdle {
            capturedController!!.transition { push(Detail(7, "Keep Me")) }
        }
        waitForIdle()
        val controllerBefore = capturedController!!
        assertEquals(Detail(7, "Keep Me"), controllerBefore.currentDestination.route)

        runOnIdle { recomposeTrigger++ }
        waitForIdle()

        assertSame(controllerBefore, capturedController)
        assertEquals(Detail(7, "Keep Me"), requireNotNull(capturedController).currentDestination.route)
    }
}
