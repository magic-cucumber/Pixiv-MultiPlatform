package top.kagg886.pmf2.util.nav3

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import top.kagg886.pmf2.util.nav3.controller.createNavController
import top.kagg886.pmf2.util.nav3.graph.NavigationSpec
import top.kagg886.pmf2.util.nav3.graph.navGraph

class NavGraphDslTest {
    private data object MainGraph
    private data object HomeTab
    private data object HomeFeed
    private data class Detail(val id: String)
    private data object SearchTab
    private data object SearchHome
    private data object SharedOverlay
    private data object UnregisteredRoute

    @Test
    fun buildNestedGraphWithDestinationBuilderAndOverlays() {
        val graph = navGraph(startDestination = MainGraph) {
            overlay<SharedOverlay> {}

            navigation<MainGraph>(startDestination = HomeTab) {
                overlay<SharedOverlay> {}

                navigation<HomeTab>(startDestination = HomeFeed) {
                    destination<HomeFeed> {
                        content {}
                    }
                    destination<Detail> {
                        overlay<SharedOverlay> {}
                        content {}
                    }
                }

                navigation<SearchTab>(startDestination = SearchHome) {
                    destination<SearchHome> {
                        content {}
                    }
                }
            }
        }

        val controller = createNavController(graph)
        // On HomeFeed, nearest SharedOverlay owner is MainGraph (not root)
        val matchOnHome = graph.findOverlayOwnerInChain(controller.currentChain, SharedOverlay::class)
        assertNotNull(matchOnHome)
        assertEquals(MainGraph, matchOnHome.first.route)

        // Push Detail, nearest SharedOverlay owner becomes Detail
        controller.transition { push(Detail("42")) }
        val matchOnDetail = graph.findOverlayOwnerInChain(controller.currentChain, SharedOverlay::class)
        assertNotNull(matchOnDetail)
        assertEquals(Detail("42"), matchOnDetail.first.route)

        val rootSpec = graph.root
        val mainSpec = rootSpec.children[MainGraph::class] as NavigationSpec
        assertSame(mainSpec, graph.findNodeSpec(MainGraph::class))
    }

    @Test
    fun destinationWithoutContentFails() {
        assertFailsWith<IllegalArgumentException> {
            navGraph(startDestination = HomeFeed) {
                destination<HomeFeed> {
                    overlay<SharedOverlay> {}
                }
            }
        }
    }

    @Test
    fun destinationWithDuplicateContentFails() {
        assertFailsWith<IllegalArgumentException> {
            navGraph(startDestination = HomeFeed) {
                destination<HomeFeed> {
                    content {}
                    content {}
                }
            }
        }
    }

    @Test
    fun invalidStartDestinationFails() {
        assertFailsWith<IllegalArgumentException> {
            navGraph(startDestination = UnregisteredRoute) {
                destination<HomeFeed> {
                    content {}
                }
            }
        }
    }

    @Test
    fun duplicateDestinationClassAcrossGraphFails() {
        assertFailsWith<IllegalArgumentException> {
            navGraph(startDestination = MainGraph) {
                navigation<MainGraph>(startDestination = HomeFeed) {
                    destination<HomeFeed> { content {} }
                }
                navigation<SearchTab>(startDestination = HomeFeed) {
                    destination<HomeFeed> { content {} }
                }
            }
        }
    }
}
