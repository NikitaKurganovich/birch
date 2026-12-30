package dev.babananick.birch.ios

import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.widgets.KeyboardType
import dev.babananick.birch.core.widgets.OffsetMapping
import dev.babananick.birch.core.widgets.TextFieldBuffer
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.TransformedText
import dev.babananick.birch.core.widgets.VisualTransformations

/** Shared raw text and UTF-16 selection handling for the Apple native controls. */
internal class AppleTextFieldEditor(private val node: BirchTextFieldNode) {
    val secure: Boolean
        get() = node.visualTransformation is VisualTransformations.Password ||
            node.keyboardOptions.keyboardType == KeyboardType.Password ||
            node.keyboardOptions.keyboardType == KeyboardType.NumberPassword

    val singleLine: Boolean get() = node.singleLine || secure
    val text: String get() = displayed.text

    var selection: TextRange = TextRange.Zero
        private set

    private var raw = ""
    private var rawSelection = TextRange.Zero
    private var displayed = TransformedText("", OffsetMapping.Identity)

    fun sync() {
        reconcile(node.value, node.selection ?: rawSelection, text, selection)
    }

    fun edit(text: String, selection: TextRange?, apply: () -> Unit): Boolean {
        if (!node.enabled || node.readOnly) {
            apply()
            return false
        }

        val oldRaw = raw
        val previous = rawSelection
        val nativeSelection = selection?.coercedIn(0, text.length)
        if (text == this.text) {
            if (nativeSelection != null) recordSelection(nativeSelection)
            val next = rawSelection
            apply()
            if (next != previous) node.onSelectionChange?.invoke(next)
            return false
        }

        val previousDisplaySelection = this.selection
        val inferred = TextRange(previousDisplaySelection.max + (text.length - this.text.length))
        val edit = findDisplayEdit(this.text, text, previousDisplaySelection, nativeSelection ?: inferred)
        val mapping = displayed.offsetMapping
        var start = mapping.transformedToOriginal(edit.start).coerceIn(0, oldRaw.length)
        var end = mapping.transformedToOriginal(edit.oldEnd).coerceIn(start, oldRaw.length)
        val inserted = text.substring(edit.start, edit.newEnd)

        // A key that removes only a formatting literal deletes the adjacent raw code point.
        if (start == end && inserted.isEmpty() && previousDisplaySelection.collapsed) {
            if (edit.oldEnd == previousDisplaySelection.end && start > 0) {
                start--
                if (start > 0 && oldRaw[start].isLowSurrogate() && oldRaw[start - 1].isHighSurrogate()) start--
            } else if (edit.start == previousDisplaySelection.end && end < oldRaw.length) {
                end++
                if (end < oldRaw.length && oldRaw[end].isLowSurrogate() && oldRaw[end - 1].isHighSurrogate()) end++
            }
        }

        val candidate = oldRaw.replaceRange(start, end, inserted)
        val rawEnd = start + inserted.length
        val candidateSelection = nativeSelection ?: TextRange(edit.newEnd)
        val proposedSelection = candidateSelection.map { offset ->
            when {
                offset < edit.start -> mapping.transformedToOriginal(offset)
                offset <= edit.newEnd -> start + offset - edit.start
                else -> rawEnd + mapping.transformedToOriginal(edit.oldEnd + offset - edit.newEnd) - end
            }
        }
        val (accepted, next) = TextFieldBuffer.prepareUserEdit(
            previousText = oldRaw,
            previousSelection = previous,
            proposedText = candidate,
            proposedSelection = proposedSelection,
            inputTransformation = node.inputTransformation,
            singleLine = singleLine,
        )
        reconcile(accepted, next, text, candidateSelection)
        apply()
        val changed = accepted != oldRaw
        if (changed) node.onValueChange(accepted)
        if (next != previous && rawSelection == next && raw == accepted) {
            node.onSelectionChange?.invoke(next)
        }
        return changed
    }

    fun select(selection: TextRange) {
        if (!node.enabled) return
        val previous = rawSelection
        recordSelection(selection.coercedIn(0, text.length))
        if (rawSelection != previous) node.onSelectionChange?.invoke(rawSelection)
    }

