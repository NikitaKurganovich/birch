@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package birch.gtk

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
import birch.interop.BirchNativeSlotSpec
import birch.core.layout.FlexLiteLayoutEngine
import birch.core.layout.LayoutMeasurer
import birch.core.layout.LayoutRect
import birch.core.layout.LayoutResult
import birch.core.layout.LayoutSize
import birch.core.layout.scaleElement
import birch.core.layout.toLayoutSpec
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.BirchLazySlotNode
import birch.core.lazy.LazyItemSlot
import birch.core.lazy.LazyListState
import birch.core.lazy.LazyScrollDriver
import birch.core.lazy.LazyViewportWindow
import birch.core.style.StyleSpec
import birch.core.ui.Alignment
import birch.core.ui.Arrangement
import birch.core.ui.Orientation
import birch.core.ui.TextAlign
import birch.gtk.cinterop.GtkWidget
import birch.gtk.cinterop.birch_gtk_box_insert_after
import birch.gtk.cinterop.birch_gtk_box_remove
import birch.gtk.cinterop.birch_gtk_box_reorder_after
import birch.gtk.cinterop.birch_gtk_button_new
import birch.gtk.cinterop.birch_gtk_button_on_clicked
import birch.gtk.cinterop.birch_gtk_button_set_child
import birch.gtk.cinterop.birch_gtk_check_button_get_active
import birch.gtk.cinterop.birch_gtk_check_button_new
import birch.gtk.cinterop.birch_gtk_check_button_on_toggled
import birch.gtk.cinterop.birch_gtk_check_button_set_active
import birch.gtk.cinterop.birch_gtk_check_button_set_group
import birch.gtk.cinterop.birch_gtk_container_clear_callbacks
import birch.gtk.cinterop.birch_gtk_container_new
import birch.gtk.cinterop.birch_gtk_hbox_new
import birch.gtk.cinterop.birch_gtk_label_new
import birch.gtk.cinterop.birch_gtk_label_set_align
import birch.gtk.cinterop.birch_gtk_label_set_text
import birch.gtk.cinterop.birch_gtk_label_set_wrap
import birch.gtk.cinterop.birch_gtk_object_ref_sink
import birch.gtk.cinterop.birch_gtk_object_unref
import birch.gtk.cinterop.birch_gtk_scrolled_window_disconnect_hscroll
import birch.gtk.cinterop.birch_gtk_scrolled_window_disconnect_vscroll
import birch.gtk.cinterop.birch_gtk_scrolled_window_get_hscroll
import birch.gtk.cinterop.birch_gtk_scrolled_window_get_vscroll
import birch.gtk.cinterop.birch_gtk_scrolled_window_new
import birch.gtk.cinterop.birch_gtk_scrolled_window_on_hscroll_changed
import birch.gtk.cinterop.birch_gtk_scrolled_window_on_vscroll_changed
import birch.gtk.cinterop.birch_gtk_scrolled_window_set_child
import birch.gtk.cinterop.birch_gtk_scrolled_window_set_hscroll
import birch.gtk.cinterop.birch_gtk_scrolled_window_set_policy
import birch.gtk.cinterop.birch_gtk_scrolled_window_set_vscroll
import birch.gtk.cinterop.birch_gtk_signal_disconnect
import birch.gtk.cinterop.birch_gtk_switch_new
import birch.gtk.cinterop.birch_gtk_switch_on_state_set
import birch.gtk.cinterop.birch_gtk_switch_set_active
import birch.gtk.cinterop.birch_gtk_widget_add_css_class
import birch.gtk.cinterop.birch_gtk_widget_allocate_child
import birch.gtk.cinterop.birch_gtk_widget_get_height
import birch.gtk.cinterop.birch_gtk_widget_get_parent
import birch.gtk.cinterop.birch_gtk_widget_get_width
import birch.gtk.cinterop.birch_gtk_widget_measure
import birch.gtk.cinterop.birch_gtk_widget_queue_allocate
import birch.gtk.cinterop.birch_gtk_widget_queue_resize
import birch.gtk.cinterop.birch_gtk_widget_remove_css_class
import birch.gtk.cinterop.birch_gtk_widget_set_align
import birch.gtk.cinterop.birch_gtk_widget_set_name
import birch.gtk.cinterop.birch_gtk_widget_set_opacity
import birch.gtk.cinterop.birch_gtk_widget_set_overflow_hidden
import birch.gtk.cinterop.birch_gtk_widget_set_sensitive
import birch.gtk.cinterop.birch_gtk_widget_insert_after
import birch.gtk.cinterop.birch_gtk_widget_unparent
import kotlinx.cinterop.COpaquePointer
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.value
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.reflect.KClass

private val globalGtkNodeId = AtomicLong(1L)

internal fun nextGlobalGtkNodeId(): Long = globalGtkNodeId.fetchAndAdd(1L)

/**
 * Imperative lifecycle delegate for foreign UI mounted inside a [BirchHostNode]
 * on GTK4 (`birch-gtk`).
 */
public interface GtkHostDelegate {
    public fun mount(container: CPointer<GtkWidget>, node: BirchHostNode)
    public fun update(container: CPointer<GtkWidget>, node: BirchHostNode)
    public fun unmount(container: CPointer<GtkWidget>, node: BirchHostNode)
}

/**
 * Payload assigned to [BirchHostNode.spec] on GTK4 hosts.
 */
public interface GtkHostSpec {
    public fun createDelegate(): GtkHostDelegate
}

/**
 * Registry holding host-supplied `GtkWidget*` slots for an embedded [BirchGtkHost].
 * Acquires a strong reference via `g_object_ref_sink` on store and releases it on replace/clear.
 */
internal class GtkSlotRegistry(
    initialSlots: Map<String, CPointer<GtkWidget>> = emptyMap(),
) {
    private val widgets = mutableMapOf<String, CPointer<GtkWidget>>()
    private val listeners = mutableMapOf<String, MutableList<() -> Unit>>()

    init {
        for ((name, widget) in initialSlots) {
            setSlot(name, widget)
        }
    }

    fun resolveWidget(name: String): CPointer<GtkWidget>? = widgets[name]

    fun setSlot(name: String, widget: CPointer<GtkWidget>?) {
        val prev = widgets.remove(name)
        if (widget != null) {
            @Suppress("UNCHECKED_CAST")
            val sunk = birch_gtk_object_ref_sink(widget) as CPointer<GtkWidget>
            widgets[name] = sunk
        }
        if (prev != null) {
            if (birch_gtk_widget_get_parent(prev) != null) {
                birch_gtk_widget_unparent(prev)
            }
            birch_gtk_object_unref(prev)
        }
        listeners[name]?.toList()?.forEach { it() }
    }

    fun addListener(name: String, listener: () -> Unit): () -> Unit {
        val list = listeners.getOrPut(name) { mutableListOf() }
        list.add(listener)
        return { list.remove(listener) }
    }

    fun clear() {
        for ((_, widget) in widgets) {
            if (birch_gtk_widget_get_parent(widget) != null) {
                birch_gtk_widget_unparent(widget)
            }
            birch_gtk_object_unref(widget)
        }
        widgets.clear()
        listeners.clear()
    }
}

private const val MAX_GTK_CANVAS_EXTENT = 4_000_000
private const val GTK_POLICY_NEVER = 0
private const val GTK_POLICY_AUTOMATIC = 1

private val gtkMeasureCallback = staticCFunction {
    _: CPointer<GtkWidget>?,
    orientation: Int,
    forSize: Int,
    minOut: CPointer<IntVar>?,
    natOut: CPointer<IntVar>?,
    userData: COpaquePointer?,
    ->
    val handler = userData?.asStableRef<GtkLayoutDelegate>()?.get()
    if (handler != null) {
        handler.onMeasure(orientation, forSize, minOut, natOut)
    } else {
        if (minOut != null) minOut.pointed.value = 0
        if (natOut != null) natOut.pointed.value = 0
    }
}

private val gtkAllocateCallback = staticCFunction {
    _: CPointer<GtkWidget>?,
    width: Int,
    height: Int,
    userData: COpaquePointer?,
    ->
    val handler = userData?.asStableRef<GtkLayoutDelegate>()?.get()
    handler?.onAllocate(width, height)
    Unit
}

private val gtkVoidDisposeCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<Any>()?.dispose()
    Unit
}

private val gtkButtonClickedCallback = staticCFunction { ptr: COpaquePointer? ->
    val node = ptr?.asStableRef<GtkButtonNode>()?.get()
    if (node != null && node.enabled) {
        node.onClick()
    }
}

