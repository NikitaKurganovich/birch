@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.gtk

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchPeer
import dev.babananick.birch.core.BirchPropFlags
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.image.ContentScale
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.image.resolveImageNetworkEngine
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
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.ResolvedModifier
import dev.babananick.birch.core.ui.TextAlign
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.effectiveAlignment
import dev.babananick.birch.core.ui.horizontalRank
import dev.babananick.birch.core.ui.verticalRank
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.OverlayDefaults
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.resolveVisualTransform
import dev.babananick.birch.gtk.cinterop.GtkWidget
import dev.babananick.birch.gtk.cinterop.birch_gtk_box_insert_after
import dev.babananick.birch.gtk.cinterop.birch_gtk_box_remove
import dev.babananick.birch.gtk.cinterop.birch_gtk_box_reorder_after
import dev.babananick.birch.gtk.cinterop.birch_gtk_button_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_button_set_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_check_button_get_active
import dev.babananick.birch.gtk.cinterop.birch_gtk_check_button_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_check_button_set_active
import dev.babananick.birch.gtk.cinterop.birch_gtk_check_button_set_group
import dev.babananick.birch.gtk.cinterop.birch_gtk_container_clear_callbacks
import dev.babananick.birch.gtk.cinterop.birch_gtk_container_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_container_set_zero_min_size
import dev.babananick.birch.gtk.cinterop.birch_gtk_fetch_uri_texture
import dev.babananick.birch.gtk.cinterop.birch_gtk_hbox_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_image_clear
import dev.babananick.birch.gtk.cinterop.birch_gtk_image_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_alternative_text
import dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_content_fit
import dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_from_bytes
import dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_from_file
import dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_from_texture
import dev.babananick.birch.gtk.cinterop.birch_gtk_image_set_from_uri
import dev.babananick.birch.gtk.cinterop.birch_gtk_key_escape
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_set_align
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_set_text
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_set_wrap
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref_sink
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_unref
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_disconnect_scroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_get_scroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_on_scroll_changed
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_set_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_set_policy
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_set_scroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_signal_connect_void
import dev.babananick.birch.gtk.cinterop.birch_gtk_signal_disconnect
import dev.babananick.birch.gtk.cinterop.birch_gtk_switch_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_switch_on_state_set
import dev.babananick.birch.gtk.cinterop.birch_gtk_switch_set_active
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_add_click_controller
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_add_css_class
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_add_key_controller
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_allocate_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_height
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_parent
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_width
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_insert_after
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_is_rtl
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_measure
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_queue_allocate
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_queue_resize
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_remove_controller
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_remove_css_class
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_align
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_can_target
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_name
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_opacity
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_overflow_hidden
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_sensitive
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_visible
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_unparent
import dev.babananick.birch.interop.BirchNativeSlotSpec
import dev.babananick.birch.layout.flex.FlexLiteLayoutEngine
import dev.babananick.birch.layout.flex.LayoutMeasurer
import dev.babananick.birch.layout.flex.LayoutRect
import dev.babananick.birch.layout.flex.LayoutResult
import dev.babananick.birch.layout.flex.scaleElement
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.atomics.AtomicLong
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.reflect.KClass

private val ResolvedModifier.horizontalPadding: Float get() = resolvedLeft() + resolvedRight()
private val ResolvedModifier.verticalPadding: Float get() = resolvedTop + resolvedBottom

private fun StyleSpec.positiveBorderWidth(): Float =
    borderWidth?.takeIf { it.isSpecified && it.value > 0f }?.value ?: 0f

private fun alignedAxisOffset(rank: Int, viewport: Float, size: Float): Float = when (rank) {
    0 -> 0f
    1 -> (viewport - size) / 2f
    else -> viewport - size
}

private const val GTK_CHILD_LAYOUT_MASK: Int =
    BirchPropFlags.MODIFIER or BirchPropFlags.LAYOUT or BirchPropFlags.TEXT or
        BirchPropFlags.TEXT_STYLE or BirchPropFlags.IMAGE or BirchPropFlags.HOST_SPEC or BirchPropFlags.LAZY

private val globalGtkNodeId = AtomicLong(1L)

internal fun nextGlobalGtkNodeId(): Long = globalGtkNodeId.fetchAndAdd(1L)

/**
 * Imperative lifecycle delegate for foreign UI mounted inside a `Host` [BirchNode]
 * on GTK4 (`birch-gtk`).
 */
public interface GtkHostDelegate {
    public fun mount(container: CPointer<GtkWidget>, node: BirchNode)
    public fun update(container: CPointer<GtkWidget>, node: BirchNode)
    public fun unmount(container: CPointer<GtkWidget>, node: BirchNode)
}

/**
 * Payload assigned to [BirchNode.spec] on GTK4 hosts.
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
    userData?.asStableRef<GtkLayoutDelegate>()?.get()?.onAllocate(width, height)
    Unit
}

private val gtkButtonClickedCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<GtkButtonPeer>()?.get()?.handleClick()
    Unit
}

private val gtkSwitchStateSetCallback = staticCFunction { state: Int, ptr: COpaquePointer? ->
    val peer = ptr?.asStableRef<GtkLeafPeer>()?.get() ?: return@staticCFunction 0
    peer.handleSwitchStateSet(state != 0)
}

private val gtkToggleToggledCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<GtkLeafPeer>()?.get()?.handleCheckToggled()
    Unit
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
    ptr?.asStableRef<GtkOverlayPeer>()?.get()?.handleScrimClick()
    Unit
}

private val gtkRootKeyPressedCallback = staticCFunction { keyval: UInt, ptr: COpaquePointer? ->
    val rootPeer = ptr?.asStableRef<GtkContainerPeer>()?.get() ?: return@staticCFunction 0
    if (keyval == birch_gtk_key_escape()) {
        if (rootPeer.dispatchEscapeKey()) 1 else 0
    } else {
        0
    }
}

private interface GtkLayoutDelegate {
    fun onMeasure(orientation: Int, forSize: Int, minOut: CPointer<IntVar>?, natOut: CPointer<IntVar>?)
    fun onAllocate(width: Int, height: Int)
}

/**
 * Unified GTK4 peer base class replacing 21 per-widget node subclasses.
 * Every GTK node exposes its native [widget], [nodeId], [isDisposed], and [disposePeer]
 * through `node.peer as GtkPeer`.
 */
internal abstract class GtkPeer(protected val ctx: GtkHostContext) : BirchPeer {
    open val nodeId: Long = ctx.nextNodeId()
    abstract val widget: CPointer<GtkWidget>
    abstract val isDisposed: Boolean
    abstract fun disposePeer()
}

