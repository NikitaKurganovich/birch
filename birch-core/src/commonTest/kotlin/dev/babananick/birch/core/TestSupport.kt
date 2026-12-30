package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.BirchLazySlotNode
import dev.babananick.birch.core.lazy.LazyItemSlot
import dev.babananick.birch.core.widgets.TextFieldBuffer
import dev.babananick.birch.core.widgets.TextRange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Deterministic frame clock for tests: recomposition resumes on [sendFrame]. */
public class ManualFrameClock : MonotonicFrameClock {
    private val channel = Channel<Long>(Channel.UNLIMITED)

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(channel.receive())

    public suspend fun sendFrame(nanos: Long = 0L) {
        channel.send(nanos)
    }
}

/**
 * Synchronous [FramePulseClock] for deterministic frame-budget verification
 * across all KMP targets (JVM, Native, JS, WasmJS).
 */
public class BudgetFrameClock : FramePulseClock() {
    private var frameCounter = 0L

    public val hasPendingWaiter: Boolean
        get() = hasWaiters

    public fun pulseNextFrame(stepNanos: Long = 16_000_000L) {
        frameCounter += stepNanos
        pulse(frameCounter)
    }
}

public class TestRootNode : BirchRootNode()
public class TestBoxNode : BirchBoxNode()
public class TestColumnNode : BirchColumnNode()
public class TestRowNode : BirchRowNode()
public class TestFlowRowNode : BirchFlowRowNode()
public class TestFlowColumnNode : BirchFlowColumnNode()
public class TestScrollNode : BirchScrollNode()
public class TestLazyListNode : BirchLazyListNode() {
    public val attachedKeys: MutableList<Any> = mutableListOf()
    public val detachedKeys: MutableList<Any> = mutableListOf()
    public val disposedKeys: MutableList<Any> = mutableListOf()

    override fun onSlotAttached(slot: LazyItemSlot) {
        attachedKeys += slot.key
    }

    override fun onSlotDetached(slot: LazyItemSlot) {
        detachedKeys += slot.key
    }

    override fun onSlotDisposed(slot: LazyItemSlot) {
        disposedKeys += slot.key
    }
}
public class TestTextNode : BirchTextNode()
public class TestButtonNode : BirchButtonNode()
public class TestSwitchNode : BirchSwitchNode()
public class TestCheckboxNode : BirchCheckboxNode()
public class TestRadioButtonNode : BirchRadioButtonNode()
public class TestLayoutNode : BirchLayoutNode()
public class TestSpacerNode : BirchSpacerNode()
public class TestDialogNode : BirchDialogNode()
public class TestBottomSheetNode : BirchBottomSheetNode()
public class TestPopupNode : BirchPopupNode()
public class TestImageNode : dev.babananick.birch.core.image.BirchImageNode()

public class TestWidgetFactory : WidgetFactory {
    override fun root(): BirchRootNode = TestRootNode()
    override fun box(): BirchBoxNode = TestBoxNode()
    override fun column(): BirchColumnNode = TestColumnNode()
    override fun row(): BirchRowNode = TestRowNode()
    override fun scrollColumn(): BirchScrollNode = TestScrollNode()
    override fun flowRow(): BirchFlowRowNode = TestFlowRowNode()
    override fun flowColumn(): BirchFlowColumnNode = TestFlowColumnNode()
    override fun lazyList(): BirchLazyListNode = TestLazyListNode()
    override fun text(): BirchTextNode = TestTextNode()
    override fun button(): BirchButtonNode = TestButtonNode()
    override fun switch(): BirchSwitchNode = TestSwitchNode()
    override fun checkbox(): BirchCheckboxNode = TestCheckboxNode()
    override fun radioButton(): BirchRadioButtonNode = TestRadioButtonNode()
    override fun spacer(): BirchSpacerNode = TestSpacerNode()
    override fun layout(): BirchLayoutNode = TestLayoutNode()
    override fun dialog(): BirchDialogNode = TestDialogNode()
    override fun bottomSheet(): BirchBottomSheetNode = TestBottomSheetNode()
    override fun popup(): BirchPopupNode = TestPopupNode()
    override fun image(): dev.babananick.birch.core.image.BirchImageNode = TestImageNode()
}

/** Column that records container hook invocations. */
public class RecordingColumnNode : BirchColumnNode() {
    public val log: MutableList<String> = mutableListOf()

