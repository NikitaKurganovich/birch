package dev.babananick.birch.web

import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.KeyboardCapitalization
import dev.babananick.birch.core.widgets.KeyboardType
import dev.babananick.birch.core.widgets.OffsetMapping
import dev.babananick.birch.core.widgets.TextContentType
import dev.babananick.birch.core.widgets.TextFieldBuffer
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.TransformedText
import dev.babananick.birch.core.widgets.VisualTransformations
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.InputEvent
import org.w3c.dom.events.KeyboardEvent

internal class DomTextFieldNode(override val domPeer: DomPeer) : BirchTextFieldNode(), DomWidgetNode {
    override val el: HTMLElement get() = domPeer.el

    private var raw = ""
    private var displayed = TransformedText("", OffsetMapping.Identity)
    private var rawSelection = TextRange.Zero
    private var beforeInputSelection: TextRange? = null
    private var lastDispatchedValue: String? = null
    private var isApplyingFromKotlin = false
    private var isComposing = false
    private var hasCompositionStart = false
    private var composingInputType = ""
    private var deferredSync = false
    private var focused = false
    private var active = false
    private var disposed = false
    private var lastFocusRequest = 0
    private var lastBlurRequest = 0

    private val listeners: Map<String, (Event) -> Unit> = mapOf(
        "beforeinput" to { event ->
            if (acceptsEdits && !isComposing && (event as? InputEvent)?.isComposing != true) {
                beforeInputSelection = el.readSelection()
            }
        },
        "input" to { event ->
            if (acceptsEdits) {
                if ((event as? InputEvent)?.isComposing == true) {
                    isComposing = true
                    composingInputType = textInputType(event)
                } else if (!hasCompositionStart) {
                    val inputType = textInputType(event)
                    if (isComposing) finishComposition(inputType) else acceptInput(inputType)
                }
            }
        },
        "compositionstart" to {
            if (acceptsEdits) {
                beforeInputSelection = el.readSelection()
                isComposing = true
                hasCompositionStart = true
            }
        },
        "compositionend" to { finishComposition() },
        "keydown" to { event ->
            val key = event as? KeyboardEvent
            if (acceptsEdits && !isComposing && key?.key == "Enter" && !key.isComposing &&
                key.keyCode != 229 && !event.defaultPrevented
            ) {
                val action = keyboardOptions.imeAction
                if (action != ImeAction.None && onImeAction?.invoke(action) == true) {
                    event.preventDefault()
                }
            }
        },
        "focus" to { if (!isApplyingFromKotlin) reportFocus(true) },
        "blur" to {
            if (!isApplyingFromKotlin) {
                finishComposition()
                reportFocus(false)
            }
        },
        "select" to { reportSelection() },
        "selectionchange" to { reportSelection() },
        "keyup" to { reportSelection() },
        "pointerup" to { reportSelection() },
    )

    private val acceptsEdits: Boolean get() = active && !isApplyingFromKotlin && enabled && !readOnly

    private inline fun applyFromKotlin(block: () -> Unit) {
        val wasApplying = isApplyingFromKotlin
        isApplyingFromKotlin = true
        try {
            block()
        } finally {
            isApplyingFromKotlin = wasApplying
        }
    }

    private fun attachListeners() {
        for ((type, callback) in listeners) el.addEventListener(type, callback)
    }

    private fun detachListeners() {
        for ((type, callback) in listeners) el.removeEventListener(type, callback)
    }

    private fun reportFocus(value: Boolean) {
        if (focused == value) return
        focused = value
        onFocusChanged?.invoke(value)
    }

    private fun reportSelection() {
        if (!active || !enabled || isApplyingFromKotlin || isComposing || el.editorValue != displayed.text) return
        val next = el.readSelection()?.map(displayed.offsetMapping::transformedToOriginal)
            ?.coercedIn(0, raw.length) ?: return
        if (next == rawSelection) return
        rawSelection = next
        onSelectionChange?.invoke(next)
    }

    private fun finishComposition(inputType: String = "") {
        if (!active || isApplyingFromKotlin) return
        val commit = isComposing || el.editorValue != displayed.text
        isComposing = false
        hasCompositionStart = false
        val editType = inputType.ifEmpty { composingInputType }
        composingInputType = ""
        val beforeCommit = raw
        if (commit && acceptsEdits) acceptInput(editType)
        if (deferredSync) {
            if (raw == beforeCommit) sync()
            else sync(raw, rawSelection)
        }
    }

