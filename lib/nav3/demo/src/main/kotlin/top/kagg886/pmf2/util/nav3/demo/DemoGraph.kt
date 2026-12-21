package top.kagg886.pmf2.util.nav3.demo

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import top.kagg886.pmf2.util.nav3.components.DrawerSheetPopupDirection
import top.kagg886.pmf2.util.nav3.components.SheetPosition
import top.kagg886.pmf2.util.nav3.demo.ui.BranchFloatingCardContent
import top.kagg886.pmf2.util.nav3.demo.ui.BranchPageScreen
import top.kagg886.pmf2.util.nav3.demo.ui.BranchSubPageScreen
import top.kagg886.pmf2.util.nav3.demo.ui.ComponentBottomSheetContent
import top.kagg886.pmf2.util.nav3.demo.ui.ComponentDialogContent
import top.kagg886.pmf2.util.nav3.demo.ui.ComponentDrawerContent
import top.kagg886.pmf2.util.nav3.demo.ui.DetailLargeDialogContent
import top.kagg886.pmf2.util.nav3.demo.ui.DetailPageScreen
import top.kagg886.pmf2.util.nav3.demo.ui.GlobalBannerContent
import top.kagg886.pmf2.util.nav3.demo.ui.GlobalDialogContent
import top.kagg886.pmf2.util.nav3.demo.ui.HomePageDialogContent
import top.kagg886.pmf2.util.nav3.demo.ui.HomePageScreen
import top.kagg886.pmf2.util.nav3.demo.ui.LargeOverlayDialogContent
import top.kagg886.pmf2.util.nav3.demo.ui.OverlayDemoPageScreen
import top.kagg886.pmf2.util.nav3.demo.ui.PinnedOverlayCardContent
import top.kagg886.pmf2.util.nav3.demo.ui.ScopedNoteDialogContent
import top.kagg886.pmf2.util.nav3.demo.ui.SharedSheetOverlayContent
import top.kagg886.pmf2.util.nav3.demo.ui.SmallOverlayDialogContent
import top.kagg886.pmf2.util.nav3.demo.ui.WizardOverlayContent
import top.kagg886.pmf2.util.nav3.demo.ui.WizardStep1Screen
import top.kagg886.pmf2.util.nav3.demo.ui.WizardStep2Screen
import top.kagg886.pmf2.util.nav3.graph.NavGraph
import top.kagg886.pmf2.util.nav3.graph.navGraph
import top.kagg886.pmf2.util.nav3.util.bottomSheet
import top.kagg886.pmf2.util.nav3.util.dialog
import top.kagg886.pmf2.util.nav3.util.drawer

