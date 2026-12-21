package top.kagg886.pmf2.util.nav3

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.kagg886.pmf2.util.nav3.components.DialogPageScaffold
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPopupDirection
import top.kagg886.pmf2.util.nav3.components.SheetPosition
import top.kagg886.pmf2.util.nav3.controller.createNavController
import top.kagg886.pmf2.util.nav3.graph.navGraph
import top.kagg886.pmf2.util.nav3.ui.NavHost
import top.kagg886.pmf2.util.nav3.util.bottomSheet
import top.kagg886.pmf2.util.nav3.util.dialog
import top.kagg886.pmf2.util.nav3.util.drawer

@OptIn(ExperimentalTestApi::class)
class OverlayComponentsComposeTest {
    private data object RootGraph
    private data object HomeTab
    private data object HomePage
    private data object SecondTab
    private data object SecondPage
    private data object TestDialogRoute
    private data object LockedDialogRoute
    private data object TestSheetRoute
    private data object FullSheetRoute
    private data object TestDrawerRoute
    private data object RightDrawerRoute
    private data object PlainExitOverlayRoute

    @Test
    fun dialogOpensDismissesViaButtonAndSuspendsRemovalForExitAnimation() = runComposeUiTest {
        var composed = false
        var disposed = false

        val graph = navGraph(startDestination = HomePage) {
            destination<HomePage> {
                dialog<TestDialogRoute> {
                    DisposableEffect(Unit) {
                        composed = true
                        onDispose { disposed = true }
                    }
                    DialogPageScaffold(
                        title = { Text("Dialog Title") },
                        text = { Text("Dialog Body") },
                        confirmButton = {
                            Button(
                                modifier = Modifier.testTag("dialog-confirm"),
                                onClick = { dismiss() },
                            ) {
                                Text("OK")
                            }
                        },
                    )
                }
                content {
                    Box(Modifier.fillMaxSize().testTag("home"))
                }
            }
        }
        val controller = createNavController(graph)

        setContent {
            MaterialTheme {
                NavHost(controller = controller, modifier = Modifier.fillMaxSize())
            }
        }
        waitForIdle()

        runOnIdle { controller.transition { push(TestDialogRoute) } }
        waitForIdle()
        assertTrue(composed)
        assertFalse(disposed)
        onNodeWithTag("dialog-confirm").assertIsDisplayed()

        // Pause clock to verify onRemove keeps the overlay composed during exit animation
        mainClock.autoAdvance = false
        onNodeWithTag("dialog-confirm").performClick()
        mainClock.advanceTimeBy(100L)
        assertTrue(controller.activeOverlays.isEmpty())
        assertFalse(disposed)

        // Advance past the 320ms exit animation
        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(disposed)
    }

    @Test
    fun dialogSurvivesTemporaryHideAndRestoresOnReturn() = runComposeUiTest {
        var disposeCount = 0
        var lastVisible = false

        val graph = navGraph(startDestination = RootGraph) {
            navigation<RootGraph>(startDestination = HomeTab) {
                navigation<HomeTab>(startDestination = HomePage) {
                    destination<HomePage> {
                        dialog<TestDialogRoute> {
                            lastVisible = visible
                            DisposableEffect(Unit) {
                                onDispose { disposeCount++ }
                            }
                            DialogPageScaffold(
                                confirmButton = {
                                    Button(
                                        modifier = Modifier.testTag("dialog-ok"),
                                        onClick = { dismiss() },
                                    ) {
                                        Text("OK")
                                    }
                                },
                            )
                        }
                        content {
                            Box(Modifier.fillMaxSize().testTag("home"))
                        }
                    }
                }
                navigation<SecondTab>(startDestination = SecondPage) {
                    destination<SecondPage> {
                        content {
                            Box(Modifier.fillMaxSize().testTag("second"))
                        }
                    }
                }
            }
        }
        val controller = createNavController(graph)

        setContent {
            MaterialTheme {
                NavHost(controller = controller, modifier = Modifier.fillMaxSize())
            }
        }
        waitForIdle()

        runOnIdle { controller.transition { push(TestDialogRoute) } }
        waitForIdle()
        assertTrue(lastVisible)
        onNodeWithTag("dialog-ok").assertIsDisplayed()

        // Switch tab mid-flight (temporary hide), then return before exit finishes
        mainClock.autoAdvance = false
        runOnIdle { controller.transition { push(SecondTab) } }
        mainClock.advanceTimeBy(120L)
        assertFalse(lastVisible)
        assertEquals(0, disposeCount)

        // Return to HomeTab: dialog should cancel exit and restore cleanly
        runOnIdle { controller.transition { pop(includeAllOverlay = true) } }
        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(lastVisible)
        assertEquals(0, disposeCount)
        onNodeWithTag("dialog-ok").assertIsDisplayed()
    }