internal val BirchNode.gtkPeer: GtkPeer get() = peer as GtkPeer
internal val BirchNode.gtkPeerOrNull: GtkPeer? get() = peer as? GtkPeer
internal val BirchNode.gtkWidget: CPointer<GtkWidget> get() = (peer as GtkPeer).widget
internal val BirchNode.isGtkDisposed: Boolean get() = (peer as GtkPeer).isDisposed
internal fun BirchNode.disposeGtkPeer() {
    (peer as? GtkPeer)?.disposePeer()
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
    private var allScrollPanesDirty: Boolean = false
    internal var rootLayoutInvalidated: Boolean = true
    private var rootWidget: CPointer<GtkWidget>? = null
    private val scrollPanes = LinkedHashSet<CPointer<GtkWidget>>()
    private val dirtyScrollPanes = LinkedHashSet<CPointer<GtkWidget>>()
    private val lazyLists = LinkedHashSet<GtkLazyListNode>()
    private val registeredOverlays = LinkedHashSet<GtkOverlayPeer>()

    internal val hasActiveOverlays: Boolean
        get() = registeredOverlays.any { it.isActiveOverlay }

    internal fun isScrollPanePendingResize(pane: CPointer<GtkWidget>): Boolean =
        allScrollPanesDirty || pane in dirtyScrollPanes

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
        override fun measureNativeOuter(node: BirchNode): LayoutSize? = when (node.kind) {
            BirchNodeKind.Text,
            BirchNodeKind.Button,
            BirchNodeKind.Switch,
            BirchNodeKind.Checkbox,
            BirchNodeKind.RadioButton,
            BirchNodeKind.Image,
            -> {
                val explicitW = node.resolvedModifier.width.takeIf { it.isSpecified }?.value?.roundToInt()
                measureGtkWidget(node.gtkWidget, explicitW ?: -1)
            }
            BirchNodeKind.Host -> (node.peer as? GtkHostPeer)?.measureNativeOuter(node)
            else -> null
        }

        override fun measureNativeOuter(node: BirchNode, maxWidth: Float): LayoutSize? = when (node.kind) {
            BirchNodeKind.Text -> {
                val explicitW = node.resolvedModifier.width.takeIf { it.isSpecified }?.value?.roundToInt()
                measureGtkWidget(node.gtkWidget, explicitW ?: -1, maxWidth)
            }
            else -> measureNativeOuter(node)
        }

        override fun isRtl(node: BirchNode): Boolean =
            node.gtkPeerOrNull?.let { birch_gtk_widget_is_rtl(it.widget) != 0 } ?: false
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
        dirtyScrollPanes.remove(pane)
    }

    fun registerLazyList(node: GtkLazyListNode) {
        lazyLists.add(node)
    }

    fun unregisterLazyList(node: GtkLazyListNode) {
        lazyLists.remove(node)
    }

    fun registerOverlay(peer: GtkOverlayPeer) {
        registeredOverlays.add(peer)
    }

    fun unregisterOverlay(peer: GtkOverlayPeer) {
        registeredOverlays.remove(peer)
    }

    fun nextNodeId(): Long = nextGlobalGtkNodeId()

    fun markCssClassChanged() {
        cssClassesDirty = true
    }

    fun markOverlayDirty() {
        overlayDirty = true
        onTreeDirty()
    }

    fun markDirty(needsLayout: Boolean = true, sourceNode: BirchNode? = null) {
        if (needsLayout) {
            if (sourceNode != null) {
                var cur: BirchNode? = sourceNode
                while (cur != null) {
                    if (cur is GtkLazySlotNode) {
                        cur.invalidateFromDescendant()
                        return
                    }
                    val peer = cur.peer
                    if (peer is GtkOverlayPeer) {
                        peer.invalidateOverlayLayout()
                        overlayDirty = true
                        onTreeDirty()
                        return
                    }
                    if (peer is GtkScrollPeer) {
                        dirtyScrollPanes.add(peer.contentPane)
                    }
                    cur = cur.parent
                }
            } else {
                allScrollPanesDirty = true
            }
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
        val hadAllScrollPanesDirty = allScrollPanesDirty
        allScrollPanesDirty = false
        if (cssChanged) rootLayoutInvalidated = true

        if (cssChanged || hadAllScrollPanesDirty) {
            dirtyScrollPanes.clear()
            for (pane in scrollPanes) {
                birch_gtk_widget_queue_resize(pane)
            }
        } else if (dirtyScrollPanes.isNotEmpty()) {
            for (pane in dirtyScrollPanes) {
                birch_gtk_widget_queue_resize(pane)
            }
            dirtyScrollPanes.clear()
        }

        if (cssChanged || hadLayoutDirty) {
            rootWidget?.let { root ->
                if (cssChanged) birch_gtk_widget_queue_resize(root)
                else birch_gtk_widget_queue_allocate(root)
            }
        } else if (hadOverlayDirty) {
            rootWidget?.let { birch_gtk_widget_queue_allocate(it) }
        }
        return lazySynced || cssChanged || hadCssClassesDirty || hadLayoutDirty || hadOverlayDirty
    }

    internal fun measureGtkWidget(
        widget: CPointer<GtkWidget>,
        explicitForWidth: Int = -1,
        maxWidth: Float = Float.POSITIVE_INFINITY,
    ): LayoutSize = memScoped {
        val minW = alloc<IntVar>()
        val natW = alloc<IntVar>()
        val minH = alloc<IntVar>()
        val natH = alloc<IntVar>()
        birch_gtk_widget_measure(widget, 0, -1, minW.ptr, natW.ptr)
        val forWidth: Int
        val outWidth: Int
        if (explicitForWidth >= 0) {
            forWidth = maxOf(explicitForWidth, minW.value)
            outWidth = natW.value
        } else if (maxWidth.isFinite() && maxWidth > 0f) {
            forWidth = maxOf(minW.value, minOf(natW.value, floor(maxWidth).toInt()))
            outWidth = forWidth
        } else {
            forWidth = natW.value
            outWidth = natW.value
        }
        birch_gtk_widget_measure(widget, 1, forWidth, minH.ptr, natH.ptr)
        LayoutSize(outWidth.toFloat(), natH.value.toFloat())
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
    notifyDirty: Boolean = true,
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
    if (notifyDirty) ctx.markDirty(needsLayout = needsLayout, sourceNode = node)
}

private fun allocateChildren(
    children: List<BirchNode>,
    parentOriginX: Float,
    parentOriginY: Float,
    result: LayoutResult,
) {
    for (child in children) {
        if (child.kind.isOverlay) continue
        val childWidget = child.gtkPeerOrNull?.widget ?: continue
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

private class GtkChildListHelper(
    private val parentWidget: CPointer<GtkWidget>,
    private val ctx: GtkHostContext,
) {
    private val attachedChildren = mutableListOf<BirchNode>()

    private fun prevNonOverlayWidget(beforeIndex: Int): CPointer<GtkWidget>? {
        var i = beforeIndex - 1
        while (i >= 0) {
            val c = attachedChildren[i]
            val peer = c.gtkPeerOrNull
            if (!c.kind.isOverlay && peer != null && !peer.isDisposed) return peer.widget
            i--
        }
        return null
    }

    fun lastNonOverlayWidget(): CPointer<GtkWidget>? = prevNonOverlayWidget(attachedChildren.size)

    fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        val childPeer = child.gtkPeerOrNull ?: return
        val insertAt = index.coerceIn(0, attachedChildren.size)
        attachedChildren.add(insertAt, child)
        if (!child.kind.isOverlay) {
            birch_gtk_widget_insert_after(childPeer.widget, parentWidget, prevNonOverlayWidget(insertAt))
            ctx.markDirty(needsLayout = true, sourceNode = parent)
        } else {
            ctx.markOverlayDirty()
        }
    }

    fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int) {
        if (count <= 0) return
        val end = (index + count).coerceAtMost(attachedChildren.size)
        var removedNonOverlay = false
        for (i in index until end) {
            val child = attachedChildren[i]
            val peer = child.gtkPeerOrNull
            if (!child.kind.isOverlay) {
                removedNonOverlay = true
                if (peer != null && !peer.isDisposed) {
                    birch_gtk_widget_unparent(peer.widget)
                }
            }
        }
        attachedChildren.subList(index, end).clear()
        if (removedNonOverlay) {
            ctx.clearLayoutCache()
            ctx.markDirty(needsLayout = true, sourceNode = parent)
        } else {
            ctx.markOverlayDirty()
        }
    }

    fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {
        if (from == to || count <= 0) return
        val moved = attachedChildren.subList(from, from + count).toList()
        attachedChildren.subList(from, from + count).clear()
        attachedChildren.addAll(to, moved)
        var prev = prevNonOverlayWidget(to)
        var movedNonOverlay = false
        for (child in moved) {
            val peer = child.gtkPeerOrNull
            if (!child.kind.isOverlay && peer != null) {
                movedNonOverlay = true
                birch_gtk_widget_insert_after(peer.widget, parentWidget, prev)
                prev = peer.widget
            }
        }
        if (movedNonOverlay) {
            ctx.markDirty(needsLayout = true, sourceNode = parent)
        } else {
            ctx.markOverlayDirty()
        }
    }

    fun unparentAll() {
        for (child in attachedChildren) {
            val peer = child.gtkPeerOrNull
            if (!child.kind.isOverlay && peer != null && !peer.isDisposed) {
                birch_gtk_widget_unparent(peer.widget)
            }
        }
        attachedChildren.clear()
    }
}

/**
 * Unified container peer handling `Root`, `Box`, `Column`, `Row`, `FlowRow`, `FlowColumn`,
 * `Layout`, `LazySlot`, and (via subclass [GtkOverlayPeer]) top-layer overlay surfaces.
 */
internal open class GtkContainerPeer(
    ctx: GtkHostContext,
    private val isRoot: Boolean,
    vararg classes: String,
) : GtkPeer(ctx) {
    protected var host: BirchNode? = null
    private var lastAllocatedIsRtl: Boolean? = null
    private var lastRootW: Int = -1
    private var lastRootH: Int = -1

    private val delegate: GtkLayoutDelegate = object : GtkLayoutDelegate {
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
            val currentHost = host ?: return
            val size = if (currentHost.kind.isOverlay) {
                ctx.layoutEngine.measureOverlayContent(currentHost, ctx.measurer)
            } else if (forSize >= 0) {
                if (orientation == 1) {
                    ctx.layoutEngine.measureOuterSize(currentHost, ctx.measurer, maxWidth = forSize.toFloat())
                } else {
                    ctx.layoutEngine.measureOuterSize(currentHost, ctx.measurer, maxHeight = forSize.toFloat())
                }
            } else {
                ctx.layoutEngine.measureOuterSize(currentHost, ctx.measurer)
            }
            val dim = ceil(if (orientation == 0) size.width else size.height).toInt().coerceAtLeast(0)
            if (minOut != null) minOut.pointed.value = 0
            if (natOut != null) natOut.pointed.value = dim
        }

        override fun onAllocate(width: Int, height: Int) {
            val currentHost = host ?: return
            val w = width.toFloat().coerceAtLeast(0f)
            val h = height.toFloat().coerceAtLeast(0f)
            val isRtl = birch_gtk_widget_is_rtl(widget) != 0
            val dirChanged = lastAllocatedIsRtl != null && lastAllocatedIsRtl != isRtl
            lastAllocatedIsRtl = isRtl
            if (isRoot) {
                val needRootLayout = ctx.rootLayoutInvalidated || dirChanged ||
                    lastRootW != width || lastRootH != height || currentHost !in ctx.layoutResult.bounds
                if (needRootLayout) {
                    val result = ctx.layoutEngine.layout(currentHost, w, h, ctx.measurer)
                    ctx.layoutResult = result
                    ctx.rootLayoutInvalidated = false
                    lastRootW = width
                    lastRootH = height
                    allocateChildren(currentHost.children, 0f, 0f, result)
                }
                syncAndAllocateOverlays(currentHost, w, h)
                return
            }
            val bw = currentHost.style.positiveBorderWidth()
            val borderExtra = (bw * 2f).roundToInt()
            if (currentHost.kind.isOverlay) {
                val overlayPeer = currentHost.peer as? GtkOverlayPeer
                val overlayResult = overlayPeer?.overlayLayoutResult?.takeUnless { dirChanged }
                    ?: ctx.layoutEngine.layoutOverlayContent(
                        currentHost,
                        LayoutRect(0f, 0f, w + bw * 2f, h + bw * 2f),
                        ctx.measurer,
                    )
                val overlayBounds = overlayResult.rectOf(currentHost)
                val insetX = ((overlayBounds.width - w) / 2f).coerceAtLeast(0f)
                val insetY = ((overlayBounds.height - h) / 2f).coerceAtLeast(0f)
                ctx.withLayoutResult(overlayResult) {
                    allocateChildren(currentHost.children, overlayBounds.x + insetX, overlayBounds.y + insetY, overlayResult)
                }
                return
            }

            val cached = ctx.layoutResult.bounds[currentHost]
            val useCached = !dirChanged && cached != null &&
                (cached.width.roundToInt() == width || (borderExtra > 0 && cached.width.roundToInt() == width + borderExtra)) &&
                (cached.height.roundToInt() == height || (borderExtra > 0 && cached.height.roundToInt() == height + borderExtra))
            if (useCached) {
                val insetX = ((cached.width - w) / 2f).coerceAtLeast(0f)
                val insetY = ((cached.height - h) / 2f).coerceAtLeast(0f)
                allocateChildren(currentHost.children, cached.x + insetX, cached.y + insetY, ctx.layoutResult)
            } else {
                val layoutW = if (borderExtra > 0) w + bw * 2f else w
                val layoutH = if (borderExtra > 0) h + bw * 2f else h
                val subResult = ctx.layoutEngine.layoutSubtree(
                    currentHost,
                    LayoutRect(0f, 0f, layoutW, layoutH),
                    ctx.measurer,
                )
                ctx.withLayoutResult(subResult) {
                    allocateChildren(currentHost.children, bw, bw, subResult)
                }
            }
        }
    }

    private var delegateRef: StableRef<GtkLayoutDelegate>? = StableRef.create(delegate)
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(gtkMeasureCallback, gtkAllocateCallback, delegateRef!!.asCPointer()),
        nodeId,
        *classes,
    ).also { birch_gtk_container_set_zero_min_size(it, 1) }

    private val childList = GtkChildListHelper(widget, ctx)
    private var disposed = false
    override val isDisposed: Boolean get() = disposed
    private var lastSyncedBorderW: Float = Float.NaN

    // Root-only overlay stack & Escape key controller (allocated only when isRoot == true).
    private var mountedOverlays: MutableList<GtkOverlayPeer>? = if (isRoot) mutableListOf() else null
    private var keyController: COpaquePointer? = null

    fun bindHost(node: BirchNode) {
        host = node
        if (isRoot && keyController == null && !disposed) {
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
    }

    private fun collectActiveOverlays(node: BirchNode, out: MutableList<Pair<BirchNode, GtkOverlayPeer>>) {
        if (node.kind.isOverlay) {
            val peer = node.peer as? GtkOverlayPeer
            if (peer != null && peer.isActiveOverlay) {
                out += node to peer
            }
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
        val currentHost = host ?: return false
        if (disposed || !ctx.hasActiveOverlays) return false
        val active = mutableListOf<Pair<BirchNode, GtkOverlayPeer>>()
        collectActiveOverlays(currentHost, active)
        val (topNode, topPeer) = active.lastOrNull() ?: return false
        if (topNode.dismissOnEscape) {
            topNode.onDismissRequest?.invoke(OverlayDismissReason.EscapeOrBack)
            return true
        }
        return topPeer.isModalOverlay
    }

    private fun detachOverlayWidgets(overlayPeer: GtkOverlayPeer) {
        if (!overlayPeer.isScrimDisposed) birch_gtk_widget_unparent(overlayPeer.scrimWidget)
        if (!overlayPeer.isDisposed) birch_gtk_widget_unparent(overlayPeer.widget)
        overlayPeer.attachedRoot = null
    }

    internal fun detachOverlay(overlayPeer: GtkOverlayPeer) {
        val list = mountedOverlays ?: return
        if (list.remove(overlayPeer)) {
            detachOverlayWidgets(overlayPeer)
        }
    }

    private fun detachAllOverlays() {
        val list = mountedOverlays ?: return
        for (overlayPeer in list) {
            detachOverlayWidgets(overlayPeer)
        }
        list.clear()
    }

    private fun syncAndAllocateOverlays(rootNode: BirchNode, viewportW: Float, viewportH: Float) {
        if (disposed) return
        val mounted = mountedOverlays ?: return
        if (!ctx.hasActiveOverlays) {
            if (mounted.isNotEmpty()) detachAllOverlays()
            return
        }
        val active = mutableListOf<Pair<BirchNode, GtkOverlayPeer>>()
        collectActiveOverlays(rootNode, active)
        val activePeers = active.map { it.second }.toSet()

        val stale = mounted.filter { it !in activePeers }
        for (overlayPeer in stale) {
            detachOverlay(overlayPeer)
        }
        if (active.isEmpty()) return

        var prev: CPointer<GtkWidget>? = childList.lastNonOverlayWidget()
        for ((_, overlayPeer) in active) {
            if (birch_gtk_widget_get_parent(overlayPeer.scrimWidget) !== widget) {
                birch_gtk_widget_unparent(overlayPeer.scrimWidget)
            }
            birch_gtk_widget_insert_after(overlayPeer.scrimWidget, widget, prev)
            prev = overlayPeer.scrimWidget

            if (birch_gtk_widget_get_parent(overlayPeer.widget) !== widget) {
                birch_gtk_widget_unparent(overlayPeer.widget)
            }
            birch_gtk_widget_insert_after(overlayPeer.widget, widget, prev)
            prev = overlayPeer.widget

            overlayPeer.attachedRoot = this
            if (overlayPeer !in mounted) mounted += overlayPeer
        }

        for ((overlayNode, overlayPeer) in active) {
            overlayPeer.layoutAndAllocate(overlayNode, viewportW, viewportH)
        }
    }

    override fun onInserted(node: BirchNode) {
        host = node
        onUpdated(node, BirchPropFlags.ALL)
    }

    override fun onUpdated(node: BirchNode, changedMask: Int) {
        if (disposed) return
        host = node
        val mask = changedMask and BirchPropFlags.CALLBACK.inv()
        if (mask == 0) return
        val bw = node.style.positiveBorderWidth()
        val needsLayout = (mask and (BirchPropFlags.MODIFIER or BirchPropFlags.LAYOUT) != 0) ||
            bw != lastSyncedBorderW
        lastSyncedBorderW = bw
        syncContainerPeer(node, nodeId, widget, node.style, ctx, needsLayout = needsLayout)
    }

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        if (!disposed) childList.onChildInserted(parent, index, child)
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) {
        if (!disposed) childList.onChildrenRemoved(parent, index, count)
    }

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {
        if (!disposed) childList.onChildrenMoved(parent, from, to, count)
    }

    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        // Child peers already called ctx.markDirty(needsLayout = exactNeedsLayout, sourceNode = child);
        // only escalate layout dirty when a child's layout-affecting property changed.
        if (changedMask and GTK_CHILD_LAYOUT_MASK != 0) {
            ctx.markDirty(needsLayout = true, sourceNode = parent)
        }
    }

    override fun onRemoved(node: BirchNode) = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        if (isRoot) {
            detachAllOverlays()
            keyController?.let { ctrl ->
                birch_gtk_widget_remove_controller(widget, ctrl)
                keyController = null
            }
            ctx.detachRootWidget()
        }
        disposed = true
        host = null
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        birch_gtk_container_clear_callbacks(widget)
        childList.unparentAll()
        birch_gtk_widget_unparent(widget)
        delegateRef?.dispose()
        delegateRef = null
        birch_gtk_object_unref(widget)
    }
}

