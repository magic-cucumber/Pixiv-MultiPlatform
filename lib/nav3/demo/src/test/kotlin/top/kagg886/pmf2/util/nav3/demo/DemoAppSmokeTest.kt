package top.kagg886.pmf2.util.nav3.demo

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.kagg886.pmf2.util.nav3.controller.createNavController
import top.kagg886.pmf2.util.nav3.tree.NavigationNode
import top.kagg886.pmf2.util.nav3.util.closeOverlay

@OptIn(ExperimentalTestApi::class)
class DemoAppSmokeTest {
    @Test
    fun demoAppRootNavHostAndAllCoreFeaturesWork() = runComposeUiTest {
        val tracker = VmLifecycleTracker()
        val graph = buildDemoNavGraph(tracker)
        val controller = createNavController(graph)

        setContent {
            DemoApp(tracker = tracker, externalController = controller)
        }
        waitForIdle()

        // 1. HomePage renders inside root NavHost
        onNodeWithTag("home_page").assertIsDisplayed()
        assertEquals(HomePage, controller.currentDestination.route)

        // 2. HomePageDialog shares HomePageViewModel (single instance)
        assertEquals(1, tracker.activeRecords.count { it.name == "HomePageViewModel" })
        onNodeWithTag("home_page").performScrollToNode(hasTestTag("open_home_dialog"))
        onNodeWithTag("open_home_dialog").performClick()
        waitForIdle()
        onNodeWithTag("home_page_dialog").assertIsDisplayed()
        assertEquals(1, tracker.activeRecords.count { it.name == "HomePageViewModel" })

        runOnIdle { controller.transition { pop(includeAllOverlay = false) } }
        waitUntil(timeoutMillis = 3_000) {
            onAllNodes(hasTestTag("home_page_dialog")).fetchSemanticsNodes().isEmpty()
        }
        waitForIdle()

        // 3. Navigate to DetailPage, open DetailLargeDialog -> shares parent VM + creates/clears private VM
        onNodeWithTag("home_page").performScrollToNode(hasTestTag("go_detail_page"))
        onNodeWithTag("go_detail_page").performClick()
        waitForIdle()
        onNodeWithTag("detail_page").assertIsDisplayed()
        assertEquals(DetailPage(1, "示例条目"), controller.currentDestination.route)

        onNodeWithTag("detail_page").performScrollToNode(hasTestTag("open_detail_large_dialog"))
        onNodeWithTag("open_detail_large_dialog").performClick()
        waitForIdle()
        onNodeWithTag("detail_large_dialog").assertIsDisplayed()
        assertEquals(1, tracker.activeRecords.count { it.name == "DetailPageViewModel" })
        assertEquals(1, tracker.activeRecords.count { it.name == "OverlayPrivateViewModel" })

        onNodeWithTag("close_detail_large_dialog").performClick()
        waitUntil(timeoutMillis = 3_000) {
            onAllNodes(hasTestTag("detail_large_dialog")).fetchSemanticsNodes().isEmpty()
        }
        waitForIdle()
        assertTrue(tracker.clearedRecords.any { it.name == "OverlayPrivateViewModel" })
        assertFalse(tracker.clearedRecords.any { it.name == "DetailPageViewModel" })

        // 4. SharedSheetOverlay mounts on non-leaf MainGraph and survives pop(includeAllOverlay = true) back to HomePage
        onNodeWithTag("detail_page").performScrollToNode(hasTestTag("open_shared_sheet_main"))
        onNodeWithTag("open_shared_sheet_main").performClick()
        waitForIdle()
        onNodeWithTag("shared_sheet_overlay").assertIsDisplayed()
        val mainNode = controller.currentChain.filterIsInstance<NavigationNode>()
            .first { it.route == MainGraph }
        val sheetOverlay = controller.activeOverlays.single { it.route == SharedSheetOverlay }
        assertEquals(mainNode.id, sheetOverlay.ownerNodeId)

        // Also open leaf overlay DetailLargeDialog, then pop(true): DetailLargeDialog clears while SharedSheetOverlay stays visible on HomePage
        runOnIdle {
            controller.transition { push(DetailLargeDialog) }
        }
        waitForIdle()
        runOnIdle {
            controller.transition { pop(includeAllOverlay = true) }
        }
        waitUntil(timeoutMillis = 3_000) {
            onAllNodes(hasTestTag("detail_large_dialog")).fetchSemanticsNodes().isEmpty()
        }
        waitForIdle()
        assertEquals(HomePage, controller.currentDestination.route)
        onNodeWithTag("shared_sheet_overlay").assertIsDisplayed()

        runOnIdle { controller.transition { closeOverlay(SharedSheetOverlay) } }
        waitUntil(timeoutMillis = 3_000) {
            onAllNodes(hasTestTag("shared_sheet_overlay")).fetchSemanticsNodes().isEmpty()
        }
        waitForIdle()

        // 5. Switch to BranchTab and run atomic transition back to DetailPage(99) + DetailLargeDialog
        onNodeWithTag("tab_BranchTab").performClick()
        waitForIdle()
        onNodeWithTag("branch_page").assertIsDisplayed()

        onNodeWithTag("branch_page").performScrollToNode(hasTestTag("atomic_tx_button"))
        onNodeWithTag("atomic_tx_button").performClick()
        waitForIdle()
        assertEquals(DetailPage(99, "事务直达"), controller.currentDestination.route)
        assertTrue(controller.activeOverlays.any { it.route == DetailLargeDialog })

        // 6. Clean up detail + overlay, switch to OverlayTab and verify pop(false) skips PinnedOverlayCard
        runOnIdle {
            controller.transition { pop(includeAllOverlay = true) }
        }
        waitUntil(timeoutMillis = 3_000) {
            onAllNodes(hasTestTag("detail_large_dialog")).fetchSemanticsNodes().isEmpty()
        }
        waitForIdle()

        onNodeWithTag("tab_OverlayTab").performClick()
        waitForIdle()
        onNodeWithTag("overlay_demo_page").assertIsDisplayed()

        onNodeWithTag("overlay_demo_page").performScrollToNode(hasTestTag("open_stacked_overlays"))
        onNodeWithTag("open_stacked_overlays").performClick()
        waitForIdle()
        assertEquals(
            listOf(LargeOverlayDialog, SmallOverlayDialog, PinnedOverlayCard),
            controller.activeOverlays.map { it.route },
        )

        runOnIdle { controller.transition { pop(includeAllOverlay = false) } }
        waitForIdle()
        assertEquals(
            listOf(LargeOverlayDialog, PinnedOverlayCard),
            controller.activeOverlays.map { it.route },
        )

        runOnIdle { controller.transition { closeOverlay<PinnedOverlayCard>() } }
        waitForIdle()
        assertEquals(
            listOf(LargeOverlayDialog),
            controller.activeOverlays.map { it.route },
        )
    }

