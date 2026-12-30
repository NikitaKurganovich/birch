@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.gtk

import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.ui.TextAlign
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.KeyboardCapitalization
import dev.babananick.birch.core.widgets.KeyboardType
import dev.babananick.birch.core.widgets.OffsetMapping
import dev.babananick.birch.core.widgets.TextFieldBuffer
import dev.babananick.birch.core.widgets.TextFieldDefaults
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.TransformedText
import dev.babananick.birch.core.widgets.VisualTransformations
import dev.babananick.birch.gtk.cinterop.*
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlin.math.roundToInt

internal class GtkTextFieldNode(private val ctx: GtkHostContext) : BirchTextFieldNode(), GtkWidgetNode {
    override val nodeId: Long = ctx.nextNodeId()

    private data class Control(val outer: CPointer<GtkWidget>, val editor: CPointer<GtkWidget>, val entry: Boolean)

    private var realizedControl: Control? = null
    private val control: Control
        get() {
            check(!isDisposed) { "GTK text field has been disposed" }
            return realizedControl ?: createControl(entry = singleLine || secure).also { realizedControl = it }
        }
    override val widget: CPointer<GtkWidget> get() = control.outer
    internal val editor: CPointer<GtkWidget> get() = control.editor

    override var isDisposed: Boolean = false
        private set

    private var active = false
    private var signals: COpaquePointer? = null
    private var isApplyingFromKotlin = false
    private var isComposing = false
    private var deferredSync = false
    private var focused = false
    private var lastFocusRequest = 0
    private var lastBlurRequest = 0
    private var raw = ""
    private var displayed = TransformedText("", OffsetMapping.Identity)
    private var rawSelection = TextRange.Zero
    private var displaySelection = TextRange.Zero

    private val secure: Boolean
        get() = visualTransformation is VisualTransformations.Password ||
            keyboardOptions.keyboardType == KeyboardType.Password ||
            keyboardOptions.keyboardType == KeyboardType.NumberPassword

    private val acceptsEdits: Boolean get() = active && !isApplyingFromKotlin && enabled && !readOnly

    private fun createControl(entry: Boolean): Control {
        if (entry) {
            val entryWidget = sinkWidget(birch_gtk_entry_new(), nodeId, "birch-textfield-basic")
            return Control(entryWidget, entryWidget, true)
        }
        val outer = sinkWidget(birch_gtk_scrolled_window_new(), nodeId, "birch-textfield-basic")
        val view = checkNotNull(birch_gtk_text_view_new())
        birch_gtk_widget_add_css_class(view, "birch-textfield-editor")
        birch_gtk_text_view_set_wrap_mode(view, BIRCH_GTK_WRAP_WORD_CHAR)
        birch_gtk_scrolled_window_set_policy(outer, 0, 1)
        // The scrolled window sinks and owns the text view.
        birch_gtk_scrolled_window_set_child(outer, view)
        return Control(outer, view, false)
    }

    private fun replaceControl(entry: Boolean) {
        val previousControl = control
        val old = previousControl.outer
        val nativeParent = birch_gtk_widget_get_parent(old)
        val previous = birch_gtk_widget_get_prev_sibling(old)
        val button = (parent as? GtkButtonNode)?.widget?.takeIf { it == nativeParent }
        detachSignals()
        realizedControl = createControl(entry)
        if (button != null) {
            birch_gtk_button_set_child(button, widget)
        } else if (nativeParent != null) {
            birch_gtk_widget_unparent(old)
            birch_gtk_widget_insert_after(widget, nativeParent, previous)
        }
        releaseControl(previousControl)
    }

    private fun releaseControl(removed: Control) {
        if (!removed.entry) birch_gtk_scrolled_window_set_child(removed.outer, null)
        birch_gtk_object_unref(removed.outer)
    }

    private fun attachSignals() {
        if (signals != null) return
        val ref = StableRef.create(this)
        activeStableRefs++
        signals = birch_gtk_editor_connect(
            editor, editorChanged, editorSelection, editorActivate, editorFocus, editorPreedit, editorMapped,
            ref.asCPointer(), disposeFieldRef,
        )
    }

    private fun detachSignals() {
        val bundle = signals ?: return
        signals = null
        birch_gtk_editor_disconnect(bundle)
    }

    private inline fun applyFromKotlin(block: () -> Unit) {
        val previous = isApplyingFromKotlin
        isApplyingFromKotlin = true
        try {
            block()
        } finally {
            isApplyingFromKotlin = previous
        }
    }