    override fun onInserted() { log += "inserted" }
    override fun onRemoved() { log += "removed" }
    override fun onChildInserted(index: Int, child: BirchNode) { log += "insert@$index" }
    override fun onChildrenRemoved(index: Int, count: Int) { log += "remove@$index:$count" }
    override fun onChildrenMoved(from: Int, to: Int, count: Int) { log += "move@$from>$to:$count" }
    override fun onUpdated() { log += "updated" }
}

/**
 * Shared recording fake backend for verifying minimal tree mutations, closure freshness,
 * deterministic bottom-up disposal, and zero leaked native handles in `commonTest`.
 */
public class RecordingFakeBackend {
    public val ops: MutableList<String> = mutableListOf()
    public val disposalOrder: MutableList<String> = mutableListOf()
    public var activeNativeHandles: Int = 0
    public var totalDisposals: Int = 0
    private var nextTagId: Int = 1

    internal fun nextTag(kind: String): String = "$kind#${nextTagId++}"

    public fun clearOps() {
        ops.clear()
    }
}

public interface RecordingBirchNode {
    public val tag: String
    public val isDisposed: Boolean
    public val disposeCount: Int
    public val listenersConnected: Boolean
    public fun dispose()
}

internal class RecordingNodeState(
    private val backend: RecordingFakeBackend,
    val tag: String,
    initialListenersConnected: Boolean = false,
) {
    var isDisposed: Boolean = false
        private set
    var disposeCount: Int = 0
        private set
    var listenersConnected: Boolean = initialListenersConnected
        private set

    init {
        backend.activeNativeHandles++
    }

    fun connectListeners() {
        check(!isDisposed)
        listenersConnected = true
    }

    fun disconnectListeners() {
        listenersConnected = false
    }

    fun recordInserted() {
        backend.ops += "attach:$tag"
    }

    fun recordChildInserted(index: Int, child: BirchNode) {
        val childTag = (child as? RecordingBirchNode)?.tag ?: child::class.simpleName
        backend.ops += "insert:$tag@$index->$childTag"
    }

    fun recordChildrenRemoved(index: Int, count: Int) {
        backend.ops += "remove:$tag@$index:$count"
    }

    fun recordChildrenMoved(from: Int, to: Int, count: Int) {
        backend.ops += "move:$tag@$from>$to:$count"
    }

    fun dispose(onDispose: (() -> Unit)? = null) {
        if (isDisposed) return
        isDisposed = true
        disposeCount++
        listenersConnected = false
        backend.activeNativeHandles--
        backend.totalDisposals++
        backend.disposalOrder += tag
        onDispose?.invoke()
    }
}

public class RecordingRootFake(backend: RecordingFakeBackend) : BirchRootNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Root"))
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onChildInserted(index: Int, child: BirchNode) = state.recordChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = state.recordChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = state.recordChildrenMoved(from, to, count)
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose()
}

public class RecordingBoxFake(backend: RecordingFakeBackend) : BirchBoxNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Box"))
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onChildInserted(index: Int, child: BirchNode) = state.recordChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = state.recordChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = state.recordChildrenMoved(from, to, count)
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose()
}

public class RecordingColumnFake(backend: RecordingFakeBackend) : BirchColumnNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Column"))
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onChildInserted(index: Int, child: BirchNode) = state.recordChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = state.recordChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = state.recordChildrenMoved(from, to, count)
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose()
}

public class RecordingRowFake(backend: RecordingFakeBackend) : BirchRowNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Row"))
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onChildInserted(index: Int, child: BirchNode) = state.recordChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = state.recordChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = state.recordChildrenMoved(from, to, count)
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose()
}

public class RecordingScrollFake(backend: RecordingFakeBackend) : BirchScrollNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Scroll"))
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onChildInserted(index: Int, child: BirchNode) = state.recordChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = state.recordChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = state.recordChildrenMoved(from, to, count)
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose()
}

public class RecordingLazySlotFake(private val backend: RecordingFakeBackend) : BirchLazySlotNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("LazySlot"))
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onChildInserted(index: Int, child: BirchNode) {
        state.recordChildInserted(index, child)
        super.onChildInserted(index, child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        state.recordChildrenRemoved(index, count)
        super.onChildrenRemoved(index, count)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        state.recordChildrenMoved(from, to, count)
        super.onChildrenMoved(from, to, count)
    }

    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose()
}