    private fun acceptInput(inputType: String) {
        val nativeText = el.editorValue
        val nativeSelection = el.readSelection()
        val previousSelection = beforeInputSelection
        beforeInputSelection = null
        if (nativeText == displayed.text) {
            reportSelection()
            return
        }

        val edit = findDisplayEdit(displayed.text, nativeText, previousSelection, nativeSelection)
        val oldRaw = raw
        val mapping = displayed.offsetMapping
        val oldSelection = previousSelection?.map(mapping::transformedToOriginal)
            ?.coercedIn(0, oldRaw.length) ?: rawSelection
        var start = mapping.transformedToOriginal(edit.start).coerceIn(0, oldRaw.length)
        var end = mapping.transformedToOriginal(edit.oldEnd).coerceIn(start, oldRaw.length)
        val inserted = nativeText.substring(edit.start, edit.newEnd)

        // Deleting a formatting character should delete the neighboring raw character.
        if (start == end && inserted.isEmpty() && edit.oldEnd > edit.start) {
            if (inputType == "deleteContentBackward" && start > 0) {
                start--
                if (start > 0 && oldRaw[start].isLowSurrogate() && oldRaw[start - 1].isHighSurrogate()) start--
            } else if (inputType == "deleteContentForward" && end < oldRaw.length) {
                if (end + 1 < oldRaw.length && oldRaw[end].isHighSurrogate() && oldRaw[end + 1].isLowSurrogate()) end++
                end++
            }
        }

        val candidate = oldRaw.replaceRange(start, end, inserted)
        val rawEnd = start + inserted.length
        val nextSelection = (nativeSelection ?: TextRange(edit.newEnd)).map { offset ->
            when {
                offset < edit.start -> mapping.transformedToOriginal(offset)
                offset <= edit.newEnd -> start + offset - edit.start
                else -> rawEnd + mapping.transformedToOriginal(edit.oldEnd + offset - edit.newEnd) - end
            }
        }
        val (accepted, acceptedSelection) = TextFieldBuffer.prepareUserEdit(
            previousText = oldRaw,
            previousSelection = oldSelection,
            proposedText = candidate,
            proposedSelection = nextSelection,
            inputTransformation = inputTransformation,
            singleLine = el is HTMLInputElement,
        )

        val selectionChanged = acceptedSelection != rawSelection
        applyFromKotlin { reconcile(accepted, acceptedSelection) }
        if (accepted != oldRaw) {
            lastDispatchedValue = accepted
            onValueChange(accepted)
        }
        if (selectionChanged) {
            onSelectionChange?.invoke(acceptedSelection)
        }
    }

    private fun secureInput(): Boolean =
        visualTransformation is VisualTransformations.Password ||
            keyboardOptions.keyboardType == KeyboardType.Password ||
            keyboardOptions.keyboardType == KeyboardType.NumberPassword

    private fun reconcile(text: String, requestedSelection: TextRange?) {
        val previousSelection = rawSelection
        val transformed = if (el.getAttribute("type") == "password") TransformedText(text, OffsetMapping.Identity)
        else visualTransformation.filter(text)
        val next = transformed.forEditor(el)
        val selection = requestedSelection?.coercedIn(0, text.length)
        val changed = el.editorValue != next.text
        // Skip no-op assignments to preserve the browser's caret, scroll position and undo stack.
        if (changed) el.editorValue = next.text

        raw = text
        displayed = next
        val current = el.readSelection()?.map(next.offsetMapping::transformedToOriginal)?.coercedIn(0, text.length)
        rawSelection = selection ?: (if (changed) previousSelection else current ?: previousSelection)
            .coercedIn(0, text.length)
        if (changed || current != rawSelection) {
            el.writeSelection(rawSelection.map(next.offsetMapping::originalToTransformed))
        }
    }

