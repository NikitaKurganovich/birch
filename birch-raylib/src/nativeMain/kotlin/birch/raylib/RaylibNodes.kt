@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
package birch.raylib

import birch.core.BirchBottomSheetNode
import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchCheckboxNode
import birch.core.BirchDialogNode
import birch.core.BirchColumnNode
import birch.core.BirchFlowColumnNode
import birch.core.BirchFlowRowNode
import birch.core.BirchHostNode
import birch.core.BirchLayoutNode
import birch.core.BirchNode
import birch.core.BirchPopupNode
import birch.core.BirchRadioButtonNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchSwitchNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.image.ImageNetworkEngine
import birch.core.image.ImageSource
import birch.core.image.resolveImageNetworkEngine
import birch.core.layout.LayoutSize
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.BirchLazySlotNode
import birch.core.lazy.LazyItemSlot
import birch.core.lazy.LazyListState
import birch.core.lazy.LazyScrollDriver
import birch.core.lazy.LazyViewportWindow
import birch.interop.BirchNativeSlotSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pin
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import kotlin.concurrent.atomics.AtomicReference
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Axis-aligned rect in window pixels, shared by the layout and draw passes, and
 * exposed to [NodePainter] implementations and [RaylibNativeSlot] hosts.
 */
public class Frame(
    public val x: Float,
    public val y: Float,
    public val width: Float,
    public val height: Float,
) {
    public fun contains(px: Float, py: Float): Boolean =
        px >= x && px < x + width && py >= y && py < y + height

    public companion object {
        public val Zero: Frame = Frame(0f, 0f, 0f, 0f)
    }
}

/**
 * Immediate-mode reverse-interop slot hosted inside a Birch raylib tree via
 * `NativeSlot(name)`.
 */
public interface RaylibNativeSlot {
    /** Preferred content size in logical pixels (without Birch modifier padding). */
    public fun measure(): LayoutSize

    /** Draws native raylib primitives inside [bounds] (within the surface's active scissor). */
    public fun draw(bounds: Frame)

    /** Handles pointer/wheel input inside [bounds]; return `true` if consumed. */
    public fun handleInput(
        bounds: Frame,
        mouseX: Float,
        mouseY: Float,
        leftClicked: Boolean,
        wheelX: Float,
        wheelY: Float,
    ): Boolean = false
}

/**
 * Optional [BirchHostNode.spec] payload for direct raylib foreign hosts.
 */
public interface RaylibHostSpec {
    public fun createSlot(): RaylibNativeSlot
}

internal class RaylibSlotRegistry(
    initialSlots: Map<String, RaylibNativeSlot> = emptyMap(),
) {
    private val slots = initialSlots.toMutableMap()

    fun setSlot(name: String, slot: RaylibNativeSlot?) {
        if (slot == null) {
            slots.remove(name)
        } else {
            slots[name] = slot
        }
    }

    fun resolveSlot(name: String): RaylibNativeSlot? = slots[name]

    fun clear() {
        slots.clear()
    }
}

internal class RaylibLifecycleState {
    var isDisposed: Boolean = false
        private set

    fun dispose(onDispose: (() -> Unit)? = null) {
        if (isDisposed) return
        isDisposed = true
        onDispose?.invoke()
    }
}

/**
 * Marker shared by all raylib-backed widget nodes.
 */
internal interface RaylibSceneNode {
    var bounds: Frame
    val isDisposed: Boolean
    fun dispose()
}

internal class RaylibRootNode(
    internal var onDirty: (() -> Unit)? = null,
) : BirchRootNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun onChangesApplied() { onDirty?.invoke() }
    override fun onChildInserted(index: Int, child: BirchNode) { onDirty?.invoke() }
    override fun onChildUpdated(child: BirchNode) { onDirty?.invoke() }
    override fun onChildrenRemoved(index: Int, count: Int) { onDirty?.invoke() }
    override fun onChildrenMoved(from: Int, to: Int, count: Int) { onDirty?.invoke() }
    override fun dispose() = lifecycle.dispose { onDirty = null }
    override fun onRelease() {
        // Host-owned applier root: never dispose on Compose slot release; teardown uses onRemoved/dispose.
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibBoxNode : BirchBoxNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose()
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibColumnNode : BirchColumnNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose()
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibRowNode : BirchRowNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose()
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}


