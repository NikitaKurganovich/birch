@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
)

package dev.babananick.birch.ios

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchPeer
import dev.babananick.birch.core.BirchPropFlags
import dev.babananick.birch.core.BirchRootNode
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
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.OverlayDefaults
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.resolveVisualTransform
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cValue
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.useContents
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
import platform.CoreFoundation.CFArrayGetCount
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFErrorGetCode
import platform.CoreFoundation.CFErrorGetDomain
import platform.CoreFoundation.CFErrorRefVar
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCompare
import platform.CoreFoundation.CFStringGetCString
import platform.CoreFoundation.CFStringGetLength
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFURLRef
import platform.CoreFoundation.kCFCompareEqualTo
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreGraphics.CGAffineTransformConcat
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreGraphics.CGAffineTransformMakeTranslation
import platform.CoreGraphics.CGFloat
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreText.CTFontDescriptorCopyAttribute
import platform.CoreText.CTFontDescriptorRef
import platform.CoreText.CTFontManagerCreateFontDescriptorsFromURL
import platform.CoreText.CTFontManagerRegisterFontsForURL
import platform.CoreText.kCTFontFamilyNameAttribute
import platform.CoreText.kCTFontManagerErrorAlreadyRegistered
import platform.CoreText.kCTFontManagerErrorDomain
import platform.CoreText.kCTFontManagerScopeProcess
import platform.CoreText.kCTFontNameAttribute
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.dataWithBytes
import platform.Foundation.writeToFile
import platform.UIKit.NSDirectionalEdgeInsetsMake
import platform.UIKit.NSLayoutAttributeHeight
import platform.UIKit.NSLayoutAttributeWidth
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControl
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlEventValueChanged
import platform.UIKit.UIControlEvents
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIFont
import platform.UIKit.UIFontDescriptorSystemDesignSerif
import platform.UIKit.UIFontWeightBlack
import platform.UIKit.UIFontWeightBold
import platform.UIKit.UIFontWeightHeavy
import platform.UIKit.UIFontWeightLight
import platform.UIKit.UIFontWeightMedium
import platform.UIKit.UIFontWeightRegular
import platform.UIKit.UIFontWeightSemibold
import platform.UIKit.UIFontWeightThin
import platform.UIKit.UIFontWeightUltraLight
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
import platform.UIKit.UIUserInterfaceLayoutDirection.UIUserInterfaceLayoutDirectionRightToLeft
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewContentMode
import platform.UIKit.accessibilityLabel
import platform.UIKit.isAccessibilityElement
import platform.UIKit.labelColor
import platform.UIKit.secondaryLabelColor
import platform.UIKit.systemBlueColor
import platform.darwin.NSObject
import platform.objc.sel_registerName
import kotlin.math.abs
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
        var hash = -0x340d631b7bdddcdbL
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
                val descriptor = CFArrayGetValueAtIndex(descriptors, 0) as? CTFontDescriptorRef ?: return null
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
        descriptor: CTFontDescriptorRef,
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
    view.transform = CGAffineTransformMakeScale(sx, sy)
}

/** Shared Objective-C action target for buttons, switches, toggles, and overlay scrims. */
internal class UIKitActionSink(
    var handler: (() -> Unit)?,
) : NSObject() {
    @ObjCAction
    fun fire() {
        handler?.invoke()
    }
}

/** Unified UIKit peer base replacing 21 per-widget node subclasses and `IosLifecycleState`. */
internal abstract class UIKitPeer : BirchPeer {
    abstract val view: UIView
    open val marginView: UIView get() = view

    private var _disposed: Boolean = false
    val isDisposed: Boolean get() = _disposed

    protected fun markDisposed(onDispose: (() -> Unit)? = null) {
        if (_disposed) return
        _disposed = true
        onDispose?.invoke()
    }

    open fun disposePeer() = markDisposed()
    override fun onRemoved(node: BirchNode) = disposePeer()
}

internal val BirchNode.uiKitPeer: UIKitPeer get() = peer as UIKitPeer
internal val BirchNode.uiKitPeerOrNull: UIKitPeer? get() = peer as? UIKitPeer
internal val BirchNode.uiKitView: UIView get() = (peer as UIKitPeer).view
internal fun BirchNode.disposeUIKitPeer() {
    (peer as? UIKitPeer)?.disposePeer()
}

private fun syncStackChild(child: BirchNode) {
    if (child.kind.isOverlay) {
        val placeholder = child.uiKitView
        placeholder.hidden = true
        placeholder.userInteractionEnabled = false
        return
    }
    val childView = child.uiKitView
    val priority = if (child.resolvedModifier.growWeight > 0f) 1f else UILayoutPriorityDefaultLow
    childView.setContentHuggingPriority(priority, forAxis = UILayoutConstraintAxisHorizontal)
    childView.setContentHuggingPriority(priority, forAxis = UILayoutConstraintAxisVertical)
}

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
    } else if (resolvedModifier.safeArea.isAny || resolvedModifier.hasAbsolutePadding) {
        uiKitPeerOrNull?.let { peer ->
            applyMarginsAndSafeArea(peer.marginView)
            refreshed = true
        }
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
    stack.insertArrangedSubview(child.uiKitView, index.toULong())
    child.refreshInsetsAfterAttach(stack)
}

