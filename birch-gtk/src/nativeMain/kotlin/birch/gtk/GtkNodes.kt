@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package birch.gtk

import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchColumnNode
import birch.core.BirchNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.layout.FlexLiteLayoutEngine
import birch.core.layout.LayoutMeasurer
import birch.core.layout.LayoutRect
import birch.core.layout.LayoutResult
import birch.core.layout.LayoutSize
import birch.core.layout.scaleElement
import birch.core.layout.toLayoutSpec
import birch.core.style.StyleSpec
import birch.core.ui.TextAlign
import birch.gtk.cinterop.GtkWidget
import birch.gtk.cinterop.birch_gtk_box_insert_after
import birch.gtk.cinterop.birch_gtk_box_remove
import birch.gtk.cinterop.birch_gtk_box_reorder_after
import birch.gtk.cinterop.birch_gtk_button_new
import birch.gtk.cinterop.birch_gtk_button_on_clicked
import birch.gtk.cinterop.birch_gtk_button_set_child
import birch.gtk.cinterop.birch_gtk_container_clear_callbacks
import birch.gtk.cinterop.birch_gtk_container_new
import birch.gtk.cinterop.birch_gtk_hbox_new
import birch.gtk.cinterop.birch_gtk_label_new
import birch.gtk.cinterop.birch_gtk_label_set_align
import birch.gtk.cinterop.birch_gtk_label_set_text
import birch.gtk.cinterop.birch_gtk_label_set_wrap
import birch.gtk.cinterop.birch_gtk_object_ref_sink
import birch.gtk.cinterop.birch_gtk_object_unref
import birch.gtk.cinterop.birch_gtk_scrolled_window_new
import birch.gtk.cinterop.birch_gtk_scrolled_window_set_child
import birch.gtk.cinterop.birch_gtk_signal_disconnect
import birch.gtk.cinterop.birch_gtk_widget_add_css_class
import birch.gtk.cinterop.birch_gtk_widget_allocate_child
import birch.gtk.cinterop.birch_gtk_widget_measure
import birch.gtk.cinterop.birch_gtk_widget_queue_allocate
import birch.gtk.cinterop.birch_gtk_widget_queue_resize
import birch.gtk.cinterop.birch_gtk_widget_set_align
import birch.gtk.cinterop.birch_gtk_widget_set_name
import birch.gtk.cinterop.birch_gtk_widget_set_opacity
import birch.gtk.cinterop.birch_gtk_widget_set_overflow_hidden
import birch.gtk.cinterop.birch_gtk_widget_set_sensitive
import birch.gtk.cinterop.birch_gtk_widget_insert_after
import birch.gtk.cinterop.birch_gtk_widget_unparent
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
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
import kotlin.math.ceil
import kotlin.math.roundToInt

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
) {
    private var nextId: Long = 1L
    val layoutEngine: FlexLiteLayoutEngine = FlexLiteLayoutEngine()
    var layoutResult: LayoutResult = LayoutResult(emptyMap(), emptyMap())
    private var layoutDirty: Boolean = false
    private var rootWidget: CPointer<GtkWidget>? = null
    private val scrollPanes = LinkedHashSet<CPointer<GtkWidget>>()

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
            else -> null
        }
    }

    fun attachRootWidget(widget: CPointer<GtkWidget>) {
        rootWidget = widget
    }

    fun registerScrollPane(pane: CPointer<GtkWidget>) {
        scrollPanes.add(pane)
    }

    fun unregisterScrollPane(pane: CPointer<GtkWidget>) {
        scrollPanes.remove(pane)
    }

    fun nextNodeId(): Long = nextId++

    fun markDirty(needsLayout: Boolean = true) {
        if (needsLayout) layoutDirty = true
        onTreeDirty()
    }

    fun flushPendingUpdates(): Boolean {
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
        return cssChanged || hadLayoutDirty
    }

    private fun measureGtkWidget(widget: CPointer<GtkWidget>, explicitForWidth: Int): LayoutSize = memScoped {
        val minW = alloc<IntVar>()
        val natW = alloc<IntVar>()
        val minH = alloc<IntVar>()
        val natH = alloc<IntVar>()
        birch_gtk_widget_measure(widget, 0, -1, minW.ptr, natW.ptr)
        val widthForHeight = if (explicitForWidth >= 0) explicitForWidth else natW.value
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
            allocateChildren(host.children, cached!!.x, cached.y, ctx.layoutResult)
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
        delegateRef?.dispose()
        delegateRef = null
        birch_gtk_object_unref(widget)
    }
}

internal class GtkRootNode(private val ctx: GtkHostContext) : BirchRootNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()
    private val helper = GtkContainerHelper(this, isRoot = true, ctx = ctx, nodeId = nodeId, "birch-root")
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
    override fun onRemoved() = helper.disposePeer()
    override fun disposePeer() = helper.disposePeer()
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
        paneRef?.dispose()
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

internal class GtkWidgetFactory(private val ctx: GtkHostContext) : WidgetFactory {
    val rootNode: GtkRootNode = GtkRootNode(ctx)

    override fun root(): BirchRootNode = rootNode
    override fun box(): BirchBoxNode = GtkBoxNode(ctx)
    override fun column(): BirchColumnNode = GtkColumnNode(ctx)
    override fun row(): BirchRowNode = GtkRowNode(ctx)
    override fun scrollColumn(): BirchScrollNode = GtkScrollNode(ctx)
    override fun text(): BirchTextNode = GtkTextNode(ctx)
    override fun button(): BirchButtonNode = GtkButtonNode(ctx)
    override fun spacer(): BirchSpacerNode = GtkSpacerNode(ctx)
}