    private fun sync(desiredText: String = value, requestedSelection: TextRange? = selection) {
        if (!active) return
        if (isComposing) {
            deferredSync = true
            return
        }

        val focusBefore = el.matches(":focus")
        val nativeSelection = if (el.editorValue == displayed.text) {
            el.readSelection()?.map(displayed.offsetMapping::transformedToOriginal)
        } else null
        val echoedSelection = if (value == lastDispatchedValue) rawSelection else null
        val targetSelection = requestedSelection ?: nativeSelection ?: echoedSelection
        val expectedInput = singleLine || secureInput()
        val replaced = expectedInput != (el is HTMLInputElement)
        applyFromKotlin {
            if (replaced) {
                detachListeners()
                domPeer.replaceElement(document.createElement(if (expectedInput) "input" else "textarea") as HTMLElement)
                attachListeners()
            }
            syncAttributes()
            domPeer.applyStyle(style, textStyle)
            domPeer.applyModifier(resolvedModifier)
            syncLineSizing()
            syncColor("caret-color", cursorColor)
            syncColor("--_birch-placeholder", placeholderColor)
            syncColor("--_birch-selection", selectionColor)
            el.setOptionalAttribute("data-birch-selection", if (selectionColor != null) "" else null)

            reconcile(desiredText, targetSelection)
            if (desiredText == value) lastDispatchedValue = null
            if (replaced && focusBefore && enabled) el.focus()
            if (!enabled && focusBefore) el.blur()
        }
        deferredSync = false
        reportFocus(el.matches(":focus"))
        syncFocusRequest()
    }

    private fun syncColor(property: String, color: Color?) {
        if (color == null) domPeer.clear(property) else domPeer.set(property, cssColor(color))
    }

    private fun syncLineSizing() {
        val autoSize = el is HTMLTextAreaElement &&
            !resolvedModifier.hasExplicitHeight && resolvedModifier.growWeight <= 0f
        el.setOptionalAttribute("data-birch-field-autosize", if (autoSize) "" else null)
        if (autoSize) {
            domPeer.set("--_birch-field-min-height", "${minLines.coerceAtLeast(1)}lh")
        } else {
            domPeer.clear("--_birch-field-min-height")
        }
        if (autoSize && maxLines != Int.MAX_VALUE) {
            domPeer.set("--_birch-field-max-height", "${maxLines}lh")
        } else {
            domPeer.clear("--_birch-field-max-height")
        }
    }

    private fun syncAttributes() {
        val options = keyboardOptions
        val type = options.keyboardType
        val inputMode = when (type) {
            KeyboardType.Number, KeyboardType.NumberPassword -> "numeric"
            KeyboardType.Decimal -> "decimal"
            KeyboardType.Phone -> "tel"
            KeyboardType.Uri -> "url"
            KeyboardType.Email -> "email"
            KeyboardType.Search -> "search"
            else -> "text"
        }
        if (el is HTMLInputElement) {
            val inputType = when {
                secureInput() -> "password"
                type in NativeInputTypes -> inputMode
                else -> "text"
            }
            el.setOptionalAttribute("type", inputType)
        } else {
            el.setOptionalAttribute("rows", minLines.coerceAtLeast(1).toString())
        }
        el.setOptionalAttribute("inputmode", inputMode)
        val hint = when (options.imeAction) {
            ImeAction.Default, ImeAction.None -> "enter"
            else -> options.imeAction.name.lowercase()
        }
        el.setOptionalAttribute("enterkeyhint", hint)
        val capitalization = when (options.capitalization) {
            KeyboardCapitalization.None -> "none"
            else -> options.capitalization.name.lowercase()
        }
        el.setOptionalAttribute("autocapitalize", capitalization)
        el.setOptionalAttribute("autocorrect", options.autoCorrect?.let { if (it) "on" else "off" })
        el.setOptionalAttribute("spellcheck", options.spellCheck?.toString())
        el.setOptionalAttribute("autocomplete", options.contentType?.autocompleteToken())
        el.setOptionalAttribute("placeholder", placeholder)
        el.setOptionalAttribute("aria-label", contentDescription)
        el.setOptionalAttribute("aria-invalid", if (isError) "true" else null)
        el.setOptionalAttribute("disabled", if (enabled) null else "")
        el.setOptionalAttribute("readonly", if (readOnly) "" else null)
    }

    internal fun syncFocusRequest() {
        if (!active || !isElementConnected(el)) return
        val request = requestFocusVersion != 0 && lastFocusRequest != requestFocusVersion
        val clear = clearFocusVersion != 0 && lastBlurRequest != clearFocusVersion
        lastFocusRequest = requestFocusVersion
        lastBlurRequest = clearFocusVersion
        if (clear) el.blur()
        else if (request && enabled) el.focus()
    }

