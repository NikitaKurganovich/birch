@file:OptIn(
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
)

package dev.babananick.birch.ios

import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.style.resolveTextColor
import dev.babananick.birch.core.ui.TextAlign
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.KeyboardCapitalization
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.KeyboardType
import dev.babananick.birch.core.widgets.TextContentType
import dev.babananick.birch.core.widgets.TextRange
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSAttributedString
import platform.Foundation.NSRange
import platform.Foundation.create
import platform.UIKit.*
import platform.UIKit.UIReturnKeyType.*
import platform.UIKit.UITextAutocapitalizationType.*
import platform.UIKit.UITextAutocorrectionType.*
import platform.UIKit.UITextBorderStyle.UITextBorderStyleNone
import platform.UIKit.UITextSpellCheckingType.*
import platform.darwin.NSObject
import platform.objc.sel_registerName
import kotlin.math.ceil
import kotlin.native.ref.WeakReference

private fun CGRect.inset(insets: CValue<UIEdgeInsets>): CValue<CGRect> =
    CGRectMake(
        origin.x + insets.useContents { left },
        origin.y + insets.useContents { top },
        (size.width - insets.useContents { left + right }).coerceAtLeast(0.0),
        (size.height - insets.useContents { top + bottom }).coerceAtLeast(0.0),
    )

internal class BirchUITextField : UITextField(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    var textInsets = UIEdgeInsetsMake(0.0, 0.0, 0.0, 0.0)

    init {
        borderStyle = UITextBorderStyleNone
        backgroundColor = UIColor.clearColor
    }

    override fun textRectForBounds(bounds: CValue<CGRect>): CValue<CGRect> =
        super.textRectForBounds(bounds.useContents { inset(textInsets) })

    override fun editingRectForBounds(bounds: CValue<CGRect>): CValue<CGRect> =
        super.editingRectForBounds(bounds.useContents { inset(textInsets) })

    override fun placeholderRectForBounds(bounds: CValue<CGRect>): CValue<CGRect> =
        super.placeholderRectForBounds(bounds.useContents { inset(textInsets) })
}

internal class BirchUITextView : UITextView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), textContainer = null) {
    internal val placeholderLabel = UILabel().apply {
        userInteractionEnabled = false
        isAccessibilityElement = false
    }

    init {
        backgroundColor = UIColor.clearColor
        textContainer.lineFragmentPadding = 0.0
        textContainerInset = UIEdgeInsetsMake(0.0, 0.0, 0.0, 0.0)
        addSubview(placeholderLabel)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        placeholderLabel.setFrame(bounds.useContents {
            inset(textContainerInset).useContents {
                CGRectMake(origin.x, origin.y, size.width, font?.lineHeight ?: 0.0)
            }
        })
    }
}

private class TextFieldContainer(node: UIKitTextFieldNode) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    private val owner = WeakReference(node)

    override fun didMoveToWindow() {
        super.didMoveToWindow()
        owner.get()?.onWindowChanged()
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        owner.get()?.layoutEditor()
    }

    override fun intrinsicContentSize(): CValue<CGSize> =
        owner.get()?.measureEditor() ?: CGSizeMake(0.0, 0.0)

    override fun sizeThatFits(size: CValue<CGSize>): CValue<CGSize> =
        owner.get()?.measureEditor(size.useContents { width }) ?: CGSizeMake(0.0, 0.0)
}