/**
 * Unified leaf peer handling `Text`, `Spacer`, `Switch`, `Checkbox`, and `RadioButton`
 * with granular [BirchPropFlags] fast paths (`TEXT`-only, `CHECKED`-only, `ENABLED`-only,
 * and zero-work `CALLBACK`-only updates).
 */
internal class GtkLeafPeer(
    ctx: GtkHostContext,
    private val kind: BirchNodeKind,
) : GtkPeer(ctx) {
    override val widget: CPointer<GtkWidget> = when (kind) {
        BirchNodeKind.Text -> sinkWidget(birch_gtk_label_new(""), nodeId, "birch-text").also {
            birch_gtk_label_set_wrap(it, 1)
        }
        BirchNodeKind.Spacer -> sinkWidget(birch_gtk_container_new(null, null, null), nodeId, "birch-spacer")
        BirchNodeKind.Switch -> sinkWidget(birch_gtk_switch_new(), nodeId, "birch-switch")
        BirchNodeKind.Checkbox -> sinkWidget(birch_gtk_check_button_new(), nodeId, "birch-checkbox")
        BirchNodeKind.RadioButton -> sinkWidget(birch_gtk_check_button_new(), nodeId, "birch-radio")
        else -> error("GtkLeafPeer does not support $kind")
    }

    private val indicatorSelector: String? = when (kind) {
        BirchNodeKind.Checkbox -> "check"
        BirchNodeKind.RadioButton -> "radio"
        else -> null
    }

    @Suppress("UNCHECKED_CAST")
    private val groupAnchor: CPointer<GtkWidget>? = if (kind == BirchNodeKind.RadioButton) {
        (birch_gtk_object_ref_sink(birch_gtk_check_button_new()) as CPointer<GtkWidget>).also {
            birch_gtk_check_button_set_group(widget, it)
        }
    } else {
        null
    }

    private var ownerNode: BirchNode? = null
    private var handlerId: ULong = 0uL
    private var syncing: Boolean = false
    private var disposed: Boolean = false
    override val isDisposed: Boolean get() = disposed

    private var lastText: String? = null
    private var lastAlign: TextAlign? = null
    private var lastFontStyle: TextStyle? = null

    init {
        when (kind) {
            BirchNodeKind.Switch -> {
                val ref = StableRef.create(this)
                handlerId = birch_gtk_switch_on_state_set(
                    widget,
                    gtkSwitchStateSetCallback,
                    ref.asCPointer(),
                    gtkDisposeStableRefCallback,
                )
            }
            BirchNodeKind.Checkbox, BirchNodeKind.RadioButton -> {
                val ref = StableRef.create(this)
                handlerId = birch_gtk_signal_connect_void(
                    widget,
                    "toggled",
                    gtkToggleToggledCallback,
                    ref.asCPointer(),
                    gtkDisposeStableRefCallback,
                )
            }
            else -> Unit
        }
    }

    internal fun handleSwitchStateSet(desired: Boolean): Int {
        val node = ownerNode ?: return 0
        if (syncing || disposed) return 0
        syncToggleActive(node.checked)
        if (node.enabled) {
            node.onCheckedChange?.invoke(desired)
        }
        return 1
    }

    internal fun handleCheckToggled() {
        val node = ownerNode ?: return
        if (syncing || disposed) return
        val active = birch_gtk_check_button_get_active(widget) != 0
        if (kind == BirchNodeKind.RadioButton) {
            if (active) {
                syncToggleActive(node.selected)
                if (node.enabled) node.onClick?.invoke()
            }
        } else {
            syncToggleActive(node.checked)
            if (node.enabled) node.onCheckedChange?.invoke(active)
        }
    }

    private fun syncToggleActive(value: Boolean) {
        if (disposed) return
        syncing = true
        try {
            when (kind) {
                BirchNodeKind.Switch -> birch_gtk_switch_set_active(widget, if (value) 1 else 0)
                BirchNodeKind.Checkbox -> birch_gtk_check_button_set_active(widget, if (value) 1 else 0)
                BirchNodeKind.RadioButton -> {
                    if (value) {
                        birch_gtk_check_button_set_active(widget, 1)
                    } else if (birch_gtk_check_button_get_active(widget) != 0) {
                        groupAnchor?.let { birch_gtk_check_button_set_active(it, 1) }
                    }
                }
                else -> Unit
            }
        } finally {
            syncing = false
        }
    }

    override fun onInserted(node: BirchNode) {
        ownerNode = node
        onUpdated(node, BirchPropFlags.ALL)
    }

    override fun onUpdated(node: BirchNode, changedMask: Int) {
        if (disposed) return
        ownerNode = node
        val mask = changedMask and BirchPropFlags.CALLBACK.inv()
        if (mask == 0) return

        when (kind) {
            BirchNodeKind.Text -> {
                if (mask == BirchPropFlags.TEXT) {
                    if (node.text != lastText) {
                        lastText = node.text
                        birch_gtk_label_set_text(widget, node.text)
                        ctx.markDirty(needsLayout = true, sourceNode = node)
                    }
                    return
                }
                val textChanged = (mask and BirchPropFlags.TEXT != 0) && node.text != lastText
                if (textChanged) {
                    birch_gtk_label_set_text(widget, node.text)
                }
                val effectiveAlign = node.textStyle.textAlign ?: node.style.textStyle?.textAlign ?: TextAlign.Start
                val alignChanged = effectiveAlign != lastAlign
                if (alignChanged) {
                    birch_gtk_label_set_align(
                        widget,
                        when (effectiveAlign) {
                            TextAlign.Start -> 0
                            TextAlign.Center -> 1
                            TextAlign.End -> 2
                        },
                    )
                }
                if (mask and BirchPropFlags.STYLE != 0) {
                    birch_gtk_widget_set_opacity(widget, (node.style.opacity ?: 1f).toDouble())
                }
                val styleOrModChanged = mask and (BirchPropFlags.STYLE or BirchPropFlags.TEXT_STYLE or BirchPropFlags.MODIFIER) != 0
                if (styleOrModChanged) {
                    val template = buildNodeRuleTemplate(
                        style = node.style,
                        nodeTextStyle = node.textStyle,
                        resolvedModifier = node.resolvedModifier,
                        emitModifierPadding = true,
                    )
                    applyNodeRuleTemplate(nodeId, widget, template, ctx)
                }
                val mergedText = node.style.textStyle?.merge(node.textStyle) ?: node.textStyle
                val needsLayout = textChanged ||
                    alignChanged ||
                    (mask and BirchPropFlags.MODIFIER != 0) ||
                    mergedText.fontSize != lastFontStyle?.fontSize ||
                    mergedText.fontWeight != lastFontStyle?.fontWeight ||
                    mergedText.fontFamily != lastFontStyle?.fontFamily ||
                    mergedText.fontSource != lastFontStyle?.fontSource ||
                    mergedText.lineHeight != lastFontStyle?.lineHeight
                lastText = node.text
                lastAlign = effectiveAlign
                lastFontStyle = mergedText
                ctx.markDirty(needsLayout = needsLayout, sourceNode = node)
            }
            BirchNodeKind.Spacer -> {
                if (mask and BirchPropFlags.STYLE != 0) {
                    birch_gtk_widget_set_opacity(widget, (node.style.opacity ?: 1f).toDouble())
                }
                if (mask and (BirchPropFlags.STYLE or BirchPropFlags.MODIFIER) != 0) {
                    val template = buildNodeRuleTemplate(
                        style = node.style,
                        nodeTextStyle = null,
                        resolvedModifier = node.resolvedModifier,
                        emitModifierPadding = false,
                    )
                    applyNodeRuleTemplate(nodeId, widget, template, ctx)
                }
                ctx.markDirty(needsLayout = (mask and BirchPropFlags.MODIFIER != 0), sourceNode = node)
            }
            BirchNodeKind.Switch, BirchNodeKind.Checkbox, BirchNodeKind.RadioButton -> {
                if (mask == BirchPropFlags.CHECKED) {
                    syncToggleActive(node.checked)
                    return
                }
                if (mask == BirchPropFlags.ENABLED) {
                    birch_gtk_widget_set_sensitive(widget, if (node.enabled) 1 else 0)
                    return
                }
                val resolved = node.resolvedModifier
                if (mask and BirchPropFlags.MODIFIER != 0) {
                    birch_gtk_widget_set_align(
                        widget,
                        halign = if (resolved.width.isSpecified) 0 else 2,
                        valign = if (resolved.height.isSpecified) 0 else 2,
                    )
                }
                if (mask and BirchPropFlags.ENABLED != 0) {
                    birch_gtk_widget_set_sensitive(widget, if (node.enabled) 1 else 0)
                }
                if (mask and BirchPropFlags.STYLE != 0) {
                    birch_gtk_widget_set_opacity(widget, (node.style.opacity ?: 1f).toDouble())
                }
                if (mask and BirchPropFlags.CHECKED != 0) {
                    syncToggleActive(node.checked)
                }
                if (mask and (BirchPropFlags.STYLE or BirchPropFlags.MODIFIER) != 0) {
                    val template = buildSelectionControlRuleTemplate(node.style, resolved, indicatorSelector)
                    applyNodeRuleTemplate(nodeId, widget, template, ctx)
                }
                ctx.markDirty(needsLayout = (mask and BirchPropFlags.MODIFIER != 0), sourceNode = node)
            }
            else -> Unit
        }
    }

    override fun onRemoved(node: BirchNode) = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ownerNode?.let { n ->
            if (kind == BirchNodeKind.RadioButton) n.onClick = null
            if (kind == BirchNodeKind.Switch || kind == BirchNodeKind.Checkbox) n.onCheckedChange = null
        }
        ownerNode = null
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        if (handlerId != 0uL) {
            birch_gtk_signal_disconnect(widget, handlerId)
            handlerId = 0uL
        }
        groupAnchor?.let { anchor ->
            birch_gtk_check_button_set_group(widget, null)
            birch_gtk_object_unref(anchor)
        }
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkScrollPeer(ctx: GtkHostContext) : GtkPeer(ctx) {
    private val paneNodeId: Long = ctx.nextNodeId()
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_scrolled_window_new(),
        nodeId,
        "birch-scroll",
        "birch-column",
    )

    private var ownerNode: BirchNode? = null
    private var lastAllocatedIsRtl: Boolean? = null
    private var lastSyncedBorderW: Float = Float.NaN

    private val paneDelegate = object : GtkLayoutDelegate {
        override fun onMeasure(
            orientation: Int,
            forSize: Int,
            minOut: CPointer<IntVar>?,
            natOut: CPointer<IntVar>?,
        ) {
            val node = ownerNode ?: return
            if (orientation == 0) {
                val ownWidth = ctx.layoutResult.bounds[node]?.width
                    ?: ctx.layoutEngine.measureOuterSize(node, ctx.measurer).width
                val w = ceil(ownWidth).toInt().coerceAtLeast(0)
                if (minOut != null) minOut.pointed.value = 0
                if (natOut != null) natOut.pointed.value = w
                return
            }
            val resolved = node.resolvedModifier
            val cachedBounds = ctx.layoutResult.bounds[node]
            val cachedContentH = ctx.layoutResult.scrollContentHeights[node]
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
                        ?: ctx.layoutEngine.measureOuterSize(node, ctx.measurer).width
                }
                ctx.layoutEngine.layoutSubtree(
                    node,
                    LayoutRect(0f, 0f, vpWidth.coerceAtLeast(0f), 0f),
                    ctx.measurer,
                ).contentHeightOf(node)
            }
            val totalH = ceil(contentH + resolved.verticalPadding).toInt().coerceAtLeast(0)
            if (minOut != null) minOut.pointed.value = totalH
            if (natOut != null) natOut.pointed.value = totalH
        }

        override fun onAllocate(width: Int, height: Int) {
            val node = ownerNode ?: return
            val w = width.toFloat().coerceAtLeast(0f)
            val h = height.toFloat().coerceAtLeast(0f)
            val isRtl = birch_gtk_widget_is_rtl(widget) != 0
            val dirChanged = lastAllocatedIsRtl != null && lastAllocatedIsRtl != isRtl
            lastAllocatedIsRtl = isRtl
            val cached = ctx.layoutResult.bounds[node]
            if (!dirChanged && cached != null && cached.width.roundToInt() == width) {
                allocateChildren(node.children, cached.x, cached.y, ctx.layoutResult)
                return
            }
            val sub = ctx.layoutEngine.layoutSubtree(
                node,
                LayoutRect(0f, 0f, w, h),
                ctx.measurer,
            )
            ctx.withLayoutResult(sub) {
                allocateChildren(node.children, 0f, 0f, sub)
            }
        }
    }

    private var paneRef: StableRef<GtkLayoutDelegate>? = StableRef.create(paneDelegate)
    internal val contentPane: CPointer<GtkWidget> = sinkWidget(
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

    override fun onInserted(node: BirchNode) {
        ownerNode = node
        onUpdated(node, BirchPropFlags.ALL)
    }

    override fun onUpdated(node: BirchNode, changedMask: Int) {
        if (disposed) return
        ownerNode = node
        val mask = changedMask and BirchPropFlags.CALLBACK.inv()
        if (mask == 0) return
        val bw = node.style.positiveBorderWidth()
        val needsLayout = (mask and (BirchPropFlags.MODIFIER or BirchPropFlags.LAYOUT) != 0) ||
            bw != lastSyncedBorderW
        lastSyncedBorderW = bw
        syncContainerPeer(node, nodeId, widget, node.style, ctx, needsLayout = needsLayout)
    }

    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask and GTK_CHILD_LAYOUT_MASK != 0) ctx.markDirty(needsLayout = true, sourceNode = parent)
    }

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        if (!disposed) childList.onChildInserted(parent, index, child)
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) {
        if (!disposed) childList.onChildrenRemoved(parent, index, count)
    }

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {
        if (!disposed) childList.onChildrenMoved(parent, from, to, count)
    }

    override fun onRemoved(node: BirchNode) = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ownerNode = null
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        ctx.unregisterScrollPane(contentPane)
        birch_gtk_container_clear_callbacks(contentPane)
        childList.unparentAll()
        birch_gtk_scrolled_window_set_child(widget, null)
        paneRef?.dispose()
        paneRef = null
        birch_gtk_object_unref(contentPane)
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkButtonPeer(ctx: GtkHostContext) : GtkPeer(ctx) {
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_button_new(),
        nodeId,
        "birch-button",
    )

    private var ownerNode: BirchNode? = null
    private var clickHandlerId: ULong = 0uL
    private var multiChildBox: CPointer<GtkWidget>? = null
    private val attachedChildren = mutableListOf<BirchNode>()
    private var disposed = false
    override val isDisposed: Boolean get() = disposed
    private var lastBorderW: Float = Float.NaN

    init {
        val ref = StableRef.create(this)
        clickHandlerId = birch_gtk_signal_connect_void(
            widget,
            "clicked",
            gtkButtonClickedCallback,
            ref.asCPointer(),
            gtkDisposeStableRefCallback,
        )
    }

    internal fun handleClick() {
        val node = ownerNode ?: return
        if (!disposed && node.enabled) {
            node.onClick?.invoke()
        }
    }

    override fun onInserted(node: BirchNode) {
        ownerNode = node
        onUpdated(node, BirchPropFlags.ALL)
    }

    override fun onUpdated(node: BirchNode, changedMask: Int) {
        if (disposed) return
        ownerNode = node
        val mask = changedMask and BirchPropFlags.CALLBACK.inv()
        if (mask == 0) return
        if (mask == BirchPropFlags.ENABLED) {
            birch_gtk_widget_set_sensitive(widget, if (node.enabled) 1 else 0)
            return
        }
        if (mask and BirchPropFlags.ENABLED != 0) {
            birch_gtk_widget_set_sensitive(widget, if (node.enabled) 1 else 0)
        }
        if (mask and BirchPropFlags.STYLE != 0) {
            birch_gtk_widget_set_opacity(widget, (node.style.opacity ?: 1f).toDouble())
        }
        if (mask and (BirchPropFlags.STYLE or BirchPropFlags.MODIFIER) != 0) {
            val template = buildNodeRuleTemplate(
                style = node.style,
                nodeTextStyle = null,
                resolvedModifier = node.resolvedModifier,
                emitModifierPadding = true,
            )
            applyNodeRuleTemplate(nodeId, widget, template, ctx)
        }
        val bw = node.style.positiveBorderWidth()
        val needsLayout = (mask and BirchPropFlags.MODIFIER != 0) || bw != lastBorderW
        lastBorderW = bw
        ctx.markDirty(needsLayout = needsLayout, sourceNode = node)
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
                val single = attachedChildren[0].gtkWidget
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
                    birch_gtk_widget_set_align(it, halign = 2, valign = 2)
                    multiChildBox = it
                }
                birch_gtk_button_set_child(widget, null)
                var prev: CPointer<GtkWidget>? = null
                for (child in attachedChildren) {
                    val cw = child.gtkWidget
                    birch_gtk_widget_unparent(cw)
                    birch_gtk_box_insert_after(box, cw, prev)
                    prev = cw
                }
                birch_gtk_button_set_child(widget, box)
            }
        }
        ctx.markDirty(needsLayout = true, sourceNode = ownerNode)
    }

    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask and GTK_CHILD_LAYOUT_MASK != 0) {
            if (!disposed) birch_gtk_widget_queue_resize(widget)
            ctx.markDirty(needsLayout = true, sourceNode = parent)
        }
    }

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        if (disposed || child.gtkPeerOrNull == null) return
        ownerNode = parent
        attachedChildren.add(index, child)
        val box = multiChildBox
        if (attachedChildren.size > 2 && box != null) {
            val prev = if (index > 0) attachedChildren[index - 1].gtkWidget else null
            birch_gtk_box_insert_after(box, child.gtkWidget, prev)
            ctx.markDirty(needsLayout = true, sourceNode = parent)
        } else {
            rebuildChildAttachment()
        }
    }

    private fun detachFromContainer(children: List<BirchNode>, box: CPointer<GtkWidget>?) {
        for (child in children) {
            val peer = child.gtkPeerOrNull
            if (peer != null && !peer.isDisposed) {
                if (box != null) birch_gtk_box_remove(box, peer.widget)
                else birch_gtk_widget_unparent(peer.widget)
            }
        }
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) {
        if (disposed || count <= 0) return
        ownerNode = parent
        val end = (index + count).coerceAtMost(attachedChildren.size)
        val detached = attachedChildren.subList(index, end).toList()
        attachedChildren.subList(index, end).clear()
        val box = multiChildBox
        if (box != null) {
            detachFromContainer(detached, box)
        } else {
            birch_gtk_button_set_child(widget, null)
        }
        if (box != null && attachedChildren.size >= 2) {
            ctx.markDirty(needsLayout = true, sourceNode = parent)
        } else {
            rebuildChildAttachment()
        }
    }

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {
        if (disposed || from == to || count <= 0) return
        ownerNode = parent
        val moved = attachedChildren.subList(from, from + count).toList()
        attachedChildren.subList(from, from + count).clear()
        attachedChildren.addAll(to, moved)
        val box = multiChildBox
        if (box != null) {
            var prev: CPointer<GtkWidget>? = if (to > 0) attachedChildren[to - 1].gtkWidget else null
            for (child in moved) {
                val cw = child.gtkWidget
                birch_gtk_box_reorder_after(box, cw, prev)
                prev = cw
            }
            ctx.markDirty(needsLayout = true, sourceNode = parent)
        }
    }

    override fun onRemoved(node: BirchNode) = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ownerNode?.onClick = null
        ownerNode = null
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        if (clickHandlerId != 0uL) {
            birch_gtk_signal_disconnect(widget, clickHandlerId)
            clickHandlerId = 0uL
        }
        birch_gtk_button_set_child(widget, null)
        val box = multiChildBox
        detachFromContainer(attachedChildren, box)
        if (box != null) {
            birch_gtk_object_unref(box)
            multiChildBox = null
        }
        attachedChildren.clear()
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkImagePeer(ctx: GtkHostContext) : GtkPeer(ctx) {
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_image_new(),
        nodeId,
        "birch-image",
    )

    private var ownerNode: BirchNode? = null
    private var disposed = false
    private var deactivated = false
    override val isDisposed: Boolean get() = disposed
    private var generation = 0
    private var lastAppliedSource: ImageSource? = null
    private var lastAppliedEngine: ImageNetworkEngine? = null
    private var sourceLoaded = false
    private var pendingReloadOnReuse = false
    private var lastBorderW: Float = Float.NaN
    private val scope = CoroutineScope(SupervisorJob() + SharedGlibMainDispatcher)

    private fun sync(node: BirchNode, changedMask: Int) {
        if (disposed || deactivated) return
        ownerNode = node
        val mask = changedMask and BirchPropFlags.CALLBACK.inv()
        if (mask == 0) return
        if (mask and BirchPropFlags.STYLE != 0) {
            birch_gtk_widget_set_opacity(widget, (node.style.opacity ?: 1f).toDouble())
        }
        if (mask and BirchPropFlags.IMAGE != 0) {
            birch_gtk_image_set_content_fit(widget, contentFit(node.contentScale))
            birch_gtk_image_set_alternative_text(widget, node.contentDescription)
            applySource(node, force = false)
        }
        if (mask and (BirchPropFlags.STYLE or BirchPropFlags.MODIFIER) != 0) {
            val template = buildNodeRuleTemplate(
                style = node.style,
                nodeTextStyle = null,
                resolvedModifier = node.resolvedModifier,
                emitModifierPadding = true,
            )
            applyNodeRuleTemplate(nodeId, widget, template, ctx)
        }
        val bw = node.style.positiveBorderWidth()
        val needsLayout = (mask and (BirchPropFlags.MODIFIER or BirchPropFlags.IMAGE) != 0) ||
            bw != lastBorderW
        lastBorderW = bw
        ctx.markDirty(needsLayout = needsLayout, sourceNode = node)
    }

    private fun contentFit(scale: ContentScale): Int = when (scale) {
        ContentScale.Fit -> 1       // GTK_CONTENT_FIT_CONTAIN
        ContentScale.Crop -> 2      // GTK_CONTENT_FIT_COVER
        ContentScale.FillBounds -> 0 // GTK_CONTENT_FIT_FILL
        ContentScale.Inside -> 3    // GTK_CONTENT_FIT_SCALE_DOWN
        ContentScale.None -> 3
    }

    private fun applySource(node: BirchNode, force: Boolean) {
        val src = node.source
        val engine = if (src is ImageSource.Remote) resolveImageNetworkEngine(node.networkEngine) else null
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
                        val bytes = withContext(Dispatchers.Default) {
                            engine.fetch(url, headers)
                        }
                        if (disposed || deactivated || myGen != generation) return@launch
                        applyBytes(bytes)
                    } else {
                        decodedTexture = withContext(Dispatchers.Default) {
                            fetchGtkUriTexture(url, headers)
                        }
                        if (disposed || deactivated || myGen != generation) return@launch
                        if (decodedTexture != null) {
                            birch_gtk_image_set_from_texture(widget, decodedTexture)
                        } else {
                            birch_gtk_image_clear(widget)
                        }
                    }
                    sourceLoaded = true
                    ctx.markDirty(needsLayout = true, sourceNode = ownerNode)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    if (!disposed && !deactivated && myGen == generation) {
                        birch_gtk_image_clear(widget)
                        ctx.markDirty(needsLayout = true, sourceNode = ownerNode)
                    }
                } finally {
                    decodedTexture?.let { birch_gtk_object_unref(it) }
                }
            }
        }
        when (src) {
            is ImageSource.LocalFile -> {
                birch_gtk_image_set_from_file(widget, src.path)
                sourceLoaded = true
            }
            is ImageSource.Bytes -> {
                applyBytes(src.bytes)
                sourceLoaded = true
            }
            is ImageSource.Remote -> launchRemoteLoad(src.url, src.headers)
            is ImageSource.PlatformHandle -> {
                when (val handle = src.handle) {
                    is String -> {
                        if (handle.startsWith("http://") || handle.startsWith("https://")) {
                            launchRemoteLoad(handle, emptyMap())
                        } else if (handle.startsWith("resource:///") || handle.startsWith("file://")) {
                            birch_gtk_image_set_from_uri(widget, handle)
                            sourceLoaded = true
                        } else if ("://" !in handle) {
                            birch_gtk_image_set_from_file(widget, handle)
                            sourceLoaded = true
                        } else {
                            birch_gtk_image_clear(widget)
                        }
                    }
                    is CPointer<*> -> {
                        birch_gtk_image_set_from_texture(widget, handle)
                        sourceLoaded = true
                    }
                    else -> birch_gtk_image_clear(widget)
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
            birch_gtk_image_clear(widget)
            return
        }
        bytes.usePinned { pinned ->
            birch_gtk_image_set_from_bytes(widget, pinned.addressOf(0).reinterpret(), bytes.size.toULong())
        }
    }

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = sync(node, changedMask)

    override fun onDeactivate(node: BirchNode) {
        deactivated = true
        generation++
        scope.coroutineContext.cancelChildren()
        pendingReloadOnReuse = !sourceLoaded
    }

    override fun onReuse(node: BirchNode) {
        deactivated = false
        if (!disposed) {
            sync(node, BirchPropFlags.ALL)
            if (pendingReloadOnReuse) {
                applySource(node, force = true)
            }
        }
    }

    override fun onRemoved(node: BirchNode) = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        ownerNode = null
        generation++
        scope.cancel()
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        birch_gtk_widget_unparent(widget)
        birch_gtk_object_unref(widget)
    }
}

