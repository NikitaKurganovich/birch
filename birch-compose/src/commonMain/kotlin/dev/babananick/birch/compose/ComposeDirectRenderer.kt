@file:Suppress("COMPOSE_APPLIER_CALL_MISMATCH", "COMPOSE_APPLIER_PARAMETER_MISMATCH")

package dev.babananick.birch.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box as ComposeBox
import androidx.compose.foundation.layout.FlowColumn as ComposeFlowColumn
import androidx.compose.foundation.layout.FlowRow as ComposeFlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults as MaterialBottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.painter.BitmapPainter
import dev.babananick.birch.core.image.ContentScale
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.image.fetchRemoteImageBytes
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp as composeDp
import androidx.compose.ui.window.Dialog as ComposeDialog
import androidx.compose.ui.window.DialogProperties as ComposeDialogProperties
import androidx.compose.ui.window.Popup as ComposePopup
import androidx.compose.ui.window.PopupProperties as ComposePopupProperties
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchDirectRenderer
import dev.babananick.birch.core.LocalBirchDirectRenderer
import dev.babananick.birch.core.lazy.LazyItemProvider
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.resolveTextColor
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier as BirchModifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.resolve
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.BottomSheetProperties
import dev.babananick.birch.core.widgets.BoxScope
import dev.babananick.birch.core.widgets.DialogProperties
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformation
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayDefaults
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.PopupProperties
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.VisualTransformation
import dev.babananick.birch.core.widgets.hasTextFieldTapToFocus
import dev.babananick.birch.core.widgets.requestTextFieldFocusOnTap
import dev.babananick.birch.core.widgets.resolveVisualTransform
import dev.babananick.birch.interop.BirchNativeSlotSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal class ComposeHostPayload(
    val locals: Array<ProvidedValue<*>>,
    val content: @Composable @UiComposable () -> Unit,
)

/**
 * Direct `UiApplier` renderer shared across Android, Desktop JVM, iOS, and Web
 * when Birch executes inside [BirchView] with [BirchRenderMode.ComposeDirect].
 */
internal object ComposeDirectRenderer : BirchDirectRenderer {

    @Composable
    @BirchComposable
    override fun Box(
        modifier: BirchModifier,
        alignment: Alignment2D,
        style: StyleSpec,
        content: @Composable @BirchComposable BoxScope.() -> Unit,
    ) {
        BirchBoxLayout(
            modifier = birchBoxModifier(modifier, style),
            alignment = alignment,
        ) {
            BoxScopeInstance.content()
        }
    }

