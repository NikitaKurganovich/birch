@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
)

package dev.babananick.birch.ios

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
import dev.babananick.birch.core.BirchStackNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.image.ContentScale
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.image.fetchRemoteImageBytes
import dev.babananick.birch.core.image.resolveImageNetworkEngine
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.BirchLazySlotNode
import dev.babananick.birch.core.lazy.LazyItemSlot
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.LazyScrollDriver
import dev.babananick.birch.core.lazy.LazyViewportWindow
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.resolveTextColor
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.OverlayDefaults
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.resolveVisualTransform
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.TextAlign
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.effectiveAlignment
import dev.babananick.birch.core.ui.horizontalRank
import dev.babananick.birch.core.ui.verticalRank
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.CoreFoundation.*
import platform.CoreText.*
import platform.Foundation.NSFileManager
import platform.Foundation.NSUUID
import platform.UIKit.UIFontDescriptorSystemDesignSerif
import platform.CoreGraphics.CGAffineTransformConcat
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreGraphics.CGAffineTransformMakeTranslation
import platform.CoreGraphics.CGFloat
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreText.CTFontManagerRegisterFontsForURL
import platform.CoreText.kCTFontManagerScopeProcess
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataWithBytes
import platform.Foundation.writeToFile
import platform.UIKit.NSDirectionalEdgeInsetsMake
import platform.UIKit.NSLayoutAttributeHeight
import platform.UIKit.NSLayoutAttributeWidth
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlEventValueChanged
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIFont
import platform.UIKit.UIFontWeightBlack
import platform.UIKit.UIFontWeightBold
import platform.UIKit.UIFontWeightHeavy
import platform.UIKit.UIFontWeightLight
import platform.UIKit.UIFontWeightMedium
import platform.UIKit.UIFontWeightRegular
import platform.UIKit.UIFontWeightSemibold
import platform.UIKit.UIFontWeightThin
import platform.UIKit.UIFontWeightUltraLight
import platform.Foundation.NSBundle
import platform.UIKit.UIImage
import platform.UIKit.UIImageSymbolConfiguration
import platform.UIKit.UIImageView
import platform.UIKit.UILabel
import platform.UIKit.UILayoutConstraintAxisHorizontal
import platform.UIKit.UILayoutConstraintAxisVertical
import platform.UIKit.UILayoutPriorityDefaultLow
import platform.UIKit.UIScrollView
import platform.UIKit.UIScrollViewDelegateProtocol
import platform.UIKit.UISemanticContentAttributeForceLeftToRight
import platform.UIKit.UISemanticContentAttributeForceRightToLeft
import platform.UIKit.UISemanticContentAttributePlayback
import platform.UIKit.UISemanticContentAttributeSpatial
import platform.UIKit.UIStackView
import platform.UIKit.UIStackViewAlignmentBottom
import platform.UIKit.UIStackViewAlignmentCenter
import platform.UIKit.UIStackViewAlignmentFill
import platform.UIKit.UIStackViewAlignmentLeading
import platform.UIKit.UIStackViewAlignmentTop
import platform.UIKit.UIStackViewAlignmentTrailing
import platform.UIKit.UIStackViewDistributionEqualSpacing
import platform.UIKit.UIStackViewDistributionFill
import platform.UIKit.UISwitch
import platform.UIKit.UITapGestureRecognizer
import platform.UIKit.UITextAlignment
import platform.UIKit.UITextAlignmentCenter
import platform.UIKit.UITextAlignmentLeft
import platform.UIKit.UITextAlignmentRight
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIUserInterfaceLayoutDirection.UIUserInterfaceLayoutDirectionRightToLeft
import platform.UIKit.UIView
import platform.UIKit.UIViewContentMode
import platform.UIKit.accessibilityLabel
import platform.UIKit.isAccessibilityElement
import platform.UIKit.labelColor
import platform.UIKit.secondaryLabelColor
import platform.UIKit.systemBlueColor
import platform.darwin.NSObject
import platform.objc.sel_registerName
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference

// Paint / text mapping (Birch -> UIKit)

internal fun Color.toUIColor(): UIColor = UIColor(
    red = red.toDouble(),
    green = green.toDouble(),
    blue = blue.toDouble(),
    alpha = alpha.toDouble(),
)

internal fun FontWeight.uiKitWeight(): CGFloat = when (this) {
    FontWeight.Thin -> UIFontWeightThin
    FontWeight.ExtraLight -> UIFontWeightUltraLight
    FontWeight.Light -> UIFontWeightLight
    FontWeight.Normal -> UIFontWeightRegular
    FontWeight.Medium -> UIFontWeightMedium
    FontWeight.SemiBold -> UIFontWeightSemibold
    FontWeight.Bold -> UIFontWeightBold
    FontWeight.ExtraBold -> UIFontWeightHeavy
    FontWeight.Black -> UIFontWeightBlack
}

internal fun uiFont(style: TextStyle): UIFont {
    val size = if (style.fontSize.isSpecified) style.fontSize.value.toDouble() else 17.0
    val weight = (style.fontWeight ?: FontWeight.Normal).uiKitWeight()
    fun systemFont(): UIFont = UIFont.systemFontOfSize(size, weight)
    fun familyFont(family: FontFamily?): UIFont = when (family) {
        FontFamily.Serif -> {
            val descriptor = systemFont().fontDescriptor.fontDescriptorWithDesign(UIFontDescriptorSystemDesignSerif)
            if (descriptor != null) UIFont.fontWithDescriptor(descriptor, size)
            else UIFont.fontWithName("Georgia", size) ?: systemFont()
        }
        FontFamily.Monospace -> UIFont.monospacedSystemFontOfSize(size, weight)
        else -> systemFont()
    }

    return when (val source = style.fontSource) {
        null -> familyFont(style.fontFamily)
        is FontSource.System -> familyFont(source.family)
        is FontSource.Named -> UIFont.fontWithName(source.familyName, size) ?: systemFont()
        is FontSource.Bytes -> UiFontRegistry.fontForBytes(source.data, source.familyHint, size) ?: systemFont()
        is FontSource.FilePath -> UiFontRegistry.fontForFile(source.path, size) ?: systemFont()
        is FontSource.PlatformHandle -> uiFontForHandle(source.handle, size) ?: systemFont()
    }
}

private fun uiFontForHandle(handle: Any, size: Double): UIFont? = when (handle) {
    is UIFont -> handle.fontWithSize(size)
    is String -> UIFont.fontWithName(handle, size)
    else -> null
}

/**
 * `UIImage.imageNamed(name)` only searches the main bundle; resource-bundle
 * images (generated Apple packs) live in nested/framework bundles.
 */
internal fun imageNamedInLoadedBundles(name: String): UIImage? {
    val bundles = (NSBundle.allBundles + NSBundle.allFrameworks).filterIsInstance<NSBundle>()
    for (bundle in bundles) {
        UIImage.imageNamed(name, inBundle = bundle, compatibleWithTraitCollection = null)?.let { return it }
    }
    return null
}

/** Registers custom font files/data with CoreText once per distinct source. */
internal object UiFontRegistry {
    private val resolvedBytesNames = mutableMapOf<String, String?>()
    private val registeredFilePaths = mutableSetOf<String>()
    private val resolvedFileNames = mutableMapOf<String, String?>()

    fun fontForBytes(data: ByteArray, familyHint: String?, size: Double): UIFont? {
        val name = resolveBytesOnce(data, familyHint)
        return name?.let { UIFont.fontWithName(it, size) }
    }

    fun fontForFile(path: String, size: Double): UIFont? {
        val name = resolveFileOnce(path) { registerFontFile(path) }
        return name?.let { UIFont.fontWithName(it, size) }
    }

    private fun contentKey(data: ByteArray): String {
        var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325UL.toLong()
        for (b in data) {
            hash = hash xor (b.toLong() and 0xffL)
            hash *= 0x100000001b3L
        }
        return "${hash.toULong()}_${data.size}"
    }

    private fun resolveBytesOnce(data: ByteArray, familyHint: String?): String? {
        val key = contentKey(data)
        if (key !in resolvedBytesNames) {
            val discovered = registerFontFile(writeTempFont(data, key))
            val resolved = familyHint?.takeIf { UIFont.fontWithName(it, 17.0) != null } ?: discovered
            resolvedBytesNames[key] = resolved
        }
        return resolvedBytesNames[key]
    }

    private fun resolveFileOnce(path: String, register: () -> String?): String? {
        if (path !in resolvedFileNames) {
            if (registeredFilePaths.add(path)) {
                resolvedFileNames[path] = register()
            }
        }
        return resolvedFileNames[path]
    }

    private fun writeTempFont(data: ByteArray, key: String): String? {
        val fm = NSFileManager.defaultManager
        val targetPath = NSTemporaryDirectory() + "birch-font-$key.ttf"
        if (fm.fileExistsAtPath(targetPath)) return targetPath
        val tmpPath = "$targetPath.${NSUUID().UUIDString}.tmp"
        val written = nsDataFromBytes(data)?.writeToFile(tmpPath, true) == true
        if (!written) return null
        if (fm.moveItemAtPath(tmpPath, toPath = targetPath, error = null)) {
            return targetPath
        }
        fm.removeItemAtPath(tmpPath, error = null)
        return if (fm.fileExistsAtPath(targetPath)) targetPath else null
    }

