package top.kagg886.pmf2.util.nav3.demo

import androidx.savedstate.serialization.SavedStateConfiguration
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.subclass
import top.kagg886.pmf2.util.nav3.controller.navSavedStateConfiguration

// Navigation graphs
@Serializable internal data object MainGraph
@Serializable internal data object HomeTab
@Serializable internal data object BranchTab
@Serializable internal data object OverlayTab
@Serializable internal data class WizardFlow(val draftId: Int)

// Destinations
@Serializable internal data object HomePage
@Serializable internal data class DetailPage(val itemId: Int, val title: String)
@Serializable internal data object WizardStep1
@Serializable internal data object WizardStep2
@Serializable internal data object BranchPage
@Serializable internal data class BranchSubPage(val name: String)
@Serializable internal data object OverlayDemoPage

// Root-level overlays (cover the entire window)
@Serializable internal data object GlobalDialog
@Serializable internal data class GlobalBanner(val text: String)

// MainGraph-level overlays
@Serializable internal data object SharedSheetOverlay
@Serializable internal data class ScopedNoteDialog(val from: String)

// HomeTab-level overlay
@Serializable internal data object BranchFloatingCard

// Page / Subgraph-level overlays
@Serializable internal data object HomePageDialog
@Serializable internal data object DetailLargeDialog
@Serializable internal data object WizardOverlay

// OverlayDemoPage-level overlays
@Serializable internal data object LargeOverlayDialog
@Serializable internal data object SmallOverlayDialog
@Serializable internal data object PinnedOverlayCard

// Built-in MD3 overlay components (registered via dialog / bottomSheet / drawer)
@Serializable internal data object ComponentDialog
@Serializable internal data object ComponentBottomSheet
@Serializable internal data object LeftDrawer
@Serializable internal data object RightDrawer

internal val DemoNavSavedStateConfiguration: SavedStateConfiguration = navSavedStateConfiguration {
    // Navigation graphs
    subclass(MainGraph::class)
    subclass(HomeTab::class)
    subclass(BranchTab::class)
    subclass(OverlayTab::class)
    subclass(WizardFlow::class)

    // Destinations
    subclass(HomePage::class)
    subclass(DetailPage::class)
    subclass(WizardStep1::class)
    subclass(WizardStep2::class)
    subclass(BranchPage::class)
    subclass(BranchSubPage::class)
    subclass(OverlayDemoPage::class)

    // Root-level overlays
    subclass(GlobalDialog::class)
    subclass(GlobalBanner::class)

    // MainGraph-level overlays
    subclass(SharedSheetOverlay::class)
    subclass(ScopedNoteDialog::class)

    // HomeTab-level overlay
    subclass(BranchFloatingCard::class)

    // Page / Subgraph-level overlays
    subclass(HomePageDialog::class)
    subclass(DetailLargeDialog::class)
    subclass(WizardOverlay::class)

    // OverlayDemoPage-level overlays
    subclass(LargeOverlayDialog::class)
    subclass(SmallOverlayDialog::class)
    subclass(PinnedOverlayCard::class)

    // Built-in MD3 overlay components
    subclass(ComponentDialog::class)
    subclass(ComponentBottomSheet::class)
    subclass(LeftDrawer::class)
    subclass(RightDrawer::class)
}
