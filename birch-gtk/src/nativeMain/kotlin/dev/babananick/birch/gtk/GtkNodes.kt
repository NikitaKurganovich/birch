@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.gtk

import dev.babananick.birch.core.BirchBottomSheetNode
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchDialogNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchFlowColumnNode
import dev.babananick.birch.core.BirchFlowRowNode
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.BirchLayoutNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchOverlayNode
import dev.babananick.birch.core.BirchPopupNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.image.resolveImageNetworkEngine
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.OverlayDefaults
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.resolveVisualTransform
import dev.babananick.birch.gtk.cinterop.birch_gtk_key_escape
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_add_click_controller
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_add_key_controller
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_remove_controller
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_can_target
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_visible
import dev.babananick.birch.layout.flex.FlexLiteLayoutEngine
import dev.babananick.birch.layout.flex.LayoutMeasurer
import dev.babananick.birch.layout.flex.LayoutRect
import dev.babananick.birch.layout.flex.LayoutResult
import dev.babananick.birch.layout.flex.scaleElement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelChildren
import dev.babananick.birch.interop.BirchNativeSlotSpec
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.BirchLazySlotNode
import dev.babananick.birch.core.lazy.LazyItemSlot
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.LazyScrollDriver
import dev.babananick.birch.core.lazy.LazyViewportWindow
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.ResolvedModifier
import dev.babananick.birch.core.ui.TextAlign
import dev.babananick.birch.core.ui.effectiveAlignment
import dev.babananick.birch.core.ui.horizontalRank
import dev.babananick.birch.core.ui.verticalRank
import dev.babananick.birch.gtk.cinterop.GtkWidget
import dev.babananick.birch.gtk.cinterop.birch_gtk_box_insert_after
import dev.babananick.birch.gtk.cinterop.birch_gtk_box_remove
import dev.babananick.birch.gtk.cinterop.birch_gtk_box_reorder_after
import dev.babananick.birch.gtk.cinterop.birch_gtk_button_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_button_on_clicked
import dev.babananick.birch.gtk.cinterop.birch_gtk_button_set_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_check_button_get_active
import dev.babananick.birch.gtk.cinterop.birch_gtk_check_button_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_check_button_on_toggled
import dev.babananick.birch.gtk.cinterop.birch_gtk_check_button_set_active
import dev.babananick.birch.gtk.cinterop.birch_gtk_check_button_set_group
import dev.babananick.birch.gtk.cinterop.birch_gtk_container_clear_callbacks
import dev.babananick.birch.gtk.cinterop.birch_gtk_container_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_container_set_zero_min_size
import dev.babananick.birch.gtk.cinterop.birch_gtk_fetch_uri_texture
import dev.babananick.birch.gtk.cinterop.birch_gtk_hbox_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_set_align
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_set_text
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_set_wrap
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref_sink
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_unref
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_disconnect_hscroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_disconnect_vscroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_get_hscroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_get_vscroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_on_hscroll_changed
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_on_vscroll_changed
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_set_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_set_hscroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_set_policy
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_set_vscroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_signal_disconnect
import dev.babananick.birch.gtk.cinterop.birch_gtk_switch_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_switch_on_state_set
import dev.babananick.birch.gtk.cinterop.birch_gtk_switch_set_active
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_add_css_class
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_allocate_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_height
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_parent
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_width
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_is_rtl
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_measure
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_queue_allocate
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_queue_resize
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_remove_css_class
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_align
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_name
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_opacity
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_overflow_hidden
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_sensitive
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_insert_after
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_unparent
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cstr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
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
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.reflect.KClass

private val ResolvedModifier.horizontalPadding: Float get() = resolvedLeft() + resolvedRight()
private val ResolvedModifier.verticalPadding: Float get() = resolvedTop + resolvedBottom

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

private val gtkOverlayScrimClickCallback = staticCFunction { _: Double, _: Double, ptr: COpaquePointer? ->
    ptr?.asStableRef<GtkOverlayNode>()?.get()?.handleScrimClick()
    Unit
}