    private fun registerFontFile(path: String?): String? {
        if (path.isNullOrEmpty()) return null
        val url = NSURL.fileURLWithPath(path)
        val bridgedUrl = CFBridgingRetain(url) ?: return null
        val fontUrl = bridgedUrl as CFURLRef
        try {
            val registered = memScoped {
                val errorVar = alloc<CFErrorRefVar>()
                val ok = CTFontManagerRegisterFontsForURL(fontUrl, kCTFontManagerScopeProcess, errorVar.ptr)
                val err = errorVar.value
                if (err != null) {
                    try {
                        val domain = CFErrorGetDomain(err)
                        val alreadyRegistered = domain != null &&
                            CFStringCompare(domain, kCTFontManagerErrorDomain, 0u) == kCFCompareEqualTo &&
                            CFErrorGetCode(err) == kCTFontManagerErrorAlreadyRegistered
                        ok || alreadyRegistered
                    } finally {
                        CFRelease(err)
                    }
                } else {
                    ok
                }
            }
            if (!registered) return null

            val descriptors = CTFontManagerCreateFontDescriptorsFromURL(fontUrl) ?: return null
            try {
                if (CFArrayGetCount(descriptors) <= 0L) return null
                val descriptor = CFArrayGetValueAtIndex(descriptors, 0) as? platform.CoreText.CTFontDescriptorRef ?: return null
                return copyDescriptorStringAttribute(descriptor, kCTFontNameAttribute)
                    ?: copyDescriptorStringAttribute(descriptor, kCTFontFamilyNameAttribute)
            } finally {
                CFRelease(descriptors)
            }
        } finally {
            CFRelease(bridgedUrl)
        }
    }

    private fun copyDescriptorStringAttribute(
        descriptor: platform.CoreText.CTFontDescriptorRef,
        attribute: CFStringRef?,
    ): String? {
        val value = CTFontDescriptorCopyAttribute(descriptor, attribute) ?: return null
        try {
            return cfStringToKString(value)
        } finally {
            CFRelease(value)
        }
    }

    private fun cfStringToKString(reference: CFTypeRef): String? {
        val cfString = reference as CFStringRef
        val length = CFStringGetLength(cfString)
        if (length < 0L) return null
        if (length == 0L) return ""
        return memScoped {
            val bufferSize = length * 4L + 1L
            val buffer = allocArray<ByteVar>(bufferSize)
            if (CFStringGetCString(cfString, buffer, bufferSize, kCFStringEncodingUTF8)) {
                buffer.toKString()
            } else {
                null
            }
        }
    }
}

internal fun TextAlign.uiKitAlignment(): UITextAlignment = when (this) {
    TextAlign.Start -> UITextAlignmentLeft
    TextAlign.Center -> UITextAlignmentCenter
    TextAlign.End -> UITextAlignmentRight
}

private fun Float.safeNonNegativeDouble(): Double =
    if (isFinite() && this > 0f) toDouble() else 0.0

private fun Float.safeOpacityDouble(): Double =
    if (isFinite()) coerceIn(0f, 1f).toDouble() else 1.0

/** Paints [view] from [spec]. Glass is a translucent scrim in v1 (UIGlassEffect in v2). */
internal fun applyStyle(view: UIView, spec: StyleSpec) {
    when (val paint = spec.background) {
        is Paint.Solid -> view.backgroundColor = paint.color.toUIColor()
        is Paint.Gradient -> view.backgroundColor = paint.fallbackColor()?.toUIColor() ?: UIColor.clearColor
        is Paint.Glass -> view.backgroundColor = Color.White.copy(alpha = 0.35f).toUIColor()
        null -> view.backgroundColor = UIColor.clearColor
    }
    val radiusPx = spec.cornerRadius?.value?.safeNonNegativeDouble() ?: 0.0
    if (radiusPx > 0.0) {
        view.layer.cornerRadius = radiusPx
        view.clipsToBounds = true
    } else {
        view.layer.cornerRadius = 0.0
        view.clipsToBounds = view is UIScrollView
    }
    view.alpha = (spec.opacity ?: 1f).safeOpacityDouble()
    val borderWidthPx = spec.borderWidth?.value?.safeNonNegativeDouble() ?: 0.0
    if (borderWidthPx > 0.0) {
        view.layer.borderWidth = borderWidthPx
        view.layer.borderColor = (spec.borderColor ?: Color.Transparent).toUIColor().CGColor
    } else {
        view.layer.borderWidth = 0.0
        view.layer.borderColor = null
    }
}

internal fun BirchNode.applySizeConstraints() {
    applySizeConstraintsTo((this as UIKitPeer).view)
}

internal fun BirchNode.applySizeConstraintsTo(targetView: UIView) {
    val resolved = resolvedModifier
    val targetW = if (resolved.hasExplicitWidth) resolved.width.value.safeNonNegativeDouble() else null
    val targetH = if (resolved.hasExplicitHeight) resolved.height.value.safeNonNegativeDouble() else null
    var existingW: NSLayoutConstraint? = null
    var existingH: NSLayoutConstraint? = null
    var toDeactivate: MutableList<NSLayoutConstraint>? = null
    for (raw in targetView.constraints) {
        val c = raw as? NSLayoutConstraint ?: continue
        if (c.firstItem == targetView && c.secondItem == null) {
            when (c.firstAttribute) {
                NSLayoutAttributeWidth -> {
                    if (existingW == null && targetW != null) {
                        existingW = c
                        if (c.constant != targetW) c.constant = targetW
                    } else {
                        (toDeactivate ?: mutableListOf<NSLayoutConstraint>().also { toDeactivate = it }).add(c)
                    }
                }
                NSLayoutAttributeHeight -> {
                    if (existingH == null && targetH != null) {
                        existingH = c
                        if (c.constant != targetH) c.constant = targetH
                    } else {
                        (toDeactivate ?: mutableListOf<NSLayoutConstraint>().also { toDeactivate = it }).add(c)
                    }
                }
            }
        }
    }
    toDeactivate?.let { NSLayoutConstraint.deactivateConstraints(it) }
    if (targetW == null && targetH == null) return
    targetView.translatesAutoresizingMaskIntoConstraints = false
    var toActivate: MutableList<NSLayoutConstraint>? = null
    if (targetW != null && existingW == null) {
        (toActivate ?: mutableListOf<NSLayoutConstraint>().also { toActivate = it })
            .add(targetView.widthAnchor.constraintEqualToConstant(targetW))
    }
    if (targetH != null && existingH == null) {
        (toActivate ?: mutableListOf<NSLayoutConstraint>().also { toActivate = it })
            .add(targetView.heightAnchor.constraintEqualToConstant(targetH))
    }
    toActivate?.let { NSLayoutConstraint.activateConstraints(it) }
}

private fun UIView.resolveIsRtl(): Boolean {
    var current: UIView? = this
    while (current != null) {
        when (current.semanticContentAttribute) {
            UISemanticContentAttributeForceRightToLeft -> return true
            UISemanticContentAttributeForceLeftToRight,
            UISemanticContentAttributePlayback,
            UISemanticContentAttributeSpatial -> return false
            else -> {
                if (current.effectiveUserInterfaceLayoutDirection == UIUserInterfaceLayoutDirectionRightToLeft) {
                    return true
                }
                current = current.superview
            }
        }
    }
    return false
}

/** Applies padding and selected safe-area insets to the view's margins. */
internal fun BirchNode.applyMarginsAndSafeArea(view: UIView) {
    val resolved = resolvedModifier
    val safe = resolved.safeArea
    if (!resolved.hasAbsolutePadding && !safe.isAny) {
        view.insetsLayoutMarginsFromSafeArea = false
        view.directionalLayoutMargins = NSDirectionalEdgeInsetsMake(
            top = resolved.padding.top.value.safeNonNegativeDouble(),
            leading = resolved.padding.start.value.safeNonNegativeDouble(),
            bottom = resolved.padding.bottom.value.safeNonNegativeDouble(),
            trailing = resolved.padding.end.value.safeNonNegativeDouble(),
        )
        return
    }

    val isRtl = view.resolveIsRtl()
    val padT = resolved.resolvedTop.safeNonNegativeDouble()
    val padL = resolved.resolvedLeft(isRtl).safeNonNegativeDouble()
    val padB = resolved.resolvedBottom.safeNonNegativeDouble()
    val padR = resolved.resolvedRight(isRtl).safeNonNegativeDouble()
    val safeLeft = if (isRtl) safe.end else safe.start
    val safeRight = if (isRtl) safe.start else safe.end
    view.insetsLayoutMarginsFromSafeArea = safe.isAny
    if (safe.isAny) {
        view.safeAreaInsets.useContents {
            view.layoutMargins = UIEdgeInsetsMake(
                top = padT + if (safe.top) top else 0.0,
                left = padL + if (safeLeft) left else 0.0,
                bottom = padB + if (safe.bottom) bottom else 0.0,
                right = padR + if (safeRight) right else 0.0,
            )
        }
    } else {
        view.layoutMargins = UIEdgeInsetsMake(top = padT, left = padL, bottom = padB, right = padR)
    }
}

internal fun applyScale(view: UIView, node: BirchNode) {
    val scale = node.resolvedModifier.scale
    val sx = scale?.scaleX?.toDouble() ?: 1.0
    val sy = scale?.scaleY?.toDouble() ?: 1.0
    // UIView.transform already pivots around layer.anchorPoint = (0.5, 0.5) (view center).
    view.transform = CGAffineTransformMakeScale(sx, sy)
}

// Peer nodes

internal class IosLifecycleState {
    var isDisposed: Boolean = false
        private set

    fun dispose(onDispose: (() -> Unit)? = null) {
        if (isDisposed) return
        isDisposed = true
        onDispose?.invoke()
    }
}

internal interface UIKitPeer {
    val view: UIView
    val marginView: UIView get() = view
    val isDisposed: Boolean
    fun disposePeer()
}

internal fun BirchNode.peerView(): UIView = (this as UIKitPeer).view

