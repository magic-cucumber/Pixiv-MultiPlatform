package top.kagg886.pmf2.util.nav3

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import top.kagg886.pmf2.util.nav3.controller.PopResult
import top.kagg886.pmf2.util.nav3.controller.createNavController
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.navGraph
import top.kagg886.pmf2.util.nav3.tree.DestinationNode

class NavControllerTreeTest {
    private data object MainGraph
    private data object HomeTab
    private data object HomeFeed
    private data class Detail(val id: String)
    private data object SearchTab
    private data object SearchHome
    private data object GlobalOverlay
    private data object NavOverlay
    private data object SearchNavOverlay
    private data object DestOverlay
    private data object FloatingOverlay

    private fun sampleGraph(): NavGraph = navGraph(startDestination = MainGraph) {
        overlay<GlobalOverlay> {}

        navigation<MainGraph>(startDestination = HomeTab) {
            overlay<NavOverlay> {}

            navigation<HomeTab>(startDestination = HomeFeed) {
                destination<HomeFeed> {
                    overlay<DestOverlay> {}
                    overlay<FloatingOverlay>(dismissOnBack = false) {}
                    content {}
                }
                destination<Detail> {
                    overlay<DestOverlay> {}
                    overlay<FloatingOverlay>(dismissOnBack = false) {}
                    content {}
                }
            }

            navigation<SearchTab>(startDestination = SearchHome) {
                overlay<SearchNavOverlay> {}
                destination<SearchHome> {
                    overlay<DestOverlay> {}
                    content {}
                }
            }
        }
    }

    @Test
    fun pushPopAndCurrentUpdatesLiveInsideTransition() {
        val controller = createNavController(sampleGraph())
        assertEquals(HomeFeed, controller.currentDestination.route)
        assertFalse(controller.canPop)

        val popped = controller.transition {
            assertEquals(listOf(HomeFeed), current.filterIsInstance<DestinationNode>().map { it.route })

            push(Detail("1"))
            assertEquals(listOf(HomeFeed, Detail("1")), current.filterIsInstance<DestinationNode>().map { it.route })

            push(DestOverlay)
            val detailNode = current.last() as DestinationNode
            assertEquals(listOf(DestOverlay), detailNode.overlays.map { it.route })

            val result = pop(includeAllOverlay = true)
            assertEquals(listOf(HomeFeed), current.filterIsInstance<DestinationNode>().map { it.route })
            result
        }

        val destResult = assertIs<PopResult.Destination>(popped)
        assertEquals(Detail("1"), destResult.route)
        assertEquals(listOf(DestOverlay), destResult.overlayRoutes)
        assertEquals(HomeFeed, controller.currentDestination.route)
    }

    @Test
    fun navigatingToNewPagePreservesPreviousLeafAndOverlaysUntilPop() {
        val controller = createNavController(sampleGraph())
        val removedLog = mutableListOf<Set<String>>()
        controller.addOnNodesRemovedListener { removedLog.add(it) }

        controller.transition { push(DestOverlay) }
        val homeId = controller.currentDestination.id
        val homeOverlayId = controller.activeOverlays.single().id

        controller.transition { push(Detail("7")) }
        assertEquals(Detail("7"), controller.currentDestination.route)
        assertTrue(controller.activeOverlays.isEmpty())
        assertTrue(controller.tree.aliveIds().contains(homeId))
        assertTrue(controller.tree.aliveIds().contains(homeOverlayId))
        assertTrue(removedLog.isEmpty())

        val popped = controller.transition { pop(includeAllOverlay = false) }
        assertEquals(Detail("7"), popped?.route)
        assertEquals(homeId, controller.currentDestination.id)
        assertEquals(listOf(homeOverlayId), controller.activeOverlays.map { it.id })
    }

    @Test
    fun overlayMonotonicTimestampsAndCrossChainOrdering() {
        var now = 100L
        val controller = createNavController(sampleGraph(), clock = { now })

        controller.transition {
            push(GlobalOverlay)
            push(DestOverlay)
            push(NavOverlay)
        }

        val overlays = controller.activeOverlays
        assertEquals(listOf(GlobalOverlay, DestOverlay, NavOverlay), overlays.map { it.route })
        assertTrue(overlays[0].timestamp < overlays[1].timestamp)
        assertTrue(overlays[1].timestamp < overlays[2].timestamp)
    }

