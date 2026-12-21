package top.kagg886.pmf2.util.nav3

import androidx.compose.runtime.saveable.SaverScope
import androidx.savedstate.serialization.SavedStateConfiguration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.util.nav3.controller.NavControllerSaver
import top.kagg886.pmf2.util.nav3.controller.PopResult
import top.kagg886.pmf2.util.nav3.controller.createNavController
import top.kagg886.pmf2.util.nav3.controller.decodeNavTreeFromSavedState
import top.kagg886.pmf2.util.nav3.controller.encodeToSavedState
import top.kagg886.pmf2.util.nav3.controller.navSavedStateConfiguration
import top.kagg886.pmf2.util.nav3.controller.restoreNavController
import top.kagg886.pmf2.util.nav3.controller.saveState
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.NavRootRoute
import top.kagg886.pmf2.util.nav3.graph.navGraph

class NavControllerSavedStateTest {
    @Serializable private data object MainGraph
    @Serializable private data object HomeTab
    @Serializable private data object HomeFeed
    @Serializable private data class Detail(
        val id: String,
        val tags: List<String> = emptyList(),
        val note: String? = null,
    )
    @Serializable private data class WizardFlow(val draftId: Int)
    @Serializable private data object WizardStep1
    @Serializable private data object WizardStep2
    @Serializable private data object SearchTab
    @Serializable private data object SearchHome
    @Serializable private data object GlobalOverlay
    @Serializable private data class NavOverlay(val banner: String)
    @Serializable private data object SearchNavOverlay
    @Serializable private data class DestOverlay(val code: Int)
    @Serializable private data object FloatingOverlay
    @Serializable private data object UnregisteredRoute