private fun syncStackChild(child: BirchNode) {
    if (child is UIKitOverlayNode) {
        val placeholder = child.peerView()
        placeholder.hidden = true
        placeholder.userInteractionEnabled = false
        return
    }
    val childView = child.peerView()
    // Grow = fill free space via low content hugging (v1 approximation); restore
    // default low hugging priority when grow is removed. Style, size constraints,
    // and scale are already applied by the child's own onInserted/onUpdated hooks.
    val priority = if (child.resolvedModifier.growWeight > 0f) 1f else UILayoutPriorityDefaultLow
    childView.setContentHuggingPriority(priority, forAxis = UILayoutConstraintAxisHorizontal)
    childView.setContentHuggingPriority(priority, forAxis = UILayoutConstraintAxisVertical)
}

// onInserted runs before native parenting. Refresh once the subtree inherits
// the host direction, either here for a live insertion or on root window entry.
private fun BirchNode.refreshSubtreeInsets(): Boolean {
    var refreshed = false
    if (this is BirchLazyListNode) {
        if (this is UIKitLazyListNode && resolvedModifier.hasAnyPadding) {
            refreshInsets()
            refreshed = true
        }
        for (slot in activeSlotsInOrder()) {
            if (slot.root.refreshSubtreeInsets()) refreshed = true
        }
    } else if (this is UIKitPeer && (resolvedModifier.safeArea.isAny || resolvedModifier.hasAbsolutePadding)) {
        applyMarginsAndSafeArea(marginView)
        refreshed = true
    }
    for (child in children) {
        if (child.refreshSubtreeInsets()) refreshed = true
    }
    return refreshed
}

private fun UIView.findRootObservingStack(): SafeAreaObservingStackView? {
    var current: UIView? = this
    while (current != null) {
        if (current is SafeAreaObservingStackView) return current
        current = current.superview
    }
    return null
}

private fun BirchNode.refreshInsetsAfterAttach(hostView: UIView) {
    if (hostView.window == null) return
    if (refreshSubtreeInsets()) {
        hostView.findRootObservingStack()?.let { rootStack ->
            rootStack.pendingInsetRefresh = true
            rootStack.setNeedsLayout()
        }
    }
}

private fun stackInsert(stack: UIStackView, child: BirchNode, index: Int) {
    syncStackChild(child)
    stack.insertArrangedSubview(child.peerView(), index.toULong())
    child.refreshInsetsAfterAttach(stack)
}

private fun stackRemove(stack: UIStackView, index: Int, count: Int) {
    val removed = stack.arrangedSubviews.drop(index).take(count).toList()
    for (v in removed) {
        stack.removeArrangedSubview(v as UIView)
        // removeArrangedSubview only detaches the view from stack management —
        // without removeFromSuperview it lingers as an unmanaged subview.
        v.removeFromSuperview()
    }
}

private fun stackMove(stack: UIStackView, from: Int, to: Int, count: Int) {
    val moved = stack.arrangedSubviews.drop(from).take(count).toList()
    for (v in moved) stack.removeArrangedSubview(v as UIView)
    moved.forEachIndexed { offset, v ->
        stack.insertArrangedSubview(v as UIView, (to + offset).toULong())
    }
}

/** Root node: a vertical stack exposed as the host view. */
private class SafeAreaObservingStackView(
    var onInsetsChanged: (() -> Unit)? = null,
) : UIStackView(frame = kotlinx.cinterop.cValue<CGRect> {}) {
    private var lastIsRtl: Boolean? = null
    var pendingInsetRefresh: Boolean = false

    override fun layoutSubviews() {
        super.layoutSubviews()
        val isRtl = resolveIsRtl()
        if (lastIsRtl != isRtl || pendingInsetRefresh) {
            lastIsRtl = isRtl
            pendingInsetRefresh = false
            onInsetsChanged?.invoke()
        }
    }

    override fun didMoveToWindow() {
        super.didMoveToWindow()
        onInsetsChanged?.invoke()
    }

    override fun safeAreaInsetsDidChange() {
        super.safeAreaInsetsDidChange()
        onInsetsChanged?.invoke()
    }
}