    @Test
    fun bottomSheetStepCloseDoesNotDismissFromExpandedBeforePartial() = runComposeUiTest {
        var disposed = false

        val graph = navGraph(startDestination = HomePage) {
            destination<HomePage> {
                bottomSheet<FullSheetRoute>(
                    initialPopupType = SheetPosition.Expanded,
                ) {
                    DisposableEffect(Unit) {
                        onDispose { disposed = true }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .matchContent()
                            .testTag("sheet-content"),
                    ) {
                        Button(
                            modifier = Modifier.testTag("sheet-step-close"),
                            onClick = { close() },
                        ) {
                            Text("Step Close")
                        }
                        Button(
                            modifier = Modifier.testTag("sheet-dismiss"),
                            onClick = { dismiss() },
                        ) {
                            Text("Dismiss")
                        }
                    }
                }
                content {
                    Box(Modifier.fillMaxSize().testTag("home"))
                }
            }
        }
        val controller = createNavController(graph)

        setContent {
            MaterialTheme {
                NavHost(controller = controller, modifier = Modifier.fillMaxSize())
            }
        }
        waitForIdle()

        runOnIdle { controller.transition { push(FullSheetRoute) } }
        waitForIdle()
        onNodeWithTag("sheet-content").assertIsDisplayed()

        // First step close: Expanded -> PartiallyExpanded, overlay must remain active
        onNodeWithTag("sheet-step-close").performClick()
        waitForIdle()
        assertEquals(1, controller.activeOverlays.size)
        assertFalse(disposed)

        // Second step close: PartiallyExpanded -> Hidden, overlay dismisses via onRemove
        mainClock.autoAdvance = false
        onNodeWithTag("sheet-step-close").performClick()
        mainClock.advanceTimeBy(100L)
        assertTrue(controller.activeOverlays.isEmpty())
        assertFalse(disposed)

        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(disposed)
    }

    @Test
    fun bottomSheetDirectDismissClosesImmediatelyViaOnRemove() = runComposeUiTest {
        var disposed = false

        val graph = navGraph(startDestination = HomePage) {
            destination<HomePage> {
                bottomSheet<TestSheetRoute>(
                    maxExpandedHeight = 320.dp,
                    initialPopupType = SheetPosition.Expanded,
                ) {
                    DisposableEffect(Unit) {
                        onDispose { disposed = true }
                    }
                    Box(Modifier.fillMaxWidth().height(200.dp)) {
                        Button(
                            modifier = Modifier.testTag("sheet-direct-dismiss"),
                            onClick = { dismiss() },
                        ) {
                            Text("Close")
                        }
                    }
                }
                content {
                    Box(Modifier.fillMaxSize().testTag("home"))
                }
            }
        }
        val controller = createNavController(graph)

        setContent {
            MaterialTheme {
                NavHost(controller = controller, modifier = Modifier.fillMaxSize())
            }
        }
        waitForIdle()

        runOnIdle { controller.transition { push(TestSheetRoute) } }
        waitForIdle()
        onNodeWithTag("sheet-direct-dismiss").assertIsDisplayed()

        onNodeWithTag("sheet-direct-dismiss").performClick()
        waitForIdle()
        assertTrue(controller.activeOverlays.isEmpty())
        assertTrue(disposed)
    }

