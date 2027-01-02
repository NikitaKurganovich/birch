package dev.babananick.birch.ios.swiftui

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchPeer
import dev.babananick.birch.core.BirchPropFlags
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.image.fetchRemoteImageBytes
import dev.babananick.birch.core.image.resolveImageNetworkEngine
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.BirchLazySlotNode
import dev.babananick.birch.core.lazy.LazyItemSlot
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.LazyScrollDriver
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.resolveTextColor
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.TextAlign
import dev.babananick.birch.core.ui.effectiveAlignment
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.resolveVisualTransform
import dev.babananick.birch.interop.BirchNativeSlotSpec
import dev.babananick.birch.ios.BirchHostContainerView
import dev.babananick.birch.ios.UIKitHostDelegate
import dev.babananick.birch.ios.UIKitHostSpec
import dev.babananick.birch.ios.UiFontRegistry
import dev.babananick.birch.ios.nsDataFromBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.UIKit.UIFont
import platform.UIKit.UIImage
import kotlin.reflect.KClass

// Color / paint snapshots

private fun Color.argbSnapshot(): Long = argb.toInt().toLong() and 0xFFFF_FFFFL

private fun Paint?.backgroundSnapshot(): Long = when (this) {
    is Paint.Solid -> color.argbSnapshot()
    is Paint.Gradient -> fallbackColor()?.argbSnapshot() ?: -1L
    is Paint.Glass -> 0x59FFFFFFL
    null -> -1L
}

// Shared snapshot fills

internal fun BirchNode.fillStyleInto(target: SwiftUINode) {
    target.backgroundArgb = style.background.backgroundSnapshot()
    target.foregroundArgb = style.foreground?.argbSnapshot() ?: -1L
    target.borderColorArgb = style.borderColor?.argbSnapshot() ?: -1L
    target.cornerRadius = (style.cornerRadius?.value ?: 0f).toDouble()
    target.borderWidth = (style.borderWidth?.value ?: 0f).toDouble()
    target.opacity = (style.opacity ?: 1f).toDouble()
}

internal fun BirchNode.fillModifierInto(target: SwiftUINode) {
    val resolved = resolvedModifier
    target.paddingStart = resolved.padding.start.value.toDouble()
    target.paddingTop = resolved.padding.top.value.toDouble()
    target.paddingEnd = resolved.padding.end.value.toDouble()
    target.paddingBottom = resolved.padding.bottom.value.toDouble()
    target.absolutePaddingLeft = resolved.absolutePadding.left.value.toDouble()
    target.absolutePaddingTop = resolved.absolutePadding.top.value.toDouble()
    target.absolutePaddingRight = resolved.absolutePadding.right.value.toDouble()
    target.absolutePaddingBottom = resolved.absolutePadding.bottom.value.toDouble()
    target.padding = (
        resolved.resolvedLeft(isRtl = false).toDouble() +
            resolved.resolvedTop.toDouble() +
            resolved.resolvedRight(isRtl = false).toDouble() +
            resolved.resolvedBottom.toDouble()
        ) / 4.0
    target.grow = resolved.growWeight.toDouble()
    target.width = if (resolved.hasExplicitWidth) resolved.width.value.toDouble() else -1.0
    target.height = if (resolved.hasExplicitHeight) resolved.height.value.toDouble() else -1.0
    val scale = resolved.scale
    target.scaleX = scale?.scaleX?.toDouble() ?: 1.0
    target.scaleY = scale?.scaleY?.toDouble() ?: 1.0
}