    @Test
    fun builtInDialogBottomSheetAndDrawersWork() = runComposeUiTest {
        val tracker = VmLifecycleTracker()
        val graph = buildDemoNavGraph(tracker)
        val controller = createNavController(graph)

        setContent {
            DemoApp(tracker = tracker, externalController = controller)
        }
        waitForIdle()

        onNodeWithTag("tab_OverlayTab").performClick()
        waitForIdle()
        onNodeWithTag("overlay_demo_page").assertIsDisplayed()

        // 1. Dialog
        onNodeWithTag("overlay_demo_page").performScrollToNode(hasTestTag("open_component_dialog"))
        onNodeWithTag("open_component_dialog").performClick()
        waitForIdle()
        onNodeWithTag("component_dialog").assertIsDisplayed()
        assertEquals(listOf<Any>(ComponentDialog), controller.activeOverlays.map { it.route })

        onNodeWithTag("confirm_component_dialog").performClick()
        waitUntil(timeoutMillis = 3_000) {
            onAllNodes(hasTestTag("component_dialog")).fetchSemanticsNodes().isEmpty()
        }
        waitForIdle()
        assertTrue(controller.activeOverlays.isEmpty())

        // 2. BottomSheet
        onNodeWithTag("overlay_demo_page").performScrollToNode(hasTestTag("open_component_bottom_sheet"))
        onNodeWithTag("open_component_bottom_sheet").performClick()
        waitForIdle()
        onNodeWithTag("component_bottom_sheet").assertIsDisplayed()
        assertEquals(listOf<Any>(ComponentBottomSheet), controller.activeOverlays.map { it.route })

        onNodeWithTag("dismiss_bottom_sheet").performClick()
        waitUntil(timeoutMillis = 3_000) {
            onAllNodes(hasTestTag("component_bottom_sheet")).fetchSemanticsNodes().isEmpty()
        }
        waitForIdle()
        assertTrue(controller.activeOverlays.isEmpty())

        // 3. Left Drawer
        onNodeWithTag("overlay_demo_page").performScrollToNode(hasTestTag("open_left_drawer"))
        onNodeWithTag("open_left_drawer").performClick()
        waitForIdle()
        onNodeWithTag("component_left_drawer").assertIsDisplayed()
        assertEquals(listOf<Any>(LeftDrawer), controller.activeOverlays.map { it.route })

        onNodeWithTag("close_left_drawer").performClick()
        waitUntil(timeoutMillis = 3_000) {
            onAllNodes(hasTestTag("component_left_drawer")).fetchSemanticsNodes().isEmpty()
        }
        waitForIdle()
        assertTrue(controller.activeOverlays.isEmpty())

        // 4. Right Drawer
        onNodeWithTag("overlay_demo_page").performScrollToNode(hasTestTag("open_right_drawer"))
        onNodeWithTag("open_right_drawer").performClick()
        waitForIdle()
        onNodeWithTag("component_right_drawer").assertIsDisplayed()
        assertEquals(listOf<Any>(RightDrawer), controller.activeOverlays.map { it.route })

        onNodeWithTag("close_right_drawer").performClick()
        waitUntil(timeoutMillis = 3_000) {
            onAllNodes(hasTestTag("component_right_drawer")).fetchSemanticsNodes().isEmpty()
        }
        waitForIdle()
        assertTrue(controller.activeOverlays.isEmpty())
    }

