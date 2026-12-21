package top.kagg886.pmf2.util.nav3

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import top.kagg886.pmf2.util.nav3.controller.createNavController
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.navGraph
import top.kagg886.pmf2.util.nav3.util.clearOverlays
import top.kagg886.pmf2.util.nav3.util.closeOverlay
import top.kagg886.pmf2.util.nav3.util.navigateToOrPopUpTo
import top.kagg886.pmf2.util.nav3.util.popUpTo
import top.kagg886.pmf2.util.nav3.util.popWhile
import top.kagg886.pmf2.util.nav3.util.pushSingleTop
import top.kagg886.pmf2.util.nav3.util.replace

class NavTransactionUtilsTest {
    private data object MainGraph
    private data object HomePage
    private data class Detail(val id: Int)
    private data object WizardFlow
    private data object WizardStep1
    private data object WizardStep2
    private data object SharedOverlay
    private data object DialogA
    private data object DialogB
    private data object PinnedBar

    private fun sampleGraph(): NavGraph = navGraph(startDestination = MainGraph) {
        navigation<MainGraph>(startDestination = HomePage) {
            overlay<SharedOverlay> {}

            destination<HomePage> {
                overlay<DialogA> {}
                overlay<DialogB> {}
                overlay<PinnedBar>(dismissOnBack = false) {}
                content {}
            }
            destination<Detail> {
                overlay<DialogA> {}
                content {}
            }
            navigation<WizardFlow>(startDestination = WizardStep1) {
                destination<WizardStep1> { content {} }
                destination<WizardStep2> { content {} }
            }
        }
    }

    @Test
    fun pushSingleTopDeduplicatesDestinationAndReordersOverlayToTop() {
        var now = 1L
        val controller = createNavController(sampleGraph(), clock = { now++ })

        controller.transition {
            push(Detail(1))
        }
        val idBefore = controller.currentDestination.id

        controller.transition {
            pushSingleTop(Detail(1))
        }
        assertEquals(idBefore, controller.currentDestination.id)

        controller.transition {
            pop(includeAllOverlay = true)
            pushSingleTop(DialogA)
            pushSingleTop(DialogB)
            pushSingleTop(DialogB) // already top -> no-op
        }
        assertEquals(listOf(DialogA, DialogB), controller.activeOverlays.map { it.route })

        // Bringing DialogA to top re-pushes it above DialogB
        controller.transition {
            pushSingleTop(DialogA)
        }
        assertEquals(listOf(DialogB, DialogA), controller.activeOverlays.map { it.route })
    }

    @Test
    fun popUpToWorksForDestinationsAndNestedNavigations() {
        val controller = createNavController(sampleGraph())

        controller.transition {
            push(Detail(1))
            push(Detail(2))
            push(WizardFlow)
            push(WizardStep2)
        }
        assertEquals(WizardStep2, controller.currentDestination.route)

        // Non-existent target does not mutate stack
        assertFalse(controller.transition { popUpTo<DialogA>() })
        assertEquals(WizardStep2, controller.currentDestination.route)

        // popUpTo NavigationNode inclusive removes entire WizardFlow
        assertTrue(controller.transition { popUpTo<WizardFlow>(inclusive = true) })
        assertEquals(Detail(2), controller.currentDestination.route)

        // popUpTo Destination non-inclusive stops at HomePage
        assertTrue(controller.transition { popUpTo<HomePage>(inclusive = false) })
        assertEquals(HomePage, controller.currentDestination.route)
    }

    @Test
    fun closeOverlayByClassAndClearOverlaysWorkWithoutPoppingLeaf() {
        val controller = createNavController(sampleGraph())

        controller.transition {
            push(SharedOverlay)
            push(DialogA)
            push(PinnedBar)
        }
        assertEquals(listOf(SharedOverlay, DialogA, PinnedBar), controller.activeOverlays.map { it.route })

        val closed = controller.transition { closeOverlay<PinnedBar>() }
        assertNotNull(closed)
        assertEquals(PinnedBar, closed.route)
        assertEquals(listOf(SharedOverlay, DialogA), controller.activeOverlays.map { it.route })

        val leafCleared = controller.transition { clearOverlays(leafOnly = true) }
        assertEquals(listOf(DialogA), leafCleared.map { it.route })
        assertEquals(listOf(SharedOverlay), controller.activeOverlays.map { it.route })
        assertEquals(HomePage, controller.currentDestination.route)

        val allCleared = controller.transition { clearOverlays(leafOnly = false) }
        assertEquals(listOf(SharedOverlay), allCleared.map { it.route })
        assertTrue(controller.activeOverlays.isEmpty())
        assertEquals(HomePage, controller.currentDestination.route)
    }

    @Test
    fun replacePopWhileAndNavigateToOrPopUpTo() {
        val controller = createNavController(sampleGraph())

        controller.transition {
            push(Detail(1))
            push(Detail(2))
            replace(Detail(3))
        }
        assertEquals(Detail(3), controller.currentDestination.route)
        assertEquals(
            listOf(HomePage, Detail(1), Detail(3)),
            controller.current.filterIsInstance<top.kagg886.pmf2.util.nav3.tree.DestinationNode>().map { it.route },
        )

        // navigateToOrPopUpTo returns to existing Detail(1)
        controller.transition { navigateToOrPopUpTo(Detail(1)) }
        assertEquals(Detail(1), controller.currentDestination.route)

        // navigateToOrPopUpTo pushes when absent
        controller.transition { navigateToOrPopUpTo(Detail(9)) }
        assertEquals(Detail(9), controller.currentDestination.route)

        // popWhile pops all Detail pages back to HomePage
        val popped = controller.transition {
            popWhile { it.route is Detail }
        }
        assertEquals(listOf(Detail(9), Detail(1)), popped.mapNotNull { it.route })
        assertEquals(HomePage, controller.currentDestination.route)
    }
}