private val gtkSwitchStateSetCallback = staticCFunction { state: Int, ptr: COpaquePointer? ->
    val node = ptr?.asStableRef<GtkSwitchNode>()?.get() ?: return@staticCFunction 0
    if (node.syncing) return@staticCFunction 0
    val desired = state != 0
    node.syncActive(node.checked)
    if (node.enabled) {
        node.onCheckedChange?.invoke(desired)
    }
    1
}

private val gtkCheckboxToggledCallback = staticCFunction { ptr: COpaquePointer? ->
    val node = ptr?.asStableRef<GtkCheckboxNode>()?.get() ?: return@staticCFunction
    if (node.syncing) return@staticCFunction
    val desired = birch_gtk_check_button_get_active(node.widget) != 0
    node.syncActive(node.checked)
    if (node.enabled) {
        node.onCheckedChange?.invoke(desired)
    }
}

private val gtkRadioToggledCallback = staticCFunction { ptr: COpaquePointer? ->
    val node = ptr?.asStableRef<GtkRadioButtonNode>()?.get() ?: return@staticCFunction
    if (node.syncing) return@staticCFunction
    if (birch_gtk_check_button_get_active(node.widget) != 0) {
        node.syncSelected(node.selected)
        if (node.enabled) {
            node.onClick?.invoke()
        }
    }
}

private val gtkLazyVScrollChangedCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<GtkLazyListNode>()?.get()?.onNativeScrollChanged(isVerticalSignal = true)
    Unit
}

private val gtkLazyHScrollChangedCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<GtkLazyListNode>()?.get()?.onNativeScrollChanged(isVerticalSignal = false)
    Unit
}

private interface GtkLayoutDelegate {
    fun onMeasure(orientation: Int, forSize: Int, minOut: CPointer<IntVar>?, natOut: CPointer<IntVar>?)
    fun onAllocate(width: Int, height: Int)
}

internal interface GtkWidgetNode {
    val widget: CPointer<GtkWidget>
    val nodeId: Long
    val isDisposed: Boolean
    fun disposePeer()
}

internal class GtkHostContext(
    val styleSheets: GtkStyleSheetManager,
    private val onTreeDirty: () -> Unit,
    val slotRegistry: GtkSlotRegistry = GtkSlotRegistry(),
) {
    val sessionId: Long get() = styleSheets.sessionId
    val layoutEngine: FlexLiteLayoutEngine = FlexLiteLayoutEngine()
    var layoutResult: LayoutResult = LayoutResult(emptyMap(), emptyMap())
    private var layoutDirty: Boolean = false
    private var rootWidget: CPointer<GtkWidget>? = null
    private val scrollPanes = LinkedHashSet<CPointer<GtkWidget>>()
    private val lazyLists = LinkedHashSet<GtkLazyListNode>()

    val measurer: LayoutMeasurer = object : LayoutMeasurer {
        override fun measureText(node: BirchTextNode): LayoutSize {
            val gtkNode = node as? GtkTextNode ?: return LayoutSize.Zero
            return measureGtkWidget(gtkNode.widget, -1)
        }

        override fun measureNativeOuter(node: BirchNode): LayoutSize? = when (node) {
            is GtkTextNode -> {
                val explicitW = node.modifier.toLayoutSpec().width?.roundToInt()
                measureGtkWidget(node.widget, explicitW ?: -1)
            }
            is GtkButtonNode -> {
                val explicitW = node.modifier.toLayoutSpec().width?.roundToInt()
                measureGtkWidget(node.widget, explicitW ?: -1)
            }
            is GtkSwitchNode -> {
                val explicitW = node.modifier.toLayoutSpec().width?.roundToInt()
                measureGtkWidget(node.widget, explicitW ?: -1)
            }
            is GtkCheckboxNode -> {
                val explicitW = node.modifier.toLayoutSpec().width?.roundToInt()
                measureGtkWidget(node.widget, explicitW ?: -1)
            }
            is GtkRadioButtonNode -> {
                val explicitW = node.modifier.toLayoutSpec().width?.roundToInt()
                measureGtkWidget(node.widget, explicitW ?: -1)
            }
            is GtkImageNode -> {
                val explicitW = node.modifier.toLayoutSpec().width?.roundToInt()
                measureGtkWidget(node.widget, explicitW ?: -1)
            }
            is GtkHostNode -> node.measureNativeOuter()
            else -> null
        }
    }

    fun attachRootWidget(widget: CPointer<GtkWidget>) {
        rootWidget = widget
    }

    fun clearLayoutCache() {
        layoutResult = LayoutResult(emptyMap(), emptyMap())
    }

    fun detachRootWidget() {
        rootWidget = null
        clearLayoutCache()
    }

    fun registerScrollPane(pane: CPointer<GtkWidget>) {
        scrollPanes.add(pane)
    }

    fun unregisterScrollPane(pane: CPointer<GtkWidget>) {
        scrollPanes.remove(pane)
    }

    fun registerLazyList(node: GtkLazyListNode) {
        lazyLists.add(node)
    }

    fun unregisterLazyList(node: GtkLazyListNode) {
        lazyLists.remove(node)
    }

    fun nextNodeId(): Long = nextGlobalGtkNodeId()

    fun markDirty(needsLayout: Boolean = true) {
        if (needsLayout) layoutDirty = true
        onTreeDirty()
    }

    fun flushPendingUpdates(): Boolean {
        var lazySynced = false
        for (lazy in lazyLists.toList()) {
            if (lazy.syncIfDirty()) lazySynced = true
        }
        val cssChanged = styleSheets.flush()
        val hadLayoutDirty = layoutDirty
        layoutDirty = false
        if (cssChanged || hadLayoutDirty) {
            for (pane in scrollPanes) {
                birch_gtk_widget_queue_resize(pane)
            }
            rootWidget?.let { root ->
                if (cssChanged) birch_gtk_widget_queue_resize(root)
                else birch_gtk_widget_queue_allocate(root)
            }
        }
        return lazySynced || cssChanged || hadLayoutDirty
    }

    internal fun measureGtkWidget(widget: CPointer<GtkWidget>, explicitForWidth: Int): LayoutSize = memScoped {
        val minW = alloc<IntVar>()
        val natW = alloc<IntVar>()
        val minH = alloc<IntVar>()
        val natH = alloc<IntVar>()
        birch_gtk_widget_measure(widget, 0, -1, minW.ptr, natW.ptr)
        val widthForHeight = if (explicitForWidth >= 0) maxOf(explicitForWidth, minW.value) else natW.value
        birch_gtk_widget_measure(widget, 1, widthForHeight, minH.ptr, natH.ptr)
        LayoutSize(natW.value.toFloat(), natH.value.toFloat())
    }
}

private fun sinkWidget(raw: CPointer<GtkWidget>?, nodeId: Long, vararg classes: String): CPointer<GtkWidget> {
    @Suppress("UNCHECKED_CAST")
    val sunk = birch_gtk_object_ref_sink(raw) as CPointer<GtkWidget>
    birch_gtk_widget_set_name(sunk, "birch-n$nodeId")
    for (cssClass in classes) {
        birch_gtk_widget_add_css_class(sunk, cssClass)
    }
    return sunk
}

private fun syncContainerPeer(
    node: BirchNode,
    nodeId: Long,
    widget: CPointer<GtkWidget>,
    style: StyleSpec,
    ctx: GtkHostContext,
) {
    birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
    val hasClipRadius = (style.cornerRadius?.value ?: 0f) > 0f
    birch_gtk_widget_set_overflow_hidden(widget, if (hasClipRadius) 1 else 0)
    val rule = buildNodeRuleCss(
        nodeId = nodeId,
        style = style,
        nodeTextStyle = null,
        modifier = node.modifier,
        emitModifierPadding = false,
    )
    ctx.styleSheets.setNodeRule(nodeId, rule)
    ctx.markDirty()
}

private fun allocateChildren(
    children: List<BirchNode>,
    parentOriginX: Float,
    parentOriginY: Float,
    result: LayoutResult,
) {
    for (child in children) {
        val childWidget = (child as? GtkWidgetNode)?.widget ?: continue
        val childRect = result.rectOf(child)
        val scale = child.scaleElement()
        birch_gtk_widget_allocate_child(
            childWidget,
            childRect.x - parentOriginX,
            childRect.y - parentOriginY,
            childRect.width,
            childRect.height,
            scale?.scaleX ?: 1f,
            scale?.scaleY ?: 1f,
        )
    }
}