internal class GtkHostPeer(ctx: GtkHostContext) : GtkPeer(ctx) {
    private var ownerNode: BirchNode? = null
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
            val resolved = ownerNode?.resolvedModifier ?: ResolvedModifier.Empty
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
            val resolved = ownerNode?.resolvedModifier ?: ResolvedModifier.Empty
            val isRtl = birch_gtk_widget_is_rtl(widget) != 0
            val padLeft = resolved.resolvedLeft(isRtl)
            val padRight = resolved.resolvedRight(isRtl)
            val innerW = (width.toFloat() - (padLeft + padRight)).coerceAtLeast(0f)
            val innerH = (height.toFloat() - resolved.verticalPadding).coerceAtLeast(0f)
            birch_gtk_widget_allocate_child(child, padLeft, resolved.resolvedTop, innerW, innerH, 1f, 1f)
        }
    }

    private var delegateRef: StableRef<GtkLayoutDelegate>? = StableRef.create(layoutDelegate)
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(gtkMeasureCallback, gtkAllocateCallback, delegateRef!!.asCPointer()),
        nodeId,
        "birch-host",
    )

    internal fun measureNativeOuter(node: BirchNode): LayoutSize? {
        val child = hostedChild ?: return null
        val resolved = node.resolvedModifier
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
        if (prev == next && (next == null || birch_gtk_widget_get_parent(next) == widget)) return
        if (prev != null && birch_gtk_widget_get_parent(prev) == widget) {
            birch_gtk_widget_unparent(prev)
        }
        hostedChild = next
        if (next != null) {
            if (birch_gtk_widget_get_parent(next) != null) birch_gtk_widget_unparent(next)
            birch_gtk_widget_insert_after(next, widget, null)
        }
        if (!disposed) birch_gtk_widget_queue_resize(widget)
    }

    private fun sync(node: BirchNode) {
        if (disposed) return
        ownerNode = node
        syncContainerPeer(node, nodeId, widget, node.style, ctx)
        when (val currentSpec = node.spec) {
            is BirchNativeSlotSpec -> {
                unmountDelegate(node)
                syncNativeSlot(currentSpec.name)
            }
            is GtkHostSpec -> {
                unmountNativeSlot()
                val active = delegate
                if (active == null || mountedSpecClass != currentSpec::class) {
                    unmountDelegate(node)
                    val created = currentSpec.createDelegate()
                    delegate = created
                    mountedSpecClass = currentSpec::class
                    created.mount(widget, node)
                } else {
                    active.update(widget, node)
                }
            }
            else -> {
                unmountDelegate(node)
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
                    ctx.markDirty(needsLayout = true, sourceNode = ownerNode)
                }
            }
        }
        attachHostedChild(ctx.slotRegistry.resolveWidget(slotName))
    }

    private fun unmountDelegate(node: BirchNode?) {
        val active = delegate ?: return
        delegate = null
        mountedSpecClass = null
        if (node != null) active.unmount(widget, node)
    }

    private fun unmountNativeSlot() {
        activeSlotUnsubscribe?.invoke()
        activeSlotUnsubscribe = null
        activeSlotName = null
        attachHostedChild(null)
    }

    override fun onInserted(node: BirchNode) = sync(node)
    override fun onUpdated(node: BirchNode, changedMask: Int) {
        if (changedMask != BirchPropFlags.CALLBACK) sync(node)
    }

    override fun onDeactivate(node: BirchNode) {
        unmountDelegate(node)
        unmountNativeSlot()
    }

    override fun onReuse(node: BirchNode) {
        if (!disposed && (node.spec is GtkHostSpec || node.spec is BirchNativeSlotSpec)) {
            sync(node)
        }
    }

    override fun onRemoved(node: BirchNode) = disposePeer()

    override fun disposePeer() {
        if (disposed) return
        disposed = true
        unmountDelegate(ownerNode)
        ownerNode = null
        unmountNativeSlot()
        ctx.styleSheets.clearNodeRule(nodeId, widget)
        birch_gtk_container_clear_callbacks(widget)
        birch_gtk_widget_unparent(widget)
        delegateRef?.dispose()
        delegateRef = null
        birch_gtk_object_unref(widget)
    }
}

