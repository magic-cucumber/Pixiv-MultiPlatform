package top.kagg886.pmf2.util.nav3.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import top.kagg886.pmf2.util.nav3.graph.OverlaySpec
import top.kagg886.pmf2.util.nav3.tree.OverlayInstance

@Stable
public interface OverlayScope : AnimatedVisibilityScope {
    public val overlayId: String
    public val timestamp: Long
    public val visible: Boolean
    public fun dismiss()
    public fun onRemove(block: suspend () -> Unit)
}

@Immutable
public data class RenderedOverlay(
    public val instance: OverlayInstance,
    public val spec: OverlaySpec,
    public val visible: Boolean,
    public val content: @Composable () -> Unit,
)