public class RecordingLazyListFake(private val backend: RecordingFakeBackend) : BirchLazyListNode(), RecordingBirchNode {
    private val nodeState = RecordingNodeState(backend, backend.nextTag("LazyList"))
    override val tag: String get() = nodeState.tag
    override val isDisposed: Boolean get() = nodeState.isDisposed
    override val disposeCount: Int get() = nodeState.disposeCount
    override val listenersConnected: Boolean get() = nodeState.listenersConnected

    override fun createSlotNode(): BirchLazySlotNode = RecordingLazySlotFake(backend)

    override fun onSlotDisposed(slot: LazyItemSlot) {
        (slot.root as? RecordingLazySlotFake)?.dispose()
    }

    override fun onInserted() = nodeState.recordInserted()
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }

    override fun dispose() = nodeState.dispose {
        slotManager.disposeAll()
    }
}

public class RecordingTextFake(backend: RecordingFakeBackend) : BirchTextNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Text"))
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose()
}

public class RecordingTextFieldFake(backend: RecordingFakeBackend) : BirchTextFieldNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("TextField"))
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected
    public var updateCount: Int = 0
        private set

    public var displayedText: String = ""
        private set
    public var displayedSelection: TextRange = TextRange.Zero
        private set

    public fun simulateNativeEdit(
        text: String,
        selection: TextRange,
    ): Pair<String, TextRange>? {
        if (!listenersConnected) return null
        val previousText = displayedText
        val previousSelection = displayedSelection
        if (!enabled || readOnly) return previousText to previousSelection
        val (acceptedText, acceptedSelection) = TextFieldBuffer.prepareUserEdit(
            previousText, previousSelection, text, selection, inputTransformation, singleLine,
        )
        displayedText = acceptedText
        displayedSelection = acceptedSelection
        if (acceptedText != previousText) onValueChange(acceptedText)
        if (acceptedSelection != previousSelection) onSelectionChange?.invoke(acceptedSelection)
        return acceptedText to acceptedSelection
    }

    public fun simulateNativeFocus(focused: Boolean) {
        if (listenersConnected) onFocusChanged?.invoke(focused)
    }

    private fun syncDisplay() {
        if (displayedText != value) {
            displayedText = value
            displayedSelection = TextRange(value.length)
        }
        selection?.let { displayedSelection = it }
    }

    override fun onInserted() {
        state.recordInserted()
        syncDisplay()
        state.connectListeners()
    }

    override fun onUpdated() {
        updateCount++
        syncDisplay()
    }

    override fun onDeactivate() = state.disconnectListeners()

    override fun onReuse() {
        syncDisplay()
        state.connectListeners()
    }

    override fun onRemoved() = dispose()

    override fun dispose() = state.dispose {
        onValueChange = {}
        onImeAction = null
        onSelectionChange = null
        onFocusChanged = null
    }
}

public class RecordingButtonFake(backend: RecordingFakeBackend) : BirchButtonNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Button"), initialListenersConnected = true)
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    public fun simulateNativeClick(): Boolean {
        if (isDisposed || !listenersConnected || !enabled) return false
        onClick()
        return true
    }

    override fun onInserted() = state.recordInserted()
    override fun onChildInserted(index: Int, child: BirchNode) = state.recordChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = state.recordChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = state.recordChildrenMoved(from, to, count)
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose {
        onClick = {}
    }
}

public class RecordingSwitchFake(backend: RecordingFakeBackend) : BirchSwitchNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Switch"), initialListenersConnected = true)
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose {
        onCheckedChange = null
    }
}

public class RecordingCheckboxFake(backend: RecordingFakeBackend) : BirchCheckboxNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Checkbox"), initialListenersConnected = true)
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose {
        onCheckedChange = null
    }
}

public class RecordingRadioButtonFake(backend: RecordingFakeBackend) : BirchRadioButtonNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("RadioButton"), initialListenersConnected = true)
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose {
        onClick = null
    }
}

public class RecordingSpacerFake(backend: RecordingFakeBackend) : BirchSpacerNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Spacer"))
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose()
}