/**
 * Unified top-layer GTK4 overlay peer handling `Dialog`, `BottomSheet`, and `Popup`
 * attached onto the root container's overlay stack.
 */
internal class GtkOverlayPeer(
    ctx: GtkHostContext,
    private val kind: BirchNodeKind,
) : GtkContainerPeer(
    ctx,
    isRoot = false,
    when (kind) {
        BirchNodeKind.Dialog -> "birch-dialog"
        BirchNodeKind.BottomSheet -> "birch-bottom-sheet"
        else -> "birch-popup"
    },
) {
    private val scrimNodeId: Long = ctx.nextNodeId()
    val scrimWidget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_container_new(null, null, null),
        scrimNodeId,
        "birch-overlay-scrim",
    )
    var isScrimDisposed: Boolean = false
        private set
    var attachedRoot: GtkContainerPeer? = null
    var overlayLayoutResult: LayoutResult? = null
    private var cachedSurfaceRect: LayoutRect? = null
    private var cachedViewportW: Float = Float.NaN
    private var cachedViewportH: Float = Float.NaN
    private var cachedIsRtl: Boolean = false
    private var cachedCssGen: Long = -1L
    private var overlayLayoutDirty: Boolean = true
    internal var layoutPassCount: Int = 0
        private set
    private var clickController: COpaquePointer? = null
    private var deactivated: Boolean = false
    private var lastVisible: Boolean = false

    init {
        ctx.registerOverlay(this)
        val ref = StableRef.create(this)
        clickController = birch_gtk_widget_add_click_controller(
            scrimWidget,
            gtkOverlayScrimClickCallback,
            ref.asCPointer(),
            gtkDisposeStableRefCallback,
        )
    }

    internal fun invalidateOverlayLayout() {
        overlayLayoutDirty = true
        overlayLayoutResult = null
        cachedSurfaceRect = null
    }

    val isActiveOverlay: Boolean
        get() {
            val node = host ?: return false
            return !isDisposed && !isScrimDisposed && !deactivated && (node.presented || node.animationProgress > 0f)
        }

    val isModalOverlay: Boolean
        get() {
            val node = host ?: return true
            return when (kind) {
                BirchNodeKind.Dialog -> node.modal
                BirchNodeKind.BottomSheet -> true
                BirchNodeKind.Popup -> node.focusable
                else -> true
            }
        }

    override fun onInserted(node: BirchNode) {
        host = node
        ctx.registerOverlay(this)
        onUpdated(node, BirchPropFlags.ALL)
    }

    override fun onUpdated(node: BirchNode, changedMask: Int) {
        if (isDisposed || isScrimDisposed || deactivated) return
        host = node
        val mask = changedMask and BirchPropFlags.CALLBACK.inv()
        if (mask == 0) return

        val active = isActiveOverlay
        if (mask == BirchPropFlags.OVERLAY_ANIM) {
            if (active != lastVisible) {
                lastVisible = active
                birch_gtk_widget_set_visible(scrimWidget, if (active) 1 else 0)
                birch_gtk_widget_set_visible(widget, if (active) 1 else 0)
            }
            ctx.markOverlayDirty()
            return
        }

        invalidateOverlayLayout()
        lastVisible = active
        birch_gtk_widget_set_visible(scrimWidget, if (active) 1 else 0)
        birch_gtk_widget_set_visible(widget, if (active) 1 else 0)
        val modal = isModalOverlay
        val scrimBase = node.scrimColor ?: if (modal) OverlayDefaults.scrimColor(ctx.styleSheets.deviceTheme) else null
        val scrimTemplate = scrimBase?.let {
            NodeCssTemplate(baseDecls = "background-color: ${gtkColor(it.copy(alpha = 1f))};")
        }
        applyNodeRuleTemplate(scrimNodeId, scrimWidget, scrimTemplate, ctx)
        birch_gtk_widget_set_can_target(scrimWidget, if (modal || node.dismissOnOutsideClick) 1 else 0)
        syncContainerPeer(node, nodeId, widget, node.style, ctx, needsLayout = false, notifyDirty = false)
        ctx.markOverlayDirty()
    }

    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask and BirchPropFlags.CALLBACK.inv() != 0) {
            invalidateOverlayLayout()
            ctx.markOverlayDirty()
        }
    }

    internal fun layoutAndAllocate(node: BirchNode, viewportW: Float, viewportH: Float) {
        if (isDisposed || isScrimDisposed || deactivated) return
        val visual = node.animation.resolveVisualTransform(
            progress = node.animationProgress,
            defaultSlideYFraction = if (kind == BirchNodeKind.BottomSheet) 1f else 0f,
            defaultInitialScale = if (kind == BirchNodeKind.Dialog) 0.92f else 1f,
        )
        val modal = isModalOverlay
        val scrimBase = node.scrimColor ?: if (modal) OverlayDefaults.scrimColor(ctx.styleSheets.deviceTheme) else Color.Transparent
        val scrimAlpha = if (node.scrimColor != null || modal) {
            (scrimBase.alpha * visual.alpha).coerceIn(0f, 1f)
        } else {
            0f
        }
        birch_gtk_widget_set_opacity(scrimWidget, scrimAlpha.toDouble())
        birch_gtk_widget_allocate_child(scrimWidget, 0f, 0f, viewportW, viewportH, 1f, 1f)

        val isRtl = birch_gtk_widget_is_rtl(widget) != 0
        val cssGen = ctx.styleSheets.generation
        val surfaceRect = if (
            !overlayLayoutDirty &&
            cachedSurfaceRect != null &&
            overlayLayoutResult != null &&
            cachedViewportW == viewportW &&
            cachedViewportH == viewportH &&
            cachedIsRtl == isRtl &&
            cachedCssGen == cssGen
        ) {
            cachedSurfaceRect!!
        } else {
            layoutPassCount++
            val maxOverlayW = if (kind == BirchNodeKind.Dialog) viewportW * 0.9f else viewportW
            val maxOverlayH = if (kind == BirchNodeKind.Dialog) viewportH * 0.9f else viewportH
            val measured = ctx.layoutEngine.measureOverlayContent(node, ctx.measurer, maxOverlayW, maxOverlayH)
            val mw = measured.width.coerceIn(0f, viewportW)
            val mh = measured.height.coerceIn(0f, viewportH)
            val rect = when (kind) {
                BirchNodeKind.BottomSheet -> {
                    val sheetH = when (node.detent) {
                        BottomSheetDetent.Expanded -> viewportH * 0.9f
                        BottomSheetDetent.Half -> viewportH * 0.5f
                        BottomSheetDetent.FitContent -> mh
                    }.coerceAtMost(viewportH)
                    LayoutRect(0f, viewportH - sheetH, viewportW, sheetH)
                }
                BirchNodeKind.Popup -> {
                    val ox = if (node.offsetX.isSpecified && node.offsetX.value.isFinite()) node.offsetX.value else 0f
                    val oy = if (node.offsetY.isSpecified && node.offsetY.value.isFinite()) node.offsetY.value else 0f
                    val baseX = alignedAxisOffset(node.alignment2D.horizontalRank, viewportW, mw)
                    val baseY = alignedAxisOffset(node.alignment2D.verticalRank, viewportH, mh)
                    LayoutRect(
                        (baseX + ox).coerceIn(0f, (viewportW - mw).coerceAtLeast(0f)),
                        (baseY + oy).coerceIn(0f, (viewportH - mh).coerceAtLeast(0f)),
                        mw,
                        mh,
                    )
                }
                BirchNodeKind.Dialog -> {
                    val dw = minOf(mw, viewportW * 0.9f).coerceAtLeast(0f)
                    val dh = minOf(mh, viewportH * 0.9f).coerceAtLeast(0f)
                    LayoutRect(
                        alignedAxisOffset(node.alignment2D.horizontalRank, viewportW, dw),
                        alignedAxisOffset(node.alignment2D.verticalRank, viewportH, dh),
                        dw,
                        dh,
                    )
                }
                else -> LayoutRect(0f, 0f, mw, mh)
            }
            overlayLayoutResult = ctx.layoutEngine.layoutOverlayContent(
                node,
                LayoutRect(0f, 0f, rect.width, rect.height),
                ctx.measurer,
            )
            cachedSurfaceRect = rect
            cachedViewportW = viewportW
            cachedViewportH = viewportH
            cachedIsRtl = isRtl
            cachedCssGen = cssGen
            overlayLayoutDirty = false
            rect
        }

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

    internal fun handleScrimClick() {
        val node = host ?: return
        if (!isDisposed && !isScrimDisposed && !deactivated && node.dismissOnOutsideClick) {
            node.onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
        }
    }

    private fun detachFromRoot() {
        attachedRoot?.detachOverlay(this)
        attachedRoot = null
        if (!isScrimDisposed) birch_gtk_widget_unparent(scrimWidget)
        if (!isDisposed) birch_gtk_widget_unparent(widget)
    }

    override fun onDeactivate(node: BirchNode) {
        deactivated = true
        ctx.unregisterOverlay(this)
        invalidateOverlayLayout()
        detachFromRoot()
        ctx.markOverlayDirty()
    }

    override fun onReuse(node: BirchNode) {
        deactivated = false
        ctx.registerOverlay(this)
        onUpdated(node, BirchPropFlags.ALL)
    }

    override fun disposePeer() {
        if (isScrimDisposed) {
            super.disposePeer()
            return
        }
        val oldHost = host
        ctx.unregisterOverlay(this)
        invalidateOverlayLayout()
        detachFromRoot()
        isScrimDisposed = true
        super.disposePeer()
        clickController?.let { ctrl ->
            birch_gtk_widget_remove_controller(scrimWidget, ctrl)
            clickController = null
        }
        ctx.styleSheets.clearNodeRule(scrimNodeId, scrimWidget)
        birch_gtk_widget_unparent(scrimWidget)
        birch_gtk_object_unref(scrimWidget)
        oldHost?.onDismissRequest = null
    }
}

