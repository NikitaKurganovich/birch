package birch.core

import androidx.compose.runtime.MonotonicFrameClock
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.LazyItemSlot
import kotlinx.coroutines.channels.Channel

/** Deterministic frame clock for tests: recomposition resumes on [sendFrame]. */
public class ManualFrameClock : MonotonicFrameClock {
    private val channel = Channel<Long>(Channel.UNLIMITED)

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(channel.receive())

    public suspend fun sendFrame(nanos: Long = 0L) {
        channel.send(nanos)
    }
}

public class TestRootNode : BirchRootNode()
public class TestBoxNode : BirchBoxNode()
public class TestColumnNode : BirchColumnNode()
public class TestRowNode : BirchRowNode()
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
public class TestSpacerNode : BirchSpacerNode()

public class TestWidgetFactory : WidgetFactory {
    override fun root(): BirchRootNode = TestRootNode()
    override fun box(): BirchBoxNode = TestBoxNode()
    override fun column(): BirchColumnNode = TestColumnNode()
    override fun row(): BirchRowNode = TestRowNode()
    override fun scrollColumn(): BirchScrollNode = TestScrollNode()
    override fun lazyList(): BirchLazyListNode = TestLazyListNode()
    override fun text(): BirchTextNode = TestTextNode()
    override fun button(): BirchButtonNode = TestButtonNode()
    override fun switch(): BirchSwitchNode = TestSwitchNode()
    override fun checkbox(): BirchCheckboxNode = TestCheckboxNode()
    override fun radioButton(): BirchRadioButtonNode = TestRadioButtonNode()
    override fun spacer(): BirchSpacerNode = TestSpacerNode()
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
