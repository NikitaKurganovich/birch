package dev.babananick.birch.ios.swiftui

import dev.babananick.birch.core.BirchBottomSheetNode
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchDialogNode
import dev.babananick.birch.core.BirchFlowColumnNode
import dev.babananick.birch.core.BirchFlowRowNode
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchOverlayNode
import dev.babananick.birch.core.BirchPopupNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.BirchTextNode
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
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.TextAlign
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.effectiveAlignment
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.hasTextFieldTapToFocus
import dev.babananick.birch.core.widgets.requestTextFieldFocusOnTap
import dev.babananick.birch.core.widgets.resolveVisualTransform
import dev.babananick.birch.interop.BirchNativeSlotSpec
import dev.babananick.birch.ios.AppleTextFieldEditor
import dev.babananick.birch.ios.BirchHostContainerView
import dev.babananick.birch.ios.IosLifecycleState
import dev.babananick.birch.ios.UIKitHostDelegate
import dev.babananick.birch.ios.UIKitHostSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlin.reflect.KClass

// Color / paint snapshots

private fun Color.argbSnapshot(): Long = argb.toInt().toLong() and 0xFFFF_FFFFL

private fun Paint?.backgroundSnapshot(): Long = when (this) {
    is Paint.Solid -> color.argbSnapshot()
    is Paint.Gradient -> fallbackColor()?.argbSnapshot() ?: -1L
    is Paint.Glass -> 0x59FFFFFFL // ~35% white scrim, matching the other renderers' v1 glass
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

/**
 * Base64 font payloads are encoded once per distinct byte payload, not once
 * per text-node sync. Keyed by content hash + length so we never retain strong
 * `ByteArray` references indefinitely.
 */
private val fontDataBase64Cache = HashMap<String, String>()
private const val FONT_DATA_BASE64_CACHE_LIMIT = 64

private fun fontPayloadKey(data: ByteArray): String {
    var hash = -0x340d631b7bdddcdbL
    for (b in data) {
        hash = hash xor (b.toLong() and 0xffL)
        hash *= 0x100000001b3L
    }
    return "${hash.toULong()}_${data.size}"
}

@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
private fun fontDataBase64For(source: FontSource.Bytes): String {
    val key = fontPayloadKey(source.data)
    fontDataBase64Cache[key]?.let { return it }
    val encoded = kotlin.io.encoding.Base64.Default.encode(source.data)
    if (fontDataBase64Cache.size >= FONT_DATA_BASE64_CACHE_LIMIT) fontDataBase64Cache.clear()
    fontDataBase64Cache[key] = encoded
    return encoded
}

internal fun BirchTextNode.textStyleInto(target: SwiftUINode) {
    val merged = style.textStyle?.merge(textStyle) ?: textStyle
    merged.fillFontInto(target)
}

private fun TextStyle.fillFontInto(target: SwiftUINode) {
    target.fontSize = (if (fontSize.isSpecified) fontSize.value else 17f).toDouble()
    target.fontWeight = (fontWeight ?: FontWeight.Normal).ordinal
    target.textAlign = (textAlign ?: TextAlign.Start).ordinal
    target.fontFamilyName = ""
    target.fontDataBase64 = ""
    target.fontFilePath = ""
    target.fontHandle = null
    fun systemKind(family: FontFamily?): Int = when (family) {
        FontFamily.Serif -> 1
        FontFamily.Monospace -> 2
        else -> 0
    }
    target.fontKind = when (val source = fontSource) {
        null -> systemKind(fontFamily)
        is FontSource.System -> systemKind(source.family)
        is FontSource.Named -> {
            target.fontFamilyName = source.familyName
            3
        }
        is FontSource.Bytes -> {
            target.fontFamilyName = source.familyHint ?: ""
            target.fontDataBase64 = fontDataBase64For(source)
            4
        }
        is FontSource.FilePath -> {
            target.fontFilePath = source.path
            5
        }
        is FontSource.PlatformHandle -> when (val handle = source.handle) {
            is String -> {
                target.fontFamilyName = handle
                3
            }
            is platform.UIKit.UIFont -> {
                target.fontHandle = handle
                6
            }
            else -> systemKind(fontFamily)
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

// Peers

/** Marker for peers whose snapshot the applier bridges into SwiftUI models. */
internal interface SwiftUIPeerOwner {
    val swift: SwiftUINode
    val isDisposed: Boolean
    fun ensureCreated()
    fun disposePeer()
}

private class SwiftUIPeerState(
    private val bridge: SwiftUIBridge,
    val swift: SwiftUINode,
    alreadyCreated: Boolean = false,
) {
    val lifecycle = IosLifecycleState()
    private var created: Boolean = alreadyCreated
    val isDisposed: Boolean get() = lifecycle.isDisposed

    fun ensureCreated(fill: () -> Unit) {
        if (lifecycle.isDisposed || created) return
        created = true
        fill()
        bridge.didCreate(swift)
    }

    fun onInserted(fill: () -> Unit) {
        if (lifecycle.isDisposed) return
        if (!created) {
            created = true
            fill()
            bridge.didCreate(swift)
        } else {
            fill()
            bridge.didUpdate(swift)
        }
    }

    fun onUpdated(fill: () -> Unit) {
        if (lifecycle.isDisposed) return
        if (!created) {
            created = true
            fill()
            bridge.didCreate(swift)
        } else {
            fill()
            bridge.didUpdate(swift)
        }
    }

    fun dispose(extra: (() -> Unit)? = null) {
        lifecycle.dispose {
            try {
                extra?.invoke()
            } finally {
                bridge.didDispose(swift)
            }
        }
    }
}

private fun BirchNode.swiftChild(child: BirchNode): SwiftUINode? {
    val owner = child as? SwiftUIPeerOwner ?: return null
    owner.ensureCreated()
    return owner.swift
}

/**
 * Root: a full-frame vertical stack. [onInserted] never fires for the root —
 * the factory reports its creation explicitly.
 */
internal class SwiftUIRootPeer(private val bridge: SwiftUIBridge) : BirchRootNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_ROOT)
    private val peerState = SwiftUIPeerState(bridge, swift, alreadyCreated = true)
    override val isDisposed: Boolean get() = peerState.isDisposed

    override fun ensureCreated() {}

    override fun onUpdated() {
        peerState.onUpdated {
            fillStyleInto(swift)
            fillModifierInto(swift)
        }
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }

    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)

    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)

    override fun disposePeer() = peerState.dispose()
    override fun onRelease() {
        // Host-owned applier root: never dispose on Compose slot release; teardown uses onRemoved/disposePeer.
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIColumnPeer(private val bridge: SwiftUIBridge) : BirchColumnNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_COLUMN)
    private val peerState = SwiftUIPeerState(bridge, swift)
    private var deactivated = false
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        val (kind, gap, cross) = stackValuesOf(arrangement, alignment)
        swift.arrangement = kind
        swift.gap = gap
        swift.crossAlignment = cross
        swift.hasTextFieldTapToFocus = !deactivated && modifier.hasTextFieldTapToFocus
        swift.clickHandler = if (swift.hasTextFieldTapToFocus) {
            { modifier.requestTextFieldFocusOnTap() }
        } else null
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun onChildInserted(index: Int, child: BirchNode) {
        ensureCreated()
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
    override fun onDeactivate() {
        deactivated = true
        if (swift.hasTextFieldTapToFocus) peerState.onUpdated(::fill)
        super.onDeactivate()
    }
    override fun onReuse() {
        deactivated = false
        if (modifier.hasTextFieldTapToFocus) peerState.onUpdated(::fill)
        super.onReuse()
    }
    override fun disposePeer() = peerState.dispose {
        swift.hasTextFieldTapToFocus = false
        swift.clickHandler = null
    }
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIRowPeer(private val bridge: SwiftUIBridge) : BirchRowNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_ROW)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        val (kind, gap, cross) = stackValuesOf(arrangement, alignment)
        swift.arrangement = kind
        swift.gap = gap
        swift.crossAlignment = cross
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun onChildInserted(index: Int, child: BirchNode) {
        ensureCreated()
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
    override fun disposePeer() = peerState.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIFlowRowPeer(private val bridge: SwiftUIBridge) : BirchFlowRowNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_ROW)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        val (kind, gap, cross) = stackValuesOf(arrangement, alignment)
        swift.arrangement = kind
        swift.gap = gap
        swift.crossAlignment = cross
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun onChildInserted(index: Int, child: BirchNode) {
        ensureCreated()
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
    override fun disposePeer() = peerState.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIFlowColumnPeer(private val bridge: SwiftUIBridge) : BirchFlowColumnNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_COLUMN)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        val (kind, gap, cross) = stackValuesOf(arrangement, alignment)
        swift.arrangement = kind
        swift.gap = gap
        swift.crossAlignment = cross
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun onChildInserted(index: Int, child: BirchNode) {
        ensureCreated()
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
    override fun disposePeer() = peerState.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIScrollPeer(private val bridge: SwiftUIBridge) : BirchScrollNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_SCROLL)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        val (kind, gap, cross) = stackValuesOf(arrangement, alignment)
        swift.arrangement = kind
        swift.gap = gap
        swift.crossAlignment = cross
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun onChildInserted(index: Int, child: BirchNode) {
        ensureCreated()
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
    override fun disposePeer() = peerState.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIBoxPeer(private val bridge: SwiftUIBridge) : BirchBoxNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_BOX)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        swift.boxAnchor = alignment.ordinal
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun onChildInserted(index: Int, child: BirchNode) {
        ensureCreated()
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
    override fun disposePeer() = peerState.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUITextPeer(private val bridge: SwiftUIBridge) : BirchTextNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_TEXT)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        swift.text = text
        fillStyleInto(swift)
        swift.foregroundArgb = resolveTextColor(textStyle, style)?.argbSnapshot() ?: -1L
        textStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun disposePeer() = peerState.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUITextFieldPeer(private val bridge: SwiftUIBridge) : BirchTextFieldNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_TEXT_FIELD)
    private val peerState = SwiftUIPeerState(bridge, swift)
    private val editor = AppleTextFieldEditor(this)
    private var deactivated = false
    private var focused = false
    private var isApplyingFromKotlin = false
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fillEditorSnapshot() {
        swift.value = editor.text
        swift.selectionStart = editor.selection.start
        swift.selectionEnd = editor.selection.end
    }

    private fun fill() {
        fillStyleInto(swift)
        fillModifierInto(swift)
        val merged = style.textStyle?.merge(textStyle) ?: textStyle
        merged.fillFontInto(swift)
        swift.foregroundArgb = resolveTextColor(textStyle, style)?.argbSnapshot() ?: -1L
        swift.letterSpacing = if (merged.letterSpacing.isSpecified) merged.letterSpacing.value.toDouble() else 0.0
        swift.enabled = enabled && !deactivated
        swift.readOnly = readOnly
        swift.isError = isError
        swift.isSecure = editor.secure
        swift.singleLine = editor.singleLine
        swift.minLines = if (editor.singleLine) 1 else minLines.coerceAtLeast(1)
        swift.maxLines = if (editor.singleLine) 1 else maxLines.coerceAtLeast(swift.minLines)
        swift.placeholder = placeholder
        swift.placeholderArgb = placeholderColor?.argbSnapshot() ?: -1L
        swift.cursorArgb = cursorColor?.argbSnapshot() ?: -1L
        swift.selectionArgb = selectionColor?.argbSnapshot() ?: -1L
        swift.contentDescription = contentDescription
        swift.keyboardType = keyboardOptions.keyboardType.ordinal
        swift.capitalization = keyboardOptions.capitalization.ordinal
        swift.imeAction = keyboardOptions.imeAction.ordinal
        swift.autoCorrect = keyboardOptions.autoCorrect.optionOrdinal()
        swift.spellCheck = keyboardOptions.spellCheck.optionOrdinal()
        swift.contentType = keyboardOptions.contentType?.ordinal ?: -1
        swift.requestFocusVersion = requestFocusVersion
        swift.clearFocusVersion = clearFocusVersion
        editor.sync()
        fillEditorSnapshot()
    }

    private val acceptsEvents: Boolean
        get() = !isDisposed && !deactivated && enabled && !isApplyingFromKotlin

    init {
        attachHandlers()
    }

    private fun attachHandlers() {
        swift.textChangeHandler = { candidate ->
            if (acceptsEvents) {
                editor.edit(candidate, selection = null) {
                    applyFromKotlin {
                        fillEditorSnapshot()
                        bridge.didUpdate(swift)
                    }
                }
            }
        }
        swift.selectionChangeHandler = { start, end ->
            if (acceptsEvents) {
                editor.select(TextRange(start, end))
                if (!isDisposed && !deactivated &&
                    (swift.selectionStart != editor.selection.start || swift.selectionEnd != editor.selection.end)
                ) {
                    applyFromKotlin {
                        fillEditorSnapshot()
                        bridge.didUpdate(swift)
                    }
                }
            }
        }
        swift.focusChangeHandler = { next ->
            if (acceptsEvents) reportFocus(next)
        }
        swift.imeActionHandler = {
            val action = keyboardOptions.imeAction
            acceptsEvents && !readOnly && action != ImeAction.None && onImeAction?.invoke(action) == true
        }
    }

    private fun detachHandlers() {
        swift.textChangeHandler = null
        swift.selectionChangeHandler = null
        swift.focusChangeHandler = null
        swift.imeActionHandler = null
    }

    private inline fun applyFromKotlin(apply: () -> Unit) {
        val wasApplying = isApplyingFromKotlin
        isApplyingFromKotlin = true
        try {
            apply()
        } finally {
            isApplyingFromKotlin = wasApplying
        }
    }

    private fun reportFocus(next: Boolean) {
        if (focused == next) return
        focused = next
        onFocusChanged?.invoke(next)
    }

    override fun ensureCreated() = applyFromKotlin { peerState.ensureCreated(::fill) }
    override fun onInserted() = applyFromKotlin { peerState.onInserted(::fill) }
    override fun onUpdated() {
        applyFromKotlin { peerState.onUpdated(::fill) }
        if (!enabled) reportFocus(false)
    }

    override fun onDeactivate() {
        if (isDisposed || deactivated) return
        deactivated = true
        detachHandlers()
        onUpdated()
        reportFocus(false)
        super.onDeactivate()
    }

    override fun onReuse() {
        if (isDisposed || !deactivated) return
        deactivated = false
        attachHandlers()
        onUpdated()
        super.onReuse()
    }

    override fun disposePeer() = peerState.dispose {
        detachHandlers()
        swift.enabled = false
        try {
            reportFocus(false)
        } finally {
            onValueChange = {}
            onSelectionChange = null
            onFocusChanged = null
            onImeAction = null
            inputTransformation = null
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
}

private fun Boolean?.optionOrdinal(): Int = when (this) {
    true -> 1
    false -> 0
    null -> -1
}

internal class SwiftUIButtonPeer(private val bridge: SwiftUIBridge) : BirchButtonNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_BUTTON)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        swift.enabled = enabled
        // SwiftUI Button action calls back into Kotlin through the snapshot.
        swift.clickHandler = { if (!peerState.isDisposed && enabled) onClick() }
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun onChildInserted(index: Int, child: BirchNode) {
        ensureCreated()
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)

    override fun disposePeer() = peerState.dispose {
        swift.clickHandler = null
        onClick = {}
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}