private fun stackRemove(stack: UIStackView, index: Int, count: Int) {
    val removed = stack.arrangedSubviews.drop(index).take(count).toList()
    for (v in removed) {
        stack.removeArrangedSubview(v as UIView)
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

private fun stackOf(vertical: Boolean): UIStackView = UIStackView().apply {
    axis = if (vertical) UILayoutConstraintAxisVertical else UILayoutConstraintAxisHorizontal
    layoutMarginsRelativeArrangement = true
}

private fun applyStackAlignment(node: BirchNode, stack: UIStackView, vertical: Boolean) {
    val alignment = node.effectiveAlignment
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

private fun applyArrangement(node: BirchNode, stack: UIStackView) {
    when (val arrangement = node.arrangement) {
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

private class SafeAreaObservingStackView(
    var onInsetsChanged: (() -> Unit)? = null,
) : UIStackView(frame = cValue<CGRect> {}) {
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

internal class UIKitRootPeer : UIKitPeer() {
    private val stackView = SafeAreaObservingStackView().apply {
        axis = UILayoutConstraintAxisVertical
        layoutMarginsRelativeArrangement = true
    }
    private var ownerRoot: BirchRootNode? = null
    private val mountedOverlays = mutableListOf<UIKitOverlayPeer>()
    private val pendingOverlays = mutableSetOf<UIKitOverlayPeer>()
    override val view: UIStackView get() = stackView

    init {
        val weakSelf = WeakReference(this)
        stackView.onInsetsChanged = {
            weakSelf.get()?.let { self ->
                self.ownerRoot?.refreshSubtreeInsets()
                self.syncOverlayZOrder()
            }
        }
    }

    fun bindRoot(root: BirchRootNode) {
        ownerRoot = root
    }

    internal fun markOverlayPending(overlay: UIKitOverlayPeer) {
        if (!isDisposed) pendingOverlays.add(overlay)
    }

    internal fun registerOverlay(overlay: UIKitOverlayPeer) {
        if (isDisposed) return
        pendingOverlays.remove(overlay)
        if (overlay !in mountedOverlays) mountedOverlays += overlay
        syncOverlayZOrder()
    }

    internal fun unregisterOverlay(overlay: UIKitOverlayPeer) {
        mountedOverlays.remove(overlay)
        pendingOverlays.remove(overlay)
    }

    internal fun syncOverlayZOrder() {
        if (isDisposed || mountedOverlays.isEmpty()) return
        for (overlay in mountedOverlays) {
            if (!overlay.isDisposed) overlay.bringToFrontIn(stackView)
        }
    }

    private fun syncSubtreeOverlays(node: BirchNode) {
        (node.peer as? UIKitOverlayPeer)?.syncFromTree(node)
        if (node is BirchLazyListNode) {
            for (slot in node.activeSlotsInOrder()) syncSubtreeOverlays(slot.root)
        }
        for (child in node.children) syncSubtreeOverlays(child)
    }

    override fun onChangesApplied(root: BirchRootNode) {
        if (isDisposed) return
        if (pendingOverlays.isNotEmpty()) {
            val batch = pendingOverlays.toList()
            pendingOverlays.clear()
            for (overlay in batch) {
                if (!overlay.isDisposed) overlay.ensureMountedIfAttached()
            }
        }
        if (mountedOverlays.isNotEmpty()) syncOverlayZOrder()
    }

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        stackInsert(stackView, child, index)
        if (pendingOverlays.isNotEmpty() || child.kind.isOverlay) {
            syncSubtreeOverlays(child)
        }
        syncOverlayZOrder()
    }

    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask and BirchPropFlags.MODIFIER != 0) syncStackChild(child)
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) =
        stackRemove(stackView, index, count)

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {
        stackMove(stackView, from, to, count)
        syncOverlayZOrder()
    }

    override fun disposePeer() = markDisposed {
        stackView.onInsetsChanged = null
        ownerRoot = null
        pendingOverlays.clear()
        for (overlay in mountedOverlays.toList()) overlay.detachFromRoot()
        mountedOverlays.clear()
    }
}

/** Unified UIKit stack peer handling `Column`, `Row`, `FlowRow`, and `FlowColumn`. */
internal class UIKitStackPeer(private val vertical: Boolean) : UIKitPeer() {
    private val stack: UIStackView = stackOf(vertical)
    override val view: UIView get() = stack

    private fun sync(node: BirchNode, changedMask: Int) {
        if (isDisposed || changedMask == BirchPropFlags.CALLBACK) return
        if (changedMask and BirchPropFlags.MODIFIER != 0) {
            node.applyMarginsAndSafeArea(stack)
            node.applySizeConstraintsTo(stack)
            applyScale(stack, node)
        }
        if (changedMask and BirchPropFlags.LAYOUT != 0) {
            applyArrangement(node, stack)
            applyStackAlignment(node, stack, vertical)
        }
        if (changedMask and BirchPropFlags.STYLE != 0) {
            applyStyle(stack, node.style)
        }
    }

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = sync(node, changedMask)
    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask and BirchPropFlags.MODIFIER != 0) syncStackChild(child)
    }
    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) =
        stackRemove(stack, index, count)
    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) =
        stackMove(stack, from, to, count)
}

/** Vertical scrolling container backed by a native `UIScrollView`. */
internal class UIKitScrollPeer : UIKitPeer() {
    private val scrollView = UIScrollView(frame = cValue<CGRect> {}).apply {
        clipsToBounds = true
        alwaysBounceVertical = true
    }
    private val stack: UIStackView = stackOf(vertical = true).apply {
        translatesAutoresizingMaskIntoConstraints = false
    }
    override val marginView: UIView get() = stack
    override val view: UIView get() = scrollView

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

    private fun sync(node: BirchNode, changedMask: Int) {
        if (isDisposed || changedMask == BirchPropFlags.CALLBACK) return
        if (changedMask and BirchPropFlags.STYLE != 0) {
            applyStyle(scrollView, node.style)
            scrollView.clipsToBounds = true
        }
        if (changedMask and BirchPropFlags.MODIFIER != 0) {
            node.applySizeConstraintsTo(scrollView)
            applyScale(scrollView, node)
            node.applyMarginsAndSafeArea(stack)
        }
        if (changedMask and BirchPropFlags.LAYOUT != 0) {
            applyArrangement(node, stack)
            applyStackAlignment(node, stack, vertical = true)
        }
    }

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = sync(node, changedMask)
    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask and BirchPropFlags.MODIFIER != 0) syncStackChild(child)
    }
    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) =
        stackRemove(stack, index, count)
    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) =
        stackMove(stack, from, to, count)
}