internal fun BirchNode.textStyleInto(target: SwiftUINode) {
    val merged = style.textStyle?.merge(textStyle) ?: textStyle
    val size = (if (merged.fontSize.isSpecified) merged.fontSize.value else 17f).toDouble()
    target.fontSize = size
    target.fontWeight = (merged.fontWeight ?: FontWeight.Normal).ordinal
    target.textAlign = (merged.textAlign ?: TextAlign.Start).ordinal
    target.fontFamilyName = ""
    target.fontDataBase64 = ""
    target.fontFilePath = ""
    target.fontHandle = null
    fun systemKind(family: FontFamily?): Int = when (family) {
        FontFamily.Serif -> 1
        FontFamily.Monospace -> 2
        else -> 0
    }
    target.fontKind = when (val source = merged.fontSource) {
        null -> systemKind(merged.fontFamily)
        is FontSource.System -> systemKind(source.family)
        is FontSource.Named -> {
            target.fontFamilyName = source.familyName
            3
        }
        is FontSource.Bytes -> {
            val resolved = UiFontRegistry.fontForBytes(source.data, source.familyHint, size)
            if (resolved != null) {
                target.fontHandle = resolved
                6
            } else {
                systemKind(merged.fontFamily)
            }
        }
        is FontSource.FilePath -> {
            val resolved = UiFontRegistry.fontForFile(source.path, size)
            if (resolved != null) {
                target.fontHandle = resolved
                6
            } else {
                target.fontFilePath = source.path
                5
            }
        }
        is FontSource.PlatformHandle -> when (val handle = source.handle) {
            is String -> {
                target.fontFamilyName = handle
                3
            }
            is UIFont -> {
                target.fontHandle = handle
                6
            }
            else -> systemKind(merged.fontFamily)
        }
    }
}

internal fun stackValuesOf(arrangement: Arrangement, alignment: Alignment): Triple<Int, Double, Int> {
    val kind = when (arrangement) {
        is Arrangement.SpacedBy -> SwiftUINode.ARRANGEMENT_SPACED_BY
        is Arrangement.Start -> SwiftUINode.ARRANGEMENT_START
        is Arrangement.End -> SwiftUINode.ARRANGEMENT_END
        is Arrangement.Center -> SwiftUINode.ARRANGEMENT_CENTER
        is Arrangement.SpaceBetween -> SwiftUINode.ARRANGEMENT_SPACE_BETWEEN
        is Arrangement.SpaceAround -> SwiftUINode.ARRANGEMENT_SPACE_AROUND
        is Arrangement.SpaceEvenly -> SwiftUINode.ARRANGEMENT_SPACE_EVENLY
    }
    val gap = (arrangement as? Arrangement.SpacedBy)?.space?.value ?: 0f
    val cross = arrangement.effectiveAlignment(alignment)
    val crossInt = when (cross) {
        Alignment.Fill -> SwiftUINode.CROSS_FILL
        Alignment.Start -> SwiftUINode.CROSS_START
        Alignment.Center -> SwiftUINode.CROSS_CENTER
        Alignment.End -> SwiftUINode.CROSS_END
    }
    return Triple(kind, gap.toDouble(), crossInt)
}

internal val BirchNode.swiftUIPeer: SwiftUIPeer get() = peer as SwiftUIPeer
internal val BirchNode.swiftUIPeerOrNull: SwiftUIPeer? get() = peer as? SwiftUIPeer
internal val BirchNode.swiftNode: SwiftUINode get() = (peer as SwiftUIPeer).swift
internal fun BirchNode.disposeSwiftUIPeer() {
    (peer as? SwiftUIPeer)?.disposePeer()
}

/**
 * Unified SwiftUI peer replacing 19 concrete per-widget peer subclasses.
 * Publishes granular [BirchPropFlags] mutations into [SwiftUINode] and skips
 * `bridge.didUpdate` entirely on callback-only recompositions.
 */