@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
internal class SwiftUIImagePeer(private val bridge: SwiftUIBridge) : dev.babananick.birch.core.image.BirchImageNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_IMAGE)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var generation = 0
    private var deactivated = false
    private var lastAppliedSource: ImageSource? = null
    private var lastAppliedEngine: ImageNetworkEngine? = null
    private var sourceLoaded = false
    private var pendingReloadOnReuse = false

    private fun fill(forceSource: Boolean = false) {
        fillStyleInto(swift)
        fillModifierInto(swift)
        swift.contentScaleIndex = contentScale.ordinal
        swift.imageDescription = contentDescription
        val src = source
        val engine = if (src is ImageSource.Remote) resolveImageNetworkEngine(networkEngine) else null
        if (!forceSource && src == lastAppliedSource && engine === lastAppliedEngine) {
            return
        }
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
                swift.imageDataBase64 = kotlin.io.encoding.Base64.Default.encode(src.bytes)
                sourceLoaded = true
            }
            is ImageSource.Remote -> {
                scope.launch {
                    try {
                        val bytes = fetchRemoteImageBytes(src, engine)
                        if (peerState.isDisposed || deactivated || myGen != generation) return@launch
                        swift.imageDataBase64 = kotlin.io.encoding.Base64.Default.encode(bytes)
                        sourceLoaded = true
                        bridge.didUpdate(swift)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) { /* leave image empty */ }
                }
            }
            is ImageSource.PlatformHandle -> {
                when (val handle = src.handle) {
                    is platform.UIKit.UIImage -> {
                        swift.imageHandle = handle
                        sourceLoaded = true
                    }
                    is String -> {
                        swift.imagePath = handle
                        sourceLoaded = true
                    }
                    else -> { /* unrecognized handle: leave image empty */ }
                }
            }
        }
    }

    override fun ensureCreated() = peerState.ensureCreated { fill(forceSource = false) }
    override fun onInserted() = peerState.onInserted { fill(forceSource = false) }
    override fun onUpdated() = peerState.onUpdated { fill(forceSource = false) }

    override fun onDeactivate() {
        deactivated = true
        generation++
        scope.coroutineContext.cancelChildren()
        pendingReloadOnReuse = !sourceLoaded
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        if (!peerState.isDisposed) {
            peerState.onUpdated { fill(forceSource = pendingReloadOnReuse) }
        }
        super.onReuse()
    }

    override fun disposePeer() = peerState.dispose {
        generation++
        scope.cancel()
        lastAppliedSource = null
        lastAppliedEngine = null
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUISpacerPeer(private val bridge: SwiftUIBridge) : BirchSpacerNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_SPACER)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun disposePeer() = peerState.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUISwitchPeer(private val bridge: SwiftUIBridge) : BirchSwitchNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_SWITCH)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        swift.checked = checked
        swift.enabled = enabled
        swift.checkedChangeHandler = { next -> if (!peerState.isDisposed && enabled) onCheckedChange?.invoke(next) }
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)

    override fun disposePeer() = peerState.dispose {
        swift.checkedChangeHandler = null
        onCheckedChange = null
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUICheckboxPeer(private val bridge: SwiftUIBridge) : BirchCheckboxNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_CHECKBOX)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        swift.checked = checked
        swift.enabled = enabled
        swift.checkedChangeHandler = { next -> if (!peerState.isDisposed && enabled) onCheckedChange?.invoke(next) }
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)

    override fun disposePeer() = peerState.dispose {
        swift.checkedChangeHandler = null
        onCheckedChange = null
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIRadioButtonPeer(private val bridge: SwiftUIBridge) : BirchRadioButtonNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_RADIO_BUTTON)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() {
        swift.selected = selected
        swift.enabled = enabled
        swift.clickHandler = { if (!peerState.isDisposed && enabled) onClick?.invoke() }
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)

    override fun disposePeer() = peerState.dispose {
        swift.clickHandler = null
        onClick = null
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUILazySlotPeer(private val bridge: SwiftUIBridge) : BirchLazySlotNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_LAZY_SLOT)
    private val peerState = SwiftUIPeerState(bridge, swift, alreadyCreated = true)
    override val isDisposed: Boolean get() = peerState.isDisposed

    override fun ensureCreated() {}

    override fun onChildInserted(index: Int, child: BirchNode) {
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
        super.onChildInserted(index, child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        bridge.didRemoveChildren(swift, index, count)
        super.onChildrenRemoved(index, count)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        bridge.didMoveChildren(swift, from, to, count)
        super.onChildrenMoved(from, to, count)
    }

    override fun disposePeer() = peerState.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUILazyListPeer(private val bridge: SwiftUIBridge) : BirchLazyListNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_LAZY_LIST)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed
    private val slotKeyMapping = mutableMapOf<String, Any>()
    private var attachedState: LazyListState? = null
    private var scrollDriver: LazyScrollDriver? = null
    private var scrollTriggerCounter = 0

    init {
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
                    node = (slot.root as SwiftUILazySlotPeer).swift,
                    token = token,
                )
            } else {
                null
            }
        }
        swift.lazyReleaseHandler = { token ->
            slotKeyMapping.remove(token)?.let { key ->
                releaseSlot(key)
            }
        }
    }

    override fun ensureCreated() = peerState.ensureCreated(::fill)

    override fun createSlotNode(): BirchLazySlotNode {
        val node = SwiftUILazySlotPeer(bridge)
        bridge.didCreate(node.swift)
        return node
    }

    override fun onSlotDisposed(slot: LazyItemSlot) {
        (slot.root as? SwiftUILazySlotPeer)?.disposePeer()
        val entries = slotKeyMapping.entries.iterator()
        while (entries.hasNext()) {
            if (entries.next().value == slot.key) entries.remove()
        }
    }

    private fun fill() {
        val (kind, gap, cross) = stackValuesOf(arrangement, alignment)
        swift.arrangement = kind
        swift.gap = gap
        swift.crossAlignment = cross
        swift.orientation = if (orientation == Orientation.Vertical) {
            SwiftUINode.ORIENTATION_VERTICAL
        } else {
            SwiftUINode.ORIENTATION_HORIZONTAL
        }
        swift.lazyItemCount = itemProvider.itemCount
        swift.lazyVersion = providerVersion
        fillStyleInto(swift)
        fillModifierInto(swift)
    }

    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)

    override fun onCommitted() {
        ensureDriverBound()
        peerState.onUpdated(::fill)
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
                    val approxIdx = (offset / est).toInt().coerceAtLeast(0)
                    scrollToItem(approxIdx, 0f)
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

    override fun disposePeer() = peerState.dispose {
        swift.lazyKeyProvider = null
        swift.lazyAcquireHandler = null
        swift.lazyReleaseHandler = null
        slotKeyMapping.clear()
        attachedState?.let { st -> scrollDriver?.let { st.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        slotManager.disposeAll()
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIHostPeer(private val bridge: SwiftUIBridge) : BirchHostNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_HOST)
    private val peerState = SwiftUIPeerState(bridge, swift)
    override val isDisposed: Boolean get() = peerState.isDisposed
    private val container = BirchHostContainerView()
    private var delegate: UIKitHostDelegate? = null
    private var mountedSpecClass: KClass<out UIKitHostSpec>? = null

    private fun fill() {
        fillStyleInto(swift)
        fillModifierInto(swift)
        val currentSpec = spec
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

    private fun syncHostDelegate() {
        if (peerState.isDisposed) return
        val currentSpec = spec as? UIKitHostSpec
        if (currentSpec == null) {
            unmountActive()
            return
        }
        val active = delegate
        if (active == null || mountedSpecClass != currentSpec::class) {
            unmountActive()
            val created = currentSpec.createDelegate()
            delegate = created
            mountedSpecClass = currentSpec::class
            created.mount(container, this)
        } else {
            active.update(container, this)
        }
    }

    private fun unmountActive() {
        val active = delegate ?: return
        delegate = null
        mountedSpecClass = null
        active.unmount(container, this)
        container.detachHosted()
    }

    override fun ensureCreated() = peerState.ensureCreated {
        syncHostDelegate()
        fill()
    }

    override fun onInserted() {
        syncHostDelegate()
        peerState.onInserted(::fill)
    }

    override fun onUpdated() {
        syncHostDelegate()
        peerState.onUpdated(::fill)
    }

    override fun onDeactivate() {
        unmountActive()
        fill()
        bridge.didUpdate(swift)
        super.onDeactivate()
    }

    override fun onReuse() {
        super.onReuse()
        if (!peerState.isDisposed && (spec is UIKitHostSpec || spec is BirchNativeSlotSpec)) {
            syncHostDelegate()
            fill()
            bridge.didUpdate(swift)
        }
    }

    override fun disposePeer() = peerState.dispose {
        unmountActive()
        swift.slotName = null
        swift.hostView = null
        swift.hostController = null
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

private fun BirchOverlayNode.fillOverlaySnapshot(
    target: SwiftUINode,
    modal: Boolean,
    alignmentOrdinal: Int,
    detentOrdinal: Int,
    offsetXPt: Double,
    offsetYPt: Double,
    deactivated: Boolean,
    isDisposed: Boolean,
    isActive: () -> Boolean,
) {
    fillStyleInto(target)
    fillModifierInto(target)
    val visual = animation.resolveVisualTransform(
        progress = animationProgress,
        defaultSlideYFraction = if (this is BirchBottomSheetNode) 1f else 0f,
        defaultInitialScale = if (this is BirchDialogNode) 0.92f else 1f,
    )
    target.overlayPresented = !deactivated && !isDisposed && (presented || animationProgress > 0f)
    target.overlayProgress = animationProgress.toDouble()
    target.overlayModal = modal
    target.overlayDismissOnOutsideClick = dismissOnOutsideClick
    target.overlayScrimArgb = scrimColor?.argbSnapshot() ?: -1L
    target.overlayAlignment = alignmentOrdinal
    target.overlayDetent = detentOrdinal
    target.overlayOffsetX = offsetXPt
    target.overlayOffsetY = offsetYPt
    target.overlayTransformAlpha = visual.alpha.toDouble()
    target.overlayTransformScale = visual.scale.toDouble()
    target.overlayTransformSlideY = visual.slideYFraction.toDouble()
    target.dismissHandler = { reasonOrdinal ->
        if (isActive()) {
            val reason = OverlayDismissReason.entries.getOrNull(reasonOrdinal) ?: OverlayDismissReason.OutsideClick
            onDismissRequest?.invoke(reason)
        }
    }
}

internal class SwiftUIDialogPeer(private val bridge: SwiftUIBridge) : BirchDialogNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_DIALOG)
    private val peerState = SwiftUIPeerState(bridge, swift)
    private var deactivated = false
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() = fillOverlaySnapshot(
        target = swift,
        modal = modal,
        alignmentOrdinal = alignment.ordinal,
        detentOrdinal = 0,
        offsetXPt = 0.0,
        offsetYPt = 0.0,
        deactivated = deactivated,
        isDisposed = peerState.isDisposed,
        isActive = { !peerState.isDisposed && !deactivated },
    )

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun onChildInserted(index: Int, child: BirchNode) {
        ensureCreated()
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) = bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = bridge.didMoveChildren(swift, from, to, count)
    override fun onDeactivate() {
        deactivated = true
        fill()
        bridge.didUpdate(swift)
        super.onDeactivate()
    }
    override fun onReuse() {
        deactivated = false
        fill()
        bridge.didUpdate(swift)
        super.onReuse()
    }
    override fun disposePeer() = peerState.dispose {
        swift.overlayPresented = false
        swift.dismissHandler = null
        onDismissRequest = null
    }
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIBottomSheetPeer(private val bridge: SwiftUIBridge) : BirchBottomSheetNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_BOTTOM_SHEET)
    private val peerState = SwiftUIPeerState(bridge, swift)
    private var deactivated = false
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() = fillOverlaySnapshot(
        target = swift,
        modal = true,
        alignmentOrdinal = 4,
        detentOrdinal = detent.ordinal,
        offsetXPt = 0.0,
        offsetYPt = 0.0,
        deactivated = deactivated,
        isDisposed = peerState.isDisposed,
        isActive = { !peerState.isDisposed && !deactivated },
    )

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun onChildInserted(index: Int, child: BirchNode) {
        ensureCreated()
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) = bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = bridge.didMoveChildren(swift, from, to, count)
    override fun onDeactivate() {
        deactivated = true
        fill()
        bridge.didUpdate(swift)
        super.onDeactivate()
    }
    override fun onReuse() {
        deactivated = false
        fill()
        bridge.didUpdate(swift)
        super.onReuse()
    }
    override fun disposePeer() = peerState.dispose {
        swift.overlayPresented = false
        swift.dismissHandler = null
        onDismissRequest = null
    }
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIPopupPeer(private val bridge: SwiftUIBridge) : BirchPopupNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_POPUP)
    private val peerState = SwiftUIPeerState(bridge, swift)
    private var deactivated = false
    override val isDisposed: Boolean get() = peerState.isDisposed

    private fun fill() = fillOverlaySnapshot(
        target = swift,
        modal = focusable,
        alignmentOrdinal = alignment.ordinal,
        detentOrdinal = 0,
        offsetXPt = if (offsetX.isSpecified && offsetX.value.isFinite()) offsetX.value.toDouble() else 0.0,
        offsetYPt = if (offsetY.isSpecified && offsetY.value.isFinite()) offsetY.value.toDouble() else 0.0,
        deactivated = deactivated,
        isDisposed = peerState.isDisposed,
        isActive = { !peerState.isDisposed && !deactivated },
    )

    override fun ensureCreated() = peerState.ensureCreated(::fill)
    override fun onInserted() = peerState.onInserted(::fill)
    override fun onUpdated() = peerState.onUpdated(::fill)
    override fun onChildInserted(index: Int, child: BirchNode) {
        ensureCreated()
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) = bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = bridge.didMoveChildren(swift, from, to, count)
    override fun onDeactivate() {
        deactivated = true
        fill()
        bridge.didUpdate(swift)
        super.onDeactivate()
    }
    override fun onReuse() {
        deactivated = false
        fill()
        bridge.didUpdate(swift)
        super.onReuse()
    }
    override fun disposePeer() = peerState.dispose {
        swift.overlayPresented = false
        swift.dismissHandler = null
        onDismissRequest = null
    }
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

// Factory

/**
 * Widget factory backing Birch with **SwiftUI** on Apple platforms. The Swift
 * renderer (`birch-swiftui/Sources/BirchSwiftUI.swift`) implements
 * [SwiftUIBridge] and mirrors the node snapshots into observable models.
 */
internal class SwiftUIKitWidgetFactory(private val bridge: SwiftUIBridge) : WidgetFactory {

    val rootNode = SwiftUIRootPeer(bridge)

    init {
        // The root is never inserted, so report it eagerly: its model must
        // exist before the Swift side builds the hosting view.
        bridge.didCreate(rootNode.swift)
    }

    override fun root(): BirchRootNode = rootNode
    override fun box(): BirchBoxNode = SwiftUIBoxPeer(bridge)
    override fun column(): BirchColumnNode = SwiftUIColumnPeer(bridge)
    override fun row(): BirchRowNode = SwiftUIRowPeer(bridge)
    override fun scrollColumn(): BirchScrollNode = SwiftUIScrollPeer(bridge)
    // SwiftUI has no native wrapping container; flow kinds render as plain stacks.
    override fun flowRow(): BirchFlowRowNode = SwiftUIFlowRowPeer(bridge)
    override fun flowColumn(): BirchFlowColumnNode = SwiftUIFlowColumnPeer(bridge)
    override fun lazyList(): BirchLazyListNode = SwiftUILazyListPeer(bridge)
    override fun text(): BirchTextNode = SwiftUITextPeer(bridge)
    override fun textField(): BirchTextFieldNode = SwiftUITextFieldPeer(bridge)
    override fun button(): BirchButtonNode = SwiftUIButtonPeer(bridge)
    override fun switch(): BirchSwitchNode = SwiftUISwitchPeer(bridge)
    override fun checkbox(): BirchCheckboxNode = SwiftUICheckboxPeer(bridge)
    override fun radioButton(): BirchRadioButtonNode = SwiftUIRadioButtonPeer(bridge)
    override fun spacer(): BirchSpacerNode = SwiftUISpacerPeer(bridge)
    override fun host(): BirchHostNode = SwiftUIHostPeer(bridge)
    override fun dialog(): BirchDialogNode = SwiftUIDialogPeer(bridge)
    override fun bottomSheet(): BirchBottomSheetNode = SwiftUIBottomSheetPeer(bridge)
    override fun popup(): BirchPopupNode = SwiftUIPopupPeer(bridge)
    override fun image(): dev.babananick.birch.core.image.BirchImageNode = SwiftUIImagePeer(bridge)
}