private class TextFieldDelegate(node: UIKitTextFieldNode) :
    NSObject(), UITextFieldDelegateProtocol, UITextViewDelegateProtocol {
    private val owner = WeakReference(node)

    @ObjCAction
    fun editingChanged(sender: UITextField) { owner.get()?.nativeEdit(sender) }

    override fun textViewDidChange(textView: UITextView) { owner.get()?.nativeEdit(textView) }
    override fun textFieldDidChangeSelection(textField: UITextField) { owner.get()?.nativeSelection(textField) }
    override fun textViewDidChangeSelection(textView: UITextView) { owner.get()?.nativeSelection(textView) }
    override fun textFieldDidBeginEditing(textField: UITextField) { owner.get()?.nativeFocus(textField, true) }
    override fun textFieldDidEndEditing(textField: UITextField) { owner.get()?.nativeFocus(textField, false) }
    override fun textViewDidBeginEditing(textView: UITextView) { owner.get()?.nativeFocus(textView, true) }
    override fun textViewDidEndEditing(textView: UITextView) { owner.get()?.nativeFocus(textView, false) }

    override fun textField(
        textField: UITextField,
        shouldChangeCharactersInRange: CValue<NSRange>,
        replacementString: String,
    ): Boolean = owner.get()?.acceptsEdits(textField) == true

    override fun textFieldShouldClear(textField: UITextField): Boolean =
        owner.get()?.acceptsEdits(textField) == true

    override fun textFieldShouldReturn(textField: UITextField): Boolean {
        val node = owner.get() ?: return false
        if (!node.acceptsEdits(textField) || node.submit(textField)) return false
        if (textField.markedTextRange == null) textField.resignFirstResponder()
        return true
    }

    override fun textView(
        textView: UITextView,
        shouldChangeTextInRange: CValue<NSRange>,
        replacementText: String,
    ): Boolean = owner.get()?.let { node ->
        node.acceptsEdits(textView) && (replacementText != "\n" || !node.submit(textView))
    } == true
}