    @Composable
    @BirchComposable
    override fun Column(
        modifier: BirchModifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val tapToFocus = if (modifier.hasTextFieldTapToFocus) {
            val currentModifier by rememberUpdatedState(modifier)
            ComposeModifier.pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    if (waitForUpOrCancellation() != null) currentModifier.requestTextFieldFocusOnTap()
                }
            }
        } else {
            ComposeModifier
        }
        BirchLinearLayout(
            isVertical = true,
            arrangement = arrangement,
            alignment = alignment,
            modifier = birchBoxModifier(modifier, style).then(tapToFocus),
            content = content,
        )
    }

    @Composable
    @BirchComposable
    override fun Row(
        modifier: BirchModifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        BirchLinearLayout(
            isVertical = false,
            arrangement = arrangement,
            alignment = alignment,
            modifier = birchBoxModifier(modifier, style),
            content = content,
        )
    }

    @Composable
    @BirchComposable
    override fun FlowRow(
        modifier: BirchModifier,
        arrangement: Arrangement,
        alignment: Alignment,
        crossAxisSpacing: Dp,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val mainGap = (arrangement as? Arrangement.SpacedBy)?.space?.toComposeDp()
            ?: 0.composeDp
        ComposeFlowRow(
            modifier = birchBoxModifier(modifier, style),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(mainGap),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(crossAxisSpacing.toComposeDp()),
            itemVerticalAlignment = when (alignment) {
                Alignment.Center -> androidx.compose.ui.Alignment.CenterVertically
                Alignment.End -> androidx.compose.ui.Alignment.Bottom
                Alignment.Start, Alignment.Fill -> androidx.compose.ui.Alignment.Top
            },
            content = { content() },
        )
    }

    @Composable
    @BirchComposable
    override fun FlowColumn(
        modifier: BirchModifier,
        arrangement: Arrangement,
        alignment: Alignment,
        crossAxisSpacing: Dp,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val mainGap = (arrangement as? Arrangement.SpacedBy)?.space?.toComposeDp()
            ?: 0.composeDp
        ComposeFlowColumn(
            modifier = birchBoxModifier(modifier, style),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(mainGap),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(crossAxisSpacing.toComposeDp()),
            itemHorizontalAlignment = when (alignment) {
                Alignment.Center -> androidx.compose.ui.Alignment.CenterHorizontally
                Alignment.End -> androidx.compose.ui.Alignment.End
                Alignment.Start, Alignment.Fill -> androidx.compose.ui.Alignment.Start
            },
            content = { content() },
        )
    }


    @Composable
    @BirchComposable
    override fun Layout(
        modifier: BirchModifier,
        measurePolicy: dev.babananick.birch.core.layout.LayoutPolicy,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val resolved = modifier.resolve()
        val scrollable = resolved.scrollable
        if (scrollable != null) {
            require(scrollable == Orientation.Vertical) {
                "ScrollableLayout currently supports Orientation.Vertical only"
            }
        }
        val layoutModifier = ComposeModifier
            .birchChildLayoutData(resolved)
            .then(visualLayer(resolved, style))
            .then(resolved.toComposeSizeModifier())
            .then(style.paintModifier())
            .let { if (scrollable != null) it.verticalScroll(rememberScrollState()) else it }
            .then(resolved.toComposeInsetModifier())

        BirchCustomLayout(
            modifier = layoutModifier,
            measurePolicy = measurePolicy,
            content = { content() },
        )
    }

    @Composable
    @BirchComposable
    override fun ScrollableColumn(
        modifier: BirchModifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val resolved = modifier.resolve()
        val scrollModifier = ComposeModifier
            .birchChildLayoutData(resolved)
            .then(visualLayer(resolved, style))
            .then(resolved.toComposeSizeModifier())
            .then(style.paintModifier())
            .verticalScroll(rememberScrollState())
            .then(resolved.toComposeInsetModifier())

        BirchLinearLayout(
            isVertical = true,
            arrangement = arrangement,
            alignment = alignment,
            modifier = scrollModifier,
            isScrollable = true,
            content = content,
        )
    }

    @Composable
    @BirchComposable
    override fun LazyList(
        orientation: Orientation,
        modifier: BirchModifier,
        state: LazyListState,
        arrangement: Arrangement,
        alignment: Alignment,
        overscan: Int,
        estimatedItemSize: Dp,
        style: StyleSpec,
        itemProvider: LazyItemProvider,
    ) {
        ComposeDirectLazyList(
            orientation = orientation,
            modifier = modifier,
            state = state,
            arrangement = arrangement,
            alignment = alignment,
            estimatedItemSize = estimatedItemSize,
            style = style,
            itemProvider = itemProvider,
        )
    }

    @Composable
    @BirchComposable
    override fun Text(
        text: String,
        modifier: BirchModifier,
        textStyle: TextStyle,
        style: StyleSpec,
    ) {
        val effectiveTextStyle = style.textStyle?.merge(textStyle) ?: textStyle
        val resolvedColor = resolveTextColor(textStyle, style)?.toComposeColor()
            ?: ComposeColor.Unspecified
        Text(
            text = text,
            modifier = birchBoxModifier(modifier, style),
            style = effectiveTextStyle.toComposeTextStyle().copy(color = resolvedColor),
        )
    }

    @Composable
    @BirchComposable
    override fun TextField(
        value: String,
        onValueChange: (String) -> Unit,
        modifier: BirchModifier,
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
        ComposeTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = birchBoxModifier(modifier, style),
            enabled = enabled,
            readOnly = readOnly,
            isError = isError,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = textStyle.toComposeTextStyle(),
            keyboardOptions = keyboardOptions,
            onImeAction = onImeAction,
            inputTransformation = inputTransformation,
            visualTransformation = visualTransformation,
            placeholder = placeholder,
            placeholderColor = placeholderColor?.toComposeColor(),
            cursorColor = cursorColor?.toComposeColor(),
            selectionColor = selectionColor?.toComposeColor(),
            contentDescription = contentDescription,
            selection = selection,
            onSelectionChange = onSelectionChange,
            onFocusChanged = onFocusChanged,
            requestFocusVersion = requestFocusVersion,
            clearFocusVersion = clearFocusVersion,
        )
    }

    @Composable
    @BirchComposable
    override fun Button(
        onClick: () -> Unit,
        modifier: BirchModifier,
        enabled: Boolean,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val resolved = modifier.resolve()
        val background = backgroundBrush(style)
        val buttonShape = style.cornerRadius?.let {
            RoundedCornerShape(it.toComposeDp())
        } ?: ButtonDefaults.shape
        val customPadding = resolved.contentPaddingOrNull()
        val brushBackground = background?.takeIf { it !is SolidColor }

        val resolvedContentColor = style.foreground?.toComposeColor()
            ?: MaterialTheme.colorScheme.onPrimary

        Button(
            onClick = {
                if (enabled) onClick()
            },
            enabled = enabled,
            modifier = ComposeModifier
                .birchChildLayoutData(resolved)
                .then(visualLayer(resolved, style))
                .then(resolved.toComposeSizeModifier())
                .then(resolved.toComposeSafeAreaModifier())
                .then(
                    if (brushBackground != null) {
                        ComposeModifier.background(brushBackground, buttonShape)
                    } else {
                        ComposeModifier
                    },
                ),
            shape = buttonShape,
            contentPadding = customPadding ?: ButtonDefaults.ContentPadding,
            border = style.borderWidth
                ?.takeIf { it.value > 0f }
                ?.let {
                    BorderStroke(
                        width = it.toComposeDp(),
                        color = style.borderColor?.toComposeColor() ?: ComposeColor.Transparent,
                    )
                },
            colors = ButtonDefaults.buttonColors(
                containerColor = when {
                    brushBackground != null -> ComposeColor.Transparent
                    background is SolidColor -> background.value
                    else -> MaterialTheme.colorScheme.primary
                },
                contentColor = resolvedContentColor,
            ),
        ) {
            content()
        }
    }

    @Composable
    @BirchComposable
    override fun Switch(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: BirchModifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        val fg = style.foreground?.toComposeColor()
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = birchBoxModifier(modifier, style),
            enabled = enabled,
            colors = if (fg != null) {
                SwitchDefaults.colors(checkedTrackColor = fg)
            } else {
                SwitchDefaults.colors()
            },
        )
    }

    @Composable
    @BirchComposable
    override fun Checkbox(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: BirchModifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        val fg = style.foreground?.toComposeColor()
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = birchBoxModifier(modifier, style),
            enabled = enabled,
            colors = if (fg != null) {
                CheckboxDefaults.colors(checkedColor = fg)
            } else {
                CheckboxDefaults.colors()
            },
        )
    }

    @Composable
    @BirchComposable
    override fun RadioButton(
        selected: Boolean,
        onClick: (() -> Unit)?,
        modifier: BirchModifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        val fg = style.foreground?.toComposeColor()
        RadioButton(
            selected = selected,
            onClick = onClick,
            modifier = birchBoxModifier(modifier, style),
            enabled = enabled,
            colors = if (fg != null) {
                RadioButtonDefaults.colors(selectedColor = fg)
            } else {
                RadioButtonDefaults.colors()
            },
        )
    }

    @Composable
    @BirchComposable
    override fun Spacer(modifier: BirchModifier) {
        val resolved = modifier.resolve()
        Spacer(
            modifier = ComposeModifier
                .birchChildLayoutData(resolved)
                .then(resolved.toComposeSizeModifier())
                .then(resolved.toComposeInsetModifier()),
        )
    }

    @Composable
    @BirchComposable
    override fun Host(
        modifier: BirchModifier,
        style: StyleSpec,
        spec: Any?,
    ) {
        when (spec) {
            is ComposeHostPayload -> {
                BirchBoxLayout(
                    modifier = birchBoxModifier(modifier, style, isForeignHost = true),
                    alignment = Alignment2D.TopStart,
                ) {
                    CompositionLocalProvider(
                        LocalBirchDirectRenderer provides null,
                        *spec.locals,
                    ) {
                        spec.content()
                    }
                }
            }
            is BirchNativeSlotSpec -> {
                val slotContent = LocalNativeSlots.current[spec.name] ?: return
                BirchBoxLayout(
                    modifier = birchBoxModifier(modifier, style, isForeignHost = true),
                    alignment = Alignment2D.TopStart,
                ) {
                    CompositionLocalProvider(
                        LocalBirchDirectRenderer provides null,
                    ) {
                        slotContent()
                    }
                }
            }
        }
    }

    @Composable
    @BirchComposable
    override fun Dialog(
        presented: Boolean,
        animationProgress: Float,
        animation: OverlayAnimation,
        onDismissRequest: ((OverlayDismissReason) -> Unit)?,
        properties: DialogProperties,
        modifier: BirchModifier,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val deviceTheme = LocalDeviceTheme.current
        val visual = animation.resolveVisualTransform(
            progress = animationProgress,
            defaultInitialScale = 0.92f,
        )
        val rawScrim = properties.scrimColor ?: OverlayDefaults.scrimColor(deviceTheme)
        val effectiveScrim = if (properties.modal) {
            rawScrim.copy(alpha = rawScrim.alpha * visual.alpha).toComposeColor()
        } else {
            ComposeColor.Transparent
        }
        val resolved = modifier.resolve()
        val surfaceModifier = ComposeModifier
            .then(visualLayer(resolved, style))
            .graphicsLayer {
                alpha *= visual.alpha
                scaleX *= visual.scale
                scaleY *= visual.scale
                translationY = visual.slideYFraction * size.height
            }
            .then(resolved.toComposeSizeModifier())
            .then(style.paintModifier())
            .then(resolved.toComposeInsetModifier())
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )

        ComposeDialog(
            onDismissRequest = {
                onDismissRequest?.invoke(OverlayDismissReason.EscapeOrBack)
            },
            properties = ComposeDialogProperties(
                dismissOnBackPress = properties.dismissOnEscape,
                // Outside-click dismissal is handled by the scrim overlay below
                // to emit OverlayDismissReason.OutsideClick precisely.
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
            ),
        ) {
            ComposeBox(
                modifier = ComposeModifier
                    .fillMaxSize()
                    .background(effectiveScrim)
                    .padding(16.composeDp),
                contentAlignment = properties.alignment.toComposeAlignment(),
            ) {
                if (properties.modal && properties.dismissOnOutsideClick) {
                    ComposeBox(
                        modifier = ComposeModifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
                                },
                            ),
                    )
                }
                BirchLinearLayout(
                    isVertical = true,
                    arrangement = Arrangement.Start,
                    alignment = Alignment.Fill,
                    modifier = surfaceModifier,
                    content = content,
                )
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    @BirchComposable
    override fun BottomSheet(
        presented: Boolean,
        animationProgress: Float,
        animation: OverlayAnimation,
        detent: BottomSheetDetent,
        onDismissRequest: ((OverlayDismissReason) -> Unit)?,
        properties: BottomSheetProperties,
        modifier: BirchModifier,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val deviceTheme = LocalDeviceTheme.current
        val skipPartial = detent != BottomSheetDetent.Half &&
            BottomSheetDetent.Half !in properties.allowedDetents
        val sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = skipPartial,
            confirmValueChange = { next ->
                if (next == SheetValue.Hidden) properties.dismissOnSwipe else true
            },
        )
        LaunchedEffect(presented) {
            if (!presented && sheetState.isVisible) {
                try {
                    sheetState.hide()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                }
            }
        }
        LaunchedEffect(presented, detent) {
            if (presented) {
                try {
                    when (detent) {
                        BottomSheetDetent.Half -> if (sheetState.hasPartiallyExpandedState) {
                            sheetState.partialExpand()
                        }
                        BottomSheetDetent.Expanded -> sheetState.expand()
                        BottomSheetDetent.FitContent -> Unit
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                }
            }
        }

        val nativeChrome = properties.showNativeDragHandle
        val containerColor = if (nativeChrome) {
            (style.background as? Paint.Solid)?.color?.toComposeColor()
                ?: MaterialTheme.colorScheme.surface
        } else {
            ComposeColor.Transparent
        }
        val sheetShape = if (nativeChrome) {
            RoundedCornerShape((style.cornerRadius ?: dev.babananick.birch.core.ui.Dp(20f)).toSafeNonNegativeComposeDp())
        } else {
            RectangleShape
        }
        val scrimColor = (properties.scrimColor ?: OverlayDefaults.scrimColor(deviceTheme)).toComposeColor()

        val detentModifier = when (detent) {
            BottomSheetDetent.Expanded -> ComposeModifier.fillMaxWidth().fillMaxHeight(0.9f)
            BottomSheetDetent.Half -> ComposeModifier.fillMaxWidth().fillMaxHeight(0.5f)
            BottomSheetDetent.FitContent -> ComposeModifier.fillMaxWidth()
        }
        val resolved = modifier.resolve()
        val contentModifier = ComposeModifier
            .then(detentModifier)
            .then(visualLayer(resolved, style))
            .then(resolved.toComposeSizeModifier())
            .then(if (nativeChrome) ComposeModifier else style.paintModifier())
            .then(resolved.toComposeInsetModifier())

        ModalBottomSheet(
            onDismissRequest = {
                onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
            },
            sheetState = sheetState,
            sheetGesturesEnabled = properties.dismissOnSwipe,
            shape = sheetShape,
            containerColor = containerColor,
            tonalElevation = 0.composeDp,
            scrimColor = scrimColor,
            dragHandle = if (nativeChrome) {
                { MaterialBottomSheetDefaults.DragHandle() }
            } else {
                null
            },
            properties = ModalBottomSheetProperties(
                shouldDismissOnBackPress = properties.dismissOnEscape,
                shouldDismissOnClickOutside = properties.dismissOnOutsideClick,
            ),
        ) {
            BirchLinearLayout(
                isVertical = true,
                arrangement = Arrangement.Start,
                alignment = Alignment.Fill,
                modifier = contentModifier,
                content = content,
            )
        }
    }

    @Composable
    @BirchComposable
    override fun Popup(
        presented: Boolean,
        animationProgress: Float,
        animation: OverlayAnimation,
        alignment: Alignment2D,
        offsetX: Dp,
        offsetY: Dp,
        onDismissRequest: ((OverlayDismissReason) -> Unit)?,
        properties: PopupProperties,
        modifier: BirchModifier,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        val density = LocalDensity.current
        val offsetPx = with(density) {
            IntOffset(
                x = if (offsetX.isSpecified && offsetX.value.isFinite()) offsetX.toComposeDp().roundToPx() else 0,
                y = if (offsetY.isSpecified && offsetY.value.isFinite()) offsetY.toComposeDp().roundToPx() else 0,
            )
        }
        val visual = animation.resolveVisualTransform(
            progress = animationProgress,
            defaultInitialScale = 0.95f,
        )
        val resolved = modifier.resolve()
        val popupModifier = ComposeModifier
            .then(visualLayer(resolved, style))
            .graphicsLayer {
                alpha *= visual.alpha
                scaleX *= visual.scale
                scaleY *= visual.scale
                translationY = visual.slideYFraction * size.height
            }
            .then(resolved.toComposeSizeModifier())
            .then(style.paintModifier())
            .then(resolved.toComposeInsetModifier())

        ComposePopup(
            alignment = alignment.toComposeAlignment(),
            offset = offsetPx,
            onDismissRequest = {
                onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
            },
            properties = ComposePopupProperties(
                focusable = properties.focusable,
                dismissOnBackPress = properties.dismissOnEscape,
                dismissOnClickOutside = properties.dismissOnOutsideClick,
            ),
        ) {
            BirchLinearLayout(
                isVertical = true,
                arrangement = Arrangement.Start,
                alignment = Alignment.Fill,
                modifier = popupModifier,
                content = content,
            )
        }
    }

    @Composable
    @BirchComposable
    override fun Image(
        source: ImageSource,
        modifier: BirchModifier,
        contentScale: ContentScale,
        contentDescription: String?,
        style: StyleSpec,
        networkEngine: ImageNetworkEngine?,
    ) {
        val resolved: Painter? = if (source is ImageSource.PlatformHandle) {
            platformHandlePainter(source.handle)
        } else {
            val asyncPainter by produceState<Painter?>(initialValue = null, source, networkEngine) {
                value = try {
                    resolveImagePainter(source, networkEngine)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
            }
            asyncPainter
        }
        val boxModifier = birchBoxModifier(modifier, style)
        if (resolved != null) {
            androidx.compose.foundation.Image(
                painter = resolved,
                contentDescription = contentDescription,
                modifier = boxModifier,
                contentScale = contentScale.toComposeContentScale(),
            )
        } else {
            androidx.compose.foundation.layout.Spacer(modifier = boxModifier)
        }
    }

    private val BoxScopeInstance: BoxScope = BoxScope()
}