internal open class SwiftUIPeer(
    protected val bridge: SwiftUIBridge,
    swiftKind: Int,
    alreadyCreated: Boolean = false,
) : BirchPeer {
    val swift: SwiftUINode = SwiftUINode(swiftKind)
    private var created: Boolean = alreadyCreated
    private var _disposed: Boolean = false
    val isDisposed: Boolean get() = _disposed
    protected var ownerNode: BirchNode? = null
    private var deactivated: Boolean = false
    private var handlersBound: Boolean = false

    internal open fun ensureCreated(node: BirchNode) {
        if (_disposed || created) return
        ownerNode = node
        created = true
        fillSnapshot(node, BirchPropFlags.ALL)
        bridge.didCreate(swift)
    }

    protected fun syncSnapshot(node: BirchNode, changedMask: Int) {
        if (_disposed) return
        ownerNode = node
        if (!created) {
            created = true
            fillSnapshot(node, BirchPropFlags.ALL)
            bridge.didCreate(swift)
            return
        }
        val mask = changedMask and BirchPropFlags.CALLBACK.inv()
        if (mask == 0) return
        fillSnapshot(node, mask)
        bridge.didUpdate(swift)
    }

    protected open fun fillSnapshot(node: BirchNode, changedMask: Int) {
        when (node.kind) {
            BirchNodeKind.Root, BirchNodeKind.Spacer -> {
                if (changedMask and BirchPropFlags.STYLE != 0) node.fillStyleInto(swift)
                if (changedMask and BirchPropFlags.MODIFIER != 0) node.fillModifierInto(swift)
            }
            BirchNodeKind.Column,
            BirchNodeKind.Row,
            BirchNodeKind.FlowRow,
            BirchNodeKind.FlowColumn,
            BirchNodeKind.Scroll,
            -> {
                if (changedMask and BirchPropFlags.LAYOUT != 0) {
                    val (arrKind, gap, cross) = stackValuesOf(node.arrangement, node.alignment)
                    swift.arrangement = arrKind
                    swift.gap = gap
                    swift.crossAlignment = cross
                }
                if (changedMask and BirchPropFlags.STYLE != 0) node.fillStyleInto(swift)
                if (changedMask and BirchPropFlags.MODIFIER != 0) node.fillModifierInto(swift)
            }
            BirchNodeKind.Box -> {
                if (changedMask and BirchPropFlags.LAYOUT != 0) swift.boxAnchor = node.alignment2D.ordinal
                if (changedMask and BirchPropFlags.STYLE != 0) node.fillStyleInto(swift)
                if (changedMask and BirchPropFlags.MODIFIER != 0) node.fillModifierInto(swift)
            }
            BirchNodeKind.Text -> {
                if (changedMask == BirchPropFlags.TEXT) {
                    swift.text = node.text
                    return
                }
                if (changedMask and BirchPropFlags.TEXT != 0) swift.text = node.text
                if (changedMask and BirchPropFlags.STYLE != 0) node.fillStyleInto(swift)
                if (changedMask and (BirchPropFlags.STYLE or BirchPropFlags.TEXT_STYLE) != 0) {
                    swift.foregroundArgb = resolveTextColor(node.textStyle, node.style)?.argbSnapshot() ?: -1L
                    node.textStyleInto(swift)
                }
                if (changedMask and BirchPropFlags.MODIFIER != 0) node.fillModifierInto(swift)
            }
            BirchNodeKind.Button -> {
                if (!handlersBound) {
                    handlersBound = true
                    swift.clickHandler = {
                        val n = ownerNode
                        if (!_disposed && n != null && n.enabled) n.onClick?.invoke()
                    }
                }
                if (changedMask and BirchPropFlags.ENABLED != 0) swift.enabled = node.enabled
                if (changedMask and BirchPropFlags.STYLE != 0) node.fillStyleInto(swift)
                if (changedMask and BirchPropFlags.MODIFIER != 0) node.fillModifierInto(swift)
            }
            BirchNodeKind.Switch, BirchNodeKind.Checkbox -> {
                if (!handlersBound) {
                    handlersBound = true
                    swift.checkedChangeHandler = { next ->
                        val n = ownerNode
                        if (!_disposed && n != null && n.enabled) n.onCheckedChange?.invoke(next)
                    }
                }
                if (changedMask and BirchPropFlags.CHECKED != 0) swift.checked = node.checked
                if (changedMask and BirchPropFlags.ENABLED != 0) swift.enabled = node.enabled
                if (changedMask and BirchPropFlags.STYLE != 0) node.fillStyleInto(swift)
                if (changedMask and BirchPropFlags.MODIFIER != 0) node.fillModifierInto(swift)
            }
            BirchNodeKind.RadioButton -> {
                if (!handlersBound) {
                    handlersBound = true
                    swift.clickHandler = {
                        val n = ownerNode
                        if (!_disposed && n != null && n.enabled) n.onClick?.invoke()
                    }
                }
                if (changedMask and BirchPropFlags.CHECKED != 0) swift.selected = node.selected
                if (changedMask and BirchPropFlags.ENABLED != 0) swift.enabled = node.enabled
                if (changedMask and BirchPropFlags.STYLE != 0) node.fillStyleInto(swift)
                if (changedMask and BirchPropFlags.MODIFIER != 0) node.fillModifierInto(swift)
            }
            BirchNodeKind.Dialog, BirchNodeKind.BottomSheet, BirchNodeKind.Popup -> {
                fillOverlaySnapshot(node, changedMask)
            }
            else -> Unit
        }
    }

    private fun fillOverlaySnapshot(node: BirchNode, changedMask: Int) {
        if (!handlersBound) {
            handlersBound = true
            swift.dismissHandler = { reasonOrdinal ->
                val n = ownerNode
                if (!_disposed && !deactivated && n != null) {
                    val reason = OverlayDismissReason.entries.getOrNull(reasonOrdinal)
                        ?: OverlayDismissReason.OutsideClick
                    n.onDismissRequest?.invoke(reason)
                }
            }
        }
        val visual = node.animation.resolveVisualTransform(
            progress = node.animationProgress,
            defaultSlideYFraction = if (node.kind == BirchNodeKind.BottomSheet) 1f else 0f,
            defaultInitialScale = if (node.kind == BirchNodeKind.Dialog) 0.92f else 1f,
        )
        swift.overlayPresented = !deactivated && !_disposed && (node.presented || node.animationProgress > 0f)
        swift.overlayProgress = node.animationProgress.toDouble()
        swift.overlayTransformAlpha = visual.alpha.toDouble()
        swift.overlayTransformScale = visual.scale.toDouble()
        swift.overlayTransformSlideY = visual.slideYFraction.toDouble()
        if (changedMask == BirchPropFlags.OVERLAY_ANIM) return

        if (changedMask and BirchPropFlags.STYLE != 0) node.fillStyleInto(swift)
        if (changedMask and BirchPropFlags.MODIFIER != 0) node.fillModifierInto(swift)
        if (changedMask and BirchPropFlags.OVERLAY_CONFIG != 0) {
            swift.overlayModal = when (node.kind) {
                BirchNodeKind.Dialog -> node.modal
                BirchNodeKind.BottomSheet -> true
                BirchNodeKind.Popup -> node.focusable
                else -> true
            }
            swift.overlayDismissOnOutsideClick = node.dismissOnOutsideClick
            swift.overlayScrimArgb = node.scrimColor?.argbSnapshot() ?: -1L
            swift.overlayAlignment = if (node.kind == BirchNodeKind.BottomSheet) 4 else node.alignment2D.ordinal
            swift.overlayDetent = if (node.kind == BirchNodeKind.BottomSheet) node.detent.ordinal else 0
            swift.overlayOffsetX = if (node.kind == BirchNodeKind.Popup && node.offsetX.isSpecified && node.offsetX.value.isFinite()) {
                node.offsetX.value.toDouble()
            } else {
                0.0
            }
            swift.overlayOffsetY = if (node.kind == BirchNodeKind.Popup && node.offsetY.isSpecified && node.offsetY.value.isFinite()) {
                node.offsetY.value.toDouble()
            } else {
                0.0
            }
        }
    }

    override fun onInserted(node: BirchNode) = syncSnapshot(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = syncSnapshot(node, changedMask)

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        ensureCreated(parent)
        val childPeer = child.swiftUIPeerOrNull ?: return
        childPeer.ensureCreated(child)
        bridge.didAttach(swift, childPeer.swift, index)
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) =
        bridge.didRemoveChildren(swift, index, count)

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)

    override fun onDeactivate(node: BirchNode) {
        if (node.kind.isOverlay && !_disposed) {
            deactivated = true
            fillOverlaySnapshot(node, BirchPropFlags.OVERLAY_ANIM)
            bridge.didUpdate(swift)
        }
    }

    override fun onReuse(node: BirchNode) {
        if (node.kind.isOverlay && !_disposed) {
            deactivated = false
            fillOverlaySnapshot(node, BirchPropFlags.OVERLAY_ANIM)
            bridge.didUpdate(swift)
        }
    }

    override fun onRemoved(node: BirchNode) = disposePeer()

    protected open fun onDisposeExtra() {}

    open fun disposePeer() {
        if (_disposed) return
        _disposed = true
        onDisposeExtra()
        swift.clickHandler = null
        swift.checkedChangeHandler = null
        swift.dismissHandler = null
        swift.overlayPresented = false
        ownerNode?.let { n ->
            if (n.kind == BirchNodeKind.Button || n.kind == BirchNodeKind.RadioButton) n.onClick = null
            if (n.kind == BirchNodeKind.Switch || n.kind == BirchNodeKind.Checkbox) n.onCheckedChange = null
            if (n.kind.isOverlay) n.onDismissRequest = null
        }
        ownerNode = null
        bridge.didDispose(swift)
    }
}