internal class UIKitTextFieldNode : BirchTextFieldNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val state = AppleTextFieldEditor(this)
    private val container = TextFieldContainer(this)
    private val delegate = TextFieldDelegate(this)
    private val editingChanged = sel_registerName("editingChanged:")
    private val readOnlyInputView = UIView()
    override val view: UIView get() = container
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    internal var editor: UIView = BirchUITextView()
        private set

    private var active = true
    private var listening = false
    private var applying = false
    private var composing = false
    private var syncDeferred = false
    private var focused = false
    private var focusPending = false
    private var lastRequest = 0
    private var lastClear = 0
    private var appliedKeyboard: KeyboardOptions? = null
    private var lastWidth = -1.0

    init {
        container.addSubview(editor)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    private fun connect() {
        if (listening) return
        when (val control = editor) {
            is UITextField -> {
                control.delegate = delegate
                control.addTarget(delegate, editingChanged, UIControlEventEditingChanged)
            }
            is UITextView -> control.delegate = delegate
        }
        listening = true
    }

    private fun disconnect() {
        listening = false
        composing = false
        syncDeferred = false
        when (val control = editor) {
            is UITextField -> {
                control.delegate = null
                control.removeTarget(delegate, editingChanged, UIControlEventEditingChanged)
            }
            is UITextView -> control.delegate = null
        }
        editor.resignFirstResponder()
    }

    private fun sync(preserveEdit: Boolean = false) {
        if (!active || isDisposed || applying) return
        applying = true
        try {
            if (editor.input.markedTextRange != null) composing = true
            if (requestFocusVersion != lastRequest) {
                lastRequest = requestFocusVersion
                focusPending = true
            }
            if (clearFocusVersion != lastClear) {
                lastClear = clearFocusVersion
                focusPending = false
                editor.resignFirstResponder()
            }
            if (!enabled) {
                focusPending = false
                editor.resignFirstResponder()
            }
            // UIKit can hold a marked range after the model becomes noninteractive.
            if ((!enabled || readOnly) && composing) {
                editor.input.unmarkText()
                composing = false
            }
            syncDeferred = composing || editor.input.markedTextRange != null
            if (!syncDeferred) {
                if (!preserveEdit) state.sync()
                if ((editor is UITextField) != state.singleLine) {
                    focusPending = focusPending || editor.isFirstResponder()
                    disconnect()
                    editor.removeFromSuperview()
                    editor = if (state.singleLine) BirchUITextField() else BirchUITextView()
                    editor.setFrame(container.bounds)
                    container.addSubview(editor)
                    appliedKeyboard = null
                }
                configureEditor()
                applyDisplay()
            }
            connect()
            applyStyle(container, style)
            applySizeConstraints()
            applyScale(container, this)
            applyMarginsAndSafeArea(container)
            updateGeometry()
            container.invalidateIntrinsicContentSize()
            container.setNeedsLayout()
            if (!syncDeferred) applyFocusRequest()
        } finally {
            applying = false
        }
        if (composing && editor.input.markedTextRange == null) nativeEdit(editor)
        reportFocus(editor.isFirstResponder())
    }

    private fun configureEditor() {
        val merged = style.textStyle?.merge(textStyle) ?: textStyle
        val textColor = resolveTextColor(textStyle, style)?.toUIColor() ?: UIColor.labelColor
        val font = uiFont(merged)
        val hintColor = placeholderColor?.toUIColor() ?: UIColor.placeholderTextColor
        editor.userInteractionEnabled = enabled
        editor.accessibilityLabel = contentDescription ?: placeholder
        // UIKit exposes cursor and selection handles through the same tint.
        editor.setTintColor(cursorColor?.toUIColor() ?: selectionColor?.toUIColor())
        var reload = false
        when (val control = editor) {
            is UITextField -> {
                control.enabled = enabled
                val inputView = readOnlyInputView.takeIf { readOnly }
                if (control.inputView != inputView) {
                    control.inputView = inputView
                    reload = true
                }
                if (control.secureTextEntry != state.secure) {
                    control.secureTextEntry = state.secure
                    // UIKit can reset text layout and selection on a secure-entry toggle.
                    if (control.text == state.text) {
                        control.text = null
                        control.text = state.text
                    }
                    control.font = font
                    reload = true
                }
                if (control.font != font) control.font = font
                control.textColor = textColor
                control.attributedPlaceholder = placeholder?.let {
                    NSAttributedString.create(string = it, attributes = mapOf(NSForegroundColorAttributeName to hintColor))
                }
            }
            is BirchUITextView -> {
                val editable = enabled && !readOnly
                if (control.isEditable() != editable) control.setEditable(editable)
                control.selectable = enabled
                if (control.font != font) control.font = font
                control.textColor = textColor
                control.placeholderLabel.apply {
                    text = placeholder
                    this.font = font
                    this.textColor = hintColor
                }
            }
        }
        if (appliedKeyboard != keyboardOptions) {
            appliedKeyboard = keyboardOptions
            (editor as UITextInputTraitsProtocol).configure(keyboardOptions)
            reload = true
        }
        if (reload && editor.isFirstResponder()) editor.reloadInputViews()
    }

    private fun applyDisplay() {
        val textChanged = editor.nativeText != state.text
        if (textChanged) {
            when (val control = editor) {
                is UITextField -> control.text = state.text
                is UITextView -> control.text = state.text
            }
        }
        val range = state.selection
        val native = editor.readSelection()
        if (textChanged || native == null || native.min != range.min || native.max != range.max) {
            val input = editor.input
            val start = input.positionFromPosition(input.beginningOfDocument, range.min.toLong())
            val end = input.positionFromPosition(input.beginningOfDocument, range.max.toLong())
            if (start != null && end != null) input.selectedTextRange = input.textRangeFromPosition(start, end)
        }
        (editor as? BirchUITextView)?.let {
            it.placeholderLabel.hidden = state.text.isNotEmpty() || placeholder.isNullOrEmpty()
        }
        if (textChanged || editor is UITextView) {
            container.invalidateIntrinsicContentSize()
            container.setNeedsLayout()
        }
    }

    internal fun acceptsEdits(sender: UIView): Boolean =
        active && !isDisposed && sender == editor && enabled && !readOnly

    internal fun nativeEdit(sender: UIView) {
        if (applying || !listening || sender != editor) return
        val control = sender as? BirchUITextView
        if (control != null) {
            control.placeholderLabel.hidden = sender.nativeText.isNotEmpty() || placeholder.isNullOrEmpty()
            container.invalidateIntrinsicContentSize()
            container.setNeedsLayout()
        }
        if (sender.input.markedTextRange != null) {
            composing = true
            return
        }
        composing = false
        val candidate = sender.nativeText
        val valueDispatched = state.edit(candidate, sender.readSelection()) {
            applying = true
            try {
                applyDisplay()
            } finally {
                applying = false
            }
        }
        // A synchronous controlled update may have already consumed the deferred configuration.
        if (syncDeferred) sync(preserveEdit = valueDispatched)
    }

    internal fun nativeSelection(sender: UIView) {
        if (applying || !listening || !active || !enabled || sender != editor) return
        if (sender.input.markedTextRange != null) {
            composing = true
            return
        }
        if (composing) {
            nativeEdit(sender)
        } else if (sender.nativeText == state.text) {
            sender.readSelection()?.let(state::select)
        }
    }

    internal fun submit(sender: UIView): Boolean {
        if (!acceptsEdits(sender) || sender.input.markedTextRange != null || composing) return false
        val action = keyboardOptions.imeAction
        return action != ImeAction.None && onImeAction?.invoke(action) == true
    }

    internal fun nativeFocus(sender: UIView, hasFocus: Boolean) {
        if (!listening || applying || sender != editor) return
        if (!hasFocus && composing) {
            nativeEdit(sender)
            reportFocus(editor.isFirstResponder())
        } else {
            reportFocus(hasFocus)
        }
    }

    private fun reportFocus(hasFocus: Boolean) {
        if (focused == hasFocus) return
        focused = hasFocus
        onFocusChanged?.invoke(hasFocus)
    }

    private fun applyFocusRequest() {
        if (!focusPending || !enabled || container.window == null) return
        if (editor.becomeFirstResponder()) {
            focusPending = false
            if (editor.input.markedTextRange == null) applyDisplay()
        }
    }

    internal fun onWindowChanged() {
        if (active && !isDisposed) sync()
    }

    private fun updateGeometry() {
        val merged = style.textStyle?.merge(textStyle) ?: textStyle
        val rtl = container.resolveIsRtl()
        val alignment = when (merged.textAlign ?: TextAlign.Start) {
            TextAlign.Start -> if (rtl) UITextAlignmentRight else UITextAlignmentLeft
            TextAlign.End -> if (rtl) UITextAlignmentLeft else UITextAlignmentRight
            TextAlign.Center -> UITextAlignmentCenter
        }
        val padding = container.layoutMargins
        when (val control = editor) {
            is BirchUITextField -> {
                control.textInsets = padding
                control.textAlignment = alignment
            }
            is BirchUITextView -> {
                control.textContainerInset = padding
                control.textAlignment = alignment
                control.placeholderLabel.textAlignment = alignment
            }
        }
        editor.setNeedsLayout()
    }

    internal fun measureEditor(proposedWidth: Double? = null): CValue<CGSize> {
        val margins = container.layoutMargins
        val vertical = margins.useContents { top + bottom }
        val horizontal = margins.useContents { left + right }
        return when (val control = editor) {
            is UITextField -> control.intrinsicContentSize().useContents {
                CGSizeMake(width.coerceAtLeast(1.0) + horizontal, height.coerceAtLeast(1.0) + vertical)
            }
            is UITextView -> {
                val width = proposedWidth?.takeIf { it.isFinite() && it > 0.0 }
                    ?: container.bounds.useContents { size.width }.takeIf { it > 0.0 }
                    ?: 120.0 + horizontal
                val lineHeight = control.font?.lineHeight ?: 17.0
                val minimum = minLines.coerceAtLeast(1)
                val maximum = maxLines.coerceAtLeast(minimum)
                val natural = control.sizeThatFits(CGSizeMake(width, Double.MAX_VALUE)).useContents { height }
                val height = natural.coerceIn(ceil(minimum * lineHeight + vertical), ceil(maximum * lineHeight + vertical))
                CGSizeMake(120.0 + horizontal, height)
            }
            else -> CGSizeMake(0.0, 0.0)
        }
    }

    internal fun layoutEditor() {
        applyMarginsAndSafeArea(container)
        updateGeometry()
        editor.setFrame(container.bounds)
        val control = editor as? UITextView ?: return
        container.bounds.useContents {
            if (size.width != lastWidth) {
                lastWidth = size.width
                container.invalidateIntrinsicContentSize()
            }
            if (size.width > 0.0 && size.height > 0.0) {
                val natural = control.sizeThatFits(CGSizeMake(size.width, Double.MAX_VALUE)).useContents { height }
                val scroll = natural > size.height + 0.5
                if (control.scrollEnabled != scroll) control.scrollEnabled = scroll
            }
        }
    }

    override fun onDeactivate() {
        if (!isDisposed) {
            active = false
            focusPending = false
            disconnect()
            reportFocus(false)
        }
        super.onDeactivate()
    }

    override fun onReuse() {
        super.onReuse()
        if (!isDisposed) {
            active = true
            sync()
        }
    }

    override fun disposePeer() = lifecycle.dispose {
        active = false
        focusPending = false
        disconnect()
        editor.removeFromSuperview()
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
        try {
            disposePeer()
        } finally {
            super.onRelease()
        }
    }

    override fun onRemoved() {
        try {
            disposePeer()
        } finally {
            super.onRemoved()
        }
    }
}