internal class GtkLazySlotNode(
    private val ctx: GtkHostContext,
    private val onContentChanged: () -> Unit,
) : BirchLazySlotNode(peer = GtkContainerPeer(ctx, isRoot = false, classes = arrayOf("birch-lazy-item"))) {
    init {
        (peer as GtkContainerPeer).bindHost(this)
    }

    val widget: CPointer<GtkWidget> get() = gtkWidget
    val isDisposed: Boolean get() = isGtkDisposed

    internal var cachedOuterSize: LayoutSize? = null
    private var cachedOuterCssGen: Long = -1L
    private var cachedSubtreeLayout: LayoutResult? = null
    private var cachedLayoutW: Float = Float.NaN
    private var cachedLayoutH: Float = Float.NaN
    private var cachedLayoutIsRtl: Boolean = false
    private var cachedLayoutCssGen: Long = -1L
    internal var layoutPassCount: Int = 0
        private set

    internal val hasValidOuterSize: Boolean
        get() = cachedOuterSize != null && cachedOuterCssGen == ctx.styleSheets.generation

    internal fun measureOuterSize(): LayoutSize {
        val cssGen = ctx.styleSheets.generation
        val cached = cachedOuterSize
        if (cached != null && cachedOuterCssGen == cssGen) return cached
        return ctx.layoutEngine.measureOuterSize(this, ctx.measurer).also {
            cachedOuterSize = it
            cachedOuterCssGen = cssGen
        }
    }

    internal fun layoutSubtreeIfNeeded(slotW: Float, slotH: Float, isRtl: Boolean): LayoutResult {
        val cssGen = ctx.styleSheets.generation
        val cached = cachedSubtreeLayout
        if (cached != null &&
            cachedLayoutW == slotW &&
            cachedLayoutH == slotH &&
            cachedLayoutIsRtl == isRtl &&
            cachedLayoutCssGen == cssGen
        ) {
            return cached
        }
        layoutPassCount++
        return ctx.layoutEngine.layoutSubtree(
            this,
            LayoutRect(0f, 0f, slotW, slotH),
            ctx.measurer,
        ).also {
            cachedSubtreeLayout = it
            cachedLayoutW = slotW
            cachedLayoutH = slotH
            cachedLayoutIsRtl = isRtl
            cachedLayoutCssGen = cssGen
        }
    }

    fun invalidateMeasurement() {
        cachedOuterSize = null
        cachedSubtreeLayout = null
    }

    internal fun invalidateFromDescendant() {
        invalidateMeasurement()
        onContentChanged()
    }

    override fun onUpdated(changedMask: Int) {
        invalidateMeasurement()
        super.onUpdated(changedMask)
        onContentChanged()
    }

    override fun onSlotContentChanged() {
        invalidateMeasurement()
        onContentChanged()
    }

    override fun onChildUpdated(child: BirchNode, changedMask: Int) {
        if (changedMask and GTK_CHILD_LAYOUT_MASK != 0) {
            invalidateMeasurement()
        }
        super.onChildUpdated(child, changedMask)
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        invalidateMeasurement()
        super.onChildInserted(index, child)
    }

    override fun onChildrenRemoved(index: Int, count: Int, removed: List<BirchNode>) {
        invalidateMeasurement()
        super.onChildrenRemoved(index, count, removed)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        invalidateMeasurement()
        super.onChildrenMoved(from, to, count)
    }
}