    private fun sync(text: String = value, requestedSelection: TextRange? = selection) {
        if (!active || isApplyingFromKotlin) return
        if (isComposing) {
            deferredSync = true
            return
        }

        val focusBefore = birch_gtk_widget_contains_focus(editor) != 0
        val current = readText()
        val keepSelection = if (current == displayed.text) rawRange(readSelection(current)) else rawSelection
        val expectEntry = singleLine || secure
        val replaced = control.entry != expectEntry
        applyFromKotlin {
            if (replaced) replaceControl(expectEntry)
            syncAttributes()
            reconcile(text, requestedSelection ?: keepSelection)
            if (replaced && focusBefore && enabled) {
                grabFocus()
            } else if (!enabled && focusBefore) {
                birch_gtk_widget_clear_focus(editor)
            }
        }
        deferredSync = false
        attachSignals()
        applyFocusRequests()
        reportFocus(birch_gtk_widget_contains_focus(editor) != 0)
        ctx.markDirty()
    }

    private fun syncAttributes() {
        val options = keyboardOptions
        val purpose = when {
            options.keyboardType == KeyboardType.NumberPassword -> BIRCH_GTK_INPUT_PURPOSE_PIN
            secure -> BIRCH_GTK_INPUT_PURPOSE_PASSWORD
            else -> when (options.keyboardType) {
                KeyboardType.Number -> BIRCH_GTK_INPUT_PURPOSE_DIGITS
                KeyboardType.Decimal -> BIRCH_GTK_INPUT_PURPOSE_NUMBER
                KeyboardType.Phone -> BIRCH_GTK_INPUT_PURPOSE_PHONE
                KeyboardType.Uri -> BIRCH_GTK_INPUT_PURPOSE_URL
                KeyboardType.Email -> BIRCH_GTK_INPUT_PURPOSE_EMAIL
                else -> BIRCH_GTK_INPUT_PURPOSE_FREE_FORM
            }
        }
        val capitalization = when (options.capitalization) {
            KeyboardCapitalization.None -> 0
            KeyboardCapitalization.Characters -> BIRCH_GTK_INPUT_HINT_UPPERCASE_CHARS
            KeyboardCapitalization.Words -> BIRCH_GTK_INPUT_HINT_UPPERCASE_WORDS
            KeyboardCapitalization.Sentences -> BIRCH_GTK_INPUT_HINT_UPPERCASE_SENTENCES
        }
        val spelling = when (options.spellCheck) {
            true -> BIRCH_GTK_INPUT_HINT_SPELLCHECK
            false -> BIRCH_GTK_INPUT_HINT_NO_SPELLCHECK
            null -> 0
        }
        val completion = if (options.autoCorrect == true) BIRCH_GTK_INPUT_HINT_WORD_COMPLETION else 0
        val hints = if (secure) {
            BIRCH_GTK_INPUT_HINT_PRIVATE or BIRCH_GTK_INPUT_HINT_NO_SPELLCHECK
        } else {
            capitalization or spelling or completion
        }
        val alignment = when (textStyle.textAlign ?: style.textStyle?.textAlign ?: TextAlign.Start) {
            TextAlign.Start -> 0f
            TextAlign.Center -> 0.5f
            TextAlign.End -> 1f
        }
        val editable = if (readOnly) 0 else 1
        if (control.entry) {
            val visible = if (secure) 0 else 1
            if (birch_gtk_entry_get_visibility(editor) != visible) birch_gtk_entry_set_visibility(editor, visible)
            birch_gtk_entry_set_placeholder(editor, placeholder)
            birch_gtk_entry_set_editable(editor, editable)
            birch_gtk_entry_set_alignment(editor, alignment)
            birch_gtk_entry_set_input_purpose(editor, purpose)
            birch_gtk_entry_set_input_hints(editor, hints)
        } else {
            birch_gtk_text_view_set_placeholder(editor, placeholder)
            birch_gtk_text_view_set_editable(editor, editable)
            birch_gtk_text_view_set_alignment(editor, alignment)
            birch_gtk_text_view_set_input_purpose(editor, purpose)
            birch_gtk_text_view_set_input_hints(editor, hints)
        }
        birch_gtk_widget_set_sensitive(widget, if (enabled) 1 else 0)
        birch_gtk_widget_set_accessible_label(editor, contentDescription ?: placeholder)
        birch_gtk_widget_set_accessible_invalid(editor, if (isError) 1 else 0)
        birch_gtk_widget_set_opacity(widget, (style.opacity ?: 1f).toDouble())
        ctx.styleSheets.setNodeRule(nodeId, buildTextFieldRuleCss(this))
    }