    private fun recordSelection(selection: TextRange) {
        this.selection = selection
        rawSelection = selection.map(displayed.offsetMapping::transformedToOriginal).coercedIn(0, raw.length)
    }

    private fun reconcile(value: String, requested: TextRange, nativeText: String, nativeSelection: TextRange) {
        val transformed = if (secure) TransformedText(value, OffsetMapping.Identity)
        else node.visualTransformation.filter(value)
        displayed = if (singleLine) transformed.withoutLineBreaks() else transformed
        raw = value
        rawSelection = requested.coercedIn(0, value.length)
        val mapping = displayed.offsetMapping
        selection = if (text == nativeText &&
            nativeSelection.map(mapping::transformedToOriginal).coercedIn(0, raw.length) == rawSelection
        ) {
            nativeSelection
        } else {
            rawSelection.map(mapping::originalToTransformed).coercedIn(0, text.length)
        }
    }
}

private inline fun TextRange.map(offset: (Int) -> Int): TextRange = TextRange(offset(start), offset(end))

private data class DisplayEdit(val start: Int, val oldEnd: Int, val newEnd: Int)

private fun findDisplayEdit(old: String, next: String, previous: TextRange, current: TextRange): DisplayEdit {
    if (current.collapsed && current.end in 0..next.length) {
        val newEnd = current.end
        val oldEnd = newEnd + (old.length - next.length)
        val start = minOf(previous.min, newEnd, oldEnd)
        // Use the previous selection only when the edit could have occurred there.
        val endsAtSelection = oldEnd == previous.max && (previous.collapsed || start == previous.min)
        val forwardDeletion = previous.collapsed && newEnd == previous.end && oldEnd > newEnd
        if ((endsAtSelection || forwardDeletion) && oldEnd in 0..old.length &&
            start <= minOf(old.length, next.length) &&
            old.isCodePointBoundary(start) && next.isCodePointBoundary(start) &&
            old.isCodePointBoundary(oldEnd) && next.isCodePointBoundary(newEnd) &&
            old.regionMatches(0, next, 0, start) &&
            old.regionMatches(oldEnd, next, newEnd, next.length - newEnd)
        ) {
            return DisplayEdit(start, oldEnd, newEnd)
        }
    }
    var start = 0
    while (start < minOf(old.length, next.length) && old[start] == next[start]) start++
    if (!old.isCodePointBoundary(start) || !next.isCodePointBoundary(start)) start--

    var oldEnd = old.length
    var newEnd = next.length
    while (oldEnd > start && newEnd > start && old[oldEnd - 1] == next[newEnd - 1]) {
        oldEnd--
        newEnd--
    }
    if (!old.isCodePointBoundary(oldEnd) || !next.isCodePointBoundary(newEnd)) {
        oldEnd++
        newEnd++
    }
    return DisplayEdit(start, oldEnd, newEnd)
}

private fun String.isCodePointBoundary(offset: Int): Boolean =
    offset !in 1 until length || !this[offset].isLowSurrogate() || !this[offset - 1].isHighSurrogate()

/** Strip single-line display breaks while retaining the offsets in the controlled model. */
private fun TransformedText.withoutLineBreaks(): TransformedText {
    val breaks = "\n\r\u0085\u2028\u2029"
    if (text.none { it in breaks }) return this

    val toDisplay = IntArray(text.length + 1)
    val toOriginal = IntArray(text.length + 1)
    val sanitized = buildString(text.length) {
        for ((index, char) in text.withIndex()) {
            if (char !in breaks) append(char)
            toDisplay[index + 1] = length
            toOriginal[length] = index + 1
        }
    }
    return TransformedText(sanitized, object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int =
            toDisplay[offsetMapping.originalToTransformed(offset).coerceIn(0, text.length)]

        override fun transformedToOriginal(offset: Int): Int =
            offsetMapping.transformedToOriginal(toOriginal[offset.coerceIn(0, sanitized.length)])
    })
}