/**
 * Box overlay container: children are anchored with AutoLayout constraints per
 * [BirchNode.alignment2D]; a child with positive `Modifier.grow` fills both axes.
 */
internal class UIKitBoxPeer : UIKitPeer() {
    override val view: UIView = UIView()
    private val childConstraints = mutableMapOf<BirchNode, List<NSLayoutConstraint>>()
    private var lastAlignment: Alignment2D? = null

    private fun sync(node: BirchNode, changedMask: Int) {
        if (isDisposed || changedMask == BirchPropFlags.CALLBACK) return
        if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(view, node.style)
        if (changedMask and BirchPropFlags.MODIFIER != 0) {
            node.applySizeConstraintsTo(view)
            applyScale(view, node)
            node.applyMarginsAndSafeArea(view)
        }
        if (changedMask and BirchPropFlags.LAYOUT != 0 && lastAlignment != node.alignment2D) {
            lastAlignment = node.alignment2D
            for (child in node.children) attachChildConstraints(node, child)
            for (child in node.children) view.bringSubviewToFront(child.uiKitView)
        }
    }

    private fun attachChildConstraints(boxNode: BirchNode, child: BirchNode) {
        childConstraints.remove(child)?.let { NSLayoutConstraint.deactivateConstraints(it) }
        if (child.kind.isOverlay) return
        val v = child.uiKitView
        child.applySizeConstraintsTo(v)
        v.translatesAutoresizingMaskIntoConstraints = false
        val resolved = child.resolvedModifier
        val fills = resolved.growWeight > 0f
        val childAnchor = resolved.alignment ?: boxNode.alignment2D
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

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = sync(node, changedMask)

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        view.insertSubview(child.uiKitView, atIndex = index.toLong())
        child.refreshInsetsAfterAttach(view)
        attachChildConstraints(parent, child)
    }

    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask and BirchPropFlags.MODIFIER != 0) attachChildConstraints(parent, child)
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) {
        for (child in removed) {
            childConstraints.remove(child)?.let { NSLayoutConstraint.deactivateConstraints(it) }
            child.uiKitPeerOrNull?.view?.removeFromSuperview()
        }
    }

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {
        for (child in parent.children) view.bringSubviewToFront(child.uiKitView)
    }

    override fun disposePeer() = markDisposed {
        for ((_, old) in childConstraints) old.forEach { it.active = false }
        childConstraints.clear()
    }
}

private val symbolConfig: UIImageSymbolConfiguration by lazy {
    UIImageSymbolConfiguration.configurationWithPointSize(22.0)
}

/**
 * Unified UIKit leaf/control peer handling `Text`, `Spacer`, `Button`, `Switch`,
 * `Checkbox`, and `RadioButton` with granular [BirchPropFlags] fast paths.
 */
internal class UIKitControlPeer(private val kind: BirchNodeKind) : UIKitPeer() {
    override val view: UIView
    internal val label: UILabel?
    private val contentStack: UIStackView?
    private var actionSink: UIKitActionSink? = null
    private val controlEvent: UIControlEvents?
    private var ownerNode: BirchNode? = null
    private var syncing: Boolean = false
    private var hasSynced: Boolean = false

    init {
        when (kind) {
            BirchNodeKind.Text -> {
                val container = UIView()
                val lbl = UILabel().apply {
                    numberOfLines = 0
                    translatesAutoresizingMaskIntoConstraints = false
                }
                container.addSubview(lbl)
                val guide = container.layoutMarginsGuide
                NSLayoutConstraint.activateConstraints(
                    listOf(
                        lbl.leadingAnchor.constraintEqualToAnchor(guide.leadingAnchor),
                        lbl.trailingAnchor.constraintEqualToAnchor(guide.trailingAnchor),
                        lbl.topAnchor.constraintEqualToAnchor(guide.topAnchor),
                        lbl.bottomAnchor.constraintEqualToAnchor(guide.bottomAnchor),
                    ),
                )
                view = container
                label = lbl
                contentStack = null
                controlEvent = null
            }
            BirchNodeKind.Spacer -> {
                view = UIView()
                label = null
                contentStack = null
                controlEvent = null
            }
            BirchNodeKind.Button -> {
                val btn = UIButton.buttonWithType(UIButtonTypeSystem)
                val stack = UIStackView().apply {
                    axis = UILayoutConstraintAxisHorizontal
                    distribution = UIStackViewDistributionFill
                    alignment = UIStackViewAlignmentFill
                    layoutMarginsRelativeArrangement = true
                    userInteractionEnabled = false
                    translatesAutoresizingMaskIntoConstraints = false
                }
                btn.addSubview(stack)
                val guide = btn.layoutMarginsGuide
                NSLayoutConstraint.activateConstraints(
                    listOf(
                        stack.leadingAnchor.constraintEqualToAnchor(guide.leadingAnchor),
                        stack.trailingAnchor.constraintEqualToAnchor(guide.trailingAnchor),
                        stack.topAnchor.constraintEqualToAnchor(guide.topAnchor),
                        stack.bottomAnchor.constraintEqualToAnchor(guide.bottomAnchor),
                    ),
                )
                val sink = UIKitActionSink { handleAction() }
                btn.addTarget(target = sink, action = sel_registerName("fire"), forControlEvents = UIControlEventTouchUpInside)
                view = btn
                label = null
                contentStack = stack
                actionSink = sink
                controlEvent = UIControlEventTouchUpInside
            }
            BirchNodeKind.Switch -> {
                val sw = UISwitch()
                val sink = UIKitActionSink { handleAction() }
                sw.addTarget(target = sink, action = sel_registerName("fire"), forControlEvents = UIControlEventValueChanged)
                view = sw
                label = null
                contentStack = null
                actionSink = sink
                controlEvent = UIControlEventValueChanged
            }
            BirchNodeKind.Checkbox, BirchNodeKind.RadioButton -> {
                val btn = UIButton.buttonWithType(UIButtonTypeSystem)
                val sink = UIKitActionSink { handleAction() }
                btn.addTarget(target = sink, action = sel_registerName("fire"), forControlEvents = UIControlEventTouchUpInside)
                view = btn
                label = null
                contentStack = null
                actionSink = sink
                controlEvent = UIControlEventTouchUpInside
            }
            else -> error("UIKitControlPeer does not support $kind")
        }
    }