    private fun readText(): String {
        if (control.entry) return birch_gtk_entry_get_text(editor)?.toKString().orEmpty()
        val text = birch_gtk_text_view_get_text(editor)
        return try {
            text?.toKString().orEmpty()
        } finally {
            birch_gtk_text_free(text)
        }
    }

    private fun readSelection(text: String): TextRange = memScoped {
        val anchor = alloc<IntVar>()
        val cursor = alloc<IntVar>()
        birch_gtk_editor_get_selection(editor, anchor.ptr, cursor.ptr)
        TextRange(text.utf16Offset(anchor.value), text.utf16Offset(cursor.value))
    }

    private fun writeSelection(selection: TextRange, text: TransformedText) {
        val mapped = selection.map(text.offsetMapping::originalToTransformed)
        birch_gtk_editor_select_region(editor, text.text.codepointOffset(mapped.start), text.text.codepointOffset(mapped.end))
    }

    private fun rawRange(range: TextRange): TextRange =
        range.map(displayed.offsetMapping::transformedToOriginal).coercedIn(0, raw.length)

    private fun reconcile(text: String, requestedSelection: TextRange) {
        val display = if (secure) TransformedText(text, OffsetMapping.Identity) else visualTransformation.filter(text)
        val next = display.forGtkEditor(control.entry)
        val nextSelection = requestedSelection.coercedIn(0, text.length)
        val changed = readText() != next.text
        if (changed) {
            if (control.entry) birch_gtk_entry_set_text(editor, next.text)
            else birch_gtk_text_view_set_text(editor, next.text)
        }
        raw = text
        displayed = next
        rawSelection = nextSelection
        if (changed || rawRange(readSelection(next.text)) != nextSelection) writeSelection(nextSelection, next)
        displaySelection = readSelection(next.text)
    }

    private fun onNativeChanged() {
        if (acceptsEdits && !isComposing) acceptEdit()
    }

    private fun acceptEdit() {
        val nativeText = readText()
        if (nativeText == displayed.text) {
            onNativeSelection()
            return
        }
        val nativeSelection = readSelection(nativeText)
        val previous = rawSelection
        val oldRaw = raw
        val oldDisplay = displayed
        val mapping = oldDisplay.offsetMapping
        val previousDisplaySelection = displaySelection
        val edit = findDisplayEdit(oldDisplay.text, nativeText, previousDisplaySelection, nativeSelection)
        var start = mapping.transformedToOriginal(edit.start).coerceIn(0, oldRaw.length)
        var end = mapping.transformedToOriginal(edit.oldEnd).coerceIn(start, oldRaw.length)
        val inserted = nativeText.substring(edit.start, edit.newEnd)
        if (start == end && inserted.isEmpty() && edit.oldEnd > edit.start && previous.collapsed) {
            // A formatting separator deleted by Backspace/Delete belongs to the neighboring raw character.
            if (edit.oldEnd == previousDisplaySelection.end && start > 0) {
                start--
                if (start > 0 && oldRaw[start].isLowSurrogate() && oldRaw[start - 1].isHighSurrogate()) start--
            } else if (edit.start == previousDisplaySelection.end && end < oldRaw.length) {
                if (end + 1 < oldRaw.length && oldRaw[end].isHighSurrogate() && oldRaw[end + 1].isLowSurrogate()) end++
                end++
            }
        }

        val candidate = oldRaw.replaceRange(start, end, inserted)
        val rawEnd = start + inserted.length
        val nextSelection = nativeSelection.map { offset ->
            when {
                offset < edit.start -> mapping.transformedToOriginal(offset)
                offset <= edit.newEnd -> start + offset - edit.start
                else -> rawEnd + mapping.transformedToOriginal(edit.oldEnd + offset - edit.newEnd) - end
            }
        }
        val (accepted, acceptedSelection) = TextFieldBuffer.prepareUserEdit(
            previousText = oldRaw,
            previousSelection = previous,
            proposedText = candidate,
            proposedSelection = nextSelection,
            inputTransformation = inputTransformation,
            singleLine = control.entry,
        )
        applyFromKotlin { reconcile(accepted, acceptedSelection) }
        if (!control.entry) ctx.markDirty()
        if (accepted != oldRaw) onValueChange(accepted)
        if (active && rawSelection == acceptedSelection && acceptedSelection != previous) {
            onSelectionChange?.invoke(acceptedSelection)
        }
    }

    private fun onNativeSelection() {
        if (!active || !enabled || isApplyingFromKotlin || isComposing || readText() != displayed.text) return
        displaySelection = readSelection(displayed.text)
        val next = rawRange(displaySelection)
        if (next != rawSelection) {
            rawSelection = next
            onSelectionChange?.invoke(next)
        }
    }

