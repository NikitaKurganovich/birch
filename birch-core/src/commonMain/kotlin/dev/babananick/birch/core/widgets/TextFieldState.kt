package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot

/** A directed text selection, expressed as UTF-16 offsets. */
@Immutable
public data class TextRange(
    public val start: Int,
    public val end: Int = start,
) {
    public val min: Int get() = minOf(start, end)
    public val max: Int get() = maxOf(start, end)
    public val length: Int get() = max - min
    public val collapsed: Boolean get() = start == end
    public val reversed: Boolean get() = start > end

    public fun coercedIn(minimumValue: Int, maximumValue: Int): TextRange = TextRange(
        start.coerceIn(minimumValue, maximumValue),
        end.coerceIn(minimumValue, maximumValue),
    )

    public companion object {
        public val Zero: TextRange = TextRange(0)
    }
}

/** A mutable edit with a saved text and selection for [revertAllChanges]. */
public class TextFieldBuffer(
    public val originalText: String,
    originalSelection: TextRange = TextRange(originalText.length),
) {
    private val originalSelection: TextRange = originalSelection.coercedIn(0, originalText.length)
    private var content: String = originalText

    public val length: Int get() = content.length

    public var selection: TextRange = this.originalSelection
        set(value) {
            field = value.coercedIn(0, length)
        }

    public fun asCharSequence(): CharSequence = content

    /**
     * Replaces the half-open interval [start, end). An endpoint after the replaced range shifts
     * with the following text. An endpoint inside the range moves to the end of the replacement.
     * Insertion at an endpoint moves it past the inserted text.
     */
    public fun replace(start: Int, end: Int, text: CharSequence) {
        require(start in 0..end && end <= length) { "Invalid replacement range [$start, $end) for length $length" }
        val replacementEnd = start + text.length
        val delta = replacementEnd - end
        fun moveOffset(offset: Int): Int = when {
            offset >= end -> offset + delta
            offset <= start -> offset
            else -> replacementEnd
        }
        val previousSelection = selection
        content = content.replaceRange(start, end, text)
        selection = TextRange(moveOffset(previousSelection.start), moveOffset(previousSelection.end))
    }

    public fun append(text: CharSequence) {
        replace(length, length, text)
    }

    public fun delete(start: Int, end: Int) {
        replace(start, end, "")
    }

    public fun placeCursorAtEnd() {
        selection = TextRange(length)
    }

    public fun selectAll() {
        selection = TextRange(0, length)
    }

    public fun revertAllChanges() {
        content = originalText
        selection = originalSelection
    }

    public companion object {
        /**
         * Prepares a committed user edit in raw UTF-16 coordinates. Selection endpoints are
         * clamped independently, and [revertAllChanges] restores the previous text and selection.
         * Selection-only edits bypass text filters.
         */
        public fun prepareUserEdit(
            previousText: String,
            previousSelection: TextRange,
            proposedText: String,
            proposedSelection: TextRange,
            inputTransformation: InputTransformation?,
            singleLine: Boolean,
        ): Pair<String, TextRange> {
            if (proposedText == previousText) {
                return proposedText to proposedSelection.coercedIn(0, proposedText.length)
            }
            val buffer = TextFieldBuffer(previousText, previousSelection)
            buffer.content = proposedText
            buffer.selection = proposedSelection
            inputTransformation?.let { with(it) { buffer.transformInput() } }
            if (singleLine && buffer.content != previousText) {
                with(InputTransformations.singleLine()) { buffer.transformInput() }
            }
            return buffer.content to buffer.selection
        }
    }
}

/** Observable text, selection and renderer-reported focus for a state-based text field. */
@Stable
public class TextFieldState(
    initialText: String = "",
    initialSelection: TextRange = TextRange(initialText.length),
) {
    public var text: String by mutableStateOf(initialText)
        internal set

    public var selection: TextRange by mutableStateOf(initialSelection.coercedIn(0, initialText.length))
        internal set

    public var isFocused: Boolean by mutableStateOf(false)
        internal set

    internal val focusRequester: TextFieldFocusRequester = TextFieldFocusRequester()

    /** Commits text and selection together after [block] returns successfully. */
    public fun edit(block: TextFieldBuffer.() -> Unit) {
        Snapshot.withMutableSnapshot {
            val buffer = TextFieldBuffer(text, selection)
            buffer.block()
            text = buffer.asCharSequence().toString()
            selection = buffer.selection
        }
    }

    internal fun commitText(acceptedText: String) {
        Snapshot.withMutableSnapshot {
            text = acceptedText
            selection = selection.coercedIn(0, acceptedText.length)
        }
    }

    public fun clearText() {
        edit { delete(0, length) }
    }

    public fun selectAll() {
        selection = TextRange(0, text.length)
    }

    public fun requestFocus() {
        focusRequester.requestFocus()
    }

    public fun clearFocus() {
        focusRequester.clearFocus()
    }
}

/** Signals imperative focus requests to the attached text field. */
@Stable
public class TextFieldFocusRequester {
    internal var requestFocusVersion: Int by mutableStateOf(0)
        private set

    internal var clearFocusVersion: Int by mutableStateOf(0)
        private set

    public fun requestFocus() {
        requestFocusVersion++
    }

    public fun clearFocus() {
        clearFocusVersion++
    }
}

@Composable
public fun rememberTextFieldState(
    initialText: String = "",
    initialSelection: TextRange = TextRange(initialText.length),
): TextFieldState = remember { TextFieldState(initialText, initialSelection) }