    internal fun simulateTap() = handleAction()

    private fun handleAction() {
        val node = ownerNode ?: return
        if (isDisposed) return
        when (kind) {
            BirchNodeKind.Button, BirchNodeKind.RadioButton -> {
                if (node.enabled) node.onClick?.invoke()
            }
            BirchNodeKind.Checkbox -> {
                if (node.enabled) node.onCheckedChange?.invoke(!node.checked)
            }
            BirchNodeKind.Switch -> {
                if (syncing) return
                val uiSwitch = view as UISwitch
                val next = uiSwitch.isOn()
                syncing = true
                try {
                    uiSwitch.setOn(node.checked, animated = false)
                } finally {
                    syncing = false
                }
                if (node.enabled) node.onCheckedChange?.invoke(next)
            }
            else -> Unit
        }
    }

    private fun sync(node: BirchNode, changedMask: Int) {
        if (isDisposed) return
        ownerNode = node
        if (changedMask == BirchPropFlags.CALLBACK) return

        when (kind) {
            BirchNodeKind.Text -> {
                val lbl = label!!
                if (changedMask == BirchPropFlags.TEXT) {
                    lbl.text = node.text
                    return
                }
                if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(view, node.style)
                if (changedMask and BirchPropFlags.MODIFIER != 0) {
                    node.applySizeConstraintsTo(view)
                    applyScale(view, node)
                    node.applyMarginsAndSafeArea(view)
                }
                if (changedMask and BirchPropFlags.TEXT != 0) lbl.text = node.text
                if (changedMask and (BirchPropFlags.STYLE or BirchPropFlags.TEXT_STYLE) != 0) {
                    val merged = node.style.textStyle?.merge(node.textStyle) ?: node.textStyle
                    lbl.textColor = resolveTextColor(node.textStyle, node.style)?.toUIColor() ?: UIColor.labelColor
                    lbl.font = uiFont(merged)
                    lbl.textAlignment = (merged.textAlign ?: TextAlign.Start).uiKitAlignment()
                }
            }
            BirchNodeKind.Spacer -> {
                if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(view, node.style)
                if (changedMask and BirchPropFlags.MODIFIER != 0) {
                    node.applySizeConstraintsTo(view)
                    applyScale(view, node)
                    node.applyMarginsAndSafeArea(view)
                }
            }
            BirchNodeKind.Button -> {
                val button = view as UIButton
                if (changedMask == BirchPropFlags.ENABLED) {
                    button.setEnabled(node.enabled)
                    return
                }
                if (changedMask == BirchPropFlags.ALL) button.setTitle("", forState = UIControlStateNormal)
                if (changedMask and BirchPropFlags.STYLE != 0) {
                    button.setTitleColor(
                        node.style.foreground?.toUIColor() ?: button.tintColor ?: UIColor.systemBlueColor,
                        forState = UIControlStateNormal,
                    )
                    applyStyle(button, node.style)
                }
                if (changedMask and BirchPropFlags.ENABLED != 0) button.setEnabled(node.enabled)
                if (changedMask and BirchPropFlags.MODIFIER != 0) {
                    node.applySizeConstraintsTo(button)
                    applyScale(button, node)
                    node.applyMarginsAndSafeArea(button)
                }
            }
            BirchNodeKind.Switch -> {
                val uiSwitch = view as UISwitch
                if (changedMask == BirchPropFlags.ENABLED) {
                    uiSwitch.setEnabled(node.enabled)
                    return
                }
                if (changedMask and BirchPropFlags.STYLE != 0) {
                    applyStyle(uiSwitch, node.style)
                    uiSwitch.onTintColor = node.style.foreground?.toUIColor()
                }
                if (changedMask and BirchPropFlags.ENABLED != 0) uiSwitch.setEnabled(node.enabled)
                if (changedMask and BirchPropFlags.CHECKED != 0) {
                    if (!hasSynced || uiSwitch.isOn() != node.checked) {
                        syncing = true
                        try {
                            uiSwitch.setOn(node.checked, animated = hasSynced)
                        } finally {
                            syncing = false
                        }
                    }
                    hasSynced = true
                }
                if (changedMask and BirchPropFlags.MODIFIER != 0) {
                    node.applySizeConstraintsTo(uiSwitch)
                    applyScale(uiSwitch, node)
                    node.applyMarginsAndSafeArea(uiSwitch)
                }
            }
            BirchNodeKind.Checkbox, BirchNodeKind.RadioButton -> {
                val button = view as UIButton
                if (changedMask == BirchPropFlags.ENABLED) {
                    button.setEnabled(node.enabled)
                    return
                }
                if (changedMask and (BirchPropFlags.CHECKED or BirchPropFlags.STYLE) != 0) {
                    val active = node.checked
                    val symbol = if (kind == BirchNodeKind.Checkbox) {
                        if (active) "checkmark.square.fill" else "square"
                    } else {
                        if (active) "largecircle.fill.circle" else "circle"
                    }
                    button.setImage(
                        UIImage.systemImageNamed(symbol, withConfiguration = symbolConfig),
                        forState = UIControlStateNormal,
                    )
                    button.tintColor = if (active) {
                        node.style.foreground?.toUIColor() ?: UIColor.systemBlueColor
                    } else {
                        UIColor.secondaryLabelColor
                    }
                    button.setSelected(active)
                }
                if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(button, node.style)
                if (changedMask and BirchPropFlags.ENABLED != 0) button.setEnabled(node.enabled)
                if (changedMask and BirchPropFlags.MODIFIER != 0) {
                    node.applySizeConstraintsTo(button)
                    applyScale(button, node)
                    node.applyMarginsAndSafeArea(button)
                }
            }
            else -> Unit
        }
    }

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = sync(node, changedMask)

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        contentStack?.let { stackInsert(it, child, index) }
    }

    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (contentStack != null && changedMask and BirchPropFlags.MODIFIER != 0) syncStackChild(child)
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) {
        contentStack?.let { stackRemove(it, index, count) }
    }

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {
        contentStack?.let { stackMove(it, from, to, count) }
    }

    override fun disposePeer() = markDisposed {
        val sink = actionSink
        val event = controlEvent
        if (sink != null && event != null) {
            (view as? UIControl)?.removeTarget(
                target = sink,
                action = sel_registerName("fire"),
                forControlEvents = event,
            )
            sink.handler = null
            actionSink = null
        }
        ownerNode?.let { n ->
            if (kind == BirchNodeKind.Button || kind == BirchNodeKind.RadioButton) n.onClick = null
            if (kind == BirchNodeKind.Switch || kind == BirchNodeKind.Checkbox) n.onCheckedChange = null
        }
        ownerNode = null
    }
}