public class RecordingHostFake(backend: RecordingFakeBackend) : BirchHostNode(), RecordingBirchNode {
    private val state = RecordingNodeState(backend, backend.nextTag("Host"), initialListenersConnected = true)
    override val tag: String get() = state.tag
    override val isDisposed: Boolean get() = state.isDisposed
    override val disposeCount: Int get() = state.disposeCount
    override val listenersConnected: Boolean get() = state.listenersConnected

    override fun onInserted() = state.recordInserted()
    override fun onRemoved() = dispose()
    override fun dispose() = state.dispose {
        spec = null
    }
}

public class RecordingWidgetFactory(
    public val backend: RecordingFakeBackend = RecordingFakeBackend(),
) : WidgetFactory {
    override fun root(): BirchRootNode = RecordingRootFake(backend)
    override fun box(): BirchBoxNode = RecordingBoxFake(backend)
    override fun column(): BirchColumnNode = RecordingColumnFake(backend)
    override fun row(): BirchRowNode = RecordingRowFake(backend)
    override fun scrollColumn(): BirchScrollNode = RecordingScrollFake(backend)
    override fun flowRow(): BirchFlowRowNode = object : BirchFlowRowNode() {}
    override fun flowColumn(): BirchFlowColumnNode = object : BirchFlowColumnNode() {}
    override fun lazyList(): BirchLazyListNode = RecordingLazyListFake(backend)
    override fun text(): BirchTextNode = RecordingTextFake(backend)
    override fun textField(): BirchTextFieldNode = RecordingTextFieldFake(backend)
    override fun button(): BirchButtonNode = RecordingButtonFake(backend)
    override fun switch(): BirchSwitchNode = RecordingSwitchFake(backend)
    override fun checkbox(): BirchCheckboxNode = RecordingCheckboxFake(backend)
    override fun radioButton(): BirchRadioButtonNode = RecordingRadioButtonFake(backend)
    override fun spacer(): BirchSpacerNode = RecordingSpacerFake(backend)
    override fun layout(): BirchLayoutNode = object : BirchLayoutNode() {}
    override fun host(): BirchHostNode = RecordingHostFake(backend)
    override fun dialog(): BirchDialogNode = TestDialogNode()
    override fun bottomSheet(): BirchBottomSheetNode = TestBottomSheetNode()
    override fun popup(): BirchPopupNode = TestPopupNode()
}

/**
 * Harness managing a standalone composition over [RecordingWidgetFactory] with
 * deterministic frame pumping and a strict recomposition frame cap.
 *
 * @param clock frame clock used for recomposition scheduling.
 * @param customFactory factory backing the composition; defaults to a
 *   [RecordingWidgetFactory] over [backend].
 * @param provideLocals when `true` (default) [setContent] provides
 *   [LocalWidgetFactory] and [LocalBirchRoot]; set to `false` for direct-renderer
 *   style tests that must compose without any root/factory providers.
 */
public class RecompositionBudgetHarness(
    public val backend: RecordingFakeBackend = RecordingFakeBackend(),
    public val clock: BudgetFrameClock = BudgetFrameClock(),
    customFactory: RecordingWidgetFactory? = null,
    public val provideLocals: Boolean = true,
) {
    public val factory: RecordingWidgetFactory = customFactory ?: RecordingWidgetFactory(backend)
    public val root: RecordingRootFake = factory.root() as RecordingRootFake
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    private val composition = Composition(BirchApplier(root), recomposer)
    private val notifications = startGlobalSnapshotNotifications(scope)
    private var disposed = false

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
    }

    public fun setContent(content: @Composable @BirchComposable () -> Unit) {
        composition.setContent {
            if (provideLocals) {
                CompositionLocalProvider(
                    LocalWidgetFactory provides factory,
                    LocalBirchRoot provides root,
                ) {
                    content()
                }
            } else {
                content()
            }
        }
    }

    public fun sendFrame() {
        clock.pulseNextFrame()
    }

    public fun pumpFrames(maxFrames: Int = 10): Int {
        var count = 0
        while (clock.hasPendingWaiter) {
            if (count >= maxFrames) {
                throw AssertionError(
                    "Recomposition exceeded frame budget of $maxFrames frames (possible infinite recomposition loop)",
                )
            }
            clock.pulseNextFrame()
            count++
        }
        return count
    }

    public fun dispose() {
        if (disposed) return
        disposed = true
        notifications.dispose()
        try {
            composition.dispose()
        } finally {
            recomposer.cancel()
            scope.cancel()
            root.clearChildren()
            root.dispose()
        }
    }
}