internal class GtkLazyListNode private constructor(
    private val ctx: GtkHostContext,
    private val lazyPeer: GtkLazyListPeer,
) : BirchLazyListNode(peer = lazyPeer) {
    constructor(ctx: GtkHostContext) : this(ctx, GtkLazyListPeer(ctx))

    val nodeId: Long get() = lazyPeer.nodeId
    val widget: CPointer<GtkWidget> get() = lazyPeer.widget
    val isDisposed: Boolean get() = lazyPeer.isDisposed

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

    private val paneNodeId: Long = ctx.nextNodeId()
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
            if (isDisposed) return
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
                ctx.markDirty(needsLayout = true, sourceNode = this@GtkLazyListNode)
            }

            val effAlign = arrangement.effectiveAlignment(this@GtkLazyListNode.alignment)
            for (slot in activeSlotsInOrder()) {
                val slotNode = slot.root as? GtkLazySlotNode ?: continue
                if (slotNode.isDisposed) continue
                if (birch_gtk_widget_get_parent(slotNode.widget) != contentPane) continue
                val size = slotNode.measureOuterSize()
                val mainOffset = viewport.offsetOf(slot.index)
                val mainSize = if (isVertical) size.height else size.width
                val crossChild = if (isVertical) size.width else size.height
                val crossSize = if (effAlign == Alignment.Fill) innerCross else crossChild
                val crossOffset = when (effAlign) {
                    Alignment.Fill, Alignment.Start -> 0f
                    Alignment.Center -> (innerCross - crossChild) / 2f
                    Alignment.End -> innerCross - crossChild
                }
                val slotW = if (isVertical) crossSize else mainSize
                val slotH = if (isVertical) mainSize else crossSize
                val slotX = padLeft + if (isVertical) crossOffset else mainOffset
                val slotY = resolved.resolvedTop + if (isVertical) mainOffset else crossOffset
                val slotLayout = slotNode.layoutSubtreeIfNeeded(slotW, slotH, isRtl)
                val scale = slotNode.scaleElement()
                ctx.withLayoutResult(slotLayout) {
                    birch_gtk_widget_allocate_child(
                        slotNode.widget,
                        slotX,
                        slotY,
                        slotW,
                        slotH,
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
        lazyPeer.bindDispose { disposeLazyPeer() }
        ctx.registerLazyList(this)
        birch_gtk_scrolled_window_set_child(widget, contentPane)
        val vRef = StableRef.create(this)
        vscrollHandlerId = birch_gtk_scrolled_window_on_scroll_changed(
            widget,
            1,
            gtkLazyVScrollChangedCallback,
            vRef.asCPointer(),
            gtkDisposeStableRefCallback,
        )
        val hRef = StableRef.create(this)
        hscrollHandlerId = birch_gtk_scrolled_window_on_scroll_changed(
            widget,
            0,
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
        if (isDisposed) return
        val next = orientation
        if (next == appliedOrientation) return
        appliedOrientation = next
        val vertical = next == Orientation.Vertical
        val (rm1, rm2, add1, add2) = if (vertical) {
            arrayOf("birch-lazy-horizontal", "birch-row", "birch-lazy-vertical", "birch-column")
        } else {
            arrayOf("birch-lazy-vertical", "birch-column", "birch-lazy-horizontal", "birch-row")
        }
        birch_gtk_widget_remove_css_class(widget, rm1)
        birch_gtk_widget_remove_css_class(widget, rm2)
        birch_gtk_widget_add_css_class(widget, add1)
        birch_gtk_widget_add_css_class(widget, add2)
        birch_gtk_scrolled_window_set_policy(
            widget,
            if (vertical) GTK_POLICY_NEVER else GTK_POLICY_AUTOMATIC,
            if (vertical) GTK_POLICY_AUTOMATIC else GTK_POLICY_NEVER,
        )
    }

    override fun createSlotNode(): BirchLazySlotNode = GtkLazySlotNode(ctx) {
        if (!isDisposed && !isSyncingSlots) {
            slotsNeedSync = true
            ctx.markDirty(needsLayout = true, sourceNode = this)
        }
    }

    override fun onSlotAttached(slot: LazyItemSlot) {
        if (isDisposed) return
        val slotNode = slot.root as? GtkLazySlotNode ?: return
        if (slotNode.isDisposed) return
        slotNode.invalidateMeasurement()
        if (birch_gtk_widget_get_parent(slotNode.widget) != null) {
            birch_gtk_widget_unparent(slotNode.widget)
        }
        birch_gtk_widget_insert_after(slotNode.widget, contentPane, null)
        ctx.markDirty(needsLayout = true, sourceNode = this)
    }

    override fun onSlotDetached(slot: LazyItemSlot) {
        val slotNode = slot.root as? GtkLazySlotNode ?: return
        slotNode.invalidateMeasurement()
        if (!slotNode.isDisposed) {
            birch_gtk_widget_unparent(slotNode.widget)
        }
    }

    override fun onSlotDisposed(slot: LazyItemSlot) {
        (slot.root as? GtkLazySlotNode)?.invalidateMeasurement()
        slot.root.disposeGtkPeer()
        ctx.clearLayoutCache()
    }

    override fun onInserted() {
        syncOrientationClassesAndPolicy()
        syncContainerPeer(this, nodeId, widget, style, ctx)
        slotsNeedSync = true
    }

    override fun onUpdated(changedMask: Int) {
        val mask = changedMask and BirchPropFlags.CALLBACK.inv()
        if (mask == 0) return
        if (mask and BirchPropFlags.LAZY != 0) syncOrientationClassesAndPolicy()
        syncContainerPeer(this, nodeId, widget, style, ctx)
        slotsNeedSync = true
    }

    override fun onCommitted() {
        if (isDisposed) return
        committed = true
        syncOrientationClassesAndPolicy()
        slotsNeedSync = true
        syncViewportAndSlots(flushCssNow = true)
    }

    internal fun syncIfDirty(): Boolean {
        if (isDisposed || !committed || !slotsNeedSync) return false
        syncViewportAndSlots(flushCssNow = false)
        return true
    }

    private fun syncViewportAndSlots(flushCssNow: Boolean) {
        if (isDisposed || isSyncingSlots || !committed) return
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
            fun measureActiveSlots(skipRange: IntRange?) {
                for (slot in activeSlotsInOrder()) {
                    val slotNode = slot.root as? GtkLazySlotNode ?: continue
                    if (skipRange != null && slot.index in skipRange && slotNode.hasValidOuterSize) continue
                    val measured = slotNode.measureOuterSize()
                    val mainSize = if (isVertical) measured.height else measured.width
                    anchorDelta += viewport.recordMeasurementAndAnchor(slot.index, mainSize)
                }
            }

            val range1 = viewport.computeActiveRange()
            bindWindow(range1)
            ctx.styleSheets.flush()
            measureActiveSlots(skipRange = null)

            val range2 = viewport.computeActiveRange()
            if (range2 != range1) {
                bindWindow(range2)
                ctx.styleSheets.flush()
                measureActiveSlots(skipRange = range1)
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
        if (isDisposed || applyingProgrammaticScroll || isSyncingSlots || pendingNativeScroll != null) return
        if (isVerticalSignal != (orientation == Orientation.Vertical)) return
        val offset = readNativeScrollOffset()
        if (abs(offset - viewport.scrollOffset) < 0.5f) return
        viewport.setScrollOffset(offset)
        slotsNeedSync = true
        syncViewportAndSlots(flushCssNow = true)
    }

    private fun readNativeScrollOffset(): Float =
        birch_gtk_scrolled_window_get_scroll(
            widget,
            if (orientation == Orientation.Vertical) 1 else 0,
        ).toFloat()

    private fun writeNativeScrollOffset(offset: Float) {
        val clamped = offset.coerceAtLeast(0f).toDouble()
        applyingProgrammaticScroll = true
        try {
            birch_gtk_scrolled_window_set_scroll(
                widget,
                if (orientation == Orientation.Vertical) 1 else 0,
                clamped,
            )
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
                if (!isDisposed) {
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
        disposeLazyPeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposeLazyPeer()
        super.onRemoved()
    }

    internal fun disposeLazyPeer() {
        if (lazyPeer.markDisposed()) {
            if (vscrollHandlerId != 0uL) {
                birch_gtk_scrolled_window_disconnect_scroll(widget, 1, vscrollHandlerId)
                vscrollHandlerId = 0uL
            }
            if (hscrollHandlerId != 0uL) {
                birch_gtk_scrolled_window_disconnect_scroll(widget, 0, hscrollHandlerId)
                hscrollHandlerId = 0uL
            }
            ctx.unregisterLazyList(this)
            ctx.styleSheets.clearNodeRule(nodeId, widget)
            detachDriver()
            slotManager.disposeAll()
            ctx.clearLayoutCache()
            birch_gtk_container_clear_callbacks(contentPane)
            birch_gtk_scrolled_window_set_child(widget, null)
            paneRef?.dispose()
            paneRef = null
            birch_gtk_object_unref(contentPane)
            birch_gtk_widget_unparent(widget)
            birch_gtk_object_unref(widget)
        }
    }
}

private class GtkLazyListPeer(ctx: GtkHostContext) : GtkPeer(ctx) {
    override val widget: CPointer<GtkWidget> = sinkWidget(
        birch_gtk_scrolled_window_new(),
        nodeId,
        "birch-lazy-list",
        "birch-lazy-vertical",
        "birch-column",
    )
    private var disposed: Boolean = false
    override val isDisposed: Boolean get() = disposed
    private var disposeCallback: (() -> Unit)? = null

    fun bindDispose(onDispose: () -> Unit) {
        disposeCallback = onDispose
    }

    fun markDisposed(): Boolean {
        if (disposed) return false
        disposed = true
        disposeCallback = null
        return true
    }

    override fun disposePeer() {
        disposeCallback?.invoke()
    }
}

internal class GtkWidgetFactory(private val ctx: GtkHostContext) : WidgetFactory {
    private val rootPeer: GtkContainerPeer = GtkContainerPeer(
        ctx = ctx,
        isRoot = true,
        "birch-root",
        "birch-s${ctx.sessionId}",
    )
    val rootNode: BirchRootNode = BirchRootNode(peer = rootPeer).also { rootPeer.bindHost(it) }

    override fun createRoot(): BirchRootNode = rootNode
    override fun createLazyList(): BirchLazyListNode = GtkLazyListNode(ctx)

    override fun createPeer(kind: BirchNodeKind): BirchPeer = when (kind) {
        BirchNodeKind.Root -> rootPeer
        BirchNodeKind.Box -> GtkContainerPeer(ctx, isRoot = false, "birch-box")
        BirchNodeKind.Column -> GtkContainerPeer(ctx, isRoot = false, "birch-column")
        BirchNodeKind.Row -> GtkContainerPeer(ctx, isRoot = false, "birch-row")
        BirchNodeKind.FlowRow -> GtkContainerPeer(ctx, isRoot = false, "birch-flow-row")
        BirchNodeKind.FlowColumn -> GtkContainerPeer(ctx, isRoot = false, "birch-flow-column")
        BirchNodeKind.Layout -> GtkContainerPeer(ctx, isRoot = false, "birch-layout")
        BirchNodeKind.Scroll -> GtkScrollPeer(ctx)
        BirchNodeKind.Text,
        BirchNodeKind.Spacer,
        BirchNodeKind.Switch,
        BirchNodeKind.Checkbox,
        BirchNodeKind.RadioButton,
        -> GtkLeafPeer(ctx, kind)
        BirchNodeKind.Button -> GtkButtonPeer(ctx)
        BirchNodeKind.Image -> GtkImagePeer(ctx)
        BirchNodeKind.Host -> GtkHostPeer(ctx)
        BirchNodeKind.Dialog,
        BirchNodeKind.BottomSheet,
        BirchNodeKind.Popup,
        -> GtkOverlayPeer(ctx, kind)
        BirchNodeKind.LazyList -> GtkLazyListPeer(ctx)
    }
}
