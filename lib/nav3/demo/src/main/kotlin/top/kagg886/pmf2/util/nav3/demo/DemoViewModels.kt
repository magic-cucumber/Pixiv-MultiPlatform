package top.kagg886.pmf2.util.nav3.demo

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import java.util.concurrent.atomic.AtomicInteger

internal data class VmRecord(
    val id: Int,
    val name: String,
    val scope: String,
)

@Stable
internal class VmLifecycleTracker {
    private val nextId = AtomicInteger(1)
    val activeRecords = mutableStateListOf<VmRecord>()
    val clearedRecords = mutableStateListOf<VmRecord>()
    val recentLogs = mutableStateListOf<String>()

    fun allocateId(): Int = nextId.getAndIncrement()

    fun onCreated(name: String, id: Int, scope: String) {
        activeRecords.add(0, VmRecord(id, name, scope))
        log("创建 $name#$id ($scope)")
    }

    fun onCleared(id: Int) {
        val idx = activeRecords.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val removed = activeRecords.removeAt(idx)
            clearedRecords.add(0, removed)
            log("销毁 ${removed.name}#${removed.id} (${removed.scope})")
        }
    }

    fun log(message: String) {
        recentLogs.add(0, message)
        if (recentLogs.size > 30) {
            recentLogs.removeAt(recentLogs.lastIndex)
        }
    }

    fun clearLogs() {
        recentLogs.clear()
    }
}

internal abstract class TrackedViewModel(
    val tracker: VmLifecycleTracker,
    val vmName: String,
    val scopeLabel: String,
) : ViewModel() {
    val instanceId: Int = tracker.allocateId()

    init {
        tracker.onCreated(vmName, instanceId, scopeLabel)
    }

    override fun onCleared() {
        tracker.onCleared(instanceId)
        super.onCleared()
    }
}

internal class AppSharedViewModel(
    val routeName: String,
    tracker: VmLifecycleTracker,
) : TrackedViewModel(tracker, "AppSharedViewModel", "MainGraph") {
    var count by mutableIntStateOf(0)
        private set

    fun increment() {
        count++
    }
}

internal class HomeTabViewModel(
    tracker: VmLifecycleTracker,
) : TrackedViewModel(tracker, "HomeTabViewModel", "HomeTab") {
    var count by mutableIntStateOf(0)
        private set

    fun increment() {
        count++
    }
}

internal class HomePageViewModel(
    tracker: VmLifecycleTracker,
) : TrackedViewModel(tracker, "HomePageViewModel", "HomePage") {
    var count by mutableIntStateOf(0)
        private set

    fun increment() {
        count++
    }
}

internal class DetailPageViewModel(
    val itemId: Int,
    tracker: VmLifecycleTracker,
) : TrackedViewModel(tracker, "DetailPageViewModel", "DetailPage(#$itemId)") {
    var count by mutableIntStateOf(0)
        private set

    fun increment() {
        count++
    }
}

internal class OverlayPrivateViewModel(
    val tag: String,
    tracker: VmLifecycleTracker,
) : TrackedViewModel(tracker, "OverlayPrivateViewModel", "Overlay($tag)") {
    var count by mutableIntStateOf(0)
        private set

    fun increment() {
        count++
    }
}

internal class WizardViewModel(
    val flow: WizardFlow,
    tracker: VmLifecycleTracker,
) : TrackedViewModel(tracker, "WizardViewModel", "WizardFlow(${flow.draftId})") {
    var title by mutableStateOf("草稿 #${flow.draftId}")
    var note by mutableStateOf("")
    var step1Confirmed by mutableStateOf(false)
}

internal class BranchTabViewModel(
    tracker: VmLifecycleTracker,
) : TrackedViewModel(tracker, "BranchTabViewModel", "BranchTab") {
    var count by mutableIntStateOf(0)
        private set

    fun increment() {
        count++
    }
}

internal class ScopedCounterViewModel(
    val label: String,
    tracker: VmLifecycleTracker,
) : TrackedViewModel(tracker, "ScopedCounterViewModel", label) {
    var count by mutableIntStateOf(0)
        private set

    fun increment() {
        count++
    }
}

internal class KeyedCounterViewModel(
    val slot: String,
    tracker: VmLifecycleTracker,
) : TrackedViewModel(tracker, "KeyedCounterViewModel", "key=$slot") {
    var count by mutableIntStateOf(0)
        private set

    fun increment() {
        count++
    }
}