private class GtkContainerDelegate(
    private val host: BirchNode,
    private val isRoot: Boolean,
    private val ctx: GtkHostContext,
) : GtkLayoutDelegate {

    override fun onMeasure(
        orientation: Int,
        forSize: Int,
        minOut: CPointer<IntVar>?,
        natOut: CPointer<IntVar>?,
    ) {
        if (isRoot) {
            if (minOut != null) minOut.pointed.value = 0
            if (natOut != null) natOut.pointed.value = 0
            return
        }
        val size = ctx.layoutEngine.measureOuterSize(host, ctx.measurer)
        val dim = ceil(if (orientation == 0) size.width else size.height).toInt().coerceAtLeast(0)
        if (minOut != null) minOut.pointed.value = 0
        if (natOut != null) natOut.pointed.value = dim
    }

    override fun onAllocate(width: Int, height: Int) {
        val w = width.toFloat().coerceAtLeast(0f)
        val h = height.toFloat().coerceAtLeast(0f)
        if (isRoot) {
            val result = ctx.layoutEngine.layout(host, w, h, ctx.measurer)
            ctx.layoutResult = result
            allocateChildren(host.children, 0f, 0f, result)
            return
        }

        val cached = ctx.layoutResult.bounds[host]
        val useCached = cached != null &&
            cached.width.roundToInt() == width &&
            cached.height.roundToInt() == height
        if (useCached) {
            allocateChildren(host.children, cached.x, cached.y, ctx.layoutResult)
        } else {
            val subResult = ctx.layoutEngine.layoutSubtree(
                host,
                LayoutRect(0f, 0f, w, h),
                ctx.measurer,
            )
            allocateChildren(host.children, 0f, 0f, subResult)
        }
    }
}

private class GtkContainerHelper(
    host: BirchNode,
    isRoot: Boolean,
    private val ctx: GtkHostContext,
    override val nodeId: Long,
    vararg classes: String,
) : GtkWidgetNode {
    private val delegate = GtkContainerDelegate(host, isRoot, ctx)
    private var delegateRef: StableRef<GtkLayoutDelegate>? = StableRef.create(delegate)
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(gtkMeasureCallback, gtkAllocateCallback, delegateRef!!.asCPointer()),
        nodeId,
        *classes,
    )
    private val attachedChildren = mutableListOf<GtkWidgetNode>()
    private var disposed = false
    override val isDisposed: Boolean get() = disposed

    fun onChildInserted(index: Int, child: BirchNode) {
        if (disposed) return
        val childNode = child as? GtkWidgetNode ?: return
        val prev = if (index > 0) attachedChildren[index - 1].widget else null
        birch_gtk_widget_insert_after(childNode.widget, widget, prev)
        attachedChildren.add(index, childNode)
        ctx.markDirty()
    }

    fun onChildrenRemoved(index: Int, count: Int) {
        if (disposed || count <= 0) return
        val end = (index + count).coerceAtMost(attachedChildren.size)
        for (i in index until end) {
            val child = attachedChildren[i]
            if (!child.isDisposed) {
                birch_gtk_widget_unparent(child.widget)
            }
        }
        attachedChildren.subList(index, end).clear()
        ctx.clearLayoutCache()
        ctx.markDirty()
    }

    fun onChildrenMoved(from: Int, to: Int, count: Int) {
        if (disposed || from == to || count <= 0) return
        val moved = attachedChildren.subList(from, from + count).toList()
        attachedChildren.subList(from, from + count).clear()
        attachedChildren.addAll(to, moved)
        var prev: CPointer<GtkWidget>? = if (to > 0) attachedChildren[to - 1].widget else null
        for (child in moved) {
            birch_gtk_widget_insert_after(child.widget, widget, prev)
            prev = child.widget
        }
        ctx.markDirty()
    }

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ctx.styleSheets.setNodeRule(nodeId, null)
        birch_gtk_container_clear_callbacks(widget)
        for (child in attachedChildren) {
            if (!child.isDisposed) {
                birch_gtk_widget_unparent(child.widget)
            }
        }
        attachedChildren.clear()
        birch_gtk_widget_unparent(widget)
        delegateRef?.let { it.dispose() }
        delegateRef = null
        birch_gtk_object_unref(widget)
    }
}

internal class GtkRootNode(private val ctx: GtkHostContext) : BirchRootNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(
        this,
        isRoot = true,
        ctx = ctx,
        nodeId = nodeId,
        "birch-root",
        "birch-s${ctx.sessionId}",
    )
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    init {
        ctx.attachRootWidget(widget)
    }

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRemoved() = disposePeer()
    override fun disposePeer() {
        ctx.detachRootWidget()
        helper.disposePeer()
    }
}

internal class GtkBoxNode(private val ctx: GtkHostContext) : BirchBoxNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = false, ctx = ctx, nodeId = nodeId, "birch-box")
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
}

internal class GtkColumnNode(private val ctx: GtkHostContext) : BirchColumnNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = false, ctx = ctx, nodeId = nodeId, "birch-column")
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
}

internal class GtkRowNode(private val ctx: GtkHostContext) : BirchRowNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = false, ctx = ctx, nodeId = nodeId, "birch-row")
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
}


internal class GtkLayoutNode(private val ctx: GtkHostContext) : BirchLayoutNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = false, ctx = ctx, nodeId = nodeId, "birch-layout")
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
}

internal class GtkFlowRowNode(private val ctx: GtkHostContext) : BirchFlowRowNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = false, ctx = ctx, nodeId = nodeId, "birch-flow-row")
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
}

internal class GtkFlowColumnNode(private val ctx: GtkHostContext) : BirchFlowColumnNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = false, ctx = ctx, nodeId = nodeId, "birch-flow-column")
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
}

internal class GtkScrollNode(private val ctx: GtkHostContext) : BirchScrollNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val paneNodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_scrolled_window_new(),
        nodeId,
        "birch-scroll",
        "birch-column",
    )

    private val paneDelegate = object : GtkLayoutDelegate {
        override fun onMeasure(
            orientation: Int,
            forSize: Int,
            minOut: CPointer<IntVar>?,
            natOut: CPointer<IntVar>?,
        ) {
            if (orientation == 0) {
                val ownWidth = ctx.layoutResult.bounds[this@GtkScrollNode]?.width
                    ?: ctx.layoutEngine.measureOuterSize(this@GtkScrollNode, ctx.measurer).width
                val w = ceil(ownWidth).toInt().coerceAtLeast(0)
                if (minOut != null) minOut.pointed.value = 0
                if (natOut != null) natOut.pointed.value = w
                return
            }
            val vpWidth = if (forSize >= 0) {
                forSize.toFloat()
            } else {
                ctx.layoutResult.bounds[this@GtkScrollNode]?.width
                    ?: ctx.layoutEngine.measureOuterSize(this@GtkScrollNode, ctx.measurer).width
            }
            val pad = modifier.toLayoutSpec().padding
            val sub = ctx.layoutEngine.layoutSubtree(
                this@GtkScrollNode,
                LayoutRect(0f, 0f, vpWidth.coerceAtLeast(0f), 0f),
                ctx.measurer,
            )
            val totalH = ceil(sub.contentHeightOf(this@GtkScrollNode) + pad.vertical).toInt().coerceAtLeast(0)
            if (minOut != null) minOut.pointed.value = totalH
            if (natOut != null) natOut.pointed.value = totalH
        }

        override fun onAllocate(width: Int, height: Int) {
            val w = width.toFloat().coerceAtLeast(0f)
            val h = height.toFloat().coerceAtLeast(0f)
            val sub = ctx.layoutEngine.layoutSubtree(
                this@GtkScrollNode,
                LayoutRect(0f, 0f, w, h),
                ctx.measurer,
            )
            allocateChildren(children, 0f, 0f, sub)
        }
    }

    private var paneRef: StableRef<GtkLayoutDelegate>? = StableRef.create(paneDelegate)
    private val contentPane: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(gtkMeasureCallback, gtkAllocateCallback, paneRef!!.asCPointer()),
        paneNodeId,
        "birch-scroll-content",
    )
    private val attachedChildren = mutableListOf<GtkWidgetNode>()
    private var disposed = false
    override val isDisposed: Boolean get() = disposed

    init {
        ctx.registerScrollPane(contentPane)
        birch_gtk_scrolled_window_set_child(widget, contentPane)
    }

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()

    override fun onChildInserted(index: Int, child: BirchNode) {
        if (disposed) return
        val childNode = child as? GtkWidgetNode ?: return
        val prev = if (index > 0) attachedChildren[index - 1].widget else null
        birch_gtk_widget_insert_after(childNode.widget, contentPane, prev)
        attachedChildren.add(index, childNode)
        ctx.markDirty()
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        if (disposed || count <= 0) return
        val end = (index + count).coerceAtMost(attachedChildren.size)
        for (i in index until end) {
            val child = attachedChildren[i]
            if (!child.isDisposed) {
                birch_gtk_widget_unparent(child.widget)
            }
        }
        attachedChildren.subList(index, end).clear()
        ctx.clearLayoutCache()
        ctx.markDirty()
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        if (disposed || from == to || count <= 0) return
        val moved = attachedChildren.subList(from, from + count).toList()
        attachedChildren.subList(from, from + count).clear()
        attachedChildren.addAll(to, moved)
        var prev: CPointer<GtkWidget>? = if (to > 0) attachedChildren[to - 1].widget else null
        for (child in moved) {
            birch_gtk_widget_insert_after(child.widget, contentPane, prev)
            prev = child.widget
        }
        ctx.markDirty()
    }

    override fun onRemoved() = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ctx.styleSheets.setNodeRule(nodeId, null)
        ctx.unregisterScrollPane(contentPane)
        birch_gtk_container_clear_callbacks(contentPane)
        for (child in attachedChildren) {
            if (!child.isDisposed) {
                birch_gtk_widget_unparent(child.widget)
            }
        }
        attachedChildren.clear()
        birch_gtk_scrolled_window_set_child(widget, null)
        paneRef?.let { it.dispose() }
        paneRef = null
        birch_gtk_object_unref(contentPane)
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkLazySlotNode(
    private val ctx: GtkHostContext,
    private val onContentChanged: () -> Unit,
) : BirchLazySlotNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = false, ctx = ctx, nodeId = nodeId, "birch-lazy-item")
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)

    override fun onUpdated() {
        syncContainerPeer(this, nodeId, widget, style, ctx)
        onContentChanged()
    }

    override fun onSlotContentChanged() = onContentChanged()

    override fun onChildUpdated(child: BirchNode) {
        ctx.markDirty()
        super.onChildUpdated(child)
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        helper.onChildInserted(index, child)
        super.onChildInserted(index, child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        helper.onChildrenRemoved(index, count)
        super.onChildrenRemoved(index, count)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        helper.onChildrenMoved(from, to, count)
        super.onChildrenMoved(from, to, count)
    }

    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
}