/**
 * Reads raw bytes of a local image file for [ImageSource.LocalFile].
 * Returns `null` when the platform can't read local storage (browser) or the
 * file is missing; callers render no pixels.
 */
internal expect fun readLocalImageFile(path: String): ByteArray?

/** Resolves a platform-native image handle (Android `@DrawableRes Int`/`Bitmap`/`Drawable`, Skia `Image`, ...) to a [Painter]. */
@Composable
internal expect fun platformHandlePainter(handle: Any): Painter?

private suspend fun resolveImagePainter(source: ImageSource, engine: ImageNetworkEngine?): Painter? = when (source) {
    is ImageSource.Bytes -> withContext(imageDecodeDispatcher) {
        decodeImageBitmap(source.bytes)?.let { BitmapPainter(it) }
    }
    is ImageSource.LocalFile -> withContext(imageDecodeDispatcher) {
        readLocalImageFile(source.path)?.let { bytes -> decodeImageBitmap(bytes)?.let { BitmapPainter(it) } }
    }
    is ImageSource.Remote -> {
        val bytes = fetchRemoteImageBytes(source, engine)
        withContext(imageDecodeDispatcher) {
            decodeImageBitmap(bytes)?.let { BitmapPainter(it) }
        }
    }
    // Platform handles are resolved earlier via platformHandlePainter in Image().
    is ImageSource.PlatformHandle -> null
}

private fun ContentScale.toComposeContentScale(): androidx.compose.ui.layout.ContentScale = when (this) {
    ContentScale.Fit -> androidx.compose.ui.layout.ContentScale.Fit
    ContentScale.Crop -> androidx.compose.ui.layout.ContentScale.Crop
    ContentScale.FillBounds -> androidx.compose.ui.layout.ContentScale.FillBounds
    ContentScale.Inside -> androidx.compose.ui.layout.ContentScale.Inside
    ContentScale.None -> androidx.compose.ui.layout.ContentScale.None
}

/**
 * Decodes raw encoded image bytes (PNG/JPEG/...) into a Compose [ImageBitmap].
 * Returns `null` on malformed input. Platform-native decoding per target.
 */
internal expect fun decodeImageBitmap(bytes: ByteArray): androidx.compose.ui.graphics.ImageBitmap?
