package dev.babananick.birch.ios.swiftui

import platform.UIKit.UIImage
import platform.UIKit.UIFont
import platform.UIKit.UIView
import platform.UIKit.UIViewController

/**
 * ObjC-visible property snapshot of one Birch node. The peer nodes fill it, and
 * the Swift renderer (`birch-swiftui/BirchSwiftUI.swift`) reads it whenever the
 * bridge reports a create/update.
 *
 * Colors are `0xAARRGGBB` in the low 32 bits; `-1` means "not set".
 *
 * `BoxScope.align` child overrides are not represented yet.
 */
public class SwiftUINode public constructor(public val kind: Int) {

    public companion object {
        public const val KIND_ROOT: Int = 0
        public const val KIND_BOX: Int = 1
        public const val KIND_COLUMN: Int = 2
        public const val KIND_ROW: Int = 3
        public const val KIND_SCROLL: Int = 4
        public const val KIND_TEXT: Int = 5
        public const val KIND_BUTTON: Int = 6
        public const val KIND_SPACER: Int = 7
        public const val KIND_LAZY_LIST: Int = 8
        public const val KIND_LAZY_SLOT: Int = 9
        public const val KIND_HOST: Int = 10
        public const val KIND_SLOT: Int = 11
        public const val KIND_SWITCH: Int = 12
        public const val KIND_CHECKBOX: Int = 13
        public const val KIND_RADIO_BUTTON: Int = 14
        public const val KIND_IMAGE: Int = 15
        public const val KIND_DIALOG: Int = 16
        public const val KIND_BOTTOM_SHEET: Int = 17
        public const val KIND_POPUP: Int = 18
        public const val KIND_TEXT_FIELD: Int = 19

        public const val ORIENTATION_VERTICAL: Int = 0
        public const val ORIENTATION_HORIZONTAL: Int = 1

        public const val ARRANGEMENT_SPACED_BY: Int = 0
        public const val ARRANGEMENT_START: Int = 1
        public const val ARRANGEMENT_END: Int = 2
        public const val ARRANGEMENT_CENTER: Int = 3
        public const val ARRANGEMENT_SPACE_BETWEEN: Int = 4
        public const val ARRANGEMENT_SPACE_AROUND: Int = 5
        public const val ARRANGEMENT_SPACE_EVENLY: Int = 6

        public const val CROSS_FILL: Int = 0
        public const val CROSS_START: Int = 1
        public const val CROSS_CENTER: Int = 2
        public const val CROSS_END: Int = 3

        public const val TEXT_ALIGN_START: Int = 0
        public const val TEXT_ALIGN_CENTER: Int = 1
        public const val TEXT_ALIGN_END: Int = 2
    }

    public var text: String = ""
    public var fontSize: Double = 17.0
    public var fontWeight: Int = 3              // FontWeight.ordinal (0=Thin … 8=Black)
    public var textAlign: Int = TEXT_ALIGN_START
    // FontSource snapshot: 0=system sans, 1=serif, 2=monospaced, 3=named, 4=bytes(base64), 5=file path, 6=UIFont handle
    public var fontKind: Int = 0
    public var fontFamilyName: String = ""
    public var fontDataBase64: String = ""
    public var fontFilePath: String = ""
    public var fontHandle: UIFont? = null

    public var value: String = ""
    public var placeholder: String? = null
    public var placeholderArgb: Long = -1L
    public var cursorArgb: Long = -1L
    public var selectionArgb: Long = -1L
    public var singleLine: Boolean = false
    public var minLines: Int = 1
    public var maxLines: Int = Int.MAX_VALUE
    public var readOnly: Boolean = false
    public var isSecure: Boolean = false
    public var isError: Boolean = false
    public var keyboardType: Int = 0
    public var capitalization: Int = 0
    public var imeAction: Int = 0
    public var autoCorrect: Int = -1 // -1 = system default, 0 = off, 1 = on.
    public var spellCheck: Int = -1
    public var contentType: Int = -1
    public var letterSpacing: Double = 0.0
    public var contentDescription: String? = null
    public var requestFocusVersion: Int = 0
    public var clearFocusVersion: Int = 0
    public var selectionStart: Int = 0 // UTF-16 offsets in the display value.
    public var selectionEnd: Int = 0
    public var hasTextFieldTapToFocus: Boolean = false

    public var backgroundArgb: Long = -1L
    public var foregroundArgb: Long = -1L
    public var borderColorArgb: Long = -1L
    public var cornerRadius: Double = 0.0
    public var borderWidth: Double = 0.0
    public var opacity: Double = 1.0