internal class GtkLazyListNode(private val ctx: GtkHostContext) : BirchLazyListNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val paneNodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_scrolled_window_new(),
        nodeId,
        "birch-lazy-list",
        "birch-lazy-vertical",
        "birch-column",
    )

    internal val viewport: LazyViewportWindow = LazyViewportWindow()
    private var scrollDriver: LazyScrollDriver? = null
    private var attachedState: LazyListState? = null
    private var vscrollHandlerId: ULong = 0uL
    private var hscrollHandlerId: ULong = 0uL
    private var applyingProgrammaticScroll: Boolean = false
    private var pendingNativeScroll: Float? = null
    private var isSyncingSlots: Boolean = false
    private var slotsNeedSync: Boolean = true
    private var committed: Boolean = false
    private var lastViewportWidth: Float = 0f
    private var lastViewportHeight: Float = 0f
    private var lastReportedContentMain: Float = -1f
    private var appliedOrientation: Orientation = Orientation.Vertical
    private var disposed: Boolean = false
    override val isDisposed: Boolean get() = disposed

    private val paneDelegate = object : GtkLayoutDelegate {
        override fun onMeasure(
            orientation: Int,
            forSize: Int,
            minOut: CPointer<IntVar>?,
            natOut: CPointer<IntVar>?,
        ) {
            val pad = modifier.toLayoutSpec().padding
            val isVertical = this@GtkLazyListNode.orientation == Orientation.Vertical
            val measuringMainAxis = (orientation == 1 && isVertical) || (orientation == 0 && !isVertical)
            if (measuringMainAxis) {
                val mainPad = if (isVertical) pad.vertical else pad.horizontal
                val totalMain = ceil(viewport.totalContentSize() + mainPad)
                    .toInt()
                    .coerceIn(0, MAX_GTK_CANVAS_EXTENT)
                if (minOut != null) minOut.pointed.value = totalMain
                if (natOut != null) natOut.pointed.value = totalMain
            } else {
                val vp = resolveViewportOuterSize()
                val crossVp = if (isVertical) {
                    if (forSize >= 0) forSize.toFloat() else vp.width
                } else {
                    if (forSize >= 0) forSize.toFloat() else vp.height
                }
                val natCross = ceil(crossVp).toInt().coerceAtLeast(0)
                if (minOut != null) minOut.pointed.value = 0
                if (natOut != null) natOut.pointed.value = natCross
            }
        }

        override fun onAllocate(width: Int, height: Int) {
            if (disposed) return
            val isVertical = this@GtkLazyListNode.orientation == Orientation.Vertical
            if (isVertical) {
                if (width > 0) lastViewportWidth = width.toFloat()
            } else {
                if (height > 0) lastViewportHeight = height.toFloat()
            }

            val pad = modifier.toLayoutSpec().padding
            val vpOuter = resolveViewportOuterSize()
            val innerWidth = (vpOuter.width - pad.horizontal).coerceAtLeast(0f)
            val innerHeight = (vpOuter.height - pad.vertical).coerceAtLeast(0f)
            val innerMain = if (isVertical) innerHeight else innerWidth
            val innerCross = if (isVertical) innerWidth else innerHeight

            if (width > 0 && height > 0) {
                pendingNativeScroll?.let { target ->
                    pendingNativeScroll = null
                    tryApplyNativeScroll(target)
                }
            }

            if (innerMain > 0f && abs(innerMain - viewport.viewportSize) >= 1f) {
                slotsNeedSync = true
                ctx.markDirty()
            }

            val alignment = (arrangement as? Arrangement.SpacedBy)?.alignment ?: this@GtkLazyListNode.alignment
            for (slot in activeSlotsInOrder()) {
                val slotNode = slot.root as? GtkLazySlotNode ?: continue
                if (slotNode.isDisposed) continue
                if (birch_gtk_widget_get_parent(slotNode.widget) != contentPane) continue
                val size = ctx.layoutEngine.measureOuterSize(slotNode, ctx.measurer)
                val mainOffset = viewport.offsetOf(slot.index)
                val mainSize = if (isVertical) size.height else size.width
                val crossChild = if (isVertical) size.width else size.height
                val crossSize = if (alignment == Alignment.Fill) innerCross else crossChild
                val crossOffset = when (alignment) {
                    Alignment.Fill, Alignment.Start -> 0f
                    Alignment.Center -> (innerCross - crossChild) / 2f
                    Alignment.End -> innerCross - crossChild
                }
                val scale = slotNode.scaleElement()
                if (isVertical) {
                    birch_gtk_widget_allocate_child(
                        slotNode.widget,
                        pad.left + crossOffset,
                        pad.top + mainOffset,
                        crossSize,
                        mainSize,
                        scale?.scaleX ?: 1f,
                        scale?.scaleY ?: 1f,
                    )
                } else {
                    birch_gtk_widget_allocate_child(
                        slotNode.widget,
                        pad.left + mainOffset,
                        pad.top + crossOffset,
                        mainSize,
                        crossSize,
                        scale?.scaleX ?: 1f,
                        scale?.scaleY ?: 1f,
                    )
                }
            }
        }
    }

    private var paneRef: StableRef<GtkLayoutDelegate>? = StableRef.create(paneDelegate)
    internal val contentPane: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(gtkMeasureCallback, gtkAllocateCallback, paneRef!!.asCPointer()),
        paneNodeId,
        "birch-lazy-canvas",
    )

    init {
        ctx.registerScrollPane(contentPane)
        ctx.registerLazyList(this)
        birch_gtk_scrolled_window_set_child(widget, contentPane)
        val vRef = StableRef.create(this)
        vscrollHandlerId = birch_gtk_scrolled_window_on_vscroll_changed(
            widget,
            gtkLazyVScrollChangedCallback,
            vRef.asCPointer(),
            gtkVoidDisposeCallback,
        )
        val hRef = StableRef.create(this)
        hscrollHandlerId = birch_gtk_scrolled_window_on_hscroll_changed(
            widget,
            gtkLazyHScrollChangedCallback,
            hRef.asCPointer(),
            gtkVoidDisposeCallback,
        )
    }

    private fun resolveViewportOuterSize(): LayoutSize {
        val spec = modifier.toLayoutSpec()
        val laid = ctx.layoutResult.bounds[this]
        val swW = birch_gtk_widget_get_width(widget).toFloat()
        val swH = birch_gtk_widget_get_height(widget).toFloat()
        val w = when {
            swW > 0f -> swW
            laid != null && laid.width > 0f -> laid.width
            lastViewportWidth > 0f -> lastViewportWidth
            spec.width != null -> spec.width!!
            else -> viewport.fallbackViewportSize
        }
        val h = when {
            swH > 0f -> swH
            laid != null && laid.height > 0f -> laid.height
            lastViewportHeight > 0f -> lastViewportHeight
            spec.height != null -> spec.height!!
            else -> viewport.fallbackViewportSize
        }
        return LayoutSize(w, h)
    }

    private fun syncOrientationClassesAndPolicy() {
        if (disposed) return
        val next = orientation
        if (next == appliedOrientation) return
        appliedOrientation = next
        if (next == Orientation.Vertical) {
            birch_gtk_widget_remove_css_class(widget, "birch-lazy-horizontal")
            birch_gtk_widget_remove_css_class(widget, "birch-row")
            birch_gtk_widget_add_css_class(widget, "birch-lazy-vertical")
            birch_gtk_widget_add_css_class(widget, "birch-column")
            birch_gtk_scrolled_window_set_policy(widget, GTK_POLICY_NEVER, GTK_POLICY_AUTOMATIC)
        } else {
            birch_gtk_widget_remove_css_class(widget, "birch-lazy-vertical")
            birch_gtk_widget_remove_css_class(widget, "birch-column")
            birch_gtk_widget_add_css_class(widget, "birch-lazy-horizontal")
            birch_gtk_widget_add_css_class(widget, "birch-row")
            birch_gtk_scrolled_window_set_policy(widget, GTK_POLICY_AUTOMATIC, GTK_POLICY_NEVER)
        }
    }

    override fun createSlotNode(): BirchLazySlotNode = GtkLazySlotNode(ctx) {
        if (!disposed && !isSyncingSlots) {
            slotsNeedSync = true
            ctx.markDirty()
        }
    }

    override fun onSlotAttached(slot: LazyItemSlot) {
        if (disposed) return
        val slotNode = slot.root as? GtkLazySlotNode ?: return
        if (slotNode.isDisposed) return
        if (birch_gtk_widget_get_parent(slotNode.widget) != null) {
            birch_gtk_widget_unparent(slotNode.widget)
        }
        birch_gtk_widget_insert_after(slotNode.widget, contentPane, null)
        ctx.markDirty()
    }

    override fun onSlotDetached(slot: LazyItemSlot) {
        val slotNode = slot.root as? GtkLazySlotNode ?: return
        if (!slotNode.isDisposed) {
            // Keep strong ref alive inside the recycling pool; only unparent from contentPane.
            birch_gtk_widget_unparent(slotNode.widget)
        }
    }

    override fun onSlotDisposed(slot: LazyItemSlot) {
        (slot.root as? GtkLazySlotNode)?.disposePeer()
        ctx.clearLayoutCache()
    }

    override fun onInserted() {
        syncOrientationClassesAndPolicy()
        syncContainerPeer(this, nodeId, widget, style, ctx)
        slotsNeedSync = true
    }

    override fun onUpdated() {
        syncOrientationClassesAndPolicy()
        syncContainerPeer(this, nodeId, widget, style, ctx)
        slotsNeedSync = true
    }

    override fun onCommitted() {
        if (disposed) return
        committed = true
        syncOrientationClassesAndPolicy()
        slotsNeedSync = true
        syncViewportAndSlots(flushCssNow = true)
    }

    internal fun syncIfDirty(): Boolean {
        if (disposed || !committed || !slotsNeedSync) return false
        syncViewportAndSlots(flushCssNow = false)
        return true
    }

    private fun syncViewportAndSlots(flushCssNow: Boolean) {
        if (disposed || isSyncingSlots || !committed) return
        isSyncingSlots = true
        try {
            syncOrientationClassesAndPolicy()
            val pad = modifier.toLayoutSpec().padding
            val isVertical = orientation == Orientation.Vertical
            val vpOuter = resolveViewportOuterSize()
            val innerMain = if (isVertical) {
                (vpOuter.height - pad.vertical).coerceAtLeast(0f)
            } else {
                (vpOuter.width - pad.horizontal).coerceAtLeast(0f)
            }
            val gap = (arrangement as? Arrangement.SpacedBy)?.space?.value ?: 0f
            val estimate = if (estimatedItemSize.isSpecified && estimatedItemSize.value > 0f) {
                estimatedItemSize.value
            } else {
                48f
            }

            viewport.configure(
                itemCount = itemProvider.itemCount,
                gap = gap,
                overscan = overscan,
                estimatedItemSize = estimate,
                orientation = orientation,
                viewportSize = innerMain,
                provider = itemProvider,
            )
            ensureDriverBound()

            var anchorDelta = 0f
            fun measureActiveSlots() {
                for (slot in activeSlotsInOrder()) {
                    val slotNode = slot.root as? GtkLazySlotNode ?: continue
                    val measured = ctx.layoutEngine.measureOuterSize(slotNode, ctx.measurer)
                    val mainSize = if (isVertical) measured.height else measured.width
                    anchorDelta += viewport.recordMeasurementAndAnchor(slot.index, mainSize)
                }
            }

            val range1 = viewport.computeActiveRange()
            bindWindow(range1)
            ctx.styleSheets.flush()
            measureActiveSlots()

            val range2 = viewport.computeActiveRange()
            if (range2 != range1) {
                bindWindow(range2)
                ctx.styleSheets.flush()
                measureActiveSlots()
            }

            val active = activeSlotsInOrder()
            viewport.updateTrackedKeys(active)

            if (pendingNativeScroll != null || abs(anchorDelta) >= 0.5f) {
                applyOrDeferNativeScroll(viewport.scrollOffset)
            }

            val snapshot = viewport.computeLayoutInfo(itemProvider)
            state?.updateLayoutInfo(
                firstVisibleItemIndex = snapshot.firstVisibleIndex,
                firstVisibleItemScrollOffset = snapshot.firstVisibleScrollOffset,
                layoutInfo = snapshot.layoutInfo,
                canScrollBackward = snapshot.canScrollBackward,
                canScrollForward = snapshot.canScrollForward,
            )

            val totalContentMain = viewport.totalContentSize()
            val sizeChanged = abs(totalContentMain - lastReportedContentMain) >= 0.5f
            lastReportedContentMain = totalContentMain
            slotsNeedSync = false
            if (sizeChanged) {
                birch_gtk_widget_queue_resize(contentPane)
            } else {
                birch_gtk_widget_queue_allocate(contentPane)
            }
        } finally {
            isSyncingSlots = false
        }
        if (flushCssNow) {
            ctx.styleSheets.flush()
        }
    }

    internal fun onNativeScrollChanged(isVerticalSignal: Boolean) {
        if (disposed || applyingProgrammaticScroll || isSyncingSlots || pendingNativeScroll != null) return
        if (isVerticalSignal != (orientation == Orientation.Vertical)) return
        val offset = readNativeScrollOffset()
        if (abs(offset - viewport.scrollOffset) < 0.5f) return
        viewport.setScrollOffset(offset)
        slotsNeedSync = true
        syncViewportAndSlots(flushCssNow = true)
    }

    private fun readNativeScrollOffset(): Float =
        if (orientation == Orientation.Vertical) {
            birch_gtk_scrolled_window_get_vscroll(widget).toFloat()
        } else {
            birch_gtk_scrolled_window_get_hscroll(widget).toFloat()
        }

    private fun writeNativeScrollOffset(offset: Float) {
        val clamped = offset.coerceAtLeast(0f).toDouble()
        applyingProgrammaticScroll = true
        try {
            if (orientation == Orientation.Vertical) {
                birch_gtk_scrolled_window_set_vscroll(widget, clamped)
            } else {
                birch_gtk_scrolled_window_set_hscroll(widget, clamped)
            }
        } finally {
            applyingProgrammaticScroll = false
        }
    }

    private fun tryApplyNativeScroll(target: Float): Boolean {
        writeNativeScrollOffset(target)
        val actual = readNativeScrollOffset()
        return abs(actual - target) <= 2f
    }

    private fun applyOrDeferNativeScroll(offset: Float) {
        pendingNativeScroll = if (tryApplyNativeScroll(offset)) null else offset
    }

    private fun ensureDriverBound() {
        val targetState = state
        if (attachedState === targetState) return
        detachDriver()
        if (targetState != null) {
            val driver = viewport.createScrollDriver { applied ->
                if (!disposed) {
                    pendingNativeScroll = applied
                    slotsNeedSync = true
                    syncViewportAndSlots(flushCssNow = true)
                }
            }
            scrollDriver = driver
            attachedState = targetState
            targetState.attachDriver(driver)
        }
    }

    private fun detachDriver() {
        attachedState?.let { prev -> scrollDriver?.let { prev.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
    }

    override fun onStateUnbound(previous: LazyListState) {
        if (attachedState === previous) {
            scrollDriver?.let { previous.detachDriver(it) }
            attachedState = null
            scrollDriver = null
        }
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        if (vscrollHandlerId != 0uL) {
            birch_gtk_scrolled_window_disconnect_vscroll(widget, vscrollHandlerId)
            vscrollHandlerId = 0uL
        }
        if (hscrollHandlerId != 0uL) {
            birch_gtk_scrolled_window_disconnect_hscroll(widget, hscrollHandlerId)
            hscrollHandlerId = 0uL
        }
        ctx.unregisterLazyList(this)
        ctx.unregisterScrollPane(contentPane)
        ctx.styleSheets.setNodeRule(nodeId, null)
        detachDriver()
        slotManager.disposeAll()
        ctx.clearLayoutCache()
        birch_gtk_container_clear_callbacks(contentPane)
        birch_gtk_scrolled_window_set_child(widget, null)
        paneRef?.let { it.dispose() }
        paneRef = null
        birch_gtk_object_unref(contentPane)
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkTextNode(private val ctx: GtkHostContext) : BirchTextNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_label_new(""),
        nodeId,
        "birch-text",
    ).also { birch_gtk_label_set_wrap(it, 1) }

    private var disposed = false
    override val isDisposed: Boolean get() = disposed

    private fun sync() {
        if (disposed) return
        birch_gtk_label_set_text(widget, text)
        val effectiveAlign = textStyle.textAlign ?: style.textStyle?.textAlign ?: TextAlign.Start
        birch_gtk_label_set_align(
            widget,
            when (effectiveAlign) {
                TextAlign.Start -> 0
                TextAlign.Center -> 1
                TextAlign.End -> 2
            },
        )
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        val rule = buildNodeRuleCss(
            nodeId = nodeId,
            style = style,
            nodeTextStyle = textStyle,
            modifier = modifier,
            emitModifierPadding = true,
        )
        ctx.styleSheets.setNodeRule(nodeId, rule)
        ctx.markDirty()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRemoved() = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ctx.styleSheets.setNodeRule(nodeId, null)
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkButtonNode(private val ctx: GtkHostContext) : BirchButtonNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_button_new(),
        nodeId,
        "birch-button",
    )

    private var clickHandlerId: ULong = 0uL
    private var multiChildBox: CPointer<GtkWidget>? = null
    private val attachedChildren = mutableListOf<GtkWidgetNode>()
    private var disposed = false
    override val isDisposed: Boolean get() = disposed

    init {
        val ref = StableRef.create(this)
        clickHandlerId = birch_gtk_button_on_clicked(
            widget,
            gtkButtonClickedCallback,
            ref.asCPointer(),
            gtkVoidDisposeCallback,
        )
    }

    private fun sync() {
        if (disposed) return
        birch_gtk_widget_set_sensitive(widget, if (enabled) 1 else 0)
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        val rule = buildNodeRuleCss(
            nodeId = nodeId,
            style = style,
            nodeTextStyle = null,
            modifier = modifier,
            emitModifierPadding = true,
        )
        ctx.styleSheets.setNodeRule(nodeId, rule)
        ctx.markDirty()
    }

    private fun rebuildChildAttachment() {
        if (disposed) return
        when (attachedChildren.size) {
            0 -> {
                birch_gtk_button_set_child(widget, null)
                multiChildBox?.let { box ->
                    birch_gtk_object_unref(box)
                    multiChildBox = null
                }
            }
            1 -> {
                val single = attachedChildren[0].widget
                multiChildBox?.let { box ->
                    birch_gtk_button_set_child(widget, null)
                    birch_gtk_box_remove(box, single)
                    birch_gtk_object_unref(box)
                    multiChildBox = null
                }
                birch_gtk_widget_unparent(single)
                birch_gtk_button_set_child(widget, single)
            }
            else -> {
                val box = multiChildBox ?: sinkWidget(
                    birch_gtk_hbox_new(4),
                    ctx.nextNodeId(),
                    "birch-button-content",
                ).also {
                    birch_gtk_widget_set_align(it, halign = 2, valign = 2) // CENTER
                    multiChildBox = it
                }
                // Detach single child from GtkButton before reparenting into box.
                birch_gtk_button_set_child(widget, null)
                var prev: CPointer<GtkWidget>? = null
                for (child in attachedChildren) {
                    birch_gtk_widget_unparent(child.widget)
                    birch_gtk_box_insert_after(box, child.widget, prev)
                    prev = child.widget
                }
                birch_gtk_button_set_child(widget, box)
            }
        }
        ctx.markDirty()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) {
        if (!disposed) birch_gtk_widget_queue_resize(widget)
        ctx.markDirty()
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        if (disposed) return
        val childNode = child as? GtkWidgetNode ?: return
        attachedChildren.add(index, childNode)
        val box = multiChildBox
        if (attachedChildren.size > 2 && box != null) {
            val prev = if (index > 0) attachedChildren[index - 1].widget else null
            birch_gtk_box_insert_after(box, childNode.widget, prev)
            ctx.markDirty()
        } else {
            rebuildChildAttachment()
        }
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        if (disposed || count <= 0) return
        val end = (index + count).coerceAtMost(attachedChildren.size)
        val removed = attachedChildren.subList(index, end).toList()
        attachedChildren.subList(index, end).clear()
        val box = multiChildBox
        if (box != null && attachedChildren.size >= 2) {
            for (c in removed) {
                if (!c.isDisposed) birch_gtk_box_remove(box, c.widget)
            }
            ctx.markDirty()
        } else {
            if (box != null) {
                for (c in removed) {
                    if (!c.isDisposed) birch_gtk_box_remove(box, c.widget)
                }
            } else {
                birch_gtk_button_set_child(widget, null)
            }
            rebuildChildAttachment()
        }
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        if (disposed || from == to || count <= 0) return
        val moved = attachedChildren.subList(from, from + count).toList()
        attachedChildren.subList(from, from + count).clear()
        attachedChildren.addAll(to, moved)
        val box = multiChildBox
        if (box != null) {
            var prev: CPointer<GtkWidget>? = if (to > 0) attachedChildren[to - 1].widget else null
            for (child in moved) {
                birch_gtk_box_reorder_after(box, child.widget, prev)
                prev = child.widget
            }
            ctx.markDirty()
        }
    }

    override fun onRemoved() = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        onClick = {}
        ctx.styleSheets.setNodeRule(nodeId, null)
        if (clickHandlerId != 0uL) {
            birch_gtk_signal_disconnect(widget, clickHandlerId)
            clickHandlerId = 0uL
        }
        birch_gtk_button_set_child(widget, null)
        val box = multiChildBox
        if (box != null) {
            for (child in attachedChildren) {
                if (!child.isDisposed) birch_gtk_box_remove(box, child.widget)
            }
            birch_gtk_object_unref(box)
            multiChildBox = null
        } else {
            for (child in attachedChildren) {
                if (!child.isDisposed) birch_gtk_widget_unparent(child.widget)
            }
        }
        attachedChildren.clear()
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}


internal class GtkImageNode(private val ctx: GtkHostContext) : birch.core.image.BirchImageNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch.gtk.cinterop.birch_gtk_image_new(),
        nodeId,
        "birch-image",
    )

    private var disposed = false
    override val isDisposed: Boolean get() = disposed
    private var generation = 0
    private val mainDispatcher = GlibMainDispatcher()
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + mainDispatcher)

    private fun sync() {
        if (disposed) return
        birch.gtk.cinterop.birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        birch.gtk.cinterop.birch_gtk_image_set_content_fit(widget, contentFit(contentScale))
        birch.gtk.cinterop.birch_gtk_image_set_alternative_text(widget, contentDescription)
        applySource()
        val rule = buildNodeRuleCss(
            nodeId = nodeId,
            style = style,
            nodeTextStyle = null,
            modifier = modifier,
            emitModifierPadding = true,
        )
        ctx.styleSheets.setNodeRule(nodeId, rule)
        ctx.markDirty()
    }

    private fun contentFit(scale: birch.core.image.ContentScale): Int = when (scale) {
        birch.core.image.ContentScale.Fit -> 1       // GTK_CONTENT_FIT_CONTAIN
        birch.core.image.ContentScale.Crop -> 2      // GTK_CONTENT_FIT_COVER
        birch.core.image.ContentScale.FillBounds -> 0 // GTK_CONTENT_FIT_FILL
        birch.core.image.ContentScale.Inside -> 3    // GTK_CONTENT_FIT_SCALE_DOWN
        birch.core.image.ContentScale.None -> 3
    }

    private fun applySource() {
        val myGen = ++generation
        when (val src = source) {
            is birch.core.image.ImageSource.LocalFile ->
                birch.gtk.cinterop.birch_gtk_image_set_from_file(widget, src.path)
            is birch.core.image.ImageSource.Bytes ->
                applyBytes(src.bytes)
            is birch.core.image.ImageSource.Remote -> {
                val engine = birch.core.image.resolveImageNetworkEngine(networkEngine)
                if (engine == null) {
                    // No custom engine + no built-in: native GtkPicture remote via GVFS (`GFile` URI).
                    birch.gtk.cinterop.birch_gtk_image_set_from_uri(widget, src.url)
                    ctx.markDirty()
                } else {
                    scope.launch {
                        try {
                            val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                engine.fetch(src.url, src.headers)
                            }
                            if (disposed || myGen != generation) return@launch
                            applyBytes(bytes)
                            ctx.markDirty()
                        } catch (_: Throwable) {
                            if (!disposed && myGen == generation) {
                                birch.gtk.cinterop.birch_gtk_image_clear(widget)
                                ctx.markDirty()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun applyBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) {
            birch.gtk.cinterop.birch_gtk_image_clear(widget)
            return
        }
        bytes.usePinned { pinned ->
            birch.gtk.cinterop.birch_gtk_image_set_from_bytes(widget, pinned.addressOf(0).reinterpret(), bytes.size.toULong())
        }
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRemoved() = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        generation++
        scope.cancel()
        ctx.styleSheets.setNodeRule(nodeId, null)
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkSpacerNode(private val ctx: GtkHostContext) : BirchSpacerNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(null, null, null),
        nodeId,
        "birch-spacer",
    )
    private var disposed = false
    override val isDisposed: Boolean get() = disposed

    private fun sync() {
        if (disposed) return
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        val rule = buildNodeRuleCss(
            nodeId = nodeId,
            style = style,
            nodeTextStyle = null,
            modifier = modifier,
            emitModifierPadding = false,
        )
        ctx.styleSheets.setNodeRule(nodeId, rule)
        ctx.markDirty()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRemoved() = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ctx.styleSheets.setNodeRule(nodeId, null)
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkSwitchNode(private val ctx: GtkHostContext) : BirchSwitchNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_switch_new(),
        nodeId,
        "birch-switch",
    )

    private var stateSetHandlerId: ULong = 0uL
    internal var syncing: Boolean = false
    private var disposed = false
    override val isDisposed: Boolean get() = disposed

    init {
        val ref = StableRef.create(this)
        stateSetHandlerId = birch_gtk_switch_on_state_set(
            widget,
            gtkSwitchStateSetCallback,
            ref.asCPointer(),
            gtkVoidDisposeCallback,
        )
    }

    internal fun syncActive(value: Boolean) {
        if (disposed) return
        syncing = true
        try {
            birch_gtk_switch_set_active(widget, if (value) 1 else 0)
        } finally {
            syncing = false
        }
    }

    private fun sync() {
        if (disposed) return
        val layoutSpec = modifier.toLayoutSpec()
        birch_gtk_widget_set_align(
            widget,
            halign = if (layoutSpec.width != null) 0 else 2,
            valign = if (layoutSpec.height != null) 0 else 2,
        )
        birch_gtk_widget_set_sensitive(widget, if (enabled) 1 else 0)
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        syncActive(checked)
        val rule = buildSelectionControlRuleCss(
            nodeId = nodeId,
            style = style,
            modifier = modifier,
            indicatorSelector = null,
        )
        ctx.styleSheets.setNodeRule(nodeId, rule)
        ctx.markDirty()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRemoved() = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        onCheckedChange = null
        ctx.styleSheets.setNodeRule(nodeId, null)
        if (stateSetHandlerId != 0uL) {
            birch_gtk_signal_disconnect(widget, stateSetHandlerId)
            stateSetHandlerId = 0uL
        }
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkCheckboxNode(private val ctx: GtkHostContext) : BirchCheckboxNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_check_button_new(),
        nodeId,
        "birch-checkbox",
    )

    private var toggledHandlerId: ULong = 0uL
    internal var syncing: Boolean = false
    private var disposed = false
    override val isDisposed: Boolean get() = disposed

    init {
        val ref = StableRef.create(this)
        toggledHandlerId = birch_gtk_check_button_on_toggled(
            widget,
            gtkCheckboxToggledCallback,
            ref.asCPointer(),
            gtkVoidDisposeCallback,
        )
    }

    internal fun syncActive(value: Boolean) {
        if (disposed) return
        syncing = true
        try {
            birch_gtk_check_button_set_active(widget, if (value) 1 else 0)
        } finally {
            syncing = false
        }
    }

    private fun sync() {
        if (disposed) return
        val layoutSpec = modifier.toLayoutSpec()
        birch_gtk_widget_set_align(
            widget,
            halign = if (layoutSpec.width != null) 0 else 2,
            valign = if (layoutSpec.height != null) 0 else 2,
        )
        birch_gtk_widget_set_sensitive(widget, if (enabled) 1 else 0)
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        syncActive(checked)
        val rule = buildSelectionControlRuleCss(
            nodeId = nodeId,
            style = style,
            modifier = modifier,
            indicatorSelector = "check",
        )
        ctx.styleSheets.setNodeRule(nodeId, rule)
        ctx.markDirty()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRemoved() = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        onCheckedChange = null
        ctx.styleSheets.setNodeRule(nodeId, null)
        if (toggledHandlerId != 0uL) {
            birch_gtk_signal_disconnect(widget, toggledHandlerId)
            toggledHandlerId = 0uL
        }
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkRadioButtonNode(private val ctx: GtkHostContext) : BirchRadioButtonNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    @Suppress("UNCHECKED_CAST")
    private val groupAnchor: CPointer<GtkWidget> =
        birch_gtk_object_ref_sink(birch_gtk_check_button_new()) as CPointer<GtkWidget>
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_check_button_new(),
        nodeId,
        "birch-radio",
    )

    private var toggledHandlerId: ULong = 0uL
    internal var syncing: Boolean = false
    private var disposed = false
    override val isDisposed: Boolean get() = disposed

    init {
        birch_gtk_check_button_set_group(widget, groupAnchor)
        val ref = StableRef.create(this)
        toggledHandlerId = birch_gtk_check_button_on_toggled(
            widget,
            gtkRadioToggledCallback,
            ref.asCPointer(),
            gtkVoidDisposeCallback,
        )
    }

    internal fun syncSelected(value: Boolean) {
        if (disposed) return
        syncing = true
        try {
            if (value) {
                birch_gtk_check_button_set_active(widget, 1)
            } else if (birch_gtk_check_button_get_active(widget) != 0) {
                birch_gtk_check_button_set_active(groupAnchor, 1)
            }
        } finally {
            syncing = false
        }
    }

    private fun sync() {
        if (disposed) return
        val layoutSpec = modifier.toLayoutSpec()
        birch_gtk_widget_set_align(
            widget,
            halign = if (layoutSpec.width != null) 0 else 2,
            valign = if (layoutSpec.height != null) 0 else 2,
        )
        birch_gtk_widget_set_sensitive(widget, if (enabled) 1 else 0)
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        syncSelected(selected)
        val rule = buildSelectionControlRuleCss(
            nodeId = nodeId,
            style = style,
            modifier = modifier,
            indicatorSelector = "radio",
        )
        ctx.styleSheets.setNodeRule(nodeId, rule)
        ctx.markDirty()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRemoved() = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        onClick = null
        ctx.styleSheets.setNodeRule(nodeId, null)
        if (toggledHandlerId != 0uL) {
            birch_gtk_signal_disconnect(widget, toggledHandlerId)
            toggledHandlerId = 0uL
        }
        birch_gtk_check_button_set_group(widget, null)
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
        birch_gtk_object_unref(groupAnchor)
    }
}

internal class GtkHostNode(private val ctx: GtkHostContext) : BirchHostNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private var hostedChild: CPointer<GtkWidget>? = null
    private var delegate: GtkHostDelegate? = null
    private var mountedSpecClass: KClass<out GtkHostSpec>? = null
    private var activeSlotName: String? = null
    private var activeSlotUnsubscribe: (() -> Unit)? = null
    private var disposed = false
    override val isDisposed: Boolean get() = disposed

    private val layoutDelegate = object : GtkLayoutDelegate {
        override fun onMeasure(
            orientation: Int,
            forSize: Int,
            minOut: CPointer<IntVar>?,
            natOut: CPointer<IntVar>?,
        ) {
            val layoutSpec = modifier.toLayoutSpec()
            val pad = layoutSpec.padding
            val child = hostedChild
            if (child == null) {
                val explicit = if (orientation == 0) layoutSpec.width else layoutSpec.height
                val padDim = if (orientation == 0) pad.horizontal else pad.vertical
                val dim = ceil(explicit ?: padDim).toInt().coerceAtLeast(0)
                if (minOut != null) minOut.pointed.value = dim
                if (natOut != null) natOut.pointed.value = dim
                return
            }
            memScoped {
                val minV = alloc<IntVar>()
                val natV = alloc<IntVar>()
                if (orientation == 0) {
                    val forH = if (forSize >= 0) {
                        (forSize.toFloat() - pad.vertical).roundToInt().coerceAtLeast(0)
                    } else {
                        -1
                    }
                    birch_gtk_widget_measure(child, 0, forH, minV.ptr, natV.ptr)
                    val explicitW = layoutSpec.width
                    val outMin = ceil(explicitW ?: (minV.value.toFloat() + pad.horizontal)).toInt().coerceAtLeast(0)
                    val outNat = ceil(explicitW ?: (natV.value.toFloat() + pad.horizontal)).toInt().coerceAtLeast(outMin)
                    if (minOut != null) minOut.pointed.value = outMin
                    if (natOut != null) natOut.pointed.value = outNat
                } else {
                    val minW = alloc<IntVar>()
                    val natW = alloc<IntVar>()
                    birch_gtk_widget_measure(child, 0, -1, minW.ptr, natW.ptr)
                    val rawForW = when {
                        forSize >= 0 -> (forSize.toFloat() - pad.horizontal).roundToInt().coerceAtLeast(0)
                        layoutSpec.width != null -> (layoutSpec.width!! - pad.horizontal).roundToInt().coerceAtLeast(0)
                        else -> natW.value
                    }
                    val safeForW = maxOf(rawForW, minW.value)
                    birch_gtk_widget_measure(child, 1, safeForW, minV.ptr, natV.ptr)
                    val explicitH = layoutSpec.height
                    val outMin = ceil(explicitH ?: (minV.value.toFloat() + pad.vertical)).toInt().coerceAtLeast(0)
                    val outNat = ceil(explicitH ?: (natV.value.toFloat() + pad.vertical)).toInt().coerceAtLeast(outMin)
                    if (minOut != null) minOut.pointed.value = outMin
                    if (natOut != null) natOut.pointed.value = outNat
                }
            }
        }

        override fun onAllocate(width: Int, height: Int) {
            val child = hostedChild ?: return
            val pad = modifier.toLayoutSpec().padding
            val innerW = (width.toFloat() - pad.horizontal).coerceAtLeast(0f)
            val innerH = (height.toFloat() - pad.vertical).coerceAtLeast(0f)
            birch_gtk_widget_allocate_child(
                child,
                pad.left,
                pad.top,
                innerW,
                innerH,
                1f,
                1f,
            )
        }
    }

    private var delegateRef: StableRef<GtkLayoutDelegate>? = StableRef.create(layoutDelegate)
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(gtkMeasureCallback, gtkAllocateCallback, delegateRef!!.asCPointer()),
        nodeId,
        "birch-host",
    )

    internal fun measureNativeOuter(): LayoutSize? {
        val child = hostedChild ?: return null
        val layoutSpec = modifier.toLayoutSpec()
        val explicitInnerW = layoutSpec.width?.let {
            (it - layoutSpec.padding.horizontal).roundToInt().coerceAtLeast(0)
        } ?: -1
        val inner = ctx.measureGtkWidget(child, explicitInnerW)
        return LayoutSize(
            width = inner.width + layoutSpec.padding.horizontal,
            height = inner.height + layoutSpec.padding.vertical,
        )
    }

    private fun attachHostedChild(next: CPointer<GtkWidget>?) {
        val prev = hostedChild
        if (prev == next && (next == null || birch_gtk_widget_get_parent(next) == widget)) {
            return
        }
        if (prev != null && birch_gtk_widget_get_parent(prev) == widget) {
            birch_gtk_widget_unparent(prev)
        }
        hostedChild = next
        if (next != null) {
            if (birch_gtk_widget_get_parent(next) != null) {
                birch_gtk_widget_unparent(next)
            }
            birch_gtk_widget_insert_after(next, widget, null)
        }
        if (!disposed) {
            birch_gtk_widget_queue_resize(widget)
        }
    }

    private fun sync() {
        if (disposed) return
        syncContainerPeer(this, nodeId, widget, style, ctx)

        when (val currentSpec = spec) {
            is BirchNativeSlotSpec -> {
                unmountDelegate()
                syncNativeSlot(currentSpec.name)
            }
            is GtkHostSpec -> {
                unmountNativeSlot()
                val active = delegate
                if (active == null || mountedSpecClass != currentSpec::class) {
                    unmountDelegate()
                    val created = currentSpec.createDelegate()
                    delegate = created
                    mountedSpecClass = currentSpec::class
                    created.mount(widget, this)
                } else {
                    active.update(widget, this)
                }
            }
            else -> {
                unmountDelegate()
                unmountNativeSlot()
            }
        }
    }

    private fun syncNativeSlot(slotName: String) {
        if (activeSlotName != slotName) {
            unmountNativeSlot()
            activeSlotName = slotName
            activeSlotUnsubscribe = ctx.slotRegistry.addListener(slotName) {
                if (!disposed && activeSlotName == slotName) {
                    attachHostedChild(ctx.slotRegistry.resolveWidget(slotName))
                    ctx.markDirty()
                }
            }
        }
        attachHostedChild(ctx.slotRegistry.resolveWidget(slotName))
    }

    private fun unmountDelegate() {
        val active = delegate ?: return
        delegate = null
        mountedSpecClass = null
        active.unmount(widget, this)
    }

    private fun unmountNativeSlot() {
        activeSlotUnsubscribe?.invoke()
        activeSlotUnsubscribe = null
        activeSlotName = null
        attachHostedChild(null)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onDeactivate() {
        unmountDelegate()
        unmountNativeSlot()
        super.onDeactivate()
    }

    override fun onReuse() {
        super.onReuse()
        if (!disposed && (spec is GtkHostSpec || spec is BirchNativeSlotSpec)) {
            sync()
        }
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        unmountDelegate()
        unmountNativeSlot()
        ctx.styleSheets.setNodeRule(nodeId, null)
        birch_gtk_container_clear_callbacks(widget)
        birch_gtk_widget_unparent(widget)
        delegateRef?.let { it.dispose() }
        delegateRef = null
        birch_gtk_object_unref(widget)
    }
}

/**
 * Top-layer dialog overlay on GTK4. Renders a themed custom container; presented
 * overlays are excluded from normal flow layout. See `docs` overlay checklist for
 * native `GtkWindow` presentation status.
 */
internal class GtkDialogNode(private val ctx: GtkHostContext) : BirchDialogNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = false, ctx = ctx, nodeId = nodeId, "birch-dialog")
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
}