internal class SwiftUIImagePeer(bridge: SwiftUIBridge) : SwiftUIPeer(bridge, SwiftUINode.KIND_IMAGE) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var generation = 0
    private var deactivated = false
    private var lastAppliedSource: ImageSource? = null
    private var lastAppliedEngine: ImageNetworkEngine? = null
    private var sourceLoaded = false
    private var pendingReloadOnReuse = false

    override fun fillSnapshot(node: BirchNode, changedMask: Int) {
        if (changedMask and BirchPropFlags.STYLE != 0) node.fillStyleInto(swift)
        if (changedMask and BirchPropFlags.MODIFIER != 0) node.fillModifierInto(swift)
        if (changedMask and BirchPropFlags.IMAGE != 0) {
            swift.contentScaleIndex = node.contentScale.ordinal
            swift.imageDescription = node.contentDescription
            applySource(node, forceSource = false)
        }
    }

    private fun applySource(node: BirchNode, forceSource: Boolean) {
        val src = node.source
        val engine = if (src is ImageSource.Remote) resolveImageNetworkEngine(node.networkEngine) else null
        if (!forceSource && src == lastAppliedSource && engine === lastAppliedEngine) return
        lastAppliedSource = src
        lastAppliedEngine = engine
        sourceLoaded = false
        pendingReloadOnReuse = false
        swift.imagePath = ""
        swift.imageDataBase64 = ""
        swift.imageURL = ""
        swift.imageHandle = null
        val myGen = ++generation
        when (src) {
            is ImageSource.LocalFile -> {
                swift.imagePath = src.path
                sourceLoaded = true
            }
            is ImageSource.Bytes -> {
                swift.imageHandle = nsDataFromBytes(src.bytes)?.let { UIImage.imageWithData(it) }
                sourceLoaded = true
            }
            is ImageSource.Remote -> {
                scope.launch {
                    try {
                        val decoded = withContext(Dispatchers.Default) {
                            val bytes = fetchRemoteImageBytes(src, engine)
                            nsDataFromBytes(bytes)?.let { UIImage.imageWithData(it) }
                        }
                        if (isDisposed || deactivated || myGen != generation) return@launch
                        swift.imageHandle = decoded
                        sourceLoaded = true
                        bridge.didUpdate(swift)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        // leave image empty
                    }
                }
            }
            is ImageSource.PlatformHandle -> {
                when (val handle = src.handle) {
                    is UIImage -> {
                        swift.imageHandle = handle
                        sourceLoaded = true
                    }
                    is String -> {
                        swift.imagePath = handle
                        sourceLoaded = true
                    }
                    else -> Unit
                }
            }
        }
    }

    override fun onDeactivate(node: BirchNode) {
        deactivated = true
        generation++
        scope.coroutineContext.cancelChildren()
        pendingReloadOnReuse = !sourceLoaded
    }

    override fun onReuse(node: BirchNode) {
        deactivated = false
        if (!isDisposed) {
            if (pendingReloadOnReuse) applySource(node, forceSource = true)
            syncSnapshot(node, BirchPropFlags.ALL)
        }
    }

    override fun onDisposeExtra() {
        generation++
        scope.cancel()
        lastAppliedSource = null
        lastAppliedEngine = null
    }
}