    private fun onNativePreedit(composing: Boolean) {
        if (!active || isApplyingFromKotlin || isComposing == composing) return
        isComposing = composing
        if (composing) return
        val previous = raw
        if (acceptsEdits) acceptEdit()
        if (deferredSync) {
            if (raw == previous) sync() else sync(raw, rawSelection)
        }
    }

    private fun onNativeFocus(value: Boolean) {
        if (!active || isApplyingFromKotlin) return
        if (!value && isComposing) onNativePreedit(false)
        reportFocus(value)
    }

    private fun reportFocus(value: Boolean) {
        if (focused == value) return
        focused = value
        onFocusChanged?.invoke(value)
    }

    private fun grabFocus() {
        applyFromKotlin {
            birch_gtk_editor_grab_focus(editor)
        }
    }

    private fun applyFocusRequests() {
        if (!active) return
        if (requestFocusVersion == 0) lastFocusRequest = 0
        if (clearFocusVersion == 0) lastBlurRequest = 0
        if (birch_gtk_widget_get_mapped(editor) == 0) return
        val request = requestFocusVersion != lastFocusRequest
        val clear = clearFocusVersion != lastBlurRequest
        lastFocusRequest = requestFocusVersion
        lastBlurRequest = clearFocusVersion
        if (clear) birch_gtk_widget_clear_focus(editor)
        else if (request && enabled) {
            grabFocus()
            reportFocus(birch_gtk_widget_contains_focus(editor) != 0)
        }
    }

    private fun onNativeActivate(): Boolean {
        val action = keyboardOptions.imeAction
        return acceptsEdits && !isComposing && action != ImeAction.None && onImeAction?.invoke(action) == true
    }

    internal fun measureNativeOuter(maxWidth: Float = Float.POSITIVE_INFINITY): LayoutSize {
        val explicitWidth = resolvedModifier.width.takeIf { it.isSpecified }?.value
        val available = explicitWidth ?: maxWidth
        val widthBudget = available.takeIf { it.isFinite() }?.roundToInt() ?: -1
        val outer = ctx.measureGtkWidget(widget, widthBudget)
        if (control.entry) return LayoutSize(minOf(outer.width, available), outer.height)

        val rtl = birch_gtk_widget_is_rtl(widget) != 0
        val paddingX = resolvedModifier.resolvedLeft(rtl) + resolvedModifier.resolvedRight(rtl)
        val paddingY = resolvedModifier.resolvedTop + resolvedModifier.resolvedBottom
        val width = minOf(maxOf(outer.width, TextFieldDefaults.MinWidth.value + paddingX), available)
        val contentWidth = (width - paddingX).roundToInt().coerceAtLeast(1)
        val lineHeight = textStyle.lineHeight.takeIf { it.isSpecified }?.value
            ?: style.textStyle?.lineHeight?.takeIf { it.isSpecified }?.value
            ?: birch_gtk_text_view_get_line_height(editor).coerceAtLeast(1).toFloat()
        val spacing = textStyle.letterSpacing.takeIf { it.isSpecified }?.value
            ?: style.textStyle?.letterSpacing?.takeIf { it.isSpecified }?.value
            ?: 0f
        val max = maxLines.coerceAtLeast(1)
        val min = minLines.coerceIn(1, max)
        val lines = birch_gtk_text_view_count_lines(editor, displayed.text, contentWidth, spacing).coerceIn(min, max)
        val height = (lineHeight.toDouble() * lines + paddingY).coerceAtMost(Float.MAX_VALUE.toDouble()).toFloat()
        return LayoutSize(width, maxOf(outer.height, height))
    }

    override fun onInserted() {
        if (isDisposed) return
        active = true
        sync()
    }

    override fun onUpdated() = sync()

    override fun onReuse() {
        onInserted()
        super.onReuse()
    }

    private fun deactivate() {
        if (!active) return
        active = false
        detachSignals()
        realizedControl?.let { birch_gtk_widget_clear_focus(it.editor) }
        isComposing = false
        deferredSync = false
        reportFocus(false)
    }