    @Test
    fun popFalsePrefersHighestTimestampDismissableOverlayAndCloseOverlayIgnoresDismissOnBack() {
        var now = 10L
        val controller = createNavController(sampleGraph(), clock = { now++ })

        controller.transition {
            push(DestOverlay) // dismissOnBack = true, lower ts
            push(FloatingOverlay) // dismissOnBack = false, higher ts
        }

        val poppedOverlay = controller.transition { pop(includeAllOverlay = false) }
        val overlayResult = assertIs<PopResult.Overlay>(poppedOverlay)
        assertEquals(DestOverlay, overlayResult.overlay.route)
        assertEquals(listOf(DestOverlay), overlayResult.overlayRoutes)
        assertEquals(listOf(FloatingOverlay), controller.activeOverlays.map { it.route })
        assertFalse(controller.canPop)

        // Root page cannot be popped
        assertNull(controller.transition { pop(includeAllOverlay = false) })

        // closeOverlay can remove non-dismissable overlay
        val closed = controller.transition { closeOverlay(FloatingOverlay) }
        assertNotNull(closed)
        assertEquals(FloatingOverlay, closed.route)
        assertTrue(controller.activeOverlays.isEmpty())
    }

    @Test
    fun popTrueClearsLeafOverlaysAndRetainsNonLeafAncestorOverlays() {
        val controller = createNavController(sampleGraph())

        controller.transition {
            push(NavOverlay) // mounted on MainGraph (non-leaf)
            push(Detail("42"))
            push(DestOverlay) // mounted on Detail (leaf)
            push(FloatingOverlay) // mounted on Detail (leaf, dismissOnBack=false)
        }
        assertEquals(listOf(NavOverlay, DestOverlay, FloatingOverlay), controller.activeOverlays.map { it.route })

        // pop(true) removes Detail + all its leaf overlays, returning to HomeFeed while MainGraph's NavOverlay stays visible
        val popped = controller.transition { pop(includeAllOverlay = true) }
        val destResult = assertIs<PopResult.Destination>(popped)
        assertEquals(Detail("42"), destResult.route)
        assertEquals(listOf(DestOverlay, FloatingOverlay), destResult.overlayRoutes)
        assertEquals(HomeFeed, controller.currentDestination.route)
        assertEquals(listOf(NavOverlay), controller.activeOverlays.map { it.route })

        // On root leaf with its own overlays, pop(true) clears leaf overlays while keeping root leaf and ancestor overlays
        controller.transition { push(DestOverlay) }
        val rootClear = controller.transition { pop(includeAllOverlay = true) }
        val clearedResult = assertIs<PopResult.ClearedOverlays>(rootClear)
        assertNull(clearedResult.route)
        assertEquals(listOf(DestOverlay), clearedResult.overlayRoutes)
        assertEquals(HomeFeed, controller.currentDestination.route)
        assertEquals(listOf(NavOverlay), controller.activeOverlays.map { it.route })
    }

    @Test
    fun poppingLastLeafOfNestedNavigationPrunesContainerAndItsOverlays() {
        val controller = createNavController(sampleGraph())
        val removedLog = mutableListOf<Set<String>>()
        controller.addOnNodesRemovedListener { removedLog.add(it) }

        controller.transition {
            push(NavOverlay) // MainGraph overlay
            push(SearchTab) // pushes SearchTab -> SearchHome onto MainGraph
            push(SearchNavOverlay) // SearchTab overlay
        }
        assertEquals(SearchHome, controller.currentDestination.route)
        assertEquals(listOf(NavOverlay, SearchNavOverlay), controller.activeOverlays.map { it.route })
        val searchOverlayId = controller.activeOverlays.last().id

        val popped = controller.transition { pop(includeAllOverlay = true) }
        assertEquals(SearchHome, popped?.route)
        assertEquals(HomeFeed, controller.currentDestination.route)
        assertEquals(listOf(NavOverlay), controller.activeOverlays.map { it.route })
        assertTrue(searchOverlayId in removedLog.flatten())
    }

    @Test
    fun transitionCommitsOnceAndRollsBackOnException() {
        val controller = createNavController(sampleGraph())
        var notifications = 0
        controller.addOnNodesRemovedListener { notifications++ }

        controller.transition {
            push(Detail("a"))
            push(Detail("b"))
        }
        val snapshotBefore = controller.tree

        assertFailsWith<IllegalStateException> {
            controller.transition {
                pop(includeAllOverlay = true)
                pop(includeAllOverlay = true)
                error("abort")
            }
        }
        assertEquals(snapshotBefore, controller.tree)
        assertEquals(0, notifications)

        controller.transition {
            pop(includeAllOverlay = true)
            pop(includeAllOverlay = true)
        }
        assertEquals(HomeFeed, controller.currentDestination.route)
        assertEquals(1, notifications)
    }
}
