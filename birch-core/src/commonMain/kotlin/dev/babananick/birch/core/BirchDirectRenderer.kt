package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import dev.babananick.birch.core.image.ContentScale
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.lazy.LazyItemProvider
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.BottomSheetProperties
import dev.babananick.birch.core.widgets.BoxScope
import dev.babananick.birch.core.widgets.DialogProperties
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformation
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.PopupProperties
import dev.babananick.birch.core.widgets.TextFieldBuffer
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.VisualTransformation

/**
 * Optional fast-path renderer that executes Birch widgets directly against an
 * enclosing declarative runtime (such as Compose Multiplatform's `UiApplier`)
 * instead of emitting [BirchNode] instances into [BirchApplier].
 */
public interface BirchDirectRenderer {
    @Composable
    @BirchComposable
    public fun Box(
        modifier: Modifier,
        alignment: Alignment2D,
        style: StyleSpec,
        content: @Composable @BirchComposable BoxScope.() -> Unit,
    )

    @Composable
    @BirchComposable
    public fun Column(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    @BirchComposable
    public fun Row(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    /**
     * Horizontal flow with wrapping. Default renders as [Row]; renderers with
     * native flow support override. [crossAxisSpacing] separates wrapped lines.
     */
    @Composable
    @BirchComposable
    public fun FlowRow(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        crossAxisSpacing: Dp,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        Row(modifier, arrangement, alignment, style, content)
    }

    /**
     * Vertical flow with wrapping. Default renders as [Column]; renderers with
     * native flow support override. [crossAxisSpacing] separates wrapped columns.
     */
    @Composable
    @BirchComposable
    public fun FlowColumn(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        crossAxisSpacing: Dp,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        Column(modifier, arrangement, alignment, style, content)
    }

    /**
     * Custom layout (`dev.babananick.birch.core.widgets.Layout`). Default throws
     * `UnsupportedOperationException`: renderers that can't measure + place
     * custom layouts must not silently invent placements; override to support
     * custom measure/place (Compose renderers map to `Layout`).
     */
    @Composable
    @BirchComposable
    public fun Layout(
        modifier: Modifier,
        measurePolicy: LayoutPolicy,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "BirchDirectRenderer"} does not support custom Layout.",
        )
    }

    @Composable
    @BirchComposable
    public fun ScrollableColumn(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    @BirchComposable
    public fun LazyList(
        orientation: Orientation,
        modifier: Modifier,
        state: LazyListState,
        arrangement: Arrangement,
        alignment: Alignment,
        overscan: Int,
        estimatedItemSize: Dp,
        style: StyleSpec,
        itemProvider: LazyItemProvider,
    )

    @Composable
    @BirchComposable
    public fun Text(
        text: String,
        modifier: Modifier,
        textStyle: TextStyle,
        style: StyleSpec,
    )

    /**
     * Emits a bare editing leaf. For committed text edits while [enabled] and writable, use
     * [TextFieldBuffer.prepareUserEdit] with [inputTransformation] and [singleLine]. Reconcile
     * display text and selection before invoking [onValueChange], then [onSelectionChange],
     * for the respective changes in raw UTF-16 coordinates. Sync programmatic changes to
     * [value] and [selection] without filtering or dispatching callbacks.
     */
    @Composable
    @BirchComposable
    public fun TextField(
        value: String,
        onValueChange: (String) -> Unit,
        modifier: Modifier,
        style: StyleSpec,
        enabled: Boolean,
        readOnly: Boolean,
        isError: Boolean,
        singleLine: Boolean,
        minLines: Int,
        maxLines: Int,
        textStyle: TextStyle,
        keyboardOptions: KeyboardOptions,
        onImeAction: (ImeAction) -> Boolean,
        inputTransformation: InputTransformation?,
        visualTransformation: VisualTransformation,
        placeholder: String?,
        placeholderColor: Color?,
        cursorColor: Color?,
        selectionColor: Color?,
        contentDescription: String?,
        selection: TextRange?,
        onSelectionChange: ((TextRange) -> Unit)?,
        onFocusChanged: (Boolean) -> Unit,
        requestFocusVersion: Int,
        clearFocusVersion: Int,
    ) {
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "BirchDirectRenderer"} does not support TextField.",
        )
    }

    @Composable
    @BirchComposable
    public fun Button(
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    @BirchComposable
    public fun Switch(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    )

    @Composable
    @BirchComposable
    public fun Checkbox(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    )

    @Composable
    @BirchComposable
    public fun RadioButton(
        selected: Boolean,
        onClick: (() -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    )

    @Composable
    @BirchComposable
    public fun Spacer(modifier: Modifier)

    @Composable
    @BirchComposable
    public fun Host(
        modifier: Modifier,
        style: StyleSpec,
        spec: Any?,
    )

    @Composable
    @BirchComposable
    public fun Dialog(
        presented: Boolean,
        animationProgress: Float,
        animation: OverlayAnimation,
        onDismissRequest: ((OverlayDismissReason) -> Unit)?,
        properties: DialogProperties,
        modifier: Modifier,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {}

    @Composable
    @BirchComposable
    public fun BottomSheet(
        presented: Boolean,
        animationProgress: Float,
        animation: OverlayAnimation,
        detent: BottomSheetDetent,
        onDismissRequest: ((OverlayDismissReason) -> Unit)?,
        properties: BottomSheetProperties,
        modifier: Modifier,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {}

    @Composable
    @BirchComposable
    public fun Popup(
        presented: Boolean,
        animationProgress: Float,
        animation: OverlayAnimation,
        alignment: Alignment2D,
        offsetX: Dp,
        offsetY: Dp,
        onDismissRequest: ((OverlayDismissReason) -> Unit)?,
        properties: PopupProperties,
        modifier: Modifier,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {}
    /**
     * Image leaf rendered with the platform's native image view. Default no-op
     * so existing renderers remain source-compatible; Compose renderers emit a
     * native `Image`.
     */
    @Composable
    @BirchComposable
    public fun Image(
        source: ImageSource,
        modifier: Modifier,
        contentScale: ContentScale,
        contentDescription: String?,
        style: StyleSpec,
        networkEngine: ImageNetworkEngine?,
    ) {}

}

/**
 * Active direct renderer when composing inside an enclosing declarative toolkit
 * (`BirchView` with `ComposeDirect`), or `null` when targeting [BirchApplier].
 */
public val LocalBirchDirectRenderer: ProvidableCompositionLocal<BirchDirectRenderer?> =
    staticCompositionLocalOf { null }