    public var gap: Double = 0.0
    public var arrangement: Int = ARRANGEMENT_SPACED_BY
    public var crossAlignment: Int = CROSS_FILL
    public var boxAnchor: Int = 0               // Alignment2D.ordinal

    public var grow: Double = 0.0
    public var enabled: Boolean = true
    public var checked: Boolean = false
    public var selected: Boolean = false
    public var padding: Double = 0.0 // Four-edge average for existing bridge consumers.
    public var paddingStart: Double = 0.0
    public var paddingTop: Double = 0.0
    public var paddingEnd: Double = 0.0
    public var paddingBottom: Double = 0.0
    public var absolutePaddingLeft: Double = 0.0
    public var absolutePaddingTop: Double = 0.0
    public var absolutePaddingRight: Double = 0.0
    public var absolutePaddingBottom: Double = 0.0
    public var scaleX: Double = 1.0
    public var scaleY: Double = 1.0
    public var width: Double = -1.0             // explicit width (< 0 means unspecified)
    public var height: Double = -1.0            // explicit height (< 0 means unspecified)

    public var orientation: Int = ORIENTATION_VERTICAL
    public var lazyItemCount: Int = 0
    public var lazyVersion: Int = 0
    public var scrollToTargetIndex: Int = -1
    public var scrollToVersion: Int = 0

    public var imagePath: String = ""
    public var imageDataBase64: String = ""
    public var imageURL: String = ""
    public var imageHandle: UIImage? = null
    public var contentScaleIndex: Int = 0
    public var imageDescription: String? = null

    public var overlayPresented: Boolean = false
    public var overlayProgress: Double = 0.0
    public var overlayModal: Boolean = true
    public var overlayDismissOnOutsideClick: Boolean = true
    public var overlayScrimArgb: Long = -1L
    public var overlayAlignment: Int = 4         // Alignment2D.Center.ordinal
    public var overlayDetent: Int = 0            // BottomSheetDetent.ordinal
    public var overlayOffsetX: Double = 0.0
    public var overlayOffsetY: Double = 0.0
    public var overlayTransformAlpha: Double = 1.0
    public var overlayTransformScale: Double = 1.0
    public var overlayTransformSlideY: Double = 0.0

    public var hostView: UIView? = null
    public var hostController: UIViewController? = null
    public var slotName: String? = null

    internal var clickHandler: (() -> Unit)? = null
    internal var checkedChangeHandler: ((Boolean) -> Unit)? = null
    internal var textChangeHandler: ((String) -> Unit)? = null
    internal var selectionChangeHandler: ((Int, Int) -> Unit)? = null
    internal var focusChangeHandler: ((Boolean) -> Unit)? = null
    internal var imeActionHandler: (() -> Boolean)? = null
    internal var dismissHandler: ((Int) -> Unit)? = null
    internal var lazyKeyProvider: ((Int) -> String)? = null
    internal var lazyAcquireHandler: ((Int) -> SwiftUILazySlotAcquisition?)? = null
    internal var lazyReleaseHandler: ((String) -> Unit)? = null

    /** Called by the Swift renderer for buttons, radio buttons, and text field chrome. */
    public fun performClick() {
        clickHandler?.invoke()
    }

    /** Called by the Swift renderer when the user toggles a Switch or Checkbox node. */
    public fun performCheckedChange(value: Boolean) {
        checkedChangeHandler?.invoke(value)
    }

    /** Reconciles a committed native edit before returning to the Swift editor. */
    public fun performTextChange(value: String) {
        textChangeHandler?.invoke(value)
    }

    public fun performSelectionChange(start: Int, end: Int) {
        selectionChangeHandler?.invoke(start, end)
    }

    public fun performFocusChange(focused: Boolean) {
        focusChangeHandler?.invoke(focused)
    }

    public fun performImeAction(): Boolean = imeActionHandler?.invoke() ?: false

    /** Called by the Swift renderer when an overlay dismissal is triggered. */
    public fun performDismiss(reasonOrdinal: Int) {
        dismissHandler?.invoke(reasonOrdinal)
    }

    /** Returns a stable string identifier for lazy item [index]. */
    public fun lazyItemKey(index: Int): String = lazyKeyProvider?.invoke(index) ?: index.toString()

    /** Acquires or updates the composed slot node for lazy item [index]. */
    public fun lazyAcquireSlot(index: Int): SwiftUILazySlotAcquisition? = lazyAcquireHandler?.invoke(index)

    /** Releases a previously acquired slot node identified by [key]. */
    public fun lazyReleaseSlot(key: String) {
        lazyReleaseHandler?.invoke(key)
    }
}

/** Opaque lazy-slot acquisition; only [token] should be passed back to release. */
public class SwiftUILazySlotAcquisition(
    public val node: SwiftUINode,
    public val token: String,
)
