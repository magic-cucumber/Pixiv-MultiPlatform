package top.kagg886.pmf2.util.nav3

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.lifecycle.ViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import top.kagg886.pmf2.util.nav3.controller.createNavController
import top.kagg886.pmf2.util.nav3.graph.navGraph
import top.kagg886.pmf2.util.nav3.ui.NavHost
import top.kagg886.pmf2.util.nav3.viewmodel.viewModel

@OptIn(ExperimentalTestApi::class)
class NavHostComposeTest {
    private data object MainGraph
    private data object HomeTab
    private data object HomeFeed
    private data object Detail
    private data object SearchTab
    private data object SearchHome
    private data object ParentOverlay
    private data object SecondOverlay

    private class CounterViewModel(val label: String) : ViewModel() {
        var cleared = false
        override fun onCleared() {
            cleared = true
        }
    }

    private class SharedGraphViewModel(val dependency: String) : ViewModel() {
        var cleared = false
        override fun onCleared() {
            cleared = true
        }
    }

    private val LocalDep = compositionLocalOf { "default" }

    @Test
    fun overlayAutomaticallySharesParentDestinationViewModel() = runComposeUiTest {
        var homeVm: CounterViewModel? = null
        var overlayVm: CounterViewModel? = null
        var dismissAction: (() -> Unit)? = null

        val graph = navGraph(startDestination = HomeFeed) {
            destination<HomeFeed> {
                overlay<ParentOverlay> {
                    overlayVm = viewModel<CounterViewModel> { CounterViewModel("overlay") }
                    dismissAction = ::dismiss
                    Box(modifier = Modifier.fillMaxSize().testTag("overlay"))
                }
                content {
                    homeVm = viewModel<CounterViewModel> { CounterViewModel("home") }
                    Box(modifier = Modifier.fillMaxSize().testTag("home"))
                }
            }
        }
        val controller = createNavController(graph)

        setContent {
            NavHost(controller = controller, modifier = Modifier.fillMaxSize())
        }
        waitForIdle()
        onNodeWithTag("home").assertIsDisplayed()

        runOnIdle { controller.transition { push(ParentOverlay) } }
        waitForIdle()
        onNodeWithTag("overlay").assertIsDisplayed()

        assertSame(homeVm, overlayVm)
        assertEquals("home", overlayVm?.label)

        runOnIdle { dismissAction?.invoke() }
        waitForIdle()
        assertTrue(controller.activeOverlays.isEmpty())
        assertFalse(homeVm!!.cleared)
    }

    @Test
    fun navigationViewModelSharedAcrossNestedStacksAndPreservedUntilPopped() = runComposeUiTest {
        var homeSharedVm: SharedGraphViewModel? = null
        var searchSharedVm: SharedGraphViewModel? = null
        var detailVm: CounterViewModel? = null
        var searchDestVm: CounterViewModel? = null

        val graph = navGraph(startDestination = MainGraph) {
            navigation<MainGraph>(startDestination = HomeTab) {
                registerViewModel<SharedGraphViewModel>()

                navigation<HomeTab>(startDestination = HomeFeed) {
                    destination<HomeFeed> {
                        content {
                            val dep = LocalDep.current
                            homeSharedVm = viewModel<SharedGraphViewModel> { SharedGraphViewModel(dep) }
                            Box(modifier = Modifier.fillMaxSize().testTag("homeFeed"))
                        }
                    }
                    destination<Detail> {
                        content {
                            detailVm = viewModel<CounterViewModel> { CounterViewModel("detail") }
                            Box(modifier = Modifier.fillMaxSize().testTag("detail"))
                        }
                    }
                }

                navigation<SearchTab>(startDestination = SearchHome) {
                    destination<SearchHome> {
                        content {
                            searchSharedVm = viewModel<SharedGraphViewModel>()
                            searchDestVm = viewModel<CounterViewModel> { CounterViewModel("search") }
                            Box(modifier = Modifier.fillMaxSize().testTag("searchHome"))
                        }
                    }
                }
            }
        }
        val controller = createNavController(graph)

        setContent {
            CompositionLocalProvider(LocalDep provides "injected-db") {
                NavHost(controller = controller, modifier = Modifier.fillMaxSize())
            }
        }
        waitForIdle()

        runOnIdle { controller.transition { push(Detail) } }
        waitForIdle()
        onNodeWithTag("detail").assertIsDisplayed()

        // Pushing SearchTab preserves HomeTab's Detail VM on stack while sharing MainGraph's VM
        runOnIdle { controller.transition { push(SearchTab) } }
        waitForIdle()
        onNodeWithTag("searchHome").assertIsDisplayed()

        assertSame(homeSharedVm, searchSharedVm)
        assertEquals("injected-db", searchSharedVm?.dependency)
        assertFalse(detailVm!!.cleared)

        // Popping SearchTab clears SearchHome's VM and returns to Detail with its VM intact
        runOnIdle { controller.transition { pop(includeAllOverlay = true) } }
        waitForIdle()
        onNodeWithTag("detail").assertIsDisplayed()
        assertTrue(searchDestVm!!.cleared)
        assertFalse(detailVm.cleared)
        assertFalse(homeSharedVm!!.cleared)
    }

    @Test
    fun overlaysRenderInAscendingTimestampOrder() = runComposeUiTest {
        val drawOrder = mutableListOf<String>()
        var now = 1L

        val graph = navGraph(startDestination = MainGraph) {
            navigation<MainGraph>(startDestination = HomeFeed) {
                overlay<ParentOverlay> {
                    drawOrder.add("nav-overlay")
                    Box(modifier = Modifier.fillMaxSize().testTag("nav-overlay"))
                }
                destination<HomeFeed> {
                    overlay<SecondOverlay> {
                        drawOrder.add("dest-overlay")
                        Box(modifier = Modifier.fillMaxSize().testTag("dest-overlay"))
                    }
                    content {
                        Box(modifier = Modifier.fillMaxSize().testTag("home"))
                    }
                }
            }
        }
        val controller = createNavController(graph, clock = { now++ })

        setContent {
            NavHost(controller = controller, modifier = Modifier.fillMaxSize())
        }
        waitForIdle()

        runOnIdle {
            controller.transition {
                push(ParentOverlay) // older timestamp
                push(SecondOverlay) // newer timestamp
            }
        }
        waitForIdle()

        val lastTwo = drawOrder.takeLast(2)
        assertEquals(listOf("nav-overlay", "dest-overlay"), lastTwo)
    }
}