/** Native `UIImageView` peer with granular property updates. */
internal class UIKitImagePeer : UIKitPeer() {
    private val imageView = UIImageView()
    override val view: UIView get() = imageView

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var generation = 0
    private var deactivated = false
    private var lastAppliedSource: ImageSource? = null
    private var lastAppliedEngine: ImageNetworkEngine? = null
    private var sourceLoaded = false
    private var pendingReloadOnReuse = false

    private fun sync(node: BirchNode, changedMask: Int) {
        if (isDisposed || deactivated || changedMask == BirchPropFlags.CALLBACK) return
        if (changedMask and (BirchPropFlags.STYLE or BirchPropFlags.IMAGE) != 0) {
            if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(imageView, node.style)
            imageView.clipsToBounds =
                (node.contentScale == ContentScale.Crop) || ((node.style.cornerRadius?.value ?: 0f) > 0f)
        }
        if (changedMask and BirchPropFlags.MODIFIER != 0) {
            node.applySizeConstraintsTo(imageView)
            applyScale(imageView, node)
            node.applyMarginsAndSafeArea(imageView)
        }
        if (changedMask and BirchPropFlags.IMAGE != 0) {
            imageView.contentMode = contentMode(node.contentScale)
            imageView.isAccessibilityElement = !node.contentDescription.isNullOrEmpty()
            imageView.accessibilityLabel = node.contentDescription
            applySource(node, force = false)
        }
    }

    private fun contentMode(scale: ContentScale): UIViewContentMode = when (scale) {
        ContentScale.Fit -> UIViewContentMode.UIViewContentModeScaleAspectFit
        ContentScale.Crop -> UIViewContentMode.UIViewContentModeScaleAspectFill
        ContentScale.FillBounds -> UIViewContentMode.UIViewContentModeScaleToFill
        ContentScale.Inside -> UIViewContentMode.UIViewContentModeScaleAspectFit
        ContentScale.None -> UIViewContentMode.UIViewContentModeCenter
    }

    private fun applySource(node: BirchNode, force: Boolean) {
        val src = node.source
        val engine = if (src is ImageSource.Remote) resolveImageNetworkEngine(node.networkEngine) else null
        if (!force && src == lastAppliedSource && engine === lastAppliedEngine) return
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
                        if (isDisposed || deactivated || myGen != generation) return@launch
                        imageView.image = decoded
                        sourceLoaded = true
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        if (!isDisposed && !deactivated && myGen == generation) imageView.image = null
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
        if (!isDisposed) {
            sync(node, BirchPropFlags.ALL)
            if (pendingReloadOnReuse) applySource(node, force = true)
        }
    }

    override fun disposePeer() = markDisposed {
        generation++
        scope.cancel()
        imageView.image = null
        lastAppliedSource = null
        lastAppliedEngine = null
    }
}

/**
 * Unified UIKit overlay peer handling `Dialog`, `BottomSheet`, and `Popup` with a
 * zero-AutoLayout-churn [BirchPropFlags.OVERLAY_ANIM] fast path.
 */