/** Bottom-sheet overlay on GTK4 (custom container; native `GtkRevealer`/sheet is a follow-up). */
internal class GtkBottomSheetNode(private val ctx: GtkHostContext) : BirchBottomSheetNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = false, ctx = ctx, nodeId = nodeId, "birch-bottom-sheet")
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
}

/** Anchored popup overlay on GTK4 (custom container; native `GtkPopover` is a follow-up). */
internal class GtkPopupNode(private val ctx: GtkHostContext) : BirchPopupNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = false, ctx = ctx, nodeId = nodeId, "birch-popup")
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
}

internal class GtkWidgetFactory(private val ctx: GtkHostContext) : WidgetFactory {
    val rootNode: GtkRootNode = GtkRootNode(ctx)

    override fun root(): BirchRootNode = rootNode
    override fun box(): BirchBoxNode = GtkBoxNode(ctx)
    override fun column(): BirchColumnNode = GtkColumnNode(ctx)
    override fun row(): BirchRowNode = GtkRowNode(ctx)
    override fun scrollColumn(): BirchScrollNode = GtkScrollNode(ctx)
    override fun layout(): BirchLayoutNode = GtkLayoutNode(ctx)
    override fun flowRow(): BirchFlowRowNode = GtkFlowRowNode(ctx)
    override fun flowColumn(): BirchFlowColumnNode = GtkFlowColumnNode(ctx)
    override fun lazyList(): BirchLazyListNode = GtkLazyListNode(ctx)
    override fun text(): BirchTextNode = GtkTextNode(ctx)
    override fun button(): BirchButtonNode = GtkButtonNode(ctx)
    override fun switch(): BirchSwitchNode = GtkSwitchNode(ctx)
    override fun checkbox(): BirchCheckboxNode = GtkCheckboxNode(ctx)
    override fun radioButton(): BirchRadioButtonNode = GtkRadioButtonNode(ctx)
    override fun spacer(): BirchSpacerNode = GtkSpacerNode(ctx)
    override fun host(): BirchHostNode = GtkHostNode(ctx)
    override fun dialog(): BirchDialogNode = GtkDialogNode(ctx)
    override fun bottomSheet(): BirchBottomSheetNode = GtkBottomSheetNode(ctx)
    override fun popup(): BirchPopupNode = GtkPopupNode(ctx)
    override fun image(): birch.core.image.BirchImageNode = GtkImageNode(ctx)
}