internal class SwiftUIHostPeer(bridge: SwiftUIBridge) : SwiftUIPeer(bridge, SwiftUINode.KIND_HOST) {
    private val container = BirchHostContainerView()
    private var delegate: UIKitHostDelegate? = null
    private var mountedSpecClass: KClass<out UIKitHostSpec>? = null

    private fun syncHostDelegate(node: BirchNode) {
        if (isDisposed) return
        val currentSpec = node.spec as? UIKitHostSpec
        if (currentSpec == null) {
            unmountActive(node)
            return
        }
        val active = delegate
        if (active == null || mountedSpecClass != currentSpec::class) {
            unmountActive(node)
            val created = currentSpec.createDelegate()
            delegate = created
            mountedSpecClass = currentSpec::class
            created.mount(container, node)
        } else {
            active.update(container, node)
        }
    }

    private fun unmountActive(node: BirchNode?) {
        val active = delegate ?: return
        delegate = null
        mountedSpecClass = null
        if (node != null) active.unmount(container, node)
        container.detachHosted()
    }

    override fun fillSnapshot(node: BirchNode, changedMask: Int) {
        syncHostDelegate(node)
        if (changedMask and BirchPropFlags.STYLE != 0) node.fillStyleInto(swift)
        if (changedMask and BirchPropFlags.MODIFIER != 0) node.fillModifierInto(swift)
        val currentSpec = node.spec
        if (currentSpec is BirchNativeSlotSpec) {
            swift.slotName = currentSpec.name
            swift.hostView = null
            swift.hostController = null
        } else {
            swift.slotName = null
            swift.hostView = container
            swift.hostController = container.hostedViewController
        }
    }