internal class UIKitOverlayPeer(
    private val kind: BirchNodeKind,
    private val rootHint: WeakReference<UIKitRootPeer>? = null,
) : UIKitPeer() {
    private val placeholderView: UIView = UIView(frame = cValue<CGRect> {}).apply {
        hidden = true
        userInteractionEnabled = false
    }
    internal val scrimView: UIView = UIView(frame = cValue<CGRect> {}).apply {
        translatesAutoresizingMaskIntoConstraints = false
    }
    internal val surfaceStack: UIStackView = stackOf(vertical = true).apply {
        translatesAutoresizingMaskIntoConstraints = false
    }
    override val view: UIView get() = placeholderView
    override val marginView: UIView get() = surfaceStack

    private var ownerNode: BirchNode? = null
    private var tapSink: UIKitActionSink? = UIKitActionSink { handleScrimTap() }
    private val tapGesture = UITapGestureRecognizer().apply {
        addTarget(target = tapSink!!, action = sel_registerName("fire"))
    }
    private val attachedConstraints = mutableListOf<NSLayoutConstraint>()
    private var mountedRoot: UIKitRootPeer? = null
    private var deactivated: Boolean = false
    private var lastConstraintRoot: UIView? = null
    private var lastAlignmentOrdinal: Int = -1
    private var lastDetentOrdinal: Int = -1
    private var lastOffsetX: Double = Double.NaN
    private var lastOffsetY: Double = Double.NaN

    init {
        scrimView.addGestureRecognizer(tapGesture)
    }

    internal fun simulateScrimTap() = handleScrimTap()

    private fun handleScrimTap() {
        val node = ownerNode ?: return
        if (!isDisposed && !deactivated && node.dismissOnOutsideClick) {
            node.onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
        }
    }

    private fun isModal(node: BirchNode): Boolean = when (kind) {
        BirchNodeKind.Dialog -> node.modal
        BirchNodeKind.BottomSheet -> true
        BirchNodeKind.Popup -> node.focusable
        else -> true
    }

    private fun findAncestorRoot(node: BirchNode): UIKitRootPeer? {
        var p = node.parent
        while (p != null) {
            if (p is BirchRootNode) return p.peer as? UIKitRootPeer
            p = p.parent
        }
        return null
    }

    internal fun detachFromRoot() {
        if (attachedConstraints.isNotEmpty()) {
            NSLayoutConstraint.deactivateConstraints(attachedConstraints)
            attachedConstraints.clear()
        }
        lastConstraintRoot = null
        surfaceStack.removeFromSuperview()
        scrimView.removeFromSuperview()
        mountedRoot = null
    }

    internal fun bringToFrontIn(rootView: UIView) {
        if (scrimView.superview == rootView) rootView.bringSubviewToFront(scrimView)
        if (surfaceStack.superview == rootView) rootView.bringSubviewToFront(surfaceStack)
    }

    private fun ensureMounted(node: BirchNode, root: UIKitRootPeer) {
        val rootView = root.view
        val newlyMounted = mountedRoot !== root || scrimView.superview != rootView || surfaceStack.superview != rootView
        if (newlyMounted) {
            mountedRoot?.unregisterOverlay(this)
            detachFromRoot()
            mountedRoot = root
            rootView.addSubview(scrimView)
            rootView.addSubview(surfaceStack)
            node.refreshInsetsAfterAttach(rootView)
            root.registerOverlay(this)
        }
        val alignOrd = if (kind == BirchNodeKind.Popup || kind == BirchNodeKind.Dialog) node.alignment2D.ordinal else -1
        val detentOrd = if (kind == BirchNodeKind.BottomSheet) node.detent.ordinal else -1
        val ox = if (kind == BirchNodeKind.Popup && node.offsetX.isSpecified && node.offsetX.value.isFinite()) {
            node.offsetX.value.toDouble()
        } else {
            0.0
        }
        val oy = if (kind == BirchNodeKind.Popup && node.offsetY.isSpecified && node.offsetY.value.isFinite()) {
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
            rebuildPlacementConstraints(node, rootView, ox, oy)
        }
        if (newlyMounted) bringToFrontIn(rootView)
    }

    private fun rebuildPlacementConstraints(node: BirchNode, rootView: UIView, ox: Double, oy: Double) {
        if (attachedConstraints.isNotEmpty()) {
            NSLayoutConstraint.deactivateConstraints(attachedConstraints)
            attachedConstraints.clear()
        }
        val cons = mutableListOf<NSLayoutConstraint>()
        cons += scrimView.leadingAnchor.constraintEqualToAnchor(rootView.leadingAnchor)
        cons += scrimView.trailingAnchor.constraintEqualToAnchor(rootView.trailingAnchor)
        cons += scrimView.topAnchor.constraintEqualToAnchor(rootView.topAnchor)
        cons += scrimView.bottomAnchor.constraintEqualToAnchor(rootView.bottomAnchor)

        when (kind) {
            BirchNodeKind.BottomSheet -> {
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
            BirchNodeKind.Popup -> {
                cons += surfaceStack.widthAnchor.constraintLessThanOrEqualToAnchor(rootView.widthAnchor)
                cons += surfaceStack.heightAnchor.constraintLessThanOrEqualToAnchor(rootView.heightAnchor)
                when (node.alignment2D.horizontalRank) {
                    0 -> cons += surfaceStack.leadingAnchor.constraintEqualToAnchor(rootView.leadingAnchor, constant = ox)
                    1 -> cons += surfaceStack.centerXAnchor.constraintEqualToAnchor(rootView.centerXAnchor, constant = ox)
                    else -> cons += surfaceStack.trailingAnchor.constraintEqualToAnchor(rootView.trailingAnchor, constant = ox)
                }
                when (node.alignment2D.verticalRank) {
                    0 -> cons += surfaceStack.topAnchor.constraintEqualToAnchor(rootView.topAnchor, constant = oy)
                    1 -> cons += surfaceStack.centerYAnchor.constraintEqualToAnchor(rootView.centerYAnchor, constant = oy)
                    else -> cons += surfaceStack.bottomAnchor.constraintEqualToAnchor(rootView.bottomAnchor, constant = oy)
                }
            }
            BirchNodeKind.Dialog -> {
                cons += surfaceStack.widthAnchor.constraintLessThanOrEqualToAnchor(rootView.widthAnchor, multiplier = 0.9)
                cons += surfaceStack.heightAnchor.constraintLessThanOrEqualToAnchor(rootView.heightAnchor, multiplier = 0.9)
                val guide = rootView.layoutMarginsGuide
                when (node.alignment2D.horizontalRank) {
                    0 -> cons += surfaceStack.leadingAnchor.constraintEqualToAnchor(guide.leadingAnchor)
                    1 -> cons += surfaceStack.centerXAnchor.constraintEqualToAnchor(rootView.centerXAnchor)
                    else -> cons += surfaceStack.trailingAnchor.constraintEqualToAnchor(guide.trailingAnchor)
                }
                when (node.alignment2D.verticalRank) {
                    0 -> cons += surfaceStack.topAnchor.constraintEqualToAnchor(guide.topAnchor)
                    1 -> cons += surfaceStack.centerYAnchor.constraintEqualToAnchor(rootView.centerYAnchor)
                    else -> cons += surfaceStack.bottomAnchor.constraintEqualToAnchor(guide.bottomAnchor)
                }
            }
            else -> Unit
        }
        attachedConstraints.addAll(cons)
        NSLayoutConstraint.activateConstraints(cons)
    }

    private fun applyVisualAndScrim(node: BirchNode, root: UIKitRootPeer, updateScrimConfig: Boolean) {
        val visual = node.animation.resolveVisualTransform(
            progress = node.animationProgress,
            defaultSlideYFraction = if (kind == BirchNodeKind.BottomSheet) 1f else 0f,
            defaultInitialScale = if (kind == BirchNodeKind.Dialog) 0.92f else 1f,
        )
        val modal = isModal(node)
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
        if (updateScrimConfig) {
            scrimView.backgroundColor = scrimBase.copy(alpha = 1f).toUIColor()
            scrimView.userInteractionEnabled = modal || node.dismissOnOutsideClick
        }
        scrimView.alpha = scrimAlpha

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

    internal fun syncFromTree(node: BirchNode) = sync(node, BirchPropFlags.ALL)

    internal fun ensureMountedIfAttached() {
        val node = ownerNode ?: return
        if (mountedRoot == null && !isDisposed && !deactivated && (node.presented || node.animationProgress > 0f)) {
            sync(node, BirchPropFlags.ALL)
        }
    }

    private fun sync(node: BirchNode, changedMask: Int) {
        if (isDisposed || deactivated) return
        ownerNode = node
        if (changedMask == BirchPropFlags.CALLBACK) return
        val active = node.presented || node.animationProgress > 0f
        if (!active) {
            mountedRoot?.unregisterOverlay(this)
            rootHint?.get()?.unregisterOverlay(this)
            detachFromRoot()
            return
        }
        val root = mountedRoot ?: findAncestorRoot(node)
        if (root == null) {
            rootHint?.get()?.markOverlayPending(this)
            return
        }
        if (changedMask == BirchPropFlags.OVERLAY_ANIM &&
            mountedRoot === root &&
            scrimView.superview === root.view &&
            surfaceStack.superview === root.view
        ) {
            applyVisualAndScrim(node, root, updateScrimConfig = false)
            return
        }
        ensureMounted(node, root)
        if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(surfaceStack, node.style)
        if (changedMask and BirchPropFlags.MODIFIER != 0) {
            node.applySizeConstraintsTo(surfaceStack)
            node.applyMarginsAndSafeArea(surfaceStack)
        }
        applyVisualAndScrim(node, root, updateScrimConfig = true)
    }

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = sync(node, changedMask)
    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) = stackInsert(surfaceStack, child, index)
    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask and BirchPropFlags.MODIFIER != 0) syncStackChild(child)
    }
    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) =
        stackRemove(surfaceStack, index, count)
    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) =
        stackMove(surfaceStack, from, to, count)

    override fun onDeactivate(node: BirchNode) {
        deactivated = true
        mountedRoot?.unregisterOverlay(this)
        rootHint?.get()?.unregisterOverlay(this)
        detachFromRoot()
    }

    override fun onReuse(node: BirchNode) {
        deactivated = false
        sync(node, BirchPropFlags.ALL)
    }

    override fun disposePeer() = markDisposed {
        mountedRoot?.unregisterOverlay(this)
        rootHint?.get()?.unregisterOverlay(this)
        detachFromRoot()
        scrimView.removeGestureRecognizer(tapGesture)
        tapSink?.let { sink ->
            tapGesture.removeTarget(target = sink, action = sel_registerName("fire"))
            sink.handler = null
        }
        tapSink = null
        ownerNode?.onDismissRequest = null
        ownerNode = null
    }
}