internal fun buildDemoNavGraph(tracker: VmLifecycleTracker): NavGraph = navGraph(startDestination = MainGraph) {
    // Root-level overlays (full-window since NavHost is the root composable)
    overlay<GlobalDialog>(
        dismissOnBack = true,
        enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.94f),
        exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.94f),
    ) {
        GlobalDialogContent()
    }

    overlay<GlobalBanner>(
        dismissOnBack = false,
        enter = slideInVertically(tween(220)) { -it } + fadeIn(tween(160)),
        exit = slideOutVertically(tween(180)) { -it } + fadeOut(tween(140)),
    ) { route ->
        GlobalBannerContent(route)
    }

    navigation<MainGraph>(startDestination = HomeTab) {
        registerViewModel<AppSharedViewModel> { route ->
            AppSharedViewModel(routeName = route::class.simpleName ?: "MainGraph", tracker = tracker)
        }

        overlay<SharedSheetOverlay>(
            dismissOnBack = true,
            enter = slideInVertically(tween(220)) { it } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(140)),
        ) {
            SharedSheetOverlayContent()
        }

        // Registered on both MainGraph and DetailPage to demonstrate ownerNodeId targeting
        overlay<ScopedNoteDialog>(
            dismissOnBack = true,
            enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.92f),
            exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.92f),
        ) { route ->
            ScopedNoteDialogContent(route)
        }

        // Built-in MD3 overlay components via NavRouteUtils
        dialog<ComponentDialog>(
            dismissOnBack = true,
            dismissOnClickOutside = true,
        ) {
            ComponentDialogContent()
        }

        bottomSheet<ComponentBottomSheet>(
            dismissOnBack = true,
            dismissOnClickOutside = true,
            initialPopupType = SheetPosition.PartiallyExpanded,
        ) {
            ComponentBottomSheetContent()
        }

        drawer<LeftDrawer>(
            direction = DrawerSheetPopupDirection.LEFT,
            dismissOnBack = true,
            dismissOnClickOutside = true,
        ) {
            ComponentDrawerContent(DrawerSheetPopupDirection.LEFT)
        }

        drawer<RightDrawer>(
            direction = DrawerSheetPopupDirection.RIGHT,
            dismissOnBack = true,
            dismissOnClickOutside = true,
        ) {
            ComponentDrawerContent(DrawerSheetPopupDirection.RIGHT)
        }

        navigation<HomeTab>(startDestination = HomePage) {
            registerViewModel<HomeTabViewModel>(
                factory = viewModelFactory {
                    initializer { HomeTabViewModel(tracker) }
                },
            )

            overlay<BranchFloatingCard>(
                dismissOnBack = false,
                enter = slideInVertically(tween(200)) { it / 2 } + fadeIn(tween(160)),
                exit = slideOutVertically(tween(160)) { it / 2 } + fadeOut(tween(130)),
            ) {
                BranchFloatingCardContent()
            }

            destination<HomePage>(metadata = mapOf("title" to "首页")) {
                overlay<HomePageDialog>(
                    dismissOnBack = true,
                    enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.92f),
                    exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.92f),
                ) {
                    HomePageDialogContent(tracker)
                }
                content {
                    HomePageScreen(tracker)
                }
            }

            destination<DetailPage>(metadata = mapOf("title" to "详情子页")) {
                overlay<DetailLargeDialog>(
                    dismissOnBack = true,
                    enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.94f),
                    exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.94f),
                ) {
                    DetailLargeDialogContent(tracker)
                }
                overlay<ScopedNoteDialog>(
                    dismissOnBack = true,
                    enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.92f),
                    exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.92f),
                ) { route ->
                    ScopedNoteDialogContent(route)
                }
                content { route ->
                    DetailPageScreen(route = route, tracker = tracker)
                }
            }

            navigation<WizardFlow>(startDestination = WizardStep1) {
                registerViewModel<WizardViewModel> { route ->
                    WizardViewModel(flow = route as WizardFlow, tracker = tracker)
                }
                overlay<WizardOverlay>(
                    dismissOnBack = true,
                    enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.92f),
                    exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.92f),
                ) {
                    WizardOverlayContent()
                }
                destination<WizardStep1>(metadata = mapOf("title" to "编辑向导 · 1/2")) {
                    content { WizardStep1Screen(tracker) }
                }
                destination<WizardStep2>(metadata = mapOf("title" to "编辑向导 · 2/2")) {
                    content { WizardStep2Screen(tracker) }
                }
            }
        }

        navigation<BranchTab>(startDestination = BranchPage) {
            registerViewModel<BranchTabViewModel> { _ ->
                BranchTabViewModel(tracker)
            }
            destination<BranchPage>(metadata = mapOf("title" to "分支与事务")) {
                content { BranchPageScreen(tracker) }
            }
            destination<BranchSubPage>(metadata = mapOf("title" to "分支子页")) {
                content { route -> BranchSubPageScreen(route) }
            }
        }

        navigation<OverlayTab>(startDestination = OverlayDemoPage) {
            destination<OverlayDemoPage>(metadata = mapOf("title" to "叠层与作用域")) {
                overlay<LargeOverlayDialog>(
                    dismissOnBack = true,
                    enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.94f),
                    exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.94f),
                ) {
                    LargeOverlayDialogContent()
                }
                overlay<SmallOverlayDialog>(
                    dismissOnBack = true,
                    enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.9f),
                    exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.9f),
                ) {
                    SmallOverlayDialogContent()
                }
                overlay<PinnedOverlayCard>(
                    dismissOnBack = false,
                    enter = slideInVertically(tween(200)) { it / 2 } + fadeIn(tween(160)),
                    exit = slideOutVertically(tween(160)) { it / 2 } + fadeOut(tween(130)),
                ) {
                    PinnedOverlayCardContent()
                }
                content {
                    OverlayDemoPageScreen(tracker)
                }
            }
        }
    }
}