    override fun onDeactivate(node: BirchNode) {
        unmountActive(node)
        if (!isDisposed) {
            fillSnapshot(node, BirchPropFlags.HOST_SPEC)
            bridge.didUpdate(swift)
        }
    }

    override fun onReuse(node: BirchNode) {
        if (!isDisposed && (node.spec is UIKitHostSpec || node.spec is BirchNativeSlotSpec)) {
            syncSnapshot(node, BirchPropFlags.ALL)
        }
    }

    override fun onDisposeExtra() {
        unmountActive(ownerNode)
        swift.slotName = null
        swift.hostView = null
        swift.hostController = null
    }
}

private class SwiftUILazyListPeer(
    bridge: SwiftUIBridge,
) : SwiftUIPeer(bridge, SwiftUINode.KIND_LAZY_LIST) {
    private var fillHook: ((Int) -> Unit)? = null
    private var disposeHook: (() -> Unit)? = null

    fun bind(onFill: (Int) -> Unit, onDispose: () -> Unit) {
        fillHook = onFill
        disposeHook = onDispose
    }

    override fun fillSnapshot(node: BirchNode, changedMask: Int) {
        fillHook?.invoke(changedMask)
    }

    override fun onDisposeExtra() {
        disposeHook?.invoke()
        fillHook = null
        disposeHook = null
    }
}