    private val fullConfig: SavedStateConfiguration = navSavedStateConfiguration {
        subclass(MainGraph::class)
        subclass(HomeTab::class)
        subclass(HomeFeed::class)
        subclass(Detail::class)
        subclass(WizardFlow::class)
        subclass(WizardStep1::class)
        subclass(WizardStep2::class)
        subclass(SearchTab::class)
        subclass(SearchHome::class)
        subclass(GlobalOverlay::class)
        subclass(NavOverlay::class)
        subclass(SearchNavOverlay::class)
        subclass(DestOverlay::class)
        subclass(FloatingOverlay::class)
    }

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
                navigation<WizardFlow>(startDestination = WizardStep1) {
                    destination<WizardStep1> { content {} }
                    destination<WizardStep2> {
                        overlay<DestOverlay> {}
                        content {}
                    }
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
    fun nestedTreeAndMultiLevelOverlaysRoundTripExactly() {
        var now = 100L
        val graph = sampleGraph()
        val original = createNavController(graph, clock = { now += 10L; now })

        original.transition {
            push(GlobalOverlay) // on NavRootRoute
            push(DestOverlay(1)) // on HomeFeed (kept inactive beneath Detail)
            push(NavOverlay("main-banner")) // on MainGraph
            push(Detail(id = "42", tags = listOf("art", "kmp"), note = "saved"))
            push(WizardFlow(draftId = 7))
            push(WizardStep2)
            push(DestOverlay(2)) // on WizardStep2
            push(SearchTab) // sibling nested navigation on MainGraph
            push(SearchNavOverlay) // on SearchTab
            push(DestOverlay(3)) // on SearchHome
        }

        val savedState = original.saveState(fullConfig)
        val decodedTree = decodeNavTreeFromSavedState(savedState, fullConfig)
        assertEquals(original.tree, decodedTree)

        val restored = restoreNavController(graph, savedState, fullConfig, clock = { 1L })
        assertEquals(original.tree, restored.tree)
        assertEquals(original.tree.root.route, restored.tree.root.route)
        assertEquals(NavRootRoute, restored.tree.root.route)
        assertEquals(original.current, restored.current)
        assertEquals(original.currentChain, restored.currentChain)
        assertEquals(original.currentDestination, restored.currentDestination)
        assertEquals(original.activeOverlays, restored.activeOverlays)
        assertEquals(original.tree.aliveIds(), restored.tree.aliveIds())
        assertEquals(original.tree.nextId, restored.tree.nextId)
        assertEquals(original.tree.nextTimestamp, restored.tree.nextTimestamp)
        assertEquals(original.canPop, restored.canPop)
    }

    @Test
    fun manualSavedStateConfigurationAutoRegistersNavRootRouteWithoutDuplicates() {
        val manualConfig = SavedStateConfiguration {
            serializersModule = SerializersModule {
                polymorphic(Any::class) {
                    subclass(MainGraph::class)
                    subclass(HomeTab::class)
                    subclass(HomeFeed::class)
                    subclass(Detail::class)
                }
            }
        }
        val graph = sampleGraph()
        val controller = createNavController(graph)
        controller.transition { push(Detail("abc")) }

        // User did not register NavRootRoute; library registers it automatically
        val saved = controller.tree.encodeToSavedState(manualConfig)
        val restored = restoreNavController(graph, saved, manualConfig)
        assertEquals(controller.tree, restored.tree)

        // Even if user also registers NavRootRoute manually, overwriteWith does not throw
        val duplicateRootConfig = navSavedStateConfiguration {
            subclass(NavRootRoute::class)
            subclass(MainGraph::class)
            subclass(HomeTab::class)
            subclass(HomeFeed::class)
            subclass(Detail::class)
        }
        val saved2 = controller.saveState(duplicateRootConfig)
        val restored2 = restoreNavController(graph, saved2, duplicateRootConfig)
        assertEquals(controller.tree, restored2.tree)
    }

    @Test
    fun postRestorationTransitionsNeverCollideIdsOrTimestamps() {
        var now = 500L
        val graph = sampleGraph()
        val original = createNavController(graph, clock = { now += 5L; now })

        original.transition {
            push(GlobalOverlay)
            push(NavOverlay("top"))
            push(Detail("1"))
            push(DestOverlay(10))
            push(FloatingOverlay)
        }

        val aliveBefore = original.tree.aliveIds()
        val maxOverlayTsBefore = original.activeOverlays.maxOf { it.timestamp }
        val savedNextId = original.tree.nextId
        val savedNextTs = original.tree.nextTimestamp

        val savedState = original.saveState(fullConfig)
        // Restore with a much smaller clock value to prove nextTimestamp monotonicity is preserved
        val restored = restoreNavController(graph, savedState, fullConfig, clock = { 1L })
        val removedLog = mutableListOf<Set<String>>()
        restored.addOnNodesRemovedListener { removedLog.add(it) }

        restored.transition {
            push(Detail("2"))
            push(DestOverlay(20))
        }

        val newDest = restored.currentDestination
        val newOverlay = restored.activeOverlays.last()
        assertEquals(Detail("2"), newDest.route)
        assertEquals(DestOverlay(20), newOverlay.route)
        assertFalse(newDest.id in aliveBefore, "New destination id ${newDest.id} collided with restored ids")
        assertFalse(newOverlay.id in aliveBefore, "New overlay id ${newOverlay.id} collided with restored ids")
        assertNotEquals(newDest.id, newOverlay.id)
        assertTrue(newOverlay.timestamp >= savedNextTs)
        assertTrue(newOverlay.timestamp > maxOverlayTsBefore)
        assertTrue(restored.tree.nextId > savedNextId)
        assertTrue(restored.tree.nextTimestamp > newOverlay.timestamp)

        // Popping back reveals the restored Detail("1") and its restored overlays intact
        val popped = restored.transition { pop(includeAllOverlay = true) }
        assertTrue(popped is PopResult.Destination)
        assertEquals(Detail("2"), popped.route)
        assertEquals(Detail("1"), restored.currentDestination.route)
        assertEquals(
            listOf<Any>(GlobalOverlay, NavOverlay("top"), DestOverlay(10), FloatingOverlay),
            restored.activeOverlays.map { it.route },
        )
        assertTrue(newDest.id in removedLog.flatten())
        assertTrue(newOverlay.id in removedLog.flatten())
    }

    @Test
    fun navControllerSaverRoundTripWorks() {
        val graph = sampleGraph()
        val saver = NavControllerSaver(graph, fullConfig)
        val controller = createNavController(graph)
        controller.transition {
            push(NavOverlay("via-saver"))
            push(Detail("99", note = "saver"))
        }

        val scope = SaverScope { true }
        val saved = with(saver) { scope.save(controller) }
        assertNotNull(saved)
        val restored = saver.restore(saved)
        assertNotNull(restored)
        assertEquals(controller.tree, restored.tree)
    }

    @Test
    fun restoreFailsFastOnGraphMismatchOrUnregisteredSerializer() {
        val graphA = sampleGraph()
        val controller = createNavController(graphA)
        controller.transition { push(Detail("404")) }

        // Missing serializer for Detail fails with SerializationException
        val incompleteConfig = navSavedStateConfiguration {
            subclass(MainGraph::class)
            subclass(HomeTab::class)
            subclass(HomeFeed::class)
        }
        assertFailsWith<SerializationException> {
            controller.saveState(incompleteConfig)
        }

        // Restoring into a different graph that does not register Detail fails validation
        val saved = controller.saveState(fullConfig)
        val graphWithoutDetail = navGraph(startDestination = MainGraph) {
            navigation<MainGraph>(startDestination = HomeTab) {
                navigation<HomeTab>(startDestination = HomeFeed) {
                    destination<HomeFeed> { content {} }
                }
            }
        }
        assertFailsWith<IllegalArgumentException> {
            restoreNavController(graphWithoutDetail, saved, fullConfig)
        }

        // Unused UnregisteredRoute sanity check: ensure it is not in graph
        assertEquals(null, graphA.findNodeSpec(UnregisteredRoute::class))
    }
}