internal class RaylibLayoutNode : BirchLayoutNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose()
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibFlowRowNode : BirchFlowRowNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose()
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibFlowColumnNode : BirchFlowColumnNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose()
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibScrollNode : BirchScrollNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    internal var contentHeight: Float = 0f
    internal var scrollY: Float = 0f
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose()
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibLazySlotNode : BirchLazySlotNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose()
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibLazyListNode : BirchLazyListNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    internal val viewport = LazyViewportWindow()
    private var scrollDriver: LazyScrollDriver? = null
    private var attachedState: LazyListState? = null
    internal var needsRebind: Boolean = true

    override fun createSlotNode(): BirchLazySlotNode = RaylibLazySlotNode()

    override fun onSlotDisposed(slot: LazyItemSlot) {
        (slot.root as? RaylibLazySlotNode)?.dispose()
    }

    override fun onCommitted() {
        needsRebind = true
    }

    internal fun ensureDriverBound() {
        val targetState = state
        if (attachedState === targetState) return
        attachedState?.let { prev -> scrollDriver?.let { prev.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        if (targetState != null) {
            val driver = viewport.createScrollDriver {
                needsRebind = true
            }
            scrollDriver = driver
            attachedState = targetState
            targetState.attachDriver(driver)
        }
    }

    override fun onStateUnbound(previous: LazyListState) {
        if (attachedState === previous) {
            scrollDriver?.let { previous.detachDriver(it) }
            attachedState = null
            scrollDriver = null
        }
    }

    override fun dispose() = lifecycle.dispose {
        attachedState?.let { st -> scrollDriver?.let { st.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        slotManager.disposeAll()
    }

    override fun onRelease() {
        dispose()
        super.onRelease()
    }

    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibTextNode : BirchTextNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose()
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibButtonNode : BirchButtonNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose {
        onClick = {}
    }
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibSwitchNode : BirchSwitchNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose {
        onCheckedChange = null
    }
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibCheckboxNode : BirchCheckboxNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose {
        onCheckedChange = null
    }
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibRadioButtonNode : BirchRadioButtonNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose {
        onClick = null
    }
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}


internal class RaylibImageNode(
    private val renderDispatcher: RaylibFrameDispatcher? = null,
    private val onTextureChanged: (() -> Unit)? = null,
) : birch.core.image.BirchImageNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    internal var texture: kotlinx.cinterop.CValue<raylib.Texture> = kotlinx.cinterop.cValue()
    internal var textureWidth: Int = 0
    internal var textureHeight: Int = 0
    internal var hasTexture: Boolean = false

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    private var generation = 0
    private var deactivated = false
    private var lastLoadedSource: ImageSource? = null
    private var lastLoadedEngine: ImageNetworkEngine? = null
    private var sourceLoaded = false
    private var pendingReloadOnReuse = false
    private val pendingDecoded = AtomicReference<kotlinx.cinterop.CValue<raylib.Image>?>(null)

    private fun clearPendingDecoded() {
        pendingDecoded.exchange(null)?.let { raylib.UnloadImage(it) }
    }

    private fun unloadTexture() {
        if (hasTexture) {
            raylib.UnloadTexture(texture)
            hasTexture = false
            textureWidth = 0
            textureHeight = 0
        }
    }

    internal fun reloadTexture(force: Boolean = false) {
        if (isDisposed || deactivated) return
        val src = source
        val engine = if (src is ImageSource.Remote) resolveImageNetworkEngine(networkEngine) else null
        if (!force && src == lastLoadedSource && engine === lastLoadedEngine) {
            return
        }
        lastLoadedSource = src
        lastLoadedEngine = engine
        sourceLoaded = false
        pendingReloadOnReuse = false
        val myGen = ++generation
        clearPendingDecoded()

        when (src) {
            is ImageSource.LocalFile -> {
                val bytes = readRaylibFileBytes(src.path)
                val tex = if (bytes == null) kotlinx.cinterop.cValue() else loadTextureFromBytes(bytes)
                applyTexture(tex, myGen)
            }
            is ImageSource.Bytes -> {
                val tex = if (src.bytes.isEmpty()) kotlinx.cinterop.cValue() else loadTextureFromBytes(src.bytes)
                applyTexture(tex, myGen)
            }
            is ImageSource.Remote -> {
                scope.launch {
                    try {
                        val bytes = if (engine != null) {
                            birch.core.image.fetchRemoteImageBytes(src, engine)
                        } else {
                            withContext(Dispatchers.IO) {
                                fetchRaylibUriBytes(src.url, src.headers)
                            } ?: ByteArray(0)
                        }
                        if (isDisposed || deactivated || myGen != generation) return@launch
                        val decoded = if (bytes.isEmpty()) null else loadImageFromBytes(bytes)
                        if (isDisposed || deactivated || myGen != generation) {
                            decoded?.let { raylib.UnloadImage(it) }
                            return@launch
                        }
                        if (decoded == null) {
                            val clearTask = Runnable {
                                if (!isDisposed && !deactivated && myGen == generation) {
                                    unloadTexture()
                                    sourceLoaded = true
                                    onTextureChanged?.invoke()
                                }
                            }
                            if (renderDispatcher != null) {
                                renderDispatcher.dispatch(EmptyCoroutineContext, clearTask)
                            } else {
                                clearTask.run()
                            }
                            return@launch
                        }
                        pendingDecoded.exchange(decoded)?.let { stale -> raylib.UnloadImage(stale) }
                        val uploadTask = Runnable {
                            val img = pendingDecoded.exchange(null) ?: return@Runnable
                            try {
                                if (isDisposed || deactivated || myGen != generation) return@Runnable
                                val tex = raylib.LoadTextureFromImage(img)
                                applyTexture(tex, myGen)
                            } finally {
                                raylib.UnloadImage(img)
                            }
                        }
                        if (renderDispatcher != null) {
                            renderDispatcher.dispatch(EmptyCoroutineContext, uploadTask)
                        } else {
                            uploadTask.run()
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        /* keep existing / empty texture */
                    }
                }
            }
        }
    }

    private fun applyTexture(tex: kotlinx.cinterop.CValue<raylib.Texture>, myGen: Int) {
        val id = tex.useContents { id }
        if (myGen != generation || isDisposed || deactivated) {
            if (id != 0u) raylib.UnloadTexture(tex)
            return
        }
        unloadTexture()
        texture = tex
        hasTexture = id != 0u
        textureWidth = tex.useContents { width }
        textureHeight = tex.useContents { height }
        sourceLoaded = true
        onTextureChanged?.invoke()
    }

    override fun onInserted() { reloadTexture(force = false) }
    override fun onUpdated() { reloadTexture(force = false) }

    override fun onDeactivate() {
        deactivated = true
        generation++
        scope.coroutineContext.cancelChildren()
        clearPendingDecoded()
        pendingReloadOnReuse = !sourceLoaded
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        if (!isDisposed && pendingReloadOnReuse) {
            reloadTexture(force = true)
        }
        super.onReuse()
    }

    override fun dispose() = lifecycle.dispose {
        generation++
        scope.cancel()
        clearPendingDecoded()
        unloadTexture()
    }

    override fun onRelease() {
        dispose()
        super.onRelease()
    }

    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibSpacerNode : BirchSpacerNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose()
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibHostNode(
    private val slotRegistry: RaylibSlotRegistry,
) : BirchHostNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private var cachedSpec: RaylibHostSpec? = null
    private var cachedSpecSlot: RaylibNativeSlot? = null

    internal fun activeSlot(): RaylibNativeSlot? = when (val current = spec) {
        is BirchNativeSlotSpec -> slotRegistry.resolveSlot(current.name)
        is RaylibHostSpec -> {
            if (cachedSpec !== current) {
                cachedSpec = current
                cachedSpecSlot = current.createSlot()
            }
            cachedSpecSlot
        }
        else -> null
    }

    override fun dispose() = lifecycle.dispose {
        cachedSpec = null
        cachedSpecSlot = null
    }

    override fun onRelease() {
        dispose()
        super.onRelease()
    }

    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibDialogNode : BirchDialogNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose { onDismissRequest = null }
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

// TODO: Raylib currently renders bottom sheets as a top-layer sheet/popup surface
// without interactive swipe-to-dismiss or draggable detent gestures yet.
internal class RaylibBottomSheetNode : BirchBottomSheetNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose { onDismissRequest = null }
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibPopupNode : BirchPopupNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose { onDismissRequest = null }
    override fun onRelease() {
        dispose()
        super.onRelease()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibWidgetFactory(
    internal val slotRegistry: RaylibSlotRegistry = RaylibSlotRegistry(),
    private val renderDispatcher: RaylibFrameDispatcher? = null,
    private val onLayoutDirty: (() -> Unit)? = null,
) : WidgetFactory {
    val rootNode = RaylibRootNode(onDirty = onLayoutDirty)

    override fun root(): BirchRootNode = rootNode
    override fun box(): BirchBoxNode = RaylibBoxNode()
    override fun column(): BirchColumnNode = RaylibColumnNode()
    override fun row(): BirchRowNode = RaylibRowNode()
    override fun scrollColumn(): BirchScrollNode = RaylibScrollNode()
    override fun layout(): BirchLayoutNode = RaylibLayoutNode()
    override fun flowRow(): BirchFlowRowNode = RaylibFlowRowNode()
    override fun flowColumn(): BirchFlowColumnNode = RaylibFlowColumnNode()
    override fun lazyList(): BirchLazyListNode = RaylibLazyListNode()
    override fun text(): BirchTextNode = RaylibTextNode()
    override fun button(): BirchButtonNode = RaylibButtonNode()
    override fun switch(): BirchSwitchNode = RaylibSwitchNode()
    override fun checkbox(): BirchCheckboxNode = RaylibCheckboxNode()
    override fun radioButton(): BirchRadioButtonNode = RaylibRadioButtonNode()
    override fun spacer(): BirchSpacerNode = RaylibSpacerNode()
    override fun host(): BirchHostNode = RaylibHostNode(slotRegistry)
    override fun dialog(): BirchDialogNode = RaylibDialogNode()
    override fun bottomSheet(): BirchBottomSheetNode = RaylibBottomSheetNode()
    override fun popup(): BirchPopupNode = RaylibPopupNode()
    override fun image(): birch.core.image.BirchImageNode = RaylibImageNode(renderDispatcher, onLayoutDirty)
}

private inline fun readOwnedNativeBytes(
    block: (kotlinx.cinterop.CPointer<IntVar>) -> kotlinx.cinterop.CPointer<UByteVar>?,
): ByteArray? = memScoped {
    val len = alloc<IntVar>()
    val ptr = block(len.ptr) ?: return null
    try {
        val size = len.value
        if (size <= 0) null else ptr.reinterpret<ByteVar>().readBytes(size)
    } finally {
        raylib.birch_raylib_free_bytes(ptr)
    }
}

internal fun readRaylibFileBytes(path: String): ByteArray? =
    if (path.isEmpty()) null else readOwnedNativeBytes { lenPtr ->
        raylib.birch_raylib_read_file_bytes(path, lenPtr)
    }

internal fun fetchRaylibUriBytes(
    uri: String,
    headers: Map<String, String> = emptyMap(),
): ByteArray? {
    if (uri.isEmpty()) return null
    return memScoped {
        val headerList = headers.entries.map { (k, v) -> "$k: $v" }
        val headerPtrs = if (headerList.isNotEmpty()) {
            allocArray<CPointerVar<ByteVar>>(headerList.size).apply {
                for (i in headerList.indices) {
                    this[i] = headerList[i].cstr.ptr
                }
            }
        } else {
            null
        }
        readOwnedNativeBytes { lenPtr ->
            raylib.birch_raylib_fetch_uri_bytes(uri, headerPtrs, headerList.size, lenPtr)
        }
    }
}

internal fun loadImageFromBytes(bytes: ByteArray): kotlinx.cinterop.CValue<raylib.Image>? {
    if (bytes.isEmpty()) return null
    val image = memScoped {
        val pinned = bytes.pin()
        try {
            raylib.birch_raylib_load_image_from_memory(
                detectImageExtension(bytes),
                pinned.addressOf(0).reinterpret(),
                bytes.size,
            )
        } finally {
            pinned.unpin()
        }
    }
    return image.takeIf { it.useContents { data != null && width > 0 && height > 0 } }
}

internal fun loadTextureFromBytes(bytes: ByteArray): kotlinx.cinterop.CValue<raylib.Texture> {
    val image = loadImageFromBytes(bytes) ?: return kotlinx.cinterop.cValue()
    return try {
        raylib.LoadTextureFromImage(image)
    } finally {
        raylib.UnloadImage(image)
    }
}

internal fun detectImageExtension(b: ByteArray): String = when {
    b.size >= 4 && b[0] == 0x89.toByte() && b[1] == 0x50.toByte() && b[2] == 0x4E.toByte() && b[3] == 0x47.toByte() -> ".png"
    b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte() -> ".jpg"
    b.size >= 6 && b[0] == 0x47.toByte() && b[1] == 0x49.toByte() && b[2] == 0x46.toByte() -> ".gif"
    b.size >= 2 && b[0] == 0x42.toByte() && b[1] == 0x4D.toByte() -> ".bmp"
    b.size >= 12 && b[0] == 0x52.toByte() && b[1] == 0x49.toByte() && b[2] == 0x46.toByte() && b[8] == 0x57.toByte() -> ".webp"
    else -> ".png"
}