    override fun onDeactivate() {
        deactivate()
        super.onDeactivate()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun disposePeer() {
        if (isDisposed) return
        isDisposed = true
        try {
            deactivate()
        } finally {
            onValueChange = {}
            onSelectionChange = null
            onFocusChanged = null
            onImeAction = null
            ctx.styleSheets.setNodeRule(nodeId, null)
            realizedControl?.let {
                realizedControl = null
                birch_gtk_widget_unparent(it.outer)
                releaseControl(it)
            }
        }
    }

    internal companion object {
        internal var activeStableRefs: Int = 0

        private val editorChanged = staticCFunction { ptr: COpaquePointer? ->
            ptr?.asStableRef<GtkTextFieldNode>()?.get()?.onNativeChanged()
            Unit
        }

        private val editorSelection = staticCFunction { ptr: COpaquePointer? ->
            ptr?.asStableRef<GtkTextFieldNode>()?.get()?.onNativeSelection()
            Unit
        }

        private val editorActivate = staticCFunction { ptr: COpaquePointer? ->
            if (ptr?.asStableRef<GtkTextFieldNode>()?.get()?.onNativeActivate() == true) 1 else 0
        }

        private val editorFocus = staticCFunction { value: Int, ptr: COpaquePointer? ->
            ptr?.asStableRef<GtkTextFieldNode>()?.get()?.onNativeFocus(value != 0)
            0
        }

        private val editorPreedit = staticCFunction { value: Int, ptr: COpaquePointer? ->
            ptr?.asStableRef<GtkTextFieldNode>()?.get()?.onNativePreedit(value != 0)
            0
        }

        private val editorMapped = staticCFunction { ptr: COpaquePointer? ->
            ptr?.asStableRef<GtkTextFieldNode>()?.get()?.applyFocusRequests()
            Unit
        }
    }
}

internal val disposeFieldRef = staticCFunction { ptr: COpaquePointer? ->
    if (ptr != null) {
        ptr.asStableRef<Any>().dispose()
        GtkTextFieldNode.activeStableRefs--
    }
}

private inline fun TextRange.map(offset: (Int) -> Int): TextRange = TextRange(offset(start), offset(end))

private fun String.utf16Offset(codepointOffset: Int): Int {
    var offset = 0
    var remaining = codepointOffset
    while (remaining > 0 && offset < length) {
        val pair = this[offset].isHighSurrogate() && getOrNull(offset + 1)?.isLowSurrogate() == true
        offset += if (pair) 2 else 1
        remaining--
    }
    return offset
}

private fun String.codepointOffset(utf16Offset: Int): Int {
    val limit = utf16Offset.coerceIn(0, length)
    var offset = 0
    var codepoints = 0
    while (offset < limit) {
        val pair = this[offset].isHighSurrogate() && getOrNull(offset + 1)?.isLowSurrogate() == true
        if (pair && offset + 1 == limit) break
        offset += if (pair) 2 else 1
        codepoints++
    }
    return codepoints
}

private data class DisplayEdit(val start: Int, val oldEnd: Int, val newEnd: Int)

private fun findDisplayEdit(old: String, next: String, previous: TextRange, current: TextRange): DisplayEdit {
    if (current.collapsed) {
        val newEnd = current.end
        val oldEnd = newEnd + old.length - next.length
        val start = minOf(previous.min, newEnd, oldEnd)
        // The caret disambiguates edits among repeated characters.
        if (start >= 0 && oldEnd in previous.max..old.length &&
            old.regionMatches(0, next, 0, start) &&
            old.regionMatches(oldEnd, next, newEnd, next.length - newEnd)
        ) {
            return DisplayEdit(start, oldEnd, newEnd)
        }
    }
    var start = 0
    while (start < minOf(old.length, next.length) && old[start] == next[start]) start++
    if (start > 0 && old[start - 1].isHighSurrogate()) start--
    var oldEnd = old.length
    var newEnd = next.length
    while (oldEnd > start && newEnd > start && old[oldEnd - 1] == next[newEnd - 1]) {
        oldEnd--
        newEnd--
    }
    if (oldEnd < old.length && old[oldEnd].isLowSurrogate()) {
        oldEnd++
        newEnd++
    }
    return DisplayEdit(start, oldEnd, newEnd)
}

/** GTK strings end at NUL. Keep controlled raw offsets intact while stripping unsupported display characters. */
private fun TransformedText.forGtkEditor(entry: Boolean): TransformedText {
    fun omit(char: Char): Boolean = char == '\u0000' || (entry && (char == '\r' || char == '\n'))
    if (text.none(::omit)) return this
    val before = IntArray(text.length + 1)
    val after = IntArray(text.length + 1)
    val sanitized = buildString {
        for ((index, char) in text.withIndex()) {
            if (!omit(char)) append(char)
            before[index + 1] = length
            after[length] = index + 1
        }
    }
    return TransformedText(sanitized, object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int =
            before[offsetMapping.originalToTransformed(offset).coerceIn(0, text.length)]

        override fun transformedToOriginal(offset: Int): Int =
            offsetMapping.transformedToOriginal(after[offset.coerceIn(0, sanitized.length)])
    })
}