    @Test
    fun demoAppPersistsAndRestoresStateViaSavedState() = runComposeUiTest {
        var registry by mutableStateOf(SaveableStateRegistry(restoredValues = null, canBeSaved = { true }))
        var emitContent by mutableStateOf(true)

        setContent {
            CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
                if (emitContent) {
                    DemoApp()
                }
            }
        }
        waitForIdle()

        // Navigate from HomePage -> DetailPage -> open SharedSheetOverlay
        onNodeWithTag("home_page").assertIsDisplayed()
        onNodeWithTag("home_page").performScrollToNode(hasTestTag("go_detail_page"))
        onNodeWithTag("go_detail_page").performClick()
        waitForIdle()
        onNodeWithTag("detail_page").assertIsDisplayed()

        onNodeWithTag("detail_page").performScrollToNode(hasTestTag("open_shared_sheet_main"))
        onNodeWithTag("open_shared_sheet_main").performClick()
        waitForIdle()
        onNodeWithTag("shared_sheet_overlay").assertIsDisplayed()

        // Save all SaveableStateRegistry state and recreate DemoApp from scratch
        val saved = runOnIdle { registry.performSave() }
        runOnIdle { emitContent = false }
        waitForIdle()
        runOnIdle {
            registry = SaveableStateRegistry(restoredValues = saved, canBeSaved = { true })
            emitContent = true
        }
        waitForIdle()

        // DetailPage and SharedSheetOverlay are restored seamlessly
        onNodeWithTag("detail_page").assertIsDisplayed()
        onNodeWithTag("shared_sheet_overlay").assertIsDisplayed()
    }
}