private class UIKitLazySlotPeer : UIKitPeer() {
    val stack: UIStackView = stackOf(vertical = true).apply {
        layoutMarginsRelativeArrangement = false
        translatesAutoresizingMaskIntoConstraints = true
    }
    override val view: UIView get() = stack

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask and BirchPropFlags.MODIFIER != 0) syncStackChild(child)
    }
    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) =
        stackRemove(stack, index, count)
    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) =
        stackMove(stack, from, to, count)
}

internal class UIKitLazySlotNode private constructor(
    private val slotPeer: UIKitLazySlotPeer,
    private val onContentChanged: () -> Unit,
) : BirchLazySlotNode(peer = slotPeer) {
    constructor(onContentChanged: () -> Unit) : this(UIKitLazySlotPeer(), onContentChanged)

    internal val stack: UIStackView get() = slotPeer.stack
    val view: UIView get() = slotPeer.view
    val isDisposed: Boolean get() = slotPeer.isDisposed

    internal var needsMeasure: Boolean = true
    internal var lastMeasuredCross: Float = -1f
    internal var lastMeasuredVertical: Boolean? = null
    internal var lastFrameX: Double = Double.NaN
    internal var lastFrameY: Double = Double.NaN
    internal var lastFrameW: Double = Double.NaN
    internal var lastFrameH: Double = Double.NaN

    override fun onSlotContentChanged() {
        needsMeasure = true
        onContentChanged()
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        needsMeasure = true
        super.onChildInserted(index, child)
    }

    override fun onChildUpdated(child: BirchNode, changedMask: Int) {
        needsMeasure = true
        super.onChildUpdated(child, changedMask)
    }

    override fun onChildrenRemoved(index: Int, count: Int, removed: List<BirchNode>) {
        needsMeasure = true
        super.onChildrenRemoved(index, count, removed)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        needsMeasure = true
        super.onChildrenMoved(from, to, count)
    }

    override fun onReuse() {
        needsMeasure = true
        lastFrameX = Double.NaN
        super.onReuse()
    }
}

private class BirchLazyScrollView(
    var onLayout: (() -> Unit)? = null,
) : UIScrollView(frame = cValue<CGRect> {}) {
    override fun layoutSubviews() {
        super.layoutSubviews()
        onLayout?.invoke()
    }
}