internal class UIKitRootNode : BirchRootNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val stackView = SafeAreaObservingStackView().apply {
        axis = UILayoutConstraintAxisVertical
        layoutMarginsRelativeArrangement = true
    }
    private val mountedOverlays = mutableListOf<UIKitOverlayNode>()
    private val pendingOverlays = mutableSetOf<UIKitOverlayNode>()
    override val view: UIStackView get() = stackView
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    init {
        val weakSelf = WeakReference(this)
        stackView.onInsetsChanged = {
            weakSelf.get()?.let {
                it.refreshSubtreeInsets()
                it.syncOverlayZOrder()
            }
        }
    }

    internal fun markOverlayPending(overlay: UIKitOverlayNode) {
        if (!lifecycle.isDisposed) pendingOverlays.add(overlay)
    }

    internal fun registerOverlay(overlay: UIKitOverlayNode) {
        if (lifecycle.isDisposed) return
        pendingOverlays.remove(overlay)
        if (overlay !in mountedOverlays) {
            mountedOverlays += overlay
        }
        syncOverlayZOrder()
    }

    internal fun unregisterOverlay(overlay: UIKitOverlayNode) {
        mountedOverlays.remove(overlay)
        pendingOverlays.remove(overlay)
    }

    internal fun syncOverlayZOrder() {
        if (lifecycle.isDisposed || mountedOverlays.isEmpty()) return
        for (overlay in mountedOverlays) {
            if (!overlay.isDisposed) {
                overlay.bringToFrontIn(stackView)
            }
        }
    }

    private fun syncSubtreeOverlays(node: BirchNode) {
        if (node is UIKitOverlayNode) {
            node.syncFromTree()
        }
        if (node is BirchLazyListNode) {
            for (slot in node.activeSlotsInOrder()) {
                syncSubtreeOverlays(slot.root)
            }
        }
        for (child in node.children) {
            syncSubtreeOverlays(child)
        }
    }

    override fun onChangesApplied() {
        if (lifecycle.isDisposed) return
        if (pendingOverlays.isNotEmpty()) {
            val batch = pendingOverlays.toList()
            pendingOverlays.clear()
            for (overlay in batch) {
                if (!overlay.isDisposed) overlay.ensureMountedIfAttached()
            }
        }
        if (mountedOverlays.isNotEmpty()) {
            syncOverlayZOrder()
        }
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        stackInsert(view, child, index)
        if (pendingOverlays.isNotEmpty() || child is UIKitOverlayNode) {
            syncSubtreeOverlays(child)
        }
        syncOverlayZOrder()
    }
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(view, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        stackMove(view, from, to, count)
        syncOverlayZOrder()
    }

    override fun disposePeer() = lifecycle.dispose {
        stackView.onInsetsChanged = null
        pendingOverlays.clear()
        for (overlay in mountedOverlays.toList()) {
            overlay.detachFromRoot()
        }
        mountedOverlays.clear()
    }

    override fun onRelease() {
        // Host-owned applier root: never dispose on Compose slot release; teardown uses onRemoved/disposePeer.
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/** Shared sync; every stack-backed container calls these from its Birch hooks. */
private fun BirchNode.stackSync(stack: UIStackView) {
    applyMarginsAndSafeArea(stack)
    applyArrangement(this, stack)
    applyStackAlignment(this, stack)
    applyStyle(stack, style)
    applySizeConstraints()
    applyScale(stack, this)
}

/**
 * Maps a Row/Column cross-axis alignment onto UIStackView.alignment.
 * Arrangement-level `SpacedBy.alignment` overrides the container's alignment.
 */
private fun applyStackAlignment(node: BirchNode, stack: UIStackView) {
    val stackNode = node as? BirchStackNode ?: return
    val vertical = node is BirchColumnNode || node is BirchScrollNode
    val alignment = stackNode.effectiveAlignment
    stack.alignment = if (vertical) {
        when (alignment) {
            Alignment.Fill -> UIStackViewAlignmentFill
            Alignment.Start -> UIStackViewAlignmentLeading
            Alignment.Center -> UIStackViewAlignmentCenter
            Alignment.End -> UIStackViewAlignmentTrailing
        }
    } else {
        when (alignment) {
            Alignment.Fill -> UIStackViewAlignmentFill
            Alignment.Start -> UIStackViewAlignmentTop
            Alignment.Center -> UIStackViewAlignmentCenter
            Alignment.End -> UIStackViewAlignmentBottom
        }
    }
}

/**
 * Maps a Row/Column arrangement onto UIStackView.
 *
 * Documented approximations (see ROADMAP B3): UIStackView has no SpaceAround or
 * SpaceEvenly distributions — they degrade to `.equalSpacing`; `Start`/`End`/
 * `Center` packing is a no-op on an unstretched stack (`.fill` + spacing 0).
 * `SpacedBy` maps 1:1 to `stack.spacing`.
 */
private fun applyArrangement(node: BirchNode, stack: UIStackView) {
    val stackNode = node as? BirchStackNode ?: return
    when (val arrangement = stackNode.arrangement) {
        is Arrangement.SpacedBy -> {
            stack.spacing = arrangement.space.value.safeNonNegativeDouble()
            stack.distribution = UIStackViewDistributionFill
        }
        is Arrangement.SpaceBetween, is Arrangement.SpaceAround, is Arrangement.SpaceEvenly -> {
            stack.spacing = 0.0
            stack.distribution = UIStackViewDistributionEqualSpacing
        }
        is Arrangement.Start, is Arrangement.End, is Arrangement.Center -> {
            stack.spacing = 0.0
            stack.distribution = UIStackViewDistributionFill
        }
    }
}

private fun stackOf(vertical: Boolean): UIStackView = UIStackView().apply {
    axis = if (vertical) UILayoutConstraintAxisVertical
    else UILayoutConstraintAxisHorizontal
    layoutMarginsRelativeArrangement = true
}

internal class UIKitColumnNode : BirchColumnNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val stack: UIStackView = stackOf(vertical = true)
    override val view: UIView get() = stack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
    override fun disposePeer() = lifecycle.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/**
 * Flow row. `UIStackView` cannot wrap, so this renders as a horizontal stack;
 * `crossAxisSpacing` is accepted for API parity and applies on wrapping renderers.
 */
internal class UIKitFlowRowNode : BirchFlowRowNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val stack: UIStackView = stackOf(vertical = false)
    override val view: UIView get() = stack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
    override fun disposePeer() = lifecycle.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/**
 * Flow column. `UIStackView` cannot wrap, so this renders as a vertical stack;
 * `crossAxisSpacing` is accepted for API parity and applies on wrapping renderers.
 */
internal class UIKitFlowColumnNode : BirchFlowColumnNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val stack: UIStackView = stackOf(vertical = true)
    override val view: UIView get() = stack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
    override fun disposePeer() = lifecycle.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/** Vertical scrolling container backed by a native `UIScrollView`. */
internal class UIKitScrollNode : BirchScrollNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val scrollView = UIScrollView(frame = kotlinx.cinterop.cValue<CGRect> {}).apply {
        clipsToBounds = true
        alwaysBounceVertical = true
    }
    private val stack: UIStackView = stackOf(vertical = true).apply {
        translatesAutoresizingMaskIntoConstraints = false
    }
    override val marginView: UIView get() = stack
    override val view: UIView get() = scrollView
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    init {
        scrollView.addSubview(stack)
        NSLayoutConstraint.activateConstraints(
            listOf(
                stack.leadingAnchor.constraintEqualToAnchor(scrollView.contentLayoutGuide.leadingAnchor),
                stack.trailingAnchor.constraintEqualToAnchor(scrollView.contentLayoutGuide.trailingAnchor),
                stack.topAnchor.constraintEqualToAnchor(scrollView.contentLayoutGuide.topAnchor),
                stack.bottomAnchor.constraintEqualToAnchor(scrollView.contentLayoutGuide.bottomAnchor),
                stack.widthAnchor.constraintEqualToAnchor(scrollView.frameLayoutGuide.widthAnchor),
            ),
        )
    }

    private fun sync() {
        applyStyle(scrollView, style)
        scrollView.clipsToBounds = true
        applySizeConstraints()
        applyScale(scrollView, this)
        applyMarginsAndSafeArea(stack)
        applyArrangement(this, stack)
        applyStackAlignment(this, stack)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
    override fun disposePeer() = lifecycle.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class UIKitLazySlotNode(
    private val onContentChanged: () -> Unit,
) : BirchLazySlotNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    internal val stack: UIStackView = stackOf(vertical = true).apply {
        layoutMarginsRelativeArrangement = false
        translatesAutoresizingMaskIntoConstraints = true
    }
    internal var needsMeasure: Boolean = true
    internal var lastMeasuredCross: Float = -1f
    internal var lastMeasuredVertical: Boolean? = null
    internal var lastFrameX: Double = Double.NaN
    internal var lastFrameY: Double = Double.NaN
    internal var lastFrameW: Double = Double.NaN
    internal var lastFrameH: Double = Double.NaN

    override val view: UIView get() = stack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    internal fun invalidateMeasurement() {
        needsMeasure = true
    }

    override fun onSlotContentChanged() {
        needsMeasure = true
        onContentChanged()
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        needsMeasure = true
        stackInsert(stack, child, index)
        super.onChildInserted(index, child)
    }

    override fun onChildUpdated(child: BirchNode) {
        needsMeasure = true
        syncStackChild(child)
        super.onChildUpdated(child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        needsMeasure = true
        stackRemove(stack, index, count)
        super.onChildrenRemoved(index, count)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        needsMeasure = true
        stackMove(stack, from, to, count)
        super.onChildrenMoved(from, to, count)
    }

    override fun onReuse() {
        needsMeasure = true
        lastFrameX = Double.NaN
        super.onReuse()
    }

    override fun disposePeer() = lifecycle.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

private class BirchLazyScrollView(
    var onLayout: (() -> Unit)? = null,
) : UIScrollView(frame = kotlinx.cinterop.cValue<CGRect> {}) {
    override fun layoutSubviews() {
        super.layoutSubviews()
        onLayout?.invoke()
    }
}

internal class UIKitLazyListNode : BirchLazyListNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val contentView = UIView()
    private val scrollView = BirchLazyScrollView()

    @Suppress("CONFLICTING_OVERLOADS")
    private inner class ScrollDelegate : NSObject(), UIScrollViewDelegateProtocol {
        override fun scrollViewDidScroll(scrollView: UIScrollView) {
            if (!disposed && !applyingProgrammaticScroll) {
                val raw = scrollView.contentOffset.useContents {
                    if (orientation == Orientation.Vertical) y.toFloat() else x.toFloat()
                }
                viewport.setScrollOffset(raw)
                bindAndLayout()
            }
        }
    }

    private var scrollDelegate = ScrollDelegate()
    internal val viewport = LazyViewportWindow()
    private var scrollDriver: LazyScrollDriver? = null
    private var attachedState: LazyListState? = null
    private var disposed = false
    private var applyingProgrammaticScroll = false
    private var isSyncingSlots = false
    private var needsRelayoutAfterSync = false
    private var lastViewportW = -1.0
    private var lastViewportH = -1.0
    private var lastContentW = -1.0
    private var lastContentH = -1.0
    private var lastIsRtl: Boolean? = null

    override val view: UIView get() = scrollView
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    init {
        val weakSelf = WeakReference(this)
        scrollView.onLayout = { weakSelf.get()?.onViewportLayoutChanged() }
        scrollView.addSubview(contentView)
        scrollView.delegate = scrollDelegate
    }

    override fun createSlotNode(): BirchLazySlotNode = UIKitLazySlotNode {
        if (!disposed) {
            bindAndLayout()
        }
    }

    override fun onSlotAttached(slot: LazyItemSlot) {
        val slotView = (slot.root as UIKitLazySlotNode).view
        if (slotView.superview != contentView) {
            contentView.addSubview(slotView)
            slot.root.refreshInsetsAfterAttach(contentView)
        }
    }

    override fun onSlotDetached(slot: LazyItemSlot) {
        (slot.root as UIKitLazySlotNode).view.removeFromSuperview()
    }

    override fun onSlotDisposed(slot: LazyItemSlot) {
        (slot.root as? UIKitLazySlotNode)?.disposePeer()
    }

    override fun onInserted() = syncContainer()
    override fun onUpdated() = syncContainer()

    override fun onCommitted() {
        if (disposed) return
        syncContainer()
        configureViewport()
        ensureDriverBound()
        bindAndLayout()
    }

    override fun onStateUnbound(previous: LazyListState) {
        if (attachedState === previous) {
            scrollDriver?.let { previous.detachDriver(it) }
            attachedState = null
            scrollDriver = null
        }
    }

    override fun disposePeer() = lifecycle.dispose {
        disposed = true
        scrollView.onLayout = null
        scrollView.delegate = null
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

    private fun onViewportLayoutChanged() {
        if (disposed) return
        val (w, h) = scrollView.bounds.useContents { size.width to size.height }
        val isRtl = scrollView.resolveIsRtl()
        val dirChanged = lastIsRtl != isRtl
        if (w != lastViewportW || h != lastViewportH || dirChanged) {
            lastViewportW = w
            lastViewportH = h
            lastIsRtl = isRtl
            if (dirChanged) syncInsets(isRtl)
            configureViewport()
            bindAndLayout()
        }
    }

    internal fun refreshInsets() {
        if (!disposed) syncInsets(scrollView.resolveIsRtl())
    }

    private fun syncContainer() {
        applyStyle(scrollView, style)
        applySizeConstraints()
        applyScale(scrollView, this)
        syncInsets(scrollView.resolveIsRtl())
        scrollView.alwaysBounceVertical = orientation == Orientation.Vertical
        scrollView.alwaysBounceHorizontal = orientation == Orientation.Horizontal
    }

    private fun syncInsets(isRtl: Boolean) {
        val resolved = resolvedModifier
        scrollView.contentInset = UIEdgeInsetsMake(
            top = resolved.resolvedTop.safeNonNegativeDouble(),
            left = resolved.resolvedLeft(isRtl).safeNonNegativeDouble(),
            bottom = resolved.resolvedBottom.safeNonNegativeDouble(),
            right = resolved.resolvedRight(isRtl).safeNonNegativeDouble(),
        )
    }

    private fun ensureDriverBound() {
        val targetState = state
        if (attachedState === targetState) return
        attachedState?.let { prev -> scrollDriver?.let { prev.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        if (targetState != null) {
            val driver = viewport.createScrollDriver { appliedOffset ->
                applyScrollViewOffset(appliedOffset)
                bindAndLayout()
            }
            scrollDriver = driver
            attachedState = targetState
            targetState.attachDriver(driver)
        }
    }

    private fun configureViewport() {
        val (vw, vh) = scrollView.bounds.useContents { size.width.toFloat() to size.height.toFloat() }
        val resolved = resolvedModifier
        val isRtl = scrollView.resolveIsRtl()
        val padMain = if (orientation == Orientation.Vertical) {
            resolved.resolvedTop + resolved.resolvedBottom
        } else {
            resolved.resolvedLeft(isRtl) + resolved.resolvedRight(isRtl)
        }
        val vpMain = ((if (orientation == Orientation.Vertical) vh else vw) - padMain).coerceAtLeast(0f)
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
            viewportSize = vpMain,
            provider = itemProvider,
        )
    }

    private fun bindAndLayout() {
        if (disposed) return
        if (isSyncingSlots) {
            needsRelayoutAfterSync = true
            return
        }
        isSyncingSlots = true
        try {
            do {
                needsRelayoutAfterSync = false
                performBindAndLayout()
            } while (needsRelayoutAfterSync && !disposed)
        } finally {
            isSyncingSlots = false
        }
    }

    private fun performBindAndLayout() {
        if (disposed) return
        val isVertical = orientation == Orientation.Vertical
        val (vw, vh) = scrollView.bounds.useContents { size.width.toFloat() to size.height.toFloat() }
        val resolved = resolvedModifier
        val isRtl = scrollView.resolveIsRtl()
        val padCross = if (isVertical) {
            resolved.resolvedLeft(isRtl) + resolved.resolvedRight(isRtl)
        } else {
            resolved.resolvedTop + resolved.resolvedBottom
        }
        val crossVp = ((if (isVertical) vw else vh) - padCross).coerceAtLeast(1f)
        val effAlign = arrangement.effectiveAlignment(alignment)

        val range1 = viewport.computeActiveRange()
        bindWindow(range1)

        var scrollDelta = 0f
        fun measureSlots() {
            for (slot in activeSlotsInOrder()) {
                val slotNode = slot.root as UIKitLazySlotNode
                if (!slotNode.needsMeasure &&
                    slotNode.lastMeasuredCross == crossVp &&
                    slotNode.lastMeasuredVertical == isVertical
                ) {
                    continue
                }
                slotNode.stack.axis = if (isVertical) {
                    UILayoutConstraintAxisVertical
                } else {
                    UILayoutConstraintAxisHorizontal
                }
                val target = if (isVertical) CGSizeMake(crossVp.toDouble(), 0.0) else CGSizeMake(0.0, crossVp.toDouble())
                val hPrio = if (isVertical) 1000f else 50f
                val vPrio = if (isVertical) 50f else 1000f
                val measured = slotNode.stack.systemLayoutSizeFittingSize(
                    targetSize = target,
                    withHorizontalFittingPriority = hPrio,
                    verticalFittingPriority = vPrio,
                ).useContents {
                    if (isVertical) height.toFloat() else width.toFloat()
                }
                slotNode.needsMeasure = false
                slotNode.lastMeasuredCross = crossVp
                slotNode.lastMeasuredVertical = isVertical
                if (measured > 0f) {
                    scrollDelta += viewport.recordMeasurementAndAnchor(slot.index, measured)
                }
            }
        }

        measureSlots()
        val range2 = viewport.computeActiveRange()
        if (range2 != range1) {
            bindWindow(range2)
            measureSlots()
        }

        if (kotlin.math.abs(scrollDelta) >= 0.5f) {
            applyScrollViewOffset(viewport.scrollOffset)
        }

        val active = activeSlotsInOrder()
        viewport.updateTrackedKeys(active)

        val totalMain = viewport.totalContentSize().toDouble()
        val contentW = if (isVertical) crossVp.toDouble() else totalMain
        val contentH = if (isVertical) totalMain else crossVp.toDouble()
        if (contentW != lastContentW || contentH != lastContentH) {
            lastContentW = contentW
            lastContentH = contentH
            contentView.setFrame(CGRectMake(0.0, 0.0, contentW, contentH))
            scrollView.setContentSize(CGSizeMake(contentW, contentH))
        }

        val targetStackAlign = when (effAlign) {
            Alignment.Fill -> UIStackViewAlignmentFill
            Alignment.Start -> if (isVertical) UIStackViewAlignmentLeading else UIStackViewAlignmentTop
            Alignment.Center -> UIStackViewAlignmentCenter
            Alignment.End -> if (isVertical) UIStackViewAlignmentTrailing else UIStackViewAlignmentBottom
        }
        for (slot in active) {
            val slotNode = slot.root as UIKitLazySlotNode
            val mainOffset = viewport.offsetOf(slot.index).toDouble()
            val mainSize = viewport.sizeOf(slot.index).toDouble()
            if (slotNode.stack.alignment != targetStackAlign) {
                slotNode.stack.alignment = targetStackAlign
            }
            val fx = if (isVertical) 0.0 else mainOffset
            val fy = if (isVertical) mainOffset else 0.0
            val fw = if (isVertical) crossVp.toDouble() else mainSize
            val fh = if (isVertical) mainSize else crossVp.toDouble()
            if (slotNode.lastFrameX != fx || slotNode.lastFrameY != fy ||
                slotNode.lastFrameW != fw || slotNode.lastFrameH != fh
            ) {
                slotNode.lastFrameX = fx
                slotNode.lastFrameY = fy
                slotNode.lastFrameW = fw
                slotNode.lastFrameH = fh
                slotNode.stack.setFrame(CGRectMake(fx, fy, fw, fh))
                slotNode.stack.layoutIfNeeded()
            }
        }

        val snapshot = viewport.computeLayoutInfo(itemProvider)
        state?.updateLayoutInfo(
            firstVisibleItemIndex = snapshot.firstVisibleIndex,
            firstVisibleItemScrollOffset = snapshot.firstVisibleScrollOffset,
            layoutInfo = snapshot.layoutInfo,
            canScrollBackward = snapshot.canScrollBackward,
            canScrollForward = snapshot.canScrollForward,
        )
    }

    private fun applyScrollViewOffset(offset: Float) {
        applyingProgrammaticScroll = true
        try {
            val point = if (orientation == Orientation.Vertical) {
                CGPointMake(0.0, offset.toDouble())
            } else {
                CGPointMake(offset.toDouble(), 0.0)
            }
            scrollView.setContentOffset(point, animated = false)
        } finally {
            applyingProgrammaticScroll = false
        }
    }
}

internal class UIKitRowNode : BirchRowNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val stack: UIStackView = stackOf(vertical = false)
    override val view: UIView get() = stack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
    override fun disposePeer() = lifecycle.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/**
 * Box is a real overlay container: children are anchored with autolayout
 * constraints per [BirchBoxNode.alignment]; a child with a positive
 * `Modifier.grow` fills both axes. Container padding and safe area inset `layoutMarginsGuide`.
 * Declaration order is the z-order (subview order).
 */
internal class UIKitBoxNode : BirchBoxNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    override val view: UIView = UIView()
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    /** Anchor constraints per child, replaced per child on update or container alignment change. */
    private val childConstraints = mutableMapOf<BirchNode, List<NSLayoutConstraint>>()
    private var lastAlignment: Alignment2D? = null

    private fun sync() {
        applyStyle(view, style)
        applySizeConstraints()
        applyScale(view, this)
        applyMarginsAndSafeArea(view)
        if (lastAlignment != alignment) {
            lastAlignment = alignment
            layoutChildren()
        }
    }

    private fun attachChildConstraints(child: BirchNode) {
        childConstraints.remove(child)?.let { NSLayoutConstraint.deactivateConstraints(it) }
        if (child is UIKitOverlayNode) return
        child.applySizeConstraints()
        val v = child.peerView()
        v.translatesAutoresizingMaskIntoConstraints = false
        val resolved = child.resolvedModifier
        val fills = resolved.growWeight > 0f
        // A child's AlignElement (BoxScope.align) overrides the Box's default anchor.
        val childAnchor = resolved.alignment ?: alignment
        val guide = view.layoutMarginsGuide
        val cons = mutableListOf<NSLayoutConstraint>()
        if (fills) {
            cons += v.leadingAnchor.constraintEqualToAnchor(guide.leadingAnchor)
            cons += v.trailingAnchor.constraintEqualToAnchor(guide.trailingAnchor)
            cons += v.topAnchor.constraintEqualToAnchor(guide.topAnchor)
            cons += v.bottomAnchor.constraintEqualToAnchor(guide.bottomAnchor)
        } else {
            when (childAnchor.horizontalRank) {
                0 -> cons += v.leadingAnchor.constraintEqualToAnchor(guide.leadingAnchor)
                1 -> cons += v.centerXAnchor.constraintEqualToAnchor(guide.centerXAnchor)
                else -> cons += v.trailingAnchor.constraintEqualToAnchor(guide.trailingAnchor)
            }
            when (childAnchor.verticalRank) {
                0 -> cons += v.topAnchor.constraintEqualToAnchor(guide.topAnchor)
                1 -> cons += v.centerYAnchor.constraintEqualToAnchor(guide.centerYAnchor)
                else -> cons += v.bottomAnchor.constraintEqualToAnchor(guide.bottomAnchor)
            }
        }
        childConstraints[child] = cons
        NSLayoutConstraint.activateConstraints(cons)
    }

    private fun layoutChildren() {
        for (child in children) {
            attachChildConstraints(child)
        }
        // Declaration order is the z-order.
        for (child in children) view.bringSubviewToFront(child.peerView())
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = attachChildConstraints(child)

    override fun onChildInserted(index: Int, child: BirchNode) {
        view.insertSubview(child.peerView(), atIndex = index.toLong())
        child.refreshInsetsAfterAttach(view)
        attachChildConstraints(child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        // Fires after the tree mutation: remove every subview that is no longer a
        // child and drop its constraints.
        val kept = children.map { it.peerView() }.toSet()
        for (sub in view.subviews.toList()) {
            if (sub !is UIView || sub in kept) continue
            childConstraints.entries.removeAll { (_, cons) ->
                if (cons.firstOrNull()?.firstItem == sub) {
                    cons.forEach { it.active = false }
                    true
                } else {
                    false
                }
            }
            sub.removeFromSuperview()
        }
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        // Only z-order changes; anchors are independent of sibling order.
        for (child in children) view.bringSubviewToFront(child.peerView())
    }

    override fun disposePeer() = lifecycle.dispose {
        for ((_, old) in childConstraints) old.forEach { it.active = false }
        childConstraints.clear()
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

internal class UIKitTextNode : BirchTextNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val container = UIView()
    internal val label = UILabel().apply {
        numberOfLines = 0
        translatesAutoresizingMaskIntoConstraints = false
    }

    override val view: UIView get() = container
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    init {
        container.addSubview(label)
        val guide = container.layoutMarginsGuide
        NSLayoutConstraint.activateConstraints(
            listOf(
                label.leadingAnchor.constraintEqualToAnchor(guide.leadingAnchor),
                label.trailingAnchor.constraintEqualToAnchor(guide.trailingAnchor),
                label.topAnchor.constraintEqualToAnchor(guide.topAnchor),
                label.bottomAnchor.constraintEqualToAnchor(guide.bottomAnchor),
            ),
        )
    }

    private fun sync() {
        val mergedTextStyle = style.textStyle?.merge(textStyle) ?: textStyle
        applyStyle(container, style)
        applySizeConstraints()
        label.text = text
        label.textColor = resolveTextColor(textStyle, style)?.toUIColor() ?: UIColor.labelColor
        label.font = uiFont(mergedTextStyle)
        label.textAlignment = (mergedTextStyle.textAlign ?: TextAlign.Start).uiKitAlignment()
        applyScale(container, this)
        applyMarginsAndSafeArea(container)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun disposePeer() = lifecycle.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/** Native `UIButton` with arbitrary Birch content in a non-interactive stack. */
internal class UIKitButtonNode : BirchButtonNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    internal val button: UIButton = UIButton.buttonWithType(UIButtonTypeSystem)
    private val contentStack = UIStackView().apply {
        axis = UILayoutConstraintAxisHorizontal
        distribution = UIStackViewDistributionFill
        alignment = UIStackViewAlignmentFill
        layoutMarginsRelativeArrangement = true
        userInteractionEnabled = false
        translatesAutoresizingMaskIntoConstraints = false
    }
    internal val tapSink = TapSink()

    inner class TapSink : NSObject() {
        @ObjCAction
        fun tap() {
            if (!lifecycle.isDisposed && enabled) onClick()
        }
    }

    init {
        button.addSubview(contentStack)
        val guide = button.layoutMarginsGuide
        NSLayoutConstraint.activateConstraints(
            listOf(
                contentStack.leadingAnchor.constraintEqualToAnchor(guide.leadingAnchor),
                contentStack.trailingAnchor.constraintEqualToAnchor(guide.trailingAnchor),
                contentStack.topAnchor.constraintEqualToAnchor(guide.topAnchor),
                contentStack.bottomAnchor.constraintEqualToAnchor(guide.bottomAnchor),
            ),
        )
        button.addTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
    }

    override val view: UIView get() = button
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        button.setTitle("", forState = UIControlStateNormal)
        button.setTitleColor(
            style.foreground?.toUIColor() ?: button.tintColor ?: UIColor.systemBlueColor,
            forState = UIControlStateNormal,
        )
        applyStyle(button, style)
        applySizeConstraints()
        button.setEnabled(enabled)
        applyScale(button, this)
        applyMarginsAndSafeArea(button)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(contentStack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(contentStack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(contentStack, from, to, count)

    override fun disposePeer() = lifecycle.dispose {
        button.removeTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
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


/** Native `UIImageView`. */
internal class UIKitImageNode : dev.babananick.birch.core.image.BirchImageNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val imageView = UIImageView()

    override val view: UIView get() = imageView
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var generation = 0
    private var deactivated = false
    private var lastAppliedSource: ImageSource? = null
    private var lastAppliedEngine: ImageNetworkEngine? = null
    private var sourceLoaded = false
    private var pendingReloadOnReuse = false

    private fun sync() {
        if (lifecycle.isDisposed || deactivated) return
        applyStyle(imageView, style)
        imageView.clipsToBounds = (contentScale == ContentScale.Crop) || ((style.cornerRadius?.value ?: 0f) > 0f)
        applySizeConstraints()
        imageView.contentMode = contentMode(contentScale)
        // Accessibility
        imageView.isAccessibilityElement = !contentDescription.isNullOrEmpty()
        imageView.accessibilityLabel = contentDescription
        applyScale(imageView, this)
        applyMarginsAndSafeArea(imageView)
        applySource(force = false)
    }

    private fun contentMode(scale: ContentScale): UIViewContentMode = when (scale) {
        ContentScale.Fit -> UIViewContentMode.UIViewContentModeScaleAspectFit
        ContentScale.Crop -> UIViewContentMode.UIViewContentModeScaleAspectFill
        ContentScale.FillBounds -> UIViewContentMode.UIViewContentModeScaleToFill
        ContentScale.Inside -> UIViewContentMode.UIViewContentModeScaleAspectFit
        ContentScale.None -> UIViewContentMode.UIViewContentModeCenter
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
        when (src) {
            is ImageSource.LocalFile -> {
                imageView.image = UIImage.imageWithContentsOfFile(src.path)
                sourceLoaded = true
            }
            is ImageSource.Bytes -> {
                imageView.image = nsDataFromBytes(src.bytes)?.let { UIImage.imageWithData(it) }
                sourceLoaded = true
            }
            is ImageSource.Remote -> {
                scope.launch {
                    try {
                        val decoded = withContext(Dispatchers.Default) {
                            val bytes = fetchRemoteImageBytes(src, engine)
                            nsDataFromBytes(bytes)?.let { UIImage.imageWithData(it) }
                        }
                        if (lifecycle.isDisposed || deactivated || myGen != generation) return@launch
                        imageView.image = decoded
                        sourceLoaded = true
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        if (!lifecycle.isDisposed && !deactivated && myGen == generation) imageView.image = null
                    }
                }
            }
            is ImageSource.PlatformHandle -> {
                imageView.image = when (val handle = src.handle) {
                    is UIImage -> handle
                    is String -> UIImage.imageNamed(handle)
                        ?: imageNamedInLoadedBundles(handle)
                        ?: UIImage.imageWithContentsOfFile(handle)
                    else -> null
                }
                sourceLoaded = imageView.image != null
            }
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
        if (!lifecycle.isDisposed) {
            sync()
            if (pendingReloadOnReuse) {
                applySource(force = true)
            }
        }
        super.onReuse()
    }

    override fun disposePeer() = lifecycle.dispose {
        generation++
        scope.cancel()
        imageView.image = null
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

internal class UIKitSpacerNode : BirchSpacerNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    override val view: UIView = UIView()
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        applyStyle(view, style)
        applySizeConstraints()
        applyScale(view, this)
        applyMarginsAndSafeArea(view)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun disposePeer() = lifecycle.dispose()
    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class UIKitSwitchNode : BirchSwitchNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val uiSwitch = UISwitch()
    private val changeSink = ChangeSink()
    private var syncing = false
    private var hasSynced = false

    inner class ChangeSink : NSObject() {
        @ObjCAction
        fun valueChanged() {
            if (lifecycle.isDisposed || syncing) return
            val next = uiSwitch.isOn()
            syncing = true
            try {
                uiSwitch.setOn(checked, animated = false)
            } finally {
                syncing = false
            }
            if (enabled) {
                onCheckedChange?.invoke(next)
            }
        }
    }

    init {
        uiSwitch.addTarget(
            target = changeSink,
            action = sel_registerName("valueChanged"),
            forControlEvents = UIControlEventValueChanged,
        )
    }

    override val view: UIView get() = uiSwitch
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        if (lifecycle.isDisposed) return
        applyStyle(uiSwitch, style)
        uiSwitch.onTintColor = style.foreground?.toUIColor()
        applySizeConstraints()
        uiSwitch.setEnabled(enabled)
        if (!hasSynced || uiSwitch.isOn() != checked) {
            syncing = true
            try {
                uiSwitch.setOn(checked, animated = hasSynced)
            } finally {
                syncing = false
            }
        }
        hasSynced = true
        applyScale(uiSwitch, this)
        applyMarginsAndSafeArea(uiSwitch)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun disposePeer() = lifecycle.dispose {
        uiSwitch.removeTarget(
            target = changeSink,
            action = sel_registerName("valueChanged"),
            forControlEvents = UIControlEventValueChanged,
        )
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

private val symbolConfig: UIImageSymbolConfiguration by lazy {
    UIImageSymbolConfiguration.configurationWithPointSize(22.0)
}

internal class UIKitCheckboxNode : BirchCheckboxNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val button = UIButton.buttonWithType(UIButtonTypeSystem)
    private val tapSink = TapSink()

    inner class TapSink : NSObject() {
        @ObjCAction
        fun tap() {
            if (!lifecycle.isDisposed && enabled) onCheckedChange?.invoke(!checked)
        }
    }

    init {
        button.addTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
    }

    override val view: UIView get() = button
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        if (lifecycle.isDisposed) return
        val symbol = if (checked) "checkmark.square.fill" else "square"
        button.setImage(UIImage.systemImageNamed(symbol, withConfiguration = symbolConfig), forState = UIControlStateNormal)
        button.tintColor = if (checked) {
            style.foreground?.toUIColor() ?: UIColor.systemBlueColor
        } else {
            UIColor.secondaryLabelColor
        }
        applyStyle(button, style)
        applySizeConstraints()
        button.setSelected(checked)
        button.setEnabled(enabled)
        applyScale(button, this)
        applyMarginsAndSafeArea(button)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun disposePeer() = lifecycle.dispose {
        button.removeTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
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

internal class UIKitRadioButtonNode : BirchRadioButtonNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val button = UIButton.buttonWithType(UIButtonTypeSystem)
    private val tapSink = TapSink()

    inner class TapSink : NSObject() {
        @ObjCAction
        fun tap() {
            if (!lifecycle.isDisposed && enabled) onClick?.invoke()
        }
    }

    init {
        button.addTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
    }

    override val view: UIView get() = button
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        if (lifecycle.isDisposed) return
        val symbol = if (selected) "largecircle.fill.circle" else "circle"
        button.setImage(UIImage.systemImageNamed(symbol, withConfiguration = symbolConfig), forState = UIControlStateNormal)
        button.tintColor = if (selected) {
            style.foreground?.toUIColor() ?: UIColor.systemBlueColor
        } else {
            UIColor.secondaryLabelColor
        }
        applyStyle(button, style)
        applySizeConstraints()
        button.setSelected(selected)
        button.setEnabled(enabled)
        applyScale(button, this)
        applyMarginsAndSafeArea(button)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun disposePeer() = lifecycle.dispose {
        button.removeTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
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

internal interface UIKitOverlayNode : UIKitPeer {
    fun syncFromTree()
    fun ensureMountedIfAttached()
    fun bringToFrontIn(rootView: UIView)
    fun detachFromRoot()
}

internal class UIKitOverlaySupport(
    private val node: BirchOverlayNode,
    private val lifecycle: IosLifecycleState,
    private val rootHint: WeakReference<UIKitRootNode>? = null,
) {
    val placeholderView: UIView = UIView(frame = kotlinx.cinterop.cValue<CGRect> {}).apply {
        hidden = true
        userInteractionEnabled = false
    }
    val scrimView: UIView = UIView(frame = kotlinx.cinterop.cValue<CGRect> {}).apply {
        translatesAutoresizingMaskIntoConstraints = false
    }
    val surfaceStack: UIStackView = stackOf(vertical = true).apply {
        translatesAutoresizingMaskIntoConstraints = false
    }
    val tapSink = TapSink()
    private val tapGesture = UITapGestureRecognizer().apply {
        addTarget(target = tapSink, action = sel_registerName("onScrimTap"))
    }
    private val attachedConstraints = mutableListOf<NSLayoutConstraint>()
    private var mountedRoot: UIKitRootNode? = null
    private var deactivated: Boolean = false
    private var lastConstraintRoot: UIView? = null
    private var lastAlignmentOrdinal: Int = -1
    private var lastDetentOrdinal: Int = -1
    private var lastOffsetX: Double = Double.NaN
    private var lastOffsetY: Double = Double.NaN

    inner class TapSink : NSObject() {
        @ObjCAction
        fun onScrimTap() {
            if (!lifecycle.isDisposed && !deactivated && node.dismissOnOutsideClick) {
                node.onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
            }
        }
    }

    init {
        scrimView.addGestureRecognizer(tapGesture)
    }

    private fun isModal(): Boolean = when (node) {
        is BirchDialogNode -> node.modal
        is BirchBottomSheetNode -> true
        is BirchPopupNode -> node.focusable
        else -> true
    }

    private fun findAncestorRoot(): UIKitRootNode? {
        var p = node.parent
        while (p != null && p !is UIKitRootNode) {
            p = p.parent
        }
        return p as? UIKitRootNode
    }

    fun detachFromRoot() {
        if (attachedConstraints.isNotEmpty()) {
            NSLayoutConstraint.deactivateConstraints(attachedConstraints)
            attachedConstraints.clear()
        }
        lastConstraintRoot = null
        surfaceStack.removeFromSuperview()
        scrimView.removeFromSuperview()
        mountedRoot = null
    }

    fun bringToFrontIn(rootView: UIView) {
        if (scrimView.superview == rootView) {
            rootView.bringSubviewToFront(scrimView)
        }
        if (surfaceStack.superview == rootView) {
            rootView.bringSubviewToFront(surfaceStack)
        }
    }

    private fun ensureMounted(owner: UIKitOverlayNode, root: UIKitRootNode) {
        val rootView = root.view
        val newlyMounted = mountedRoot !== root || scrimView.superview != rootView || surfaceStack.superview != rootView
        if (newlyMounted) {
            mountedRoot?.unregisterOverlay(owner)
            detachFromRoot()
            mountedRoot = root
            rootView.addSubview(scrimView)
            rootView.addSubview(surfaceStack)
            node.refreshInsetsAfterAttach(rootView)
            root.registerOverlay(owner)
        }
        val alignOrd = when (node) {
            is BirchPopupNode -> node.alignment.ordinal
            is BirchDialogNode -> node.alignment.ordinal
            else -> -1
        }
        val detentOrd = if (node is BirchBottomSheetNode) node.detent.ordinal else -1
        val ox = if (node is BirchPopupNode && node.offsetX.isSpecified && node.offsetX.value.isFinite()) {
            node.offsetX.value.toDouble()
        } else {
            0.0
        }
        val oy = if (node is BirchPopupNode && node.offsetY.isSpecified && node.offsetY.value.isFinite()) {
            node.offsetY.value.toDouble()
        } else {
            0.0
        }
        if (newlyMounted ||
            lastConstraintRoot !== rootView ||
            lastAlignmentOrdinal != alignOrd ||
            lastDetentOrdinal != detentOrd ||
            lastOffsetX != ox ||
            lastOffsetY != oy
        ) {
            lastConstraintRoot = rootView
            lastAlignmentOrdinal = alignOrd
            lastDetentOrdinal = detentOrd
            lastOffsetX = ox
            lastOffsetY = oy
            rebuildPlacementConstraints(rootView, ox, oy)
        }
        if (newlyMounted) bringToFrontIn(rootView)
    }

    private fun rebuildPlacementConstraints(rootView: UIView, ox: Double, oy: Double) {
        if (attachedConstraints.isNotEmpty()) {
            NSLayoutConstraint.deactivateConstraints(attachedConstraints)
            attachedConstraints.clear()
        }
        val cons = mutableListOf<NSLayoutConstraint>()
        cons += scrimView.leadingAnchor.constraintEqualToAnchor(rootView.leadingAnchor)
        cons += scrimView.trailingAnchor.constraintEqualToAnchor(rootView.trailingAnchor)
        cons += scrimView.topAnchor.constraintEqualToAnchor(rootView.topAnchor)
        cons += scrimView.bottomAnchor.constraintEqualToAnchor(rootView.bottomAnchor)

        when (node) {
            is BirchBottomSheetNode -> {
                cons += surfaceStack.leadingAnchor.constraintEqualToAnchor(rootView.leadingAnchor)
                cons += surfaceStack.trailingAnchor.constraintEqualToAnchor(rootView.trailingAnchor)
                cons += surfaceStack.bottomAnchor.constraintEqualToAnchor(rootView.bottomAnchor)
                when (node.detent) {
                    BottomSheetDetent.Expanded ->
                        cons += surfaceStack.heightAnchor.constraintEqualToAnchor(rootView.heightAnchor, multiplier = 0.9)
                    BottomSheetDetent.Half ->
                        cons += surfaceStack.heightAnchor.constraintEqualToAnchor(rootView.heightAnchor, multiplier = 0.5)
                    BottomSheetDetent.FitContent ->
                        cons += surfaceStack.heightAnchor.constraintLessThanOrEqualToAnchor(rootView.heightAnchor, multiplier = 0.95)
                }
            }
            is BirchPopupNode -> {
                cons += surfaceStack.widthAnchor.constraintLessThanOrEqualToAnchor(rootView.widthAnchor)
                cons += surfaceStack.heightAnchor.constraintLessThanOrEqualToAnchor(rootView.heightAnchor)
                when (node.alignment.horizontalRank) {
                    0 -> cons += surfaceStack.leadingAnchor.constraintEqualToAnchor(rootView.leadingAnchor, constant = ox)
                    1 -> cons += surfaceStack.centerXAnchor.constraintEqualToAnchor(rootView.centerXAnchor, constant = ox)
                    else -> cons += surfaceStack.trailingAnchor.constraintEqualToAnchor(rootView.trailingAnchor, constant = ox)
                }
                when (node.alignment.verticalRank) {
                    0 -> cons += surfaceStack.topAnchor.constraintEqualToAnchor(rootView.topAnchor, constant = oy)
                    1 -> cons += surfaceStack.centerYAnchor.constraintEqualToAnchor(rootView.centerYAnchor, constant = oy)
                    else -> cons += surfaceStack.bottomAnchor.constraintEqualToAnchor(rootView.bottomAnchor, constant = oy)
                }
            }
            is BirchDialogNode -> {
                cons += surfaceStack.widthAnchor.constraintLessThanOrEqualToAnchor(rootView.widthAnchor, multiplier = 0.9)
                cons += surfaceStack.heightAnchor.constraintLessThanOrEqualToAnchor(rootView.heightAnchor, multiplier = 0.9)
                val guide = rootView.layoutMarginsGuide
                when (node.alignment.horizontalRank) {
                    0 -> cons += surfaceStack.leadingAnchor.constraintEqualToAnchor(guide.leadingAnchor)
                    1 -> cons += surfaceStack.centerXAnchor.constraintEqualToAnchor(rootView.centerXAnchor)
                    else -> cons += surfaceStack.trailingAnchor.constraintEqualToAnchor(guide.trailingAnchor)
                }
                when (node.alignment.verticalRank) {
                    0 -> cons += surfaceStack.topAnchor.constraintEqualToAnchor(guide.topAnchor)
                    1 -> cons += surfaceStack.centerYAnchor.constraintEqualToAnchor(rootView.centerYAnchor)
                    else -> cons += surfaceStack.bottomAnchor.constraintEqualToAnchor(guide.bottomAnchor)
                }
            }
        }
        attachedConstraints.addAll(cons)
        NSLayoutConstraint.activateConstraints(cons)
    }

    fun sync(owner: UIKitOverlayNode) {
        if (lifecycle.isDisposed || deactivated) return
        val active = node.presented || node.animationProgress > 0f
        if (!active) {
            mountedRoot?.unregisterOverlay(owner)
            rootHint?.get()?.unregisterOverlay(owner)
            detachFromRoot()
            return
        }
        val root = mountedRoot ?: findAncestorRoot()
        if (root == null) {
            rootHint?.get()?.markOverlayPending(owner)
            return
        }
        ensureMounted(owner, root)

        val visual = node.animation.resolveVisualTransform(
            progress = node.animationProgress,
            defaultSlideYFraction = if (node is BirchBottomSheetNode) 1f else 0f,
            defaultInitialScale = if (node is BirchDialogNode) 0.92f else 1f,
        )
        val modal = isModal()
        val theme = if (root.view.traitCollection.userInterfaceStyle == UIUserInterfaceStyle.UIUserInterfaceStyleDark) {
            DeviceTheme.Dark
        } else {
            DeviceTheme.Light
        }
        val explicitScrim = node.scrimColor
        val scrimBase = explicitScrim ?: if (modal) OverlayDefaults.scrimColor(theme) else Color.Transparent
        val scrimAlpha = if (modal || explicitScrim != null) {
            (scrimBase.alpha * visual.alpha).safeOpacityDouble()
        } else {
            0.0
        }
        scrimView.backgroundColor = scrimBase.copy(alpha = 1f).toUIColor()
        scrimView.alpha = scrimAlpha
        scrimView.userInteractionEnabled = modal || node.dismissOnOutsideClick

        applyStyle(surfaceStack, node.style)
        node.applySizeConstraintsTo(surfaceStack)
        node.applyMarginsAndSafeArea(surfaceStack)
        val styleAlpha = (node.style.opacity ?: 1f).safeOpacityDouble()
        surfaceStack.alpha = (visual.alpha.toDouble() * styleAlpha).coerceIn(0.0, 1.0)
        val sx = visual.scale.toDouble().let { if (it.isFinite() && it > 0.0) it else 1.0 }
        val estH = surfaceStack.bounds.useContents { size.height }.let { h ->
            if (h > 0.0) h else root.view.bounds.useContents { size.height } * 0.5
        }
        val ty = (visual.slideYFraction.toDouble() * estH).let { if (it.isFinite()) it else 0.0 }
        surfaceStack.transform = if (ty != 0.0) {
            CGAffineTransformConcat(
                CGAffineTransformMakeScale(sx, sx),
                CGAffineTransformMakeTranslation(0.0, ty),
            )
        } else {
            CGAffineTransformMakeScale(sx, sx)
        }
    }

    fun ensureMountedIfAttached(owner: UIKitOverlayNode) {
        if (mountedRoot == null &&
            !lifecycle.isDisposed &&
            !deactivated &&
            (node.presented || node.animationProgress > 0f)
        ) {
            sync(owner)
        }
    }

    fun onDeactivate(owner: UIKitOverlayNode) {
        deactivated = true
        mountedRoot?.unregisterOverlay(owner)
        rootHint?.get()?.unregisterOverlay(owner)
        detachFromRoot()
    }

    fun onReuse(owner: UIKitOverlayNode) {
        deactivated = false
        sync(owner)
    }

    fun disposePeer(owner: UIKitOverlayNode) {
        if (lifecycle.isDisposed) return
        mountedRoot?.unregisterOverlay(owner)
        rootHint?.get()?.unregisterOverlay(owner)
        detachFromRoot()
        scrimView.removeGestureRecognizer(tapGesture)
        tapGesture.removeTarget(target = tapSink, action = sel_registerName("onScrimTap"))
        lifecycle.dispose {
            node.onDismissRequest = null
        }
    }
}

internal class UIKitDialogNode(
    rootHint: WeakReference<UIKitRootNode>? = null,
) : BirchDialogNode(), UIKitOverlayNode {
    private val lifecycle = IosLifecycleState()
    internal val support = UIKitOverlaySupport(this, lifecycle, rootHint)
    override val view: UIView get() = support.placeholderView
    override val marginView: UIView get() = support.surfaceStack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun syncFromTree() = support.sync(this)
    override fun ensureMountedIfAttached() = support.ensureMountedIfAttached(this)
    override fun bringToFrontIn(rootView: UIView) = support.bringToFrontIn(rootView)
    override fun detachFromRoot() = support.detachFromRoot()
    override fun onInserted() = support.sync(this)
    override fun onUpdated() = support.sync(this)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(support.surfaceStack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(support.surfaceStack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(support.surfaceStack, from, to, count)
    override fun onDeactivate() { support.onDeactivate(this); super.onDeactivate() }
    override fun onReuse() { support.onReuse(this); super.onReuse() }
    override fun disposePeer() = support.disposePeer(this)
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

internal class UIKitBottomSheetNode(
    rootHint: WeakReference<UIKitRootNode>? = null,
) : BirchBottomSheetNode(), UIKitOverlayNode {
    private val lifecycle = IosLifecycleState()
    internal val support = UIKitOverlaySupport(this, lifecycle, rootHint)
    override val view: UIView get() = support.placeholderView
    override val marginView: UIView get() = support.surfaceStack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun syncFromTree() = support.sync(this)
    override fun ensureMountedIfAttached() = support.ensureMountedIfAttached(this)
    override fun bringToFrontIn(rootView: UIView) = support.bringToFrontIn(rootView)
    override fun detachFromRoot() = support.detachFromRoot()
    override fun onInserted() = support.sync(this)
    override fun onUpdated() = support.sync(this)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(support.surfaceStack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(support.surfaceStack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(support.surfaceStack, from, to, count)
    override fun onDeactivate() { support.onDeactivate(this); super.onDeactivate() }
    override fun onReuse() { support.onReuse(this); super.onReuse() }
    override fun disposePeer() = support.disposePeer(this)
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

internal class UIKitPopupNode(
    rootHint: WeakReference<UIKitRootNode>? = null,
) : BirchPopupNode(), UIKitOverlayNode {
    private val lifecycle = IosLifecycleState()
    internal val support = UIKitOverlaySupport(this, lifecycle, rootHint)
    override val view: UIView get() = support.placeholderView
    override val marginView: UIView get() = support.surfaceStack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun syncFromTree() = support.sync(this)
    override fun ensureMountedIfAttached() = support.ensureMountedIfAttached(this)
    override fun bringToFrontIn(rootView: UIView) = support.bringToFrontIn(rootView)
    override fun detachFromRoot() = support.detachFromRoot()
    override fun onInserted() = support.sync(this)
    override fun onUpdated() = support.sync(this)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(support.surfaceStack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(support.surfaceStack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(support.surfaceStack, from, to, count)
    override fun onDeactivate() { support.onDeactivate(this); super.onDeactivate() }
    override fun onReuse() { support.onReuse(this); super.onReuse() }
    override fun disposePeer() = support.disposePeer(this)
    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

internal class UIKitWidgetFactory(
    internal val slotRegistry: UIKitSlotRegistry = UIKitSlotRegistry(),
) : WidgetFactory {
    internal val rootNode = UIKitRootNode()
    private val weakRoot = WeakReference(rootNode)

    override fun root(): BirchRootNode = rootNode
    override fun box(): BirchBoxNode = UIKitBoxNode()
    override fun column(): BirchColumnNode = UIKitColumnNode()
    override fun row(): BirchRowNode = UIKitRowNode()
    override fun scrollColumn(): BirchScrollNode = UIKitScrollNode()
    override fun flowRow(): BirchFlowRowNode = UIKitFlowRowNode()
    override fun flowColumn(): BirchFlowColumnNode = UIKitFlowColumnNode()
    override fun lazyList(): BirchLazyListNode = UIKitLazyListNode()
    override fun text(): BirchTextNode = UIKitTextNode()
    override fun image(): dev.babananick.birch.core.image.BirchImageNode = UIKitImageNode()
    override fun button(): BirchButtonNode = UIKitButtonNode()
    override fun switch(): BirchSwitchNode = UIKitSwitchNode()
    override fun checkbox(): BirchCheckboxNode = UIKitCheckboxNode()
    override fun radioButton(): BirchRadioButtonNode = UIKitRadioButtonNode()
    override fun spacer(): BirchSpacerNode = UIKitSpacerNode()
    override fun host(): BirchHostNode = UIKitHostNode(slotRegistry)
    override fun dialog(): BirchDialogNode = UIKitDialogNode(weakRoot)
    override fun bottomSheet(): BirchBottomSheetNode = UIKitBottomSheetNode(weakRoot)
    override fun popup(): BirchPopupNode = UIKitPopupNode(weakRoot)
}

/**
 * Embedded UIKit root pair returned by [createUIKitEmbeddedRoot] so external
 * integrations (`:birch-compose` `UIKitView`) can drive a [LinkedBirchComposition].
 */
public class UIKitEmbeddedRoot internal constructor(
    public val factory: WidgetFactory,
    public val view: UIView,
    private val slotRegistry: UIKitSlotRegistry,
) {
    public constructor(factory: WidgetFactory, view: UIView) : this(factory, view, UIKitSlotRegistry())

    public fun setSlotView(name: String, view: UIView?) {
        slotRegistry.setSlotView(name, view)
    }
}

/** Creates a fresh [UIKitWidgetFactory] and exposes its root [UIView] for embedding. */
public fun createUIKitEmbeddedRoot(): UIKitEmbeddedRoot {
    val factory = UIKitWidgetFactory()
    return UIKitEmbeddedRoot(factory, factory.rootNode.view, factory.slotRegistry)
}

internal fun nsDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(
            bytes = pinned.addressOf(0),
            length = bytes.size.toULong(),
        )
    }
}