internal class SwiftUILazyListNode private constructor(
    private val bridge: SwiftUIBridge,
    private val lazyPeer: SwiftUILazyListPeer,
) : BirchLazyListNode(peer = lazyPeer) {
    constructor(bridge: SwiftUIBridge) : this(bridge, SwiftUILazyListPeer(bridge))

    val swift: SwiftUINode get() = lazyPeer.swift
    val isDisposed: Boolean get() = lazyPeer.isDisposed

    private val slotKeyMapping = mutableMapOf<String, Any>()
    private var attachedState: LazyListState? = null
    private var scrollDriver: LazyScrollDriver? = null
    private var scrollTriggerCounter = 0
    private var lastSyncedItemCount = -1
    private var lastSyncedVersion = -1

    init {
        lazyPeer.bind(
            onFill = { mask -> fillLazy(mask) },
            onDispose = { cleanupLazy() },
        )
        swift.lazyKeyProvider = { index ->
            if (index in 0 until itemProvider.itemCount) {
                itemProvider.key(index).toString()
            } else {
                index.toString()
            }
        }
        swift.lazyAcquireHandler = { index ->
            if (index in 0 until itemProvider.itemCount) {
                val slot = acquireSlot(index)
                val token = "slot:${slot.key}:${slot.key.hashCode()}"
                slotKeyMapping[token] = slot.key
                SwiftUILazySlotAcquisition(
                    node = slot.root.swiftNode,
                    token = token,
                )
            } else {
                null
            }
        }
        swift.lazyReleaseHandler = { token ->
            slotKeyMapping.remove(token)?.let { key -> releaseSlot(key) }
        }
    }

    override fun createSlotNode(): BirchLazySlotNode {
        val slotPeer = SwiftUIPeer(bridge, SwiftUINode.KIND_LAZY_SLOT, alreadyCreated = true)
        bridge.didCreate(slotPeer.swift)
        return BirchLazySlotNode(peer = slotPeer)
    }

    override fun onSlotDisposed(slot: LazyItemSlot) {
        slot.root.disposeSwiftUIPeer()
        val entries = slotKeyMapping.entries.iterator()
        while (entries.hasNext()) {
            if (entries.next().value == slot.key) entries.remove()
        }
    }

    private fun fillLazy(changedMask: Int) {
        if (changedMask and (BirchPropFlags.LAYOUT or BirchPropFlags.LAZY) != 0) {
            val (arrKind, gap, cross) = stackValuesOf(arrangement, alignment)
            swift.arrangement = arrKind
            swift.gap = gap
            swift.crossAlignment = cross
            swift.orientation = if (orientation == Orientation.Vertical) {
                SwiftUINode.ORIENTATION_VERTICAL
            } else {
                SwiftUINode.ORIENTATION_HORIZONTAL
            }
            swift.lazyItemCount = itemProvider.itemCount
            swift.lazyVersion = providerVersion
            lastSyncedItemCount = itemProvider.itemCount
            lastSyncedVersion = providerVersion
        }
        if (changedMask and BirchPropFlags.STYLE != 0) fillStyleInto(swift)
        if (changedMask and BirchPropFlags.MODIFIER != 0) fillModifierInto(swift)
    }

    override fun onCommitted() {
        ensureDriverBound()
        if (itemProvider.itemCount != lastSyncedItemCount || providerVersion != lastSyncedVersion) {
            onUpdated(BirchPropFlags.LAZY)
        }
    }

    private fun ensureDriverBound() {
        val targetState = state
        if (attachedState === targetState) return
        attachedState?.let { prev -> scrollDriver?.let { prev.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        if (targetState != null) {
            val driver = object : LazyScrollDriver {
                override val currentScrollOffset: Float = 0f

                override fun scrollToItem(index: Int, scrollOffset: Float) {
                    if (itemProvider.itemCount <= 0) return
                    swift.scrollToTargetIndex = index.coerceIn(0, itemProvider.itemCount - 1)
                    swift.scrollToVersion = ++scrollTriggerCounter
                    bridge.didUpdate(swift)
                }

                override fun targetScrollOffsetFor(index: Int, scrollOffset: Float): Float =
                    index.coerceAtLeast(0) * estimatedItemSize.value + scrollOffset

                override fun scrollToAbsoluteOffset(offset: Float) {
                    val est = if (estimatedItemSize.isSpecified && estimatedItemSize.value > 0f) {
                        estimatedItemSize.value
                    } else {
                        48f
                    }
                    scrollToItem((offset / est).toInt().coerceAtLeast(0), 0f)
                }

                override fun maxScrollOffset(): Float =
                    (itemProvider.itemCount * estimatedItemSize.value).coerceAtLeast(0f)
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

    private fun cleanupLazy() {
        swift.lazyKeyProvider = null
        swift.lazyAcquireHandler = null
        swift.lazyReleaseHandler = null
        slotKeyMapping.clear()
        attachedState?.let { st -> scrollDriver?.let { st.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        slotManager.disposeAll()
    }
}

// Factory

/**
 * Widget factory backing Birch with **SwiftUI** on Apple platforms. The Swift
 * renderer (`birch-swiftui/Sources/BirchSwiftUI.swift`) implements
 * [SwiftUIBridge] and mirrors the node snapshots into observable models.
 */
internal class SwiftUIKitWidgetFactory(private val bridge: SwiftUIBridge) : WidgetFactory {
    private val rootPeer = SwiftUIPeer(bridge, SwiftUINode.KIND_ROOT, alreadyCreated = true)
    val rootNode: BirchRootNode = BirchRootNode(peer = rootPeer)

    init {
        bridge.didCreate(rootPeer.swift)
    }

    override fun createRoot(): BirchRootNode = rootNode
    override fun createLazyList(): BirchLazyListNode = SwiftUILazyListNode(bridge)

    override fun createPeer(kind: BirchNodeKind): BirchPeer = when (kind) {
        BirchNodeKind.Root -> rootPeer
        BirchNodeKind.Box -> SwiftUIPeer(bridge, SwiftUINode.KIND_BOX)
        BirchNodeKind.Column, BirchNodeKind.FlowColumn -> SwiftUIPeer(bridge, SwiftUINode.KIND_COLUMN)
        BirchNodeKind.Row, BirchNodeKind.FlowRow -> SwiftUIPeer(bridge, SwiftUINode.KIND_ROW)
        BirchNodeKind.Scroll -> SwiftUIPeer(bridge, SwiftUINode.KIND_SCROLL)
        BirchNodeKind.Layout -> throw UnsupportedOperationException("SwiftUI renderer does not support BirchNodeKind.Layout")
        BirchNodeKind.Text -> SwiftUIPeer(bridge, SwiftUINode.KIND_TEXT)
        BirchNodeKind.Button -> SwiftUIPeer(bridge, SwiftUINode.KIND_BUTTON)
        BirchNodeKind.Switch -> SwiftUIPeer(bridge, SwiftUINode.KIND_SWITCH)
        BirchNodeKind.Checkbox -> SwiftUIPeer(bridge, SwiftUINode.KIND_CHECKBOX)
        BirchNodeKind.RadioButton -> SwiftUIPeer(bridge, SwiftUINode.KIND_RADIO_BUTTON)
        BirchNodeKind.Spacer -> SwiftUIPeer(bridge, SwiftUINode.KIND_SPACER)
        BirchNodeKind.Image -> SwiftUIImagePeer(bridge)
        BirchNodeKind.Host -> SwiftUIHostPeer(bridge)
        BirchNodeKind.Dialog -> SwiftUIPeer(bridge, SwiftUINode.KIND_DIALOG)
        BirchNodeKind.BottomSheet -> SwiftUIPeer(bridge, SwiftUINode.KIND_BOTTOM_SHEET)
        BirchNodeKind.Popup -> SwiftUIPeer(bridge, SwiftUINode.KIND_POPUP)
        BirchNodeKind.LazyList -> SwiftUILazyListPeer(bridge)
    }
}