    override fun onInserted() {
        if (disposed) return
        if (!active) {
            active = true
            attachListeners()
        }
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
        detachListeners()
        applyFromKotlin { el.blur() }
        beforeInputSelection = null
        isComposing = false
        hasCompositionStart = false
        composingInputType = ""
        deferredSync = false
        lastDispatchedValue = null
        reportFocus(false)
    }

    override fun onDeactivate() {
        deactivate()
        super.onDeactivate()
    }

    private fun disposePeer() {
        if (disposed) return
        disposed = true
        deactivate()
        onValueChange = {}
        onSelectionChange = null
        onFocusChanged = null
        onImeAction = null
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }
}

private val NativeInputTypes = setOf(KeyboardType.Phone, KeyboardType.Uri, KeyboardType.Email, KeyboardType.Search)

private fun TextContentType.autocompleteToken(): String = when (this) {
    TextContentType.None -> "off"
    TextContentType.Username -> "username"
    TextContentType.Password -> "current-password"
    TextContentType.NewPassword -> "new-password"
    TextContentType.EmailAddress -> "email"
    TextContentType.PhoneNumber -> "tel"
    TextContentType.OneTimeCode -> "one-time-code"
    TextContentType.Name -> "name"
    TextContentType.StreetAddress -> "street-address"
    TextContentType.PostalCode -> "postal-code"
    TextContentType.CreditCardNumber -> "cc-number"
}

private fun HTMLElement.setOptionalAttribute(name: String, value: String?) {
    val previous = getAttribute(name)
    if (value == previous) return
    if (value == null) removeAttribute(name) else setAttribute(name, value)
}

private var HTMLElement.editorValue: String
    get() = when (this) {
        is HTMLInputElement -> value
        else -> (this as HTMLTextAreaElement).value
    }
    set(next) {
        when (this) {
            is HTMLInputElement -> value = next
            else -> (this as HTMLTextAreaElement).value = next
        }
    }

private fun HTMLElement.readSelection(): TextRange? = when (this) {
    is HTMLInputElement -> directedSelection(selectionStart, selectionEnd, selectionDirection)
    else -> (this as HTMLTextAreaElement).let {
        directedSelection(it.selectionStart, it.selectionEnd, it.selectionDirection)
    }
}

private fun directedSelection(start: Int?, end: Int?, direction: String?): TextRange? {
    if (start == null || end == null) return null
    return if (direction == "backward") TextRange(end, start) else TextRange(start, end)
}

private fun HTMLElement.writeSelection(range: TextRange) {
    val direction = if (range.reversed) "backward" else "forward"
    when (this) {
        is HTMLInputElement -> {
            // HTML email fields expose no selection API.
            if (selectionStart != null) setSelectionRange(range.min, range.max, direction)
        }
        else -> (this as HTMLTextAreaElement).setSelectionRange(range.min, range.max, direction)
    }
}

private inline fun TextRange.map(offset: (Int) -> Int): TextRange = TextRange(offset(start), offset(end))

private data class DisplayEdit(val start: Int, val oldEnd: Int, val newEnd: Int)

private fun findDisplayEdit(
    old: String,
    next: String,
    previous: TextRange?,
    current: TextRange?,
): DisplayEdit {
    if (previous != null && current != null && current.collapsed) {
        val newEnd = current.end
        val oldEnd = newEnd + old.length - next.length
        val start = minOf(previous.min, newEnd, oldEnd)
        // Prefer the actual edit location when repeated text admits multiple equivalent deltas.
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

/** Map across browser newline sanitization without mutating the controlled raw value. */
private fun TransformedText.forEditor(el: HTMLElement): TransformedText {
    val input = el is HTMLInputElement
    val trim = input && el.getAttribute("type").let { it == "email" || it == "url" }
    val start = if (trim) text.indexOfFirst { it !in AsciiWhitespace }.let { if (it < 0) text.length else it } else 0
    val end = if (trim) maxOf(start, text.indexOfLast { it !in AsciiWhitespace } + 1) else text.length
    if (start == 0 && end == text.length && '\r' !in text && (!input || '\n' !in text)) return this

    val before = IntArray(text.length + 1)
    val after = IntArray(text.length + 1)
    val sanitized = buildString {
        for ((index, char) in text.withIndex()) {
            val keep = index in start until end && when (char) {
                '\n' -> !input
                '\r' -> !input && text.getOrNull(index + 1) != '\n'
                else -> true
            }
            if (keep) append(if (char == '\r') '\n' else char)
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

private const val AsciiWhitespace = " \t\n\r\u000C"