private val UIView.input: UITextInputProtocol get() = this as UITextInputProtocol

private val UIView.nativeText: String
    get() = when (this) {
        is UITextField -> text.orEmpty()
        is UITextView -> text.orEmpty()
        else -> ""
    }

private fun UIView.readSelection(): TextRange? {
    val input = input
    val range = input.selectedTextRange ?: return null
    val start = input.beginningOfDocument
    return TextRange(
        input.offsetFromPosition(start, range.start).toInt(),
        input.offsetFromPosition(start, range.end).toInt(),
    )
}

private fun UITextInputTraitsProtocol.configure(options: KeyboardOptions) {
    keyboardType = when (options.keyboardType) {
        KeyboardType.Text, KeyboardType.Password -> UIKeyboardTypeDefault
        KeyboardType.Ascii -> UIKeyboardTypeASCIICapable
        KeyboardType.Number -> UIKeyboardTypeNumberPad
        KeyboardType.NumberPassword -> UIKeyboardTypeASCIICapableNumberPad
        KeyboardType.Decimal -> UIKeyboardTypeDecimalPad
        KeyboardType.Phone -> UIKeyboardTypePhonePad
        KeyboardType.Uri -> UIKeyboardTypeURL
        KeyboardType.Email -> UIKeyboardTypeEmailAddress
        KeyboardType.Search -> UIKeyboardTypeWebSearch
    }
    returnKeyType = when (options.imeAction) {
        ImeAction.Default, ImeAction.None, ImeAction.Previous -> UIReturnKeyDefault
        ImeAction.Go -> UIReturnKeyGo
        ImeAction.Search -> UIReturnKeySearch
        ImeAction.Send -> UIReturnKeySend
        ImeAction.Next -> UIReturnKeyNext
        ImeAction.Done -> UIReturnKeyDone
    }
    autocapitalizationType = when (options.capitalization) {
        KeyboardCapitalization.None -> UITextAutocapitalizationTypeNone
        KeyboardCapitalization.Characters -> UITextAutocapitalizationTypeAllCharacters
        KeyboardCapitalization.Words -> UITextAutocapitalizationTypeWords
        KeyboardCapitalization.Sentences -> UITextAutocapitalizationTypeSentences
    }
    autocorrectionType = when (options.autoCorrect) {
        null -> UITextAutocorrectionTypeDefault
        true -> UITextAutocorrectionTypeYes
        false -> UITextAutocorrectionTypeNo
    }
    spellCheckingType = when (options.spellCheck) {
        null -> UITextSpellCheckingTypeDefault
        true -> UITextSpellCheckingTypeYes
        false -> UITextSpellCheckingTypeNo
    }
    textContentType = when (options.contentType) {
        null, TextContentType.None -> null
        TextContentType.Username -> UITextContentTypeUsername
        TextContentType.Password -> UITextContentTypePassword
        TextContentType.NewPassword -> UITextContentTypeNewPassword
        TextContentType.EmailAddress -> UITextContentTypeEmailAddress
        TextContentType.PhoneNumber -> UITextContentTypeTelephoneNumber
        TextContentType.OneTimeCode -> UITextContentTypeOneTimeCode
        TextContentType.Name -> UITextContentTypeName
        TextContentType.StreetAddress -> UITextContentTypeFullStreetAddress
        TextContentType.PostalCode -> UITextContentTypePostalCode
        TextContentType.CreditCardNumber -> UITextContentTypeCreditCardNumber
    }
}