private val gtkRootKeyPressedCallback = staticCFunction { keyval: UInt, ptr: COpaquePointer? ->
    val root = ptr?.asStableRef<GtkRootNode>()?.get() ?: return@staticCFunction 0
    if (keyval == birch_gtk_key_escape()) {
        if (root.dispatchEscapeKey()) 1 else 0
    } else {
        0
    }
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
    private var overlayDirty: Boolean = false
    private var cssClassesDirty: Boolean = false
    internal var rootLayoutInvalidated: Boolean = true
    private var rootWidget: CPointer<GtkWidget>? = null
    private val scrollPanes = LinkedHashSet<CPointer<GtkWidget>>()
    private val lazyLists = LinkedHashSet<GtkLazyListNode>()

    inline fun withLayoutResult(result: LayoutResult, block: () -> Unit) {
        val prev = layoutResult
        layoutResult = result
        try {
            block()
        } finally {
            layoutResult = prev
        }
    }

    val measurer: LayoutMeasurer = object : LayoutMeasurer {
        override fun measureNativeOuter(node: BirchNode): LayoutSize? = when (node) {
            is GtkTextNode,
            is GtkButtonNode,
            is GtkSwitchNode,
            is GtkCheckboxNode,
            is GtkRadioButtonNode,
            is GtkImageNode,
            -> {
                val explicitW = node.resolvedModifier.width.takeIf { it.isSpecified }?.value?.roundToInt()
                measureGtkWidget((node as GtkWidgetNode).widget, explicitW ?: -1)
            }
            is GtkHostNode -> node.measureNativeOuter()
            else -> null
        }

        override fun measureNativeOuter(node: BirchNode, maxWidth: Float): LayoutSize? = when (node) {
            is GtkTextNode -> {
                val explicitW = node.resolvedModifier.width.takeIf { it.isSpecified }?.value?.roundToInt()
                if (explicitW != null || !maxWidth.isFinite() || maxWidth <= 0f) {
                    measureGtkWidget(node.widget, explicitW ?: -1)
                } else {
                    measureGtkTextConstrained(node.widget, maxWidth)
                }
            }
            else -> measureNativeOuter(node)
        }

        override fun isRtl(node: BirchNode): Boolean =
            (node as? GtkWidgetNode)?.let { birch_gtk_widget_is_rtl(it.widget) != 0 } ?: false
    }

    private fun measureGtkTextConstrained(widget: CPointer<GtkWidget>, maxWidth: Float): LayoutSize = memScoped {
        val minW = alloc<IntVar>()
        val natW = alloc<IntVar>()
        val minH = alloc<IntVar>()
        val natH = alloc<IntVar>()
        birch_gtk_widget_measure(widget, 0, -1, minW.ptr, natW.ptr)
        val clampedForW = maxOf(minW.value, minOf(natW.value, floor(maxWidth).toInt()))
        birch_gtk_widget_measure(widget, 1, clampedForW, minH.ptr, natH.ptr)
        LayoutSize(clampedForW.toFloat(), natH.value.toFloat())
    }

    fun attachRootWidget(widget: CPointer<GtkWidget>) {
        rootWidget = widget
    }

    fun clearLayoutCache() {
        layoutResult = LayoutResult(emptyMap(), emptyMap())
        rootLayoutInvalidated = true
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

    fun markCssClassChanged() {
        cssClassesDirty = true
    }

    fun markOverlayDirty() {
        overlayDirty = true
        onTreeDirty()
    }

    fun markDirty(needsLayout: Boolean = true) {
        if (needsLayout) {
            layoutDirty = true
            rootLayoutInvalidated = true
        }
        onTreeDirty()
    }

    fun flushPendingUpdates(): Boolean {
        var lazySynced = false
        if (lazyLists.isNotEmpty()) {
            for (lazy in lazyLists.toList()) {
                if (lazy.syncIfDirty()) lazySynced = true
            }
        }
        val cssChanged = styleSheets.flush()
        val hadCssClassesDirty = cssClassesDirty
        cssClassesDirty = false
        val hadLayoutDirty = layoutDirty
        layoutDirty = false
        val hadOverlayDirty = overlayDirty
        overlayDirty = false
        if (cssChanged) rootLayoutInvalidated = true
        if (cssChanged || hadLayoutDirty) {
            for (pane in scrollPanes) {
                birch_gtk_widget_queue_resize(pane)
            }
            rootWidget?.let { root ->
                if (cssChanged) birch_gtk_widget_queue_resize(root)
                else birch_gtk_widget_queue_allocate(root)
            }
        } else if (hadOverlayDirty) {
            rootWidget?.let { birch_gtk_widget_queue_allocate(it) }
        }
        return lazySynced || cssChanged || hadCssClassesDirty || hadLayoutDirty || hadOverlayDirty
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

private fun applyNodeRuleTemplate(
    nodeId: Long,
    widget: CPointer<GtkWidget>,
    template: NodeCssTemplate?,
    ctx: GtkHostContext,
): Boolean {
    val changed = ctx.styleSheets.setNodeRuleTemplate(nodeId, widget, template)
    if (changed) ctx.markCssClassChanged()
    return changed
}

private fun syncContainerPeer(
    node: BirchNode,
    nodeId: Long,
    widget: CPointer<GtkWidget>,
    style: StyleSpec,
    ctx: GtkHostContext,
    needsLayout: Boolean = true,
) {
    birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
    val hasClipRadius = (style.cornerRadius?.value ?: 0f) > 0f
    birch_gtk_widget_set_overflow_hidden(widget, if (hasClipRadius) 1 else 0)
    val template = buildNodeRuleTemplate(
        style = style,
        nodeTextStyle = null,
        resolvedModifier = node.resolvedModifier,
        emitModifierPadding = false,
    )
    applyNodeRuleTemplate(nodeId, widget, template, ctx)
    ctx.markDirty(needsLayout = needsLayout)
}

private fun allocateChildren(
    children: List<BirchNode>,
    parentOriginX: Float,
    parentOriginY: Float,
    result: LayoutResult,
) {
    for (child in children) {
        if (child is GtkOverlayNode) continue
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
    private val isRoot: Boolean,
    private val ctx: GtkHostContext,
) : GtkLayoutDelegate {
    lateinit var host: BirchNode
    private var lastAllocatedIsRtl: Boolean? = null
    private var lastRootW: Int = -1
    private var lastRootH: Int = -1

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
        val size = if (host is GtkOverlayNode) {
            ctx.layoutEngine.measureOverlayContent(host as BirchOverlayNode, ctx.measurer)
        } else if (forSize >= 0) {
            if (orientation == 1) {
                ctx.layoutEngine.measureOuterSize(host, ctx.measurer, maxWidth = forSize.toFloat())
            } else {
                ctx.layoutEngine.measureOuterSize(host, ctx.measurer, maxHeight = forSize.toFloat())
            }
        } else {
            ctx.layoutEngine.measureOuterSize(host, ctx.measurer)
        }
        val dim = ceil(if (orientation == 0) size.width else size.height).toInt().coerceAtLeast(0)
        if (minOut != null) minOut.pointed.value = 0
        if (natOut != null) natOut.pointed.value = dim
    }

    override fun onAllocate(width: Int, height: Int) {
        val w = width.toFloat().coerceAtLeast(0f)
        val h = height.toFloat().coerceAtLeast(0f)
        val isRtl = (host as? GtkWidgetNode)?.let { birch_gtk_widget_is_rtl(it.widget) != 0 } ?: false
        val dirChanged = lastAllocatedIsRtl != null && lastAllocatedIsRtl != isRtl
        lastAllocatedIsRtl = isRtl
        if (isRoot) {
            val needRootLayout = ctx.rootLayoutInvalidated || dirChanged ||
                lastRootW != width || lastRootH != height || host !in ctx.layoutResult.bounds
            if (needRootLayout) {
                val result = ctx.layoutEngine.layout(host, w, h, ctx.measurer)
                ctx.layoutResult = result
                ctx.rootLayoutInvalidated = false
                lastRootW = width
                lastRootH = height
                allocateChildren(host.children, 0f, 0f, result)
            }
            (host as? GtkRootNode)?.syncAndAllocateOverlays(w, h)
            return
        }
        val bw = host.style.borderWidth?.takeIf { it.isSpecified && it.value > 0f }?.value ?: 0f
        val borderExtra = (bw * 2f).roundToInt()
        if (host is GtkOverlayNode) {
            val overlay = host as BirchOverlayNode
            val overlayResult = (host as GtkOverlayNode).overlayLayoutResult?.takeUnless { dirChanged }
                ?: ctx.layoutEngine.layoutOverlayContent(
                    overlay,
                    LayoutRect(0f, 0f, w + bw * 2f, h + bw * 2f),
                    ctx.measurer,
                )
            val overlayBounds = overlayResult.rectOf(overlay)
            val insetX = ((overlayBounds.width - w) / 2f).coerceAtLeast(0f)
            val insetY = ((overlayBounds.height - h) / 2f).coerceAtLeast(0f)
            ctx.withLayoutResult(overlayResult) {
                allocateChildren(host.children, overlayBounds.x + insetX, overlayBounds.y + insetY, overlayResult)
            }
            return
        }

        val cached = ctx.layoutResult.bounds[host]
        val useCached = !dirChanged && cached != null &&
            (cached.width.roundToInt() == width || (borderExtra > 0 && cached.width.roundToInt() == width + borderExtra)) &&
            (cached.height.roundToInt() == height || (borderExtra > 0 && cached.height.roundToInt() == height + borderExtra))
        if (useCached) {
            val insetX = ((cached.width - w) / 2f).coerceAtLeast(0f)
            val insetY = ((cached.height - h) / 2f).coerceAtLeast(0f)
            allocateChildren(host.children, cached.x + insetX, cached.y + insetY, ctx.layoutResult)
        } else {
            val layoutW = if (borderExtra > 0) w + bw * 2f else w
            val layoutH = if (borderExtra > 0) h + bw * 2f else h
            val subResult = ctx.layoutEngine.layoutSubtree(
                host,
                LayoutRect(0f, 0f, layoutW, layoutH),
                ctx.measurer,
            )
            ctx.withLayoutResult(subResult) {
                allocateChildren(host.children, bw, bw, subResult)
            }
        }
    }
}

private class GtkChildListHelper(
    private val parentWidget: CPointer<GtkWidget>,
    private val ctx: GtkHostContext,
) {
    private val attachedChildren = mutableListOf<GtkWidgetNode>()

    private fun prevNonOverlayWidget(beforeIndex: Int): CPointer<GtkWidget>? {
        var i = beforeIndex - 1
        while (i >= 0) {
            val c = attachedChildren[i]
            if (c !is GtkOverlayNode && !c.isDisposed) return c.widget
            i--
        }
        return null
    }

    fun lastNonOverlayWidget(): CPointer<GtkWidget>? = prevNonOverlayWidget(attachedChildren.size)

    fun onChildInserted(index: Int, child: BirchNode) {
        val childNode = child as? GtkWidgetNode ?: return
        val insertAt = index.coerceIn(0, attachedChildren.size)
        attachedChildren.add(insertAt, childNode)
        if (childNode !is GtkOverlayNode) {
            birch_gtk_widget_insert_after(childNode.widget, parentWidget, prevNonOverlayWidget(insertAt))
        }
        ctx.markDirty()
    }

    fun onChildrenRemoved(index: Int, count: Int) {
        if (count <= 0) return
        val end = (index + count).coerceAtMost(attachedChildren.size)
        for (i in index until end) {
            val child = attachedChildren[i]
            if (child !is GtkOverlayNode && !child.isDisposed) {
                birch_gtk_widget_unparent(child.widget)
            }
        }
        attachedChildren.subList(index, end).clear()
        ctx.clearLayoutCache()
        ctx.markDirty()
    }

    fun onChildrenMoved(from: Int, to: Int, count: Int) {
        if (from == to || count <= 0) return
        val moved = attachedChildren.subList(from, from + count).toList()
        attachedChildren.subList(from, from + count).clear()
        attachedChildren.addAll(to, moved)
        var prev = prevNonOverlayWidget(to)
        for (child in moved) {
            if (child !is GtkOverlayNode) {
                birch_gtk_widget_insert_after(child.widget, parentWidget, prev)
                prev = child.widget
            }
        }
        ctx.markDirty()
    }

    fun unparentAll() {
        for (child in attachedChildren) {
            if (child !is GtkOverlayNode && !child.isDisposed) {
                birch_gtk_widget_unparent(child.widget)
            }
        }
        attachedChildren.clear()
    }
}

private class GtkContainerHelper(
    isRoot: Boolean,
    private val ctx: GtkHostContext,
    override val nodeId: Long = ctx.nextNodeId(),
    vararg classes: String,
) : GtkWidgetNode {
    private val delegate = GtkContainerDelegate(isRoot, ctx)
    private lateinit var host: BirchNode
    private var delegateRef: StableRef<GtkLayoutDelegate>? = StableRef.create(delegate)
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(gtkMeasureCallback, gtkAllocateCallback, delegateRef!!.asCPointer()),
        nodeId,
        *classes,
    ).also { birch_gtk_container_set_zero_min_size(it, 1) }
    private val childList = GtkChildListHelper(widget, ctx)
    private var disposed = false
    override val isDisposed: Boolean get() = disposed
    private var lastSyncedModifier: ResolvedModifier? = null
    private var lastSyncedBorderW: Float = Float.NaN
    private var lastSyncedLayoutKey: Any? = null

    fun bindHost(node: BirchNode) {
        host = node
        delegate.host = node
    }

    fun lastNonOverlayWidget(): CPointer<GtkWidget>? = childList.lastNonOverlayWidget()

    fun sync(layoutKey: Any? = null, forceLayout: Boolean = false) {
        if (disposed) return
        val bw = host.style.borderWidth?.takeIf { it.isSpecified && it.value > 0f }?.value ?: 0f
        val mod = host.resolvedModifier
        val needsLayout = forceLayout ||
            mod != lastSyncedModifier ||
            bw != lastSyncedBorderW ||
            layoutKey != lastSyncedLayoutKey
        lastSyncedModifier = mod
        lastSyncedBorderW = bw
        lastSyncedLayoutKey = layoutKey
        syncContainerPeer(host, nodeId, widget, host.style, ctx, needsLayout = needsLayout)
    }

    fun onChildInserted(index: Int, child: BirchNode) {
        if (!disposed) childList.onChildInserted(index, child)
    }

    fun onChildrenRemoved(index: Int, count: Int) {
        if (!disposed) childList.onChildrenRemoved(index, count)
    }

    fun onChildrenMoved(from: Int, to: Int, count: Int) {
        if (!disposed) childList.onChildrenMoved(from, to, count)
    }

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        birch_gtk_container_clear_callbacks(widget)
        childList.unparentAll()
        birch_gtk_widget_unparent(widget)
        delegateRef?.let { it.dispose() }
        delegateRef = null
        birch_gtk_object_unref(widget)
    }
}

internal class GtkRootNode(private val ctx: GtkHostContext) : BirchRootNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(
        isRoot = true,
        ctx = ctx,
        nodeId = nodeId,
        "birch-root",
        "birch-s${ctx.sessionId}",
    ).also { it.bindHost(this) }
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed
    private val mountedOverlays = mutableListOf<GtkOverlayNode>()
    private var keyController: COpaquePointer? = null

    init {
        ctx.attachRootWidget(widget)
        val keyRef = StableRef.create(this)
        keyController = birch_gtk_widget_add_key_controller(
            widget,
            1,
            gtkRootKeyPressedCallback,
            keyRef.asCPointer(),
            gtkDisposeStableRefCallback,
        )
    }

    private fun collectActiveOverlays(node: BirchNode, out: MutableList<GtkOverlayNode>) {
        if (node is GtkOverlayNode && node.isActiveOverlay) {
            out += node
        }
        if (node is BirchLazyListNode) {
            for (slot in node.activeSlotsInOrder()) {
                collectActiveOverlays(slot.root, out)
            }
        }
        for (child in node.children) {
            collectActiveOverlays(child, out)
        }
    }

    internal fun dispatchEscapeKey(): Boolean {
        if (isDisposed) return false
        val active = mutableListOf<GtkOverlayNode>()
        collectActiveOverlays(this, active)
        val top = active.lastOrNull() ?: return false
        val overlay = top as BirchOverlayNode
        if (overlay.dismissOnEscape) {
            overlay.onDismissRequest?.invoke(OverlayDismissReason.EscapeOrBack)
            return true
        }
        return top.isModalOverlay
    }

    internal fun detachOverlay(overlay: GtkOverlayNode) {
        if (mountedOverlays.remove(overlay)) {
            if (!overlay.isScrimDisposed) {
                birch_gtk_widget_unparent(overlay.scrimWidget)
            }
            if (!overlay.isDisposed) {
                birch_gtk_widget_unparent(overlay.widget)
            }
            overlay.attachedRoot = null
        }
    }

    private fun detachAllOverlays() {
        for (overlay in mountedOverlays.toList()) {
            if (!overlay.isScrimDisposed) {
                birch_gtk_widget_unparent(overlay.scrimWidget)
            }
            if (!overlay.isDisposed) {
                birch_gtk_widget_unparent(overlay.widget)
            }
            overlay.attachedRoot = null
        }
        mountedOverlays.clear()
    }

    internal fun syncAndAllocateOverlays(viewportW: Float, viewportH: Float) {
        if (isDisposed) return
        val active = mutableListOf<GtkOverlayNode>()
        collectActiveOverlays(this, active)
        val activeSet = active.toSet()

        val stale = mountedOverlays.filter { it !in activeSet }
        for (overlay in stale) {
            detachOverlay(overlay)
        }

        if (active.isEmpty()) return

        // Rebuild tail sibling order of overlay scrim+surface widgets above normal children.
        var prev: CPointer<GtkWidget>? = helper.lastNonOverlayWidget()
        for (overlay in active) {
            if (birch_gtk_widget_get_parent(overlay.scrimWidget) !== widget) {
                birch_gtk_widget_unparent(overlay.scrimWidget)
                birch_gtk_widget_insert_after(overlay.scrimWidget, widget, prev)
            } else {
                birch_gtk_widget_insert_after(overlay.scrimWidget, widget, prev)
            }
            prev = overlay.scrimWidget

            if (birch_gtk_widget_get_parent(overlay.widget) !== widget) {
                birch_gtk_widget_unparent(overlay.widget)
                birch_gtk_widget_insert_after(overlay.widget, widget, prev)
            } else {
                birch_gtk_widget_insert_after(overlay.widget, widget, prev)
            }
            prev = overlay.widget
            overlay.attachedRoot = this
            if (overlay !in mountedOverlays) mountedOverlays += overlay
        }

        for (overlay in active) {
            overlay.layoutAndAllocate(viewportW, viewportH)
        }
    }

    override fun onInserted() = helper.sync()
    override fun onUpdated() = helper.sync()
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRelease() {
        // Host-owned applier root: never dispose on Compose slot release; teardown uses onRemoved/disposePeer.
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
    override fun disposePeer() {
        if (isDisposed) return
        detachAllOverlays()
        keyController?.let { ctrl ->
            birch_gtk_widget_remove_controller(widget, ctrl)
            keyController = null
        }
        ctx.detachRootWidget()
        helper.disposePeer()
    }
}

internal class GtkBoxNode private constructor(
    private val ctx: GtkHostContext,
    private val helper: GtkContainerHelper,
) : BirchBoxNode(), GtkWidgetNode by helper {
    constructor(ctx: GtkHostContext) : this(ctx, GtkContainerHelper(isRoot = false, ctx = ctx, classes = arrayOf("birch-box")))
    init { helper.bindHost(this) }

    override fun onInserted() = helper.sync(alignment)
    override fun onUpdated() = helper.sync(alignment)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

internal class GtkColumnNode private constructor(
    private val ctx: GtkHostContext,
    private val helper: GtkContainerHelper,
) : BirchColumnNode(), GtkWidgetNode by helper {
    constructor(ctx: GtkHostContext) : this(ctx, GtkContainerHelper(isRoot = false, ctx = ctx, classes = arrayOf("birch-column")))
    init { helper.bindHost(this) }

    override fun onInserted() = helper.sync(arrangement to alignment)
    override fun onUpdated() = helper.sync(arrangement to alignment)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

internal class GtkRowNode private constructor(
    private val ctx: GtkHostContext,
    private val helper: GtkContainerHelper,
) : BirchRowNode(), GtkWidgetNode by helper {
    constructor(ctx: GtkHostContext) : this(ctx, GtkContainerHelper(isRoot = false, ctx = ctx, classes = arrayOf("birch-row")))
    init { helper.bindHost(this) }

    override fun onInserted() = helper.sync(arrangement to alignment)
    override fun onUpdated() = helper.sync(arrangement to alignment)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

internal class GtkLayoutNode private constructor(
    private val ctx: GtkHostContext,
    private val helper: GtkContainerHelper,
) : BirchLayoutNode(), GtkWidgetNode by helper {
    constructor(ctx: GtkHostContext) : this(ctx, GtkContainerHelper(isRoot = false, ctx = ctx, classes = arrayOf("birch-layout")))
    init { helper.bindHost(this) }

    override fun onInserted() = helper.sync(layoutPolicy)
    override fun onUpdated() = helper.sync(layoutPolicy)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

internal class GtkFlowRowNode private constructor(
    private val ctx: GtkHostContext,
    private val helper: GtkContainerHelper,
) : BirchFlowRowNode(), GtkWidgetNode by helper {
    constructor(ctx: GtkHostContext) : this(ctx, GtkContainerHelper(isRoot = false, ctx = ctx, classes = arrayOf("birch-flow-row")))
    init { helper.bindHost(this) }

    override fun onInserted() = helper.sync(Triple(arrangement, alignment, crossAxisSpacing))
    override fun onUpdated() = helper.sync(Triple(arrangement, alignment, crossAxisSpacing))
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

internal class GtkFlowColumnNode private constructor(
    private val ctx: GtkHostContext,
    private val helper: GtkContainerHelper,
) : BirchFlowColumnNode(), GtkWidgetNode by helper {
    constructor(ctx: GtkHostContext) : this(ctx, GtkContainerHelper(isRoot = false, ctx = ctx, classes = arrayOf("birch-flow-column")))
    init { helper.bindHost(this) }

    override fun onInserted() = helper.sync(Triple(arrangement, alignment, crossAxisSpacing))
    override fun onUpdated() = helper.sync(Triple(arrangement, alignment, crossAxisSpacing))
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = helper.onChildrenMoved(from, to, count)
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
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
        private var lastAllocatedIsRtl: Boolean? = null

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
            val resolved = resolvedModifier
            val cachedBounds = ctx.layoutResult.bounds[this@GtkScrollNode]
            val cachedContentH = ctx.layoutResult.scrollContentHeights[this@GtkScrollNode]
            val contentH = if (
                cachedBounds != null &&
                cachedContentH != null &&
                (forSize < 0 || cachedBounds.width.roundToInt() == forSize)
            ) {
                cachedContentH
            } else {
                val vpWidth = if (forSize >= 0) {
                    forSize.toFloat()
                } else {
                    cachedBounds?.width
                        ?: ctx.layoutEngine.measureOuterSize(this@GtkScrollNode, ctx.measurer).width
                }
                ctx.layoutEngine.layoutSubtree(
                    this@GtkScrollNode,
                    LayoutRect(0f, 0f, vpWidth.coerceAtLeast(0f), 0f),
                    ctx.measurer,
                ).contentHeightOf(this@GtkScrollNode)
            }
            val totalH = ceil(contentH + resolved.verticalPadding).toInt().coerceAtLeast(0)
            if (minOut != null) minOut.pointed.value = totalH
            if (natOut != null) natOut.pointed.value = totalH
        }

        override fun onAllocate(width: Int, height: Int) {
            val w = width.toFloat().coerceAtLeast(0f)
            val h = height.toFloat().coerceAtLeast(0f)
            val isRtl = birch_gtk_widget_is_rtl(widget) != 0
            val dirChanged = lastAllocatedIsRtl != null && lastAllocatedIsRtl != isRtl
            lastAllocatedIsRtl = isRtl
            val cached = ctx.layoutResult.bounds[this@GtkScrollNode]
            if (!dirChanged && cached != null && cached.width.roundToInt() == width) {
                allocateChildren(children, cached.x, cached.y, ctx.layoutResult)
                return
            }
            val sub = ctx.layoutEngine.layoutSubtree(
                this@GtkScrollNode,
                LayoutRect(0f, 0f, w, h),
                ctx.measurer,
            )
            ctx.withLayoutResult(sub) {
                allocateChildren(children, 0f, 0f, sub)
            }
        }
    }

    private var paneRef: StableRef<GtkLayoutDelegate>? = StableRef.create(paneDelegate)
    private val contentPane: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(gtkMeasureCallback, gtkAllocateCallback, paneRef!!.asCPointer()),
        paneNodeId,
        "birch-scroll-content",
    )
    private val childList = GtkChildListHelper(contentPane, ctx)
    private var disposed = false
    override val isDisposed: Boolean get() = disposed

    init {
        ctx.registerScrollPane(contentPane)
        birch_gtk_scrolled_window_set_child(widget, contentPane)
    }

    override fun onInserted() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onUpdated() = syncContainerPeer(this, nodeId, widget, style, ctx)
    override fun onChildUpdated(child: BirchNode) = ctx.markDirty()
    override fun onChildInserted(index: Int, child: BirchNode) { if (!disposed) childList.onChildInserted(index, child) }
    override fun onChildrenRemoved(index: Int, count: Int) { if (!disposed) childList.onChildrenRemoved(index, count) }
    override fun onChildrenMoved(from: Int, to: Int, count: Int) { if (!disposed) childList.onChildrenMoved(from, to, count) }
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        ctx.unregisterScrollPane(contentPane)
        birch_gtk_container_clear_callbacks(contentPane)
        childList.unparentAll()
        birch_gtk_scrolled_window_set_child(widget, null)
        paneRef?.let { it.dispose() }
        paneRef = null
        birch_gtk_object_unref(contentPane)
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkLazySlotNode private constructor(
    private val ctx: GtkHostContext,
    private val onContentChanged: () -> Unit,
    private val helper: GtkContainerHelper,
) : BirchLazySlotNode(), GtkWidgetNode by helper {
    constructor(ctx: GtkHostContext, onContentChanged: () -> Unit) : this(
        ctx,
        onContentChanged,
        GtkContainerHelper(isRoot = false, ctx = ctx, classes = arrayOf("birch-lazy-item")),
    )
    init { helper.bindHost(this) }

    internal var cachedOuterSize: LayoutSize? = null

    fun invalidateMeasurement() {
        cachedOuterSize = null
    }

    override fun onInserted() = helper.sync(orientation)

    override fun onUpdated() {
        cachedOuterSize = null
        helper.sync(orientation)
        onContentChanged()
    }

    override fun onSlotContentChanged() {
        cachedOuterSize = null
        onContentChanged()
    }

    override fun onChildUpdated(child: BirchNode) {
        cachedOuterSize = null
        ctx.markDirty()
        super.onChildUpdated(child)
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        cachedOuterSize = null
        helper.onChildInserted(index, child)
        super.onChildInserted(index, child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        cachedOuterSize = null
        helper.onChildrenRemoved(index, count)
        super.onChildrenRemoved(index, count)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        cachedOuterSize = null
        helper.onChildrenMoved(from, to, count)
        super.onChildrenMoved(from, to, count)
    }

    override fun onRelease() { helper.disposePeer(); super.onRelease() }
    override fun onRemoved() { helper.disposePeer(); super.onRemoved() }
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
            val resolved = resolvedModifier
            val isVertical = this@GtkLazyListNode.orientation == Orientation.Vertical
            val measuringMainAxis = (orientation == 1 && isVertical) || (orientation == 0 && !isVertical)
            if (measuringMainAxis) {
                val mainPad = if (isVertical) resolved.verticalPadding else resolved.horizontalPadding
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

            val resolved = resolvedModifier
            val isRtl = birch_gtk_widget_is_rtl(widget) != 0
            val padLeft = resolved.resolvedLeft(isRtl)
            val padRight = resolved.resolvedRight(isRtl)
            val vpOuter = resolveViewportOuterSize()
            val innerWidth = (vpOuter.width - (padLeft + padRight)).coerceAtLeast(0f)
            val innerHeight = (vpOuter.height - resolved.verticalPadding).coerceAtLeast(0f)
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

            val alignment = arrangement.effectiveAlignment(this@GtkLazyListNode.alignment)
            for (slot in activeSlotsInOrder()) {
                val slotNode = slot.root as? GtkLazySlotNode ?: continue
                if (slotNode.isDisposed) continue
                if (birch_gtk_widget_get_parent(slotNode.widget) != contentPane) continue
                val size = slotNode.cachedOuterSize
                    ?: ctx.layoutEngine.measureOuterSize(slotNode, ctx.measurer).also { slotNode.cachedOuterSize = it }
                val mainOffset = viewport.offsetOf(slot.index)
                val mainSize = if (isVertical) size.height else size.width
                val crossChild = if (isVertical) size.width else size.height
                val crossSize = if (alignment == Alignment.Fill) innerCross else crossChild
                val crossOffset = when (alignment) {
                    Alignment.Fill, Alignment.Start -> 0f
                    Alignment.Center -> (innerCross - crossChild) / 2f
                    Alignment.End -> innerCross - crossChild
                }
                val slotW = if (isVertical) crossSize else mainSize
                val slotH = if (isVertical) mainSize else crossSize
                val slotLayout = ctx.layoutEngine.layoutSubtree(
                    slotNode,
                    LayoutRect(0f, 0f, slotW, slotH),
                    ctx.measurer,
                )
                val scale = slotNode.scaleElement()
                ctx.withLayoutResult(slotLayout) {
                    if (isVertical) {
                        birch_gtk_widget_allocate_child(
                            slotNode.widget,
                            padLeft + crossOffset,
                            resolved.resolvedTop + mainOffset,
                            slotW,
                            slotH,
                            scale?.scaleX ?: 1f,
                            scale?.scaleY ?: 1f,
                        )
                    } else {
                        birch_gtk_widget_allocate_child(
                            slotNode.widget,
                            padLeft + mainOffset,
                            resolved.resolvedTop + crossOffset,
                            slotW,
                            slotH,
                            scale?.scaleX ?: 1f,
                            scale?.scaleY ?: 1f,
                        )
                    }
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
        ctx.registerLazyList(this)
        birch_gtk_scrolled_window_set_child(widget, contentPane)
        val vRef = StableRef.create(this)
        vscrollHandlerId = birch_gtk_scrolled_window_on_vscroll_changed(
            widget,
            gtkLazyVScrollChangedCallback,
            vRef.asCPointer(),
            gtkDisposeStableRefCallback,
        )
        val hRef = StableRef.create(this)
        hscrollHandlerId = birch_gtk_scrolled_window_on_hscroll_changed(
            widget,
            gtkLazyHScrollChangedCallback,
            hRef.asCPointer(),
            gtkDisposeStableRefCallback,
        )
    }

    private fun resolveViewportOuterSize(): LayoutSize {
        val resolved = resolvedModifier
        val laid = ctx.layoutResult.bounds[this]
        val swW = birch_gtk_widget_get_width(widget).toFloat()
        val swH = birch_gtk_widget_get_height(widget).toFloat()
        val w = when {
            swW > 0f -> swW
            laid != null && laid.width > 0f -> laid.width
            lastViewportWidth > 0f -> lastViewportWidth
            resolved.width.isSpecified -> resolved.width.value
            else -> viewport.fallbackViewportSize
        }
        val h = when {
            swH > 0f -> swH
            laid != null && laid.height > 0f -> laid.height
            lastViewportHeight > 0f -> lastViewportHeight
            resolved.height.isSpecified -> resolved.height.value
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
        slotNode.invalidateMeasurement()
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
            val resolved = resolvedModifier
            val isVertical = orientation == Orientation.Vertical
            val vpOuter = resolveViewportOuterSize()
            val innerMain = if (isVertical) {
                (vpOuter.height - resolved.verticalPadding).coerceAtLeast(0f)
            } else {
                (vpOuter.width - resolved.horizontalPadding).coerceAtLeast(0f)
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
            val measuredIndices = HashSet<Int>()
            fun measureActiveSlots() {
                for (slot in activeSlotsInOrder()) {
                    val slotNode = slot.root as? GtkLazySlotNode ?: continue
                    val cached = slotNode.cachedOuterSize
                    if (cached != null && !measuredIndices.add(slot.index)) continue
                    val measured = cached ?: ctx.layoutEngine.measureOuterSize(slotNode, ctx.measurer).also {
                        slotNode.cachedOuterSize = it
                    }
                    measuredIndices.add(slot.index)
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
        ctx.styleSheets.clearNodeRule(nodeId, widget)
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
    private var lastText: String? = null
    private var lastAlign: TextAlign? = null
    private var lastModifier: ResolvedModifier? = null
    private var lastFontStyle: dev.babananick.birch.core.ui.TextStyle? = null

    private fun sync() {
        if (disposed) return
        val effectiveAlign = textStyle.textAlign ?: style.textStyle?.textAlign ?: TextAlign.Start
        if (text != lastText) {
            birch_gtk_label_set_text(widget, text)
        }
        if (effectiveAlign != lastAlign) {
            birch_gtk_label_set_align(
                widget,
                when (effectiveAlign) {
                    TextAlign.Start -> 0
                    TextAlign.Center -> 1
                    TextAlign.End -> 2
                },
            )
        }
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        val template = buildNodeRuleTemplate(
            style = style,
            nodeTextStyle = textStyle,
            resolvedModifier = resolvedModifier,
            emitModifierPadding = true,
        )
        applyNodeRuleTemplate(nodeId, widget, template, ctx)
        val mergedText = when {
            style.textStyle != null -> style.textStyle!!.merge(textStyle)
            else -> textStyle
        }
        val needsLayout = text != lastText ||
            effectiveAlign != lastAlign ||
            resolvedModifier != lastModifier ||
            mergedText.fontSize != lastFontStyle?.fontSize ||
            mergedText.fontWeight != lastFontStyle?.fontWeight ||
            mergedText.fontFamily != lastFontStyle?.fontFamily ||
            mergedText.fontSource != lastFontStyle?.fontSource ||
            mergedText.lineHeight != lastFontStyle?.lineHeight
        lastText = text
        lastAlign = effectiveAlign
        lastModifier = resolvedModifier
        lastFontStyle = mergedText
        ctx.markDirty(needsLayout = needsLayout)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ctx.styleSheets.clearNodeRule(nodeId, widget)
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
    private var lastModifier: ResolvedModifier? = null
    private var lastBorderW: Float = Float.NaN

    init {
        val ref = StableRef.create(this)
        clickHandlerId = birch_gtk_button_on_clicked(
            widget,
            gtkButtonClickedCallback,
            ref.asCPointer(),
            gtkDisposeStableRefCallback,
        )
    }

    private fun sync() {
        if (disposed) return
        birch_gtk_widget_set_sensitive(widget, if (enabled) 1 else 0)
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        val template = buildNodeRuleTemplate(
            style = style,
            nodeTextStyle = null,
            resolvedModifier = resolvedModifier,
            emitModifierPadding = true,
        )
        applyNodeRuleTemplate(nodeId, widget, template, ctx)
        val bw = style.borderWidth?.takeIf { it.isSpecified && it.value > 0f }?.value ?: 0f
        val needsLayout = resolvedModifier != lastModifier || bw != lastBorderW
        lastModifier = resolvedModifier
        lastBorderW = bw
        ctx.markDirty(needsLayout = needsLayout)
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
        onClick = {}
        ctx.styleSheets.clearNodeRule(nodeId, widget)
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


internal class GtkImageNode(private val ctx: GtkHostContext) : dev.babananick.birch.core.image.BirchImageNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(
        dev.babananick.birch.gtk.cinterop.birch_gtk_image_new(),
        nodeId,
        "birch-image",
    )

    private var disposed = false
    private var deactivated = false
    override val isDisposed: Boolean get() = disposed
    private var generation = 0
    private var lastAppliedSource: ImageSource? = null
    private var lastAppliedEngine: ImageNetworkEngine? = null
    private var sourceLoaded = false
    private var pendingReloadOnReuse = false
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + SharedGlibMainDispatcher)

    private fun sync() {
        if (disposed || deactivated) return
        dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_content_fit(widget, contentFit(contentScale))
        dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_alternative_text(widget, contentDescription)
        applySource(force = false)
        val template = buildNodeRuleTemplate(
            style = style,
            nodeTextStyle = null,
            resolvedModifier = resolvedModifier,
            emitModifierPadding = true,
        )
        applyNodeRuleTemplate(nodeId, widget, template, ctx)
        ctx.markDirty()
    }

    private fun contentFit(scale: dev.babananick.birch.core.image.ContentScale): Int = when (scale) {
        dev.babananick.birch.core.image.ContentScale.Fit -> 1       // GTK_CONTENT_FIT_CONTAIN
        dev.babananick.birch.core.image.ContentScale.Crop -> 2      // GTK_CONTENT_FIT_COVER
        dev.babananick.birch.core.image.ContentScale.FillBounds -> 0 // GTK_CONTENT_FIT_FILL
        dev.babananick.birch.core.image.ContentScale.Inside -> 3    // GTK_CONTENT_FIT_SCALE_DOWN
        dev.babananick.birch.core.image.ContentScale.None -> 3
    }

    private fun applySource(force: Boolean) {
        val src = source
        val engine = if (src is ImageSource.Remote) resolveImageNetworkEngine(networkEngine) else null
        if (!force && src == lastAppliedSource && engine === lastAppliedEngine) {
            return
        }
        lastAppliedSource = src
        lastAppliedEngine = engine
        sourceLoaded = false
        pendingReloadOnReuse = false
        val myGen = ++generation
        fun launchRemoteLoad(url: String, headers: Map<String, String>) {
            scope.launch {
                var decodedTexture: COpaquePointer? = null
                try {
                    if (engine != null) {
                        val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            engine.fetch(url, headers)
                        }
                        if (disposed || deactivated || myGen != generation) return@launch
                        applyBytes(bytes)
                    } else {
                        decodedTexture = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            fetchGtkUriTexture(url, headers)
                        }
                        if (disposed || deactivated || myGen != generation) return@launch
                        if (decodedTexture != null) {
                            dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_from_texture(widget, decodedTexture)
                        } else {
                            dev.babananick.birch.gtk.cinterop.birch_gtk_image_clear(widget)
                        }
                    }
                    sourceLoaded = true
                    ctx.markDirty()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    if (!disposed && !deactivated && myGen == generation) {
                        dev.babananick.birch.gtk.cinterop.birch_gtk_image_clear(widget)
                        ctx.markDirty()
                    }
                } finally {
                    decodedTexture?.let { birch_gtk_object_unref(it) }
                }
            }
        }
        when (src) {
            is ImageSource.LocalFile -> {
                dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_from_file(widget, src.path)
                sourceLoaded = true
            }
            is ImageSource.Bytes -> {
                applyBytes(src.bytes)
                sourceLoaded = true
            }
            is ImageSource.Remote -> {
                launchRemoteLoad(src.url, src.headers)
            }
            is ImageSource.PlatformHandle -> {
                when (val handle = src.handle) {
                    is String -> {
                        if (handle.startsWith("http://") || handle.startsWith("https://")) {
                            launchRemoteLoad(handle, emptyMap())
                        } else if (handle.startsWith("resource:///") || handle.startsWith("file://")) {
                            dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_from_uri(widget, handle)
                            sourceLoaded = true
                        } else if ("://" !in handle) {
                            dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_from_file(widget, handle)
                            sourceLoaded = true
                        } else {
                            dev.babananick.birch.gtk.cinterop.birch_gtk_image_clear(widget)
                        }
                    }
                    is CPointer<*> -> {
                        dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_from_texture(
                            widget,
                            handle,
                        )
                        sourceLoaded = true
                    }
                    else -> {
                        dev.babananick.birch.gtk.cinterop.birch_gtk_image_clear(widget)
                    }
                }
            }
        }
    }

    private fun fetchGtkUriTexture(url: String, headers: Map<String, String>): COpaquePointer? = memScoped {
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
        birch_gtk_fetch_uri_texture(
            uri = url,
            headers = headerPtrs,
            header_count = headerList.size.toULong(),
        )
    }

    private fun applyBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) {
            dev.babananick.birch.gtk.cinterop.birch_gtk_image_clear(widget)
            return
        }
        bytes.usePinned { pinned ->
            dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_from_bytes(widget, pinned.addressOf(0).reinterpret(), bytes.size.toULong())
        }
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onDeactivate() {
        deactivated = true
        generation++
        scope.coroutineContext.cancelChildren()
        pendingReloadOnReuse = !sourceLoaded
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        if (!disposed) {
            sync()
            if (pendingReloadOnReuse) {
                applySource(force = true)
            }
        }
        super.onReuse()
    }

    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        generation++
        scope.cancel()
        ctx.styleSheets.clearNodeRule(nodeId, widget)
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
    private var lastModifier: ResolvedModifier? = null

    private fun sync() {
        if (disposed) return
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        val template = buildNodeRuleTemplate(
            style = style,
            nodeTextStyle = null,
            resolvedModifier = resolvedModifier,
            emitModifierPadding = false,
        )
        applyNodeRuleTemplate(nodeId, widget, template, ctx)
        val needsLayout = resolvedModifier != lastModifier
        lastModifier = resolvedModifier
        ctx.markDirty(needsLayout = needsLayout)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

private class GtkToggleHelper(
    private val ctx: GtkHostContext,
    rawWidget: CPointer<GtkWidget>?,
    cssClass: String,
    private val indicatorSelector: String?,
) : GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(rawWidget, nodeId, cssClass)
    var handlerId: ULong = 0uL
    var syncing: Boolean = false
    private var disposed: Boolean = false
    override val isDisposed: Boolean get() = disposed
    private var lastModifier: ResolvedModifier? = null

    inline fun runSyncing(block: () -> Unit) {
        if (disposed) return
        syncing = true
        try {
            block()
        } finally {
            syncing = false
        }
    }

    fun syncCommon(
        resolved: ResolvedModifier,
        enabled: Boolean,
        style: StyleSpec,
        applyActive: () -> Unit,
    ) {
        if (disposed) return
        birch_gtk_widget_set_align(
            widget,
            halign = if (resolved.width.isSpecified) 0 else 2,
            valign = if (resolved.height.isSpecified) 0 else 2,
        )
        birch_gtk_widget_set_sensitive(widget, if (enabled) 1 else 0)
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        applyActive()
        val template = buildSelectionControlRuleTemplate(style, resolved, indicatorSelector)
        applyNodeRuleTemplate(nodeId, widget, template, ctx)
        val needsLayout = resolved != lastModifier
        lastModifier = resolved
        ctx.markDirty(needsLayout = needsLayout)
    }

    fun disposeWith(onBeforeUnparent: () -> Unit) {
        if (disposed) return
        disposed = true
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        if (handlerId != 0uL) {
            birch_gtk_signal_disconnect(widget, handlerId)
            handlerId = 0uL
        }
        onBeforeUnparent()
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }

    override fun disposePeer() = disposeWith {}
}

internal class GtkSwitchNode private constructor(
    private val helper: GtkToggleHelper,
) : BirchSwitchNode(), GtkWidgetNode by helper {
    constructor(ctx: GtkHostContext) : this(
        GtkToggleHelper(ctx, birch_gtk_switch_new(), "birch-switch", indicatorSelector = null),
    )

    internal val syncing: Boolean get() = helper.syncing

    init {
        val ref = StableRef.create(this)
        helper.handlerId = birch_gtk_switch_on_state_set(
            widget,
            gtkSwitchStateSetCallback,
            ref.asCPointer(),
            gtkDisposeStableRefCallback,
        )
    }

    internal fun syncActive(value: Boolean) = helper.runSyncing {
        birch_gtk_switch_set_active(widget, if (value) 1 else 0)
    }

    private fun sync() = helper.syncCommon(resolvedModifier, enabled, style) { syncActive(checked) }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
    override fun disposePeer() = helper.disposeWith { onCheckedChange = null }
}

internal class GtkCheckboxNode private constructor(
    private val helper: GtkToggleHelper,
) : BirchCheckboxNode(), GtkWidgetNode by helper {
    constructor(ctx: GtkHostContext) : this(
        GtkToggleHelper(ctx, birch_gtk_check_button_new(), "birch-checkbox", indicatorSelector = "check"),
    )

    internal val syncing: Boolean get() = helper.syncing

    init {
        val ref = StableRef.create(this)
        helper.handlerId = birch_gtk_check_button_on_toggled(
            widget,
            gtkCheckboxToggledCallback,
            ref.asCPointer(),
            gtkDisposeStableRefCallback,
        )
    }

    internal fun syncActive(value: Boolean) = helper.runSyncing {
        birch_gtk_check_button_set_active(widget, if (value) 1 else 0)
    }

    private fun sync() = helper.syncCommon(resolvedModifier, enabled, style) { syncActive(checked) }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
    override fun disposePeer() = helper.disposeWith { onCheckedChange = null }
}

internal class GtkRadioButtonNode private constructor(
    private val helper: GtkToggleHelper,
) : BirchRadioButtonNode(), GtkWidgetNode by helper {
    constructor(ctx: GtkHostContext) : this(
        GtkToggleHelper(ctx, birch_gtk_check_button_new(), "birch-radio", indicatorSelector = "radio"),
    )

    @Suppress("UNCHECKED_CAST")
    private val groupAnchor: CPointer<GtkWidget> =
        birch_gtk_object_ref_sink(birch_gtk_check_button_new()) as CPointer<GtkWidget>

    internal val syncing: Boolean get() = helper.syncing

    init {
        birch_gtk_check_button_set_group(widget, groupAnchor)
        val ref = StableRef.create(this)
        helper.handlerId = birch_gtk_check_button_on_toggled(
            widget,
            gtkRadioToggledCallback,
            ref.asCPointer(),
            gtkDisposeStableRefCallback,
        )
    }

    internal fun syncSelected(value: Boolean) = helper.runSyncing {
        if (value) {
            birch_gtk_check_button_set_active(widget, 1)
        } else if (birch_gtk_check_button_get_active(widget) != 0) {
            birch_gtk_check_button_set_active(groupAnchor, 1)
        }
    }

    private fun sync() = helper.syncCommon(resolvedModifier, enabled, style) { syncSelected(selected) }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }

    override fun disposePeer() = helper.disposeWith {
        onClick = null
        birch_gtk_check_button_set_group(widget, null)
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
            val resolved = resolvedModifier
            val child = hostedChild
            if (child == null) {
                val size = if (orientation == 0) resolved.width else resolved.height
                val explicit = size.takeIf { it.isSpecified }?.value
                val padDim = if (orientation == 0) resolved.horizontalPadding else resolved.verticalPadding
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
                        (forSize.toFloat() - resolved.verticalPadding).roundToInt().coerceAtLeast(0)
                    } else {
                        -1
                    }
                    birch_gtk_widget_measure(child, 0, forH, minV.ptr, natV.ptr)
                    val explicitW = resolved.width.takeIf { it.isSpecified }?.value
                    val outMin = ceil(explicitW ?: (minV.value.toFloat() + resolved.horizontalPadding)).toInt().coerceAtLeast(0)
                    val outNat = ceil(explicitW ?: (natV.value.toFloat() + resolved.horizontalPadding)).toInt().coerceAtLeast(outMin)
                    if (minOut != null) minOut.pointed.value = outMin
                    if (natOut != null) natOut.pointed.value = outNat
                } else {
                    val minW = alloc<IntVar>()
                    val natW = alloc<IntVar>()
                    birch_gtk_widget_measure(child, 0, -1, minW.ptr, natW.ptr)
                    val rawForW = when {
                        forSize >= 0 -> (forSize.toFloat() - resolved.horizontalPadding).roundToInt().coerceAtLeast(0)
                        resolved.width.isSpecified -> (resolved.width.value - resolved.horizontalPadding).roundToInt().coerceAtLeast(0)
                        else -> natW.value
                    }
                    val safeForW = maxOf(rawForW, minW.value)
                    birch_gtk_widget_measure(child, 1, safeForW, minV.ptr, natV.ptr)
                    val explicitH = resolved.height.takeIf { it.isSpecified }?.value
                    val outMin = ceil(explicitH ?: (minV.value.toFloat() + resolved.verticalPadding)).toInt().coerceAtLeast(0)
                    val outNat = ceil(explicitH ?: (natV.value.toFloat() + resolved.verticalPadding)).toInt().coerceAtLeast(outMin)
                    if (minOut != null) minOut.pointed.value = outMin
                    if (natOut != null) natOut.pointed.value = outNat
                }
            }
        }

        override fun onAllocate(width: Int, height: Int) {
            val child = hostedChild ?: return
            val resolved = resolvedModifier
            val isRtl = birch_gtk_widget_is_rtl(widget) != 0
            val padLeft = resolved.resolvedLeft(isRtl)
            val padRight = resolved.resolvedRight(isRtl)
            val innerW = (width.toFloat() - (padLeft + padRight)).coerceAtLeast(0f)
            val innerH = (height.toFloat() - resolved.verticalPadding).coerceAtLeast(0f)
            birch_gtk_widget_allocate_child(
                child,
                padLeft,
                resolved.resolvedTop,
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
        val resolved = resolvedModifier
        val explicitInnerW = resolved.width.takeIf { it.isSpecified }?.value?.let {
            (it - resolved.horizontalPadding).roundToInt().coerceAtLeast(0)
        } ?: -1
        val inner = ctx.measureGtkWidget(child, explicitInnerW)
        return LayoutSize(
            width = inner.width + resolved.horizontalPadding,
            height = inner.height + resolved.verticalPadding,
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
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        birch_gtk_container_clear_callbacks(widget)
        birch_gtk_widget_unparent(widget)
        delegateRef?.let { it.dispose() }
        delegateRef = null
        birch_gtk_object_unref(widget)
    }
}

internal interface GtkOverlayNode : GtkWidgetNode {
    val scrimWidget: CPointer<GtkWidget>
    val isScrimDisposed: Boolean
    val isActiveOverlay: Boolean
    val isModalOverlay: Boolean
    var attachedRoot: GtkRootNode?
    var overlayLayoutResult: LayoutResult?
    fun handleScrimClick()
    fun layoutAndAllocate(viewportW: Float, viewportH: Float)
}

private class GtkOverlaySupport(
    private val ctx: GtkHostContext,
    vararg classes: String,
) : GtkOverlayNode {
    override val nodeId: Long = ctx.nextNodeId()
    val scrimNodeId: Long = ctx.nextNodeId()
    override val scrimWidget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(null, null, null),
        scrimNodeId,
        "birch-overlay-scrim",
    )
    val helper = GtkContainerHelper(isRoot = false, ctx = ctx, nodeId = nodeId, *classes)
    override val widget: CPointer<GtkWidget> get() = helper.widget
    override val isDisposed: Boolean get() = helper.isDisposed
    override var isScrimDisposed: Boolean = false
        private set
    override var attachedRoot: GtkRootNode? = null
    override var overlayLayoutResult: LayoutResult? = null
    private lateinit var node: BirchOverlayNode
    private lateinit var owner: GtkOverlayNode
    private var clickController: COpaquePointer? = null
    private var deactivated: Boolean = false

    fun bind(overlay: BirchOverlayNode, overlayOwner: GtkOverlayNode) {
        node = overlay
        owner = overlayOwner
        helper.bindHost(overlay)
        if (clickController == null && !isScrimDisposed) {
            val ref = StableRef.create(overlayOwner)
            clickController = birch_gtk_widget_add_click_controller(
                scrimWidget,
                gtkOverlayScrimClickCallback,
                ref.asCPointer(),
                gtkDisposeStableRefCallback,
            )
        }
    }

    override val isActiveOverlay: Boolean
        get() = !isDisposed && !isScrimDisposed && !deactivated && (node.presented || node.animationProgress > 0f)

    override val isModalOverlay: Boolean
        get() = when (val n = node) {
            is BirchDialogNode -> n.modal
            is BirchBottomSheetNode -> true
            is BirchPopupNode -> n.focusable
            else -> true
        }

    fun sync() {
        if (isDisposed || isScrimDisposed || deactivated) return
        val active = isActiveOverlay
        birch_gtk_widget_set_visible(scrimWidget, if (active) 1 else 0)
        birch_gtk_widget_set_visible(widget, if (active) 1 else 0)
        val modal = isModalOverlay
        val scrimBase = node.scrimColor ?: if (modal) OverlayDefaults.scrimColor(ctx.styleSheets.deviceTheme) else null
        val scrimTemplate = scrimBase?.let {
            NodeCssTemplate(baseDecls = "background-color: ${gtkColor(it.copy(alpha = 1f))};")
        }
        applyNodeRuleTemplate(scrimNodeId, scrimWidget, scrimTemplate, ctx)
        birch_gtk_widget_set_can_target(scrimWidget, if (modal || node.dismissOnOutsideClick) 1 else 0)
        syncContainerPeer(node, nodeId, widget, node.style, ctx, needsLayout = false)
        ctx.markOverlayDirty()
    }

    override fun layoutAndAllocate(viewportW: Float, viewportH: Float) {
        if (isDisposed || isScrimDisposed || deactivated) return
        val visual = node.animation.resolveVisualTransform(
            progress = node.animationProgress,
            defaultSlideYFraction = if (node is BirchBottomSheetNode) 1f else 0f,
            defaultInitialScale = if (node is BirchDialogNode) 0.92f else 1f,
        )
        val modal = isModalOverlay
        val scrimBase = node.scrimColor ?: if (modal) OverlayDefaults.scrimColor(ctx.styleSheets.deviceTheme) else Color.Transparent
        val scrimAlpha = if (node.scrimColor != null || modal) {
            (scrimBase.alpha * visual.alpha).coerceIn(0f, 1f)
        } else {
            0f
        }
        birch_gtk_widget_set_opacity(scrimWidget, scrimAlpha.toDouble())
        birch_gtk_widget_set_can_target(scrimWidget, if (modal || node.dismissOnOutsideClick) 1 else 0)
        birch_gtk_widget_allocate_child(scrimWidget, 0f, 0f, viewportW, viewportH, 1f, 1f)

        val maxOverlayW = if (node is BirchDialogNode) viewportW * 0.9f else viewportW
        val maxOverlayH = if (node is BirchDialogNode) viewportH * 0.9f else viewportH
        val measured = ctx.layoutEngine.measureOverlayContent(node, ctx.measurer, maxOverlayW, maxOverlayH)
        val mw = measured.width.coerceIn(0f, viewportW)
        val mh = measured.height.coerceIn(0f, viewportH)
        val surfaceRect = when (val n = node) {
            is BirchBottomSheetNode -> {
                val sheetH = when (n.detent) {
                    BottomSheetDetent.Expanded -> viewportH * 0.9f
                    BottomSheetDetent.Half -> viewportH * 0.5f
                    BottomSheetDetent.FitContent -> mh
                }.coerceAtMost(viewportH)
                LayoutRect(0f, viewportH - sheetH, viewportW, sheetH)
            }
            is BirchPopupNode -> {
                val ox = if (n.offsetX.isSpecified && n.offsetX.value.isFinite()) n.offsetX.value else 0f
                val oy = if (n.offsetY.isSpecified && n.offsetY.value.isFinite()) n.offsetY.value else 0f
                val baseX = when (n.alignment.horizontalRank) {
                    0 -> 0f
                    1 -> (viewportW - mw) / 2f
                    else -> viewportW - mw
                }
                val baseY = when (n.alignment.verticalRank) {
                    0 -> 0f
                    1 -> (viewportH - mh) / 2f
                    else -> viewportH - mh
                }
                LayoutRect(
                    (baseX + ox).coerceIn(0f, (viewportW - mw).coerceAtLeast(0f)),
                    (baseY + oy).coerceIn(0f, (viewportH - mh).coerceAtLeast(0f)),
                    mw,
                    mh,
                )
            }
            is BirchDialogNode -> {
                val dw = minOf(mw, viewportW * 0.9f).coerceAtLeast(0f)
                val dh = minOf(mh, viewportH * 0.9f).coerceAtLeast(0f)
                val dx = when (n.alignment.horizontalRank) {
                    0 -> 0f
                    1 -> (viewportW - dw) / 2f
                    else -> viewportW - dw
                }
                val dy = when (n.alignment.verticalRank) {
                    0 -> 0f
                    1 -> (viewportH - dh) / 2f
                    else -> viewportH - dh
                }
                LayoutRect(dx, dy, dw, dh)
            }
            else -> LayoutRect(0f, 0f, mw, mh)
        }

        overlayLayoutResult = ctx.layoutEngine.layoutOverlayContent(
            node,
            LayoutRect(0f, 0f, surfaceRect.width, surfaceRect.height),
            ctx.measurer,
        )
        val surfaceAlpha = (visual.alpha * (node.style.opacity ?: 1f)).coerceIn(0f, 1f)
        birch_gtk_widget_set_opacity(widget, surfaceAlpha.toDouble())
        birch_gtk_widget_allocate_child(
            widget,
            surfaceRect.x,
            surfaceRect.y + visual.slideYFraction * surfaceRect.height,
            surfaceRect.width,
            surfaceRect.height,
            visual.scale,
            visual.scale,
        )
    }

    override fun handleScrimClick() {
        if (!isDisposed && !isScrimDisposed && !deactivated && node.dismissOnOutsideClick) {
            node.onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
        }
    }

    private fun detachFromRoot() {
        attachedRoot?.detachOverlay(owner)
        attachedRoot = null
        if (!isScrimDisposed) {
            birch_gtk_widget_unparent(scrimWidget)
        }
        if (!isDisposed) {
            birch_gtk_widget_unparent(widget)
        }
    }

    fun onDeactivate() {
        deactivated = true
        detachFromRoot()
        ctx.markOverlayDirty()
    }

    fun onReuse() {
        deactivated = false
        sync()
    }

    override fun disposePeer() {
        if (isScrimDisposed) {
            helper.disposePeer()
            return
        }
        detachFromRoot()
        isScrimDisposed = true
        helper.disposePeer()
        clickController?.let { ctrl ->
            birch_gtk_widget_remove_controller(scrimWidget, ctrl)
            clickController = null
        }
        ctx.styleSheets.clearNodeRule(scrimNodeId, scrimWidget)
        birch_gtk_widget_unparent(scrimWidget)
        birch_gtk_object_unref(scrimWidget)
        node.onDismissRequest = null
    }
}

/** Top-layer dialog overlay on GTK4 attached onto the root container overlay stack. */
internal class GtkDialogNode private constructor(
    private val ctx: GtkHostContext,
    private val support: GtkOverlaySupport,
) : BirchDialogNode(), GtkOverlayNode by support {
    constructor(ctx: GtkHostContext) : this(ctx, GtkOverlaySupport(ctx, "birch-dialog"))
    init { support.bind(this, this) }

    override fun onInserted() = support.sync()
    override fun onUpdated() = support.sync()
    override fun onChildUpdated(child: BirchNode) = ctx.markOverlayDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = support.helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = support.helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = support.helper.onChildrenMoved(from, to, count)
    override fun onDeactivate() { support.onDeactivate(); super.onDeactivate() }
    override fun onReuse() { support.onReuse(); super.onReuse() }
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

/** Bottom-sheet overlay on GTK4 attached onto the root container overlay stack. */
internal class GtkBottomSheetNode private constructor(
    private val ctx: GtkHostContext,
    private val support: GtkOverlaySupport,
) : BirchBottomSheetNode(), GtkOverlayNode by support {
    constructor(ctx: GtkHostContext) : this(ctx, GtkOverlaySupport(ctx, "birch-bottom-sheet"))
    init { support.bind(this, this) }

    override fun onInserted() = support.sync()
    override fun onUpdated() = support.sync()
    override fun onChildUpdated(child: BirchNode) = ctx.markOverlayDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = support.helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = support.helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = support.helper.onChildrenMoved(from, to, count)
    override fun onDeactivate() { support.onDeactivate(); super.onDeactivate() }
    override fun onReuse() { support.onReuse(); super.onReuse() }
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

/** Anchored popup overlay on GTK4 attached onto the root container overlay stack. */
internal class GtkPopupNode private constructor(
    private val ctx: GtkHostContext,
    private val support: GtkOverlaySupport,
) : BirchPopupNode(), GtkOverlayNode by support {
    constructor(ctx: GtkHostContext) : this(ctx, GtkOverlaySupport(ctx, "birch-popup"))
    init { support.bind(this, this) }

    override fun onInserted() = support.sync()
    override fun onUpdated() = support.sync()
    override fun onChildUpdated(child: BirchNode) = ctx.markOverlayDirty()
    override fun onChildInserted(index: Int, child: BirchNode) = support.helper.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = support.helper.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = support.helper.onChildrenMoved(from, to, count)
    override fun onDeactivate() { support.onDeactivate(); super.onDeactivate() }
    override fun onReuse() { support.onReuse(); super.onReuse() }
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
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
    override fun image(): dev.babananick.birch.core.image.BirchImageNode = GtkImageNode(ctx)
}