    @Test
    fun drawerLeftAndRightOpenAndCloseViaOnRemove() = runComposeUiTest {
        var leftDisposed = false
        var rightDisposed = false

        val graph = navGraph(startDestination = HomePage) {
            destination<HomePage> {
                drawer<TestDrawerRoute>(direction = DrawerSheetPopupDirection.LEFT) {
                    DisposableEffect(Unit) {
                        onDispose { leftDisposed = true }
                    }
                    Button(
                        modifier = Modifier.testTag("drawer-left-close"),
                        onClick = { close() },
                    ) {
                        Text("Close Left")
                    }
                }
                drawer<RightDrawerRoute>(direction = DrawerSheetPopupDirection.RIGHT) {
                    DisposableEffect(Unit) {
                        onDispose { rightDisposed = true }
                    }
                    Button(
                        modifier = Modifier.testTag("drawer-right-close"),
                        onClick = { close() },
                    ) {
                        Text("Close Right")
                    }
                }
                content {
                    Box(Modifier.fillMaxSize().testTag("home"))
                }
            }
        }
        val controller = createNavController(graph)

        setContent {
            MaterialTheme {
                NavHost(controller = controller, modifier = Modifier.fillMaxSize())
            }
        }
        waitForIdle()

        // Left drawer: verify onRemove keeps composed during exit animation
        runOnIdle { controller.transition { push(TestDrawerRoute) } }
        waitForIdle()
        onNodeWithTag("drawer-left-close").assertIsDisplayed()

        mainClock.autoAdvance = false
        onNodeWithTag("drawer-left-close").performClick()
        mainClock.advanceTimeBy(100L)
        assertTrue(controller.activeOverlays.isEmpty())
        assertFalse(leftDisposed)

        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(leftDisposed)

        // Right drawer: verify external close triggers smooth onRemove exit
        runOnIdle { controller.transition { push(RightDrawerRoute) } }
        waitForIdle()
        onNodeWithTag("drawer-right-close").assertIsDisplayed()

        runOnIdle { controller.transition { closeOverlay(RightDrawerRoute) } }
        waitForIdle()
        assertTrue(controller.activeOverlays.isEmpty())
        assertTrue(rightDisposed)
    }

    @Test
    fun plainOverlayWithoutOnRemoveStillRespectsSpecExitTransition() = runComposeUiTest {
        var disposed = false

        val graph = navGraph(startDestination = HomePage) {
            destination<HomePage> {
                overlay<PlainExitOverlayRoute>(
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(200)),
                ) {
                    DisposableEffect(Unit) {
                        onDispose { disposed = true }
                    }
                    Box(Modifier.fillMaxSize().testTag("plain-overlay"))
                }
                content {
                    Box(Modifier.fillMaxSize().testTag("home"))
                }
            }
        }
        val controller = createNavController(graph)

        setContent {
            MaterialTheme {
                NavHost(controller = controller, modifier = Modifier.fillMaxSize())
            }
        }
        waitForIdle()

        runOnIdle { controller.transition { push(PlainExitOverlayRoute) } }
        waitForIdle()
        onNodeWithTag("plain-overlay").assertIsDisplayed()

        mainClock.autoAdvance = false
        runOnIdle { controller.transition { closeOverlay(PlainExitOverlayRoute) } }
        mainClock.advanceTimeBy(80L)
        assertFalse(disposed)

        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(disposed)
    }

    @Test
    fun dialogRespectsDismissOnClickOutsideFalse() = runComposeUiTest {
        val graph = navGraph(startDestination = HomePage) {
            destination<HomePage> {
                dialog<LockedDialogRoute>(dismissOnClickOutside = false) {
                    DialogPageScaffold(
                        confirmButton = {
                            Button(
                                modifier = Modifier.testTag("locked-ok"),
                                onClick = { dismiss() },
                            ) {
                                Text("OK")
                            }
                        },
                    )
                }
                content {
                    Box(Modifier.fillMaxSize().testTag("home"))
                }
            }
        }
        val controller = createNavController(graph)

        setContent {
            MaterialTheme {
                NavHost(controller = controller, modifier = Modifier.fillMaxSize())
            }
        }
        waitForIdle()

        runOnIdle { controller.transition { push(LockedDialogRoute) } }
        waitForIdle()
        assertEquals(1, controller.activeOverlays.size)
        onNodeWithTag("locked-ok").assertIsDisplayed()

        onNodeWithTag("locked-ok").performClick()
        waitForIdle()
        assertTrue(controller.activeOverlays.isEmpty())
    }
}