private class UIKitLazyListPeer(
    override val view: BirchLazyScrollView,
) : UIKitPeer() {
    private var disposeCallback: (() -> Unit)? = null

    fun bindDispose(onDispose: () -> Unit) {
        disposeCallback = onDispose
    }

    fun markLazyDisposed(): Boolean {
        if (isDisposed) return false
        markDisposed { disposeCallback = null }
        return true
    }

    override fun disposePeer() {
        disposeCallback?.invoke()
    }
}

internal class UIKitLazyListNode private constructor(
    private val scrollView: BirchLazyScrollView,
    private val lazyPeer: UIKitLazyListPeer,
) : BirchLazyListNode(peer = lazyPeer) {
    constructor() : this(BirchLazyScrollView())
    private constructor(sv: BirchLazyScrollView) : this(sv, UIKitLazyListPeer(sv))

    private val contentView = UIView()

    @Suppress("CONFLICTING_OVERLOADS")
    private inner class ScrollDelegate : NSObject(), UIScrollViewDelegateProtocol {
        override fun scrollViewDidScroll(scrollView: UIScrollView) {
            if (!isDisposed && !applyingProgrammaticScroll) {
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
    private var applyingProgrammaticScroll = false
    private var isSyncingSlots = false
    private var needsRelayoutAfterSync = false
    private var lastViewportW = -1.0
    private var lastViewportH = -1.0
    private var lastContentW = -1.0
    private var lastContentH = -1.0
    private var lastIsRtl: Boolean? = null

    val view: UIView get() = scrollView
    val isDisposed: Boolean get() = lazyPeer.isDisposed

    init {
        lazyPeer.bindDispose { disposeLazyPeer() }
        val weakSelf = WeakReference(this)
        scrollView.onLayout = { weakSelf.get()?.onViewportLayoutChanged() }
        scrollView.addSubview(contentView)
        scrollView.delegate = scrollDelegate
    }

    override fun createSlotNode(): BirchLazySlotNode = UIKitLazySlotNode {
        if (!isDisposed) bindAndLayout()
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
        slot.root.disposeUIKitPeer()
    }

    override fun onInserted() = syncContainer(BirchPropFlags.ALL)
    override fun onUpdated(changedMask: Int) = syncContainer(changedMask)

    override fun onCommitted() {
        if (isDisposed) return
        syncContainer(BirchPropFlags.ALL)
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

    internal fun disposeLazyPeer() {
        if (lazyPeer.markLazyDisposed()) {
            scrollView.onLayout = null
            scrollView.delegate = null
            attachedState?.let { st -> scrollDriver?.let { st.detachDriver(it) } }
            attachedState = null
            scrollDriver = null
            slotManager.disposeAll()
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

    private fun onViewportLayoutChanged() {
        if (isDisposed) return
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
        if (!isDisposed) syncInsets(scrollView.resolveIsRtl())
    }

    private fun syncContainer(changedMask: Int) {
        if (isDisposed || changedMask == BirchPropFlags.CALLBACK) return
        if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(scrollView, style)
        if (changedMask and BirchPropFlags.MODIFIER != 0) {
            applySizeConstraintsTo(scrollView)
            applyScale(scrollView, this)
            syncInsets(scrollView.resolveIsRtl())
        }
        if (changedMask and BirchPropFlags.LAZY != 0) {
            scrollView.alwaysBounceVertical = orientation == Orientation.Vertical
            scrollView.alwaysBounceHorizontal = orientation == Orientation.Horizontal
        }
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
        if (isDisposed) return
        if (isSyncingSlots) {
            needsRelayoutAfterSync = true
            return
        }
        isSyncingSlots = true
        try {
            do {
                needsRelayoutAfterSync = false
                performBindAndLayout()
            } while (needsRelayoutAfterSync && !isDisposed)
        } finally {
            isSyncingSlots = false
        }
    }

    private fun performBindAndLayout() {
        if (isDisposed) return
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

        if (abs(scrollDelta) >= 0.5f) {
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

internal class UIKitWidgetFactory(
    internal val slotRegistry: UIKitSlotRegistry = UIKitSlotRegistry(),
) : WidgetFactory {
    private val rootPeer = UIKitRootPeer()
    internal val rootNode: BirchRootNode = BirchRootNode(peer = rootPeer).also { rootPeer.bindRoot(it) }
    private val weakRoot = WeakReference(rootPeer)

    override fun createRoot(): BirchRootNode = rootNode
    override fun createLazyList(): BirchLazyListNode = UIKitLazyListNode()

    override fun createPeer(kind: BirchNodeKind): BirchPeer = when (kind) {
        BirchNodeKind.Root -> rootPeer
        BirchNodeKind.Box -> UIKitBoxPeer()
        BirchNodeKind.Column, BirchNodeKind.FlowColumn -> UIKitStackPeer(vertical = true)
        BirchNodeKind.Row, BirchNodeKind.FlowRow -> UIKitStackPeer(vertical = false)
        BirchNodeKind.Scroll -> UIKitScrollPeer()
        BirchNodeKind.Layout -> throw UnsupportedOperationException("UIKit renderer does not support BirchNodeKind.Layout")
        BirchNodeKind.Text,
        BirchNodeKind.Spacer,
        BirchNodeKind.Button,
        BirchNodeKind.Switch,
        BirchNodeKind.Checkbox,
        BirchNodeKind.RadioButton,
        -> UIKitControlPeer(kind)
        BirchNodeKind.Image -> UIKitImagePeer()
        BirchNodeKind.Host -> UIKitHostPeer(slotRegistry)
        BirchNodeKind.Dialog,
        BirchNodeKind.BottomSheet,
        BirchNodeKind.Popup,
        -> UIKitOverlayPeer(kind, weakRoot)
        BirchNodeKind.LazyList -> UIKitLazyListPeer(BirchLazyScrollView())
    }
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
    return UIKitEmbeddedRoot(factory, factory.rootNode.uiKitView, factory.slotRegistry)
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
