package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReusableComposeNode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchBottomSheetNode
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchDialogNode
import dev.babananick.birch.core.BirchPopupNode
import dev.babananick.birch.core.LocalBirchDirectRenderer
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.StyleKey
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.safeArea
import dev.babananick.birch.core.ui.size

/**
 * Theme-aware defaults used by the ready-to-use slotted overlays ([AlertDialog],
 * [BottomSheet], [Popup]) and scrims when no explicit style override is provided.
 */
public object OverlayDefaults {
    private val LightForeground = Color(0xFF1B1B1Fu)
    private val DarkForeground = Color(0xFFECEFF4u)

    private fun surfaceStyle(bg: Color, fg: Color, radius: Dp, border: Color): StyleSpec = StyleSpec(
        background = SolidColor(bg),
        foreground = fg,
        cornerRadius = radius,
        borderWidth = 1.dp,
        borderColor = border,
    )

    private val LightDialogStyle = surfaceStyle(Color.White, LightForeground, 16.dp, Color(0x1F000000u))
    private val DarkDialogStyle = surfaceStyle(Color(0xFF23262Eu), DarkForeground, 16.dp, Color(0x28FFFFFFu))
    private val LightSheetStyle = surfaceStyle(Color.White, LightForeground, 20.dp, Color(0x18000000u))
    private val DarkSheetStyle = surfaceStyle(Color(0xFF23262Eu), DarkForeground, 20.dp, Color(0x22FFFFFFu))
    private val LightPopupStyle = surfaceStyle(Color.White, LightForeground, 12.dp, Color(0x22000000u))
    private val DarkPopupStyle = surfaceStyle(Color(0xFF262A33u), DarkForeground, 12.dp, Color(0x2CFFFFFFu))

    public fun scrimColor(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0x66000000u)
        DeviceTheme.Dark -> Color(0x8C000000u)
    }

    public fun dialogStyle(deviceTheme: DeviceTheme): StyleSpec =
        if (deviceTheme == DeviceTheme.Light) LightDialogStyle else DarkDialogStyle

    public fun bottomSheetStyle(deviceTheme: DeviceTheme): StyleSpec =
        if (deviceTheme == DeviceTheme.Light) LightSheetStyle else DarkSheetStyle

    public fun popupStyle(deviceTheme: DeviceTheme): StyleSpec =
        if (deviceTheme == DeviceTheme.Light) LightPopupStyle else DarkPopupStyle
}

/**
 * Default visual elements for [BottomSheet].
 */
public object BottomSheetDefaults {
    @Composable
    @BirchComposable
    public fun DragHandle(
        modifier: Modifier = Modifier,
        color: Color? = null,
    ) {
        val deviceTheme = LocalDeviceTheme.current
        val handleColor = color ?: when (deviceTheme) {
            DeviceTheme.Light -> Color(0x551B1B1Fu)
            DeviceTheme.Dark -> Color(0x55ECEFF4u)
        }
        Box(
            modifier = modifier.padding(vertical = 4.dp),
            alignment = Alignment2D.Center,
        ) {
            Spacer(
                modifier = Modifier.size(36.dp, 4.dp),
            )
            Box(
                modifier = Modifier.size(36.dp, 4.dp),
                style = style {
                    background = SolidColor(handleColor)
                    cornerRadius = 2.dp
                },
            )
        }
    }
}

@Composable
private fun slottedOverlayStyle(
    key: StyleKey,
    inline: StyleSpec?,
    fallback: (DeviceTheme) -> StyleSpec,
): StyleSpec {
    val theme = LocalBirchTheme.current
    syncResolvedTheme(theme)
    val deviceTheme = LocalDeviceTheme.current
    return inline ?: theme.style(key) ?: fallback(deviceTheme)
}

@Composable
private fun rememberDismissAdapter(onDismissRequest: () -> Unit): (OverlayDismissReason) -> Unit {
    val currentOnDismiss by rememberUpdatedState(onDismissRequest)
    return remember { { _: OverlayDismissReason -> currentOnDismiss() } }
}

@Composable
private fun rememberDeclarativeOverlayState(
    visible: Boolean,
    animation: OverlayAnimation,
): OverlayState {
    val state = rememberOverlayState(initiallyVisible = visible)
    SyncDeclarativeVisibility(visible = visible, state = state, animation = animation)
    return state
}

@Composable
private fun rememberDeclarativeBottomSheetState(
    visible: Boolean,
    detent: BottomSheetDetent,
    animation: OverlayAnimation,
): BottomSheetState {
    val state = rememberBottomSheetState(initiallyVisible = visible, initialDetent = detent)
    SyncDeclarativeDetent(detent = detent, state = state)
    SyncDeclarativeVisibility(visible = visible, state = state, animation = animation)
    return state
}

private fun wrapOverlayContent(
    style: StyleSpec,
    content: @Composable @BirchComposable () -> Unit,
): @Composable @BirchComposable () -> Unit = {
    ProvideContainerContentStyle(foreground = style.foreground, textStyle = style.textStyle, content = content)
}

// ---------------------------------------------------------------------------
// Dialogs
// ---------------------------------------------------------------------------

/**
 * Bare, unstyled dialog overlay backed by native platform presentation where
 * available (`<dialog>` on Web, Compose `Dialog`, `UIViewController`/`.fullScreenCover`
 * on iOS; GTK renders a custom top-layer surface).
 *
 * Supplies zero forced surface chrome (`style ?: StyleSpec()`), giving callers full
 * control over appearance and layout. Use [AlertDialog] for a ready-to-use slotted dialog.
 */
@Composable
@BirchComposable
public fun BasicDialog(
    state: OverlayState,
    onDismissRequest: (OverlayDismissReason) -> Unit = { state.dismiss(it) },
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    OverlayTransitionDriver(
        state = state,
        defaultAnimation = animation,
        onVisibilityChanged = onVisibilityChanged,
    )
    if (!state.isMounted) return

    val effectiveStyle = style ?: StyleSpec.Empty
    val effectiveAnimation = state.activeAnimation
    val wrappedContent = wrapOverlayContent(effectiveStyle, content)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Dialog(
            presented = state.targetVisible,
            animationProgress = state.progress,
            animation = effectiveAnimation,
            onDismissRequest = onDismissRequest,
            properties = properties,
            modifier = modifier,
            style = effectiveStyle,
            content = wrappedContent,
        )
        return
    }

    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchDialogNode, BirchApplier>(
        factory = { factory.dialog() },
        update = {
            set(state.targetVisible) { this.presented = it }
            set(state.progress) { this.animationProgress = it }
            set(effectiveAnimation) { this.animation = it }
            set(onDismissRequest) { this.onDismissRequest = it }
            set(properties.dismissOnOutsideClick) { this.dismissOnOutsideClick = it }
            set(properties.dismissOnEscape) { this.dismissOnEscape = it }
            set(properties.scrimColor) { this.scrimColor = it }
            set(properties.alignment) { this.alignment = it }
            set(properties.modal) { this.modal = it }
            set(modifier) { this.modifier = it }
            set(effectiveStyle) { this.style = it }
        },
        content = wrappedContent,
    )
}

/**
 * Declarative `visible`-driven overload for [BasicDialog].
 */
@Composable
@BirchComposable
public fun BasicDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val state = rememberDeclarativeOverlayState(visible, animation)
    val dismissAdapter = rememberDismissAdapter(onDismissRequest)
    BasicDialog(
        state = state,
        onDismissRequest = dismissAdapter,
        modifier = modifier,
        properties = properties,
        animation = animation,
        onVisibilityChanged = onVisibilityChanged,
        style = style,
        content = content,
    )
}

/**
 * Ready-to-use slotted dialog with themed card surface and optional [icon], [title],
 * [text], [dismissButton], and required [confirmButton] slots.
 */
@Composable
@BirchComposable
public fun AlertDialog(
    state: OverlayState,
    confirmButton: @Composable @BirchComposable () -> Unit,
    onDismissRequest: (OverlayDismissReason) -> Unit = { state.dismiss(it) },
    modifier: Modifier = Modifier,
    dismissButton: (@Composable @BirchComposable () -> Unit)? = null,
    icon: (@Composable @BirchComposable () -> Unit)? = null,
    title: (@Composable @BirchComposable () -> Unit)? = null,
    text: (@Composable @BirchComposable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
) {
    val surfaceStyle = slottedOverlayStyle(
        key = DefaultStyleKeys.Dialog,
        inline = style,
        fallback = OverlayDefaults::dialogStyle,
    )
    BasicDialog(
        state = state,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        properties = properties,
        animation = animation,
        onVisibilityChanged = onVisibilityChanged,
        style = surfaceStyle,
    ) {
        AlertDialogSlotsContent(
            icon = icon,
            title = title,
            text = text,
            dismissButton = dismissButton,
            confirmButton = confirmButton,
        )
    }
}

/**
 * Declarative `visible`-driven overload for [AlertDialog].
 */
@Composable
@BirchComposable
public fun AlertDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    confirmButton: @Composable @BirchComposable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable @BirchComposable () -> Unit)? = null,
    icon: (@Composable @BirchComposable () -> Unit)? = null,
    title: (@Composable @BirchComposable () -> Unit)? = null,
    text: (@Composable @BirchComposable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
) {
    val state = rememberDeclarativeOverlayState(visible, animation)
    val dismissAdapter = rememberDismissAdapter(onDismissRequest)
    AlertDialog(
        state = state,
        confirmButton = confirmButton,
        onDismissRequest = dismissAdapter,
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        properties = properties,
        animation = animation,
        onVisibilityChanged = onVisibilityChanged,
        style = style,
    )
}

@Composable
@BirchComposable
private fun AlertDialogSlotsContent(
    icon: (@Composable @BirchComposable () -> Unit)?,
    title: (@Composable @BirchComposable () -> Unit)?,
    text: (@Composable @BirchComposable () -> Unit)?,
    dismissButton: (@Composable @BirchComposable () -> Unit)?,
    confirmButton: @Composable @BirchComposable () -> Unit,
) {
    Column(
        modifier = Modifier.padding(24.dp),
        arrangement = Arrangement.spacedBy(16.dp),
        alignment = Alignment.Fill,
    ) {
        if (icon != null) {
            Box(alignment = Alignment2D.Center) {
                icon()
            }
        }
        if (title != null) {
            Box(alignment = if (icon != null) Alignment2D.Center else Alignment2D.CenterStart) {
                title()
            }
        }
        if (text != null) {
            Column(arrangement = Arrangement.spacedBy(8.dp)) {
                text()
            }
        }
        Row(
            arrangement = Arrangement.spacedBy(8.dp),
            alignment = Alignment.Center,
        ) {
            Spacer(modifier = Modifier.grow(1f))
            if (dismissButton != null) {
                dismissButton()
            }
            confirmButton()
        }
    }
}

// ---------------------------------------------------------------------------
// Bottom Sheets
// ---------------------------------------------------------------------------

/**
 * Bare, unstyled bottom sheet backed by native platform sheet presentation where
 * available (`ModalBottomSheet` on Android/CMP, `<dialog>` sheet on Web,
 * `UISheetPresentationController`/`.sheet` on iOS; GTK renders a custom
 * bottom-aligned top-layer surface).
 *
 * Supplies zero forced chrome (`style ?: StyleSpec()`). Use [BottomSheet] for
 * themed sheet chrome and `dragHandle` / `header` / `content` / `footer` slots.
 */
@Composable
@BirchComposable
public fun BasicBottomSheet(
    state: BottomSheetState,
    onDismissRequest: (OverlayDismissReason) -> Unit = { state.dismiss(it) },
    modifier: Modifier = Modifier,
    properties: BottomSheetProperties = BottomSheetProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    OverlayTransitionDriver(
        state = state,
        defaultAnimation = animation,
        onVisibilityChanged = onVisibilityChanged,
    )
    if (!state.isMounted) return

    val effectiveStyle = style ?: StyleSpec.Empty
    val effectiveAnimation = state.activeAnimation
    val wrappedContent = wrapOverlayContent(effectiveStyle, content)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.BottomSheet(
            presented = state.targetVisible,
            animationProgress = state.progress,
            animation = effectiveAnimation,
            detent = state.detent,
            onDismissRequest = onDismissRequest,
            properties = properties,
            modifier = modifier,
            style = effectiveStyle,
            content = wrappedContent,
        )
        return
    }

    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchBottomSheetNode, BirchApplier>(
        factory = { factory.bottomSheet() },
        update = {
            set(state.targetVisible) { this.presented = it }
            set(state.progress) { this.animationProgress = it }
            set(effectiveAnimation) { this.animation = it }
            set(state.detent) { this.detent = it }
            set(properties.allowedDetents) { this.allowedDetents = it }
            set(properties.dismissOnSwipe) { this.dismissOnSwipe = it }
            set(properties.showNativeDragHandle) { this.showNativeDragHandle = it }
            set(onDismissRequest) { this.onDismissRequest = it }
            set(properties.dismissOnOutsideClick) { this.dismissOnOutsideClick = it }
            set(properties.dismissOnEscape) { this.dismissOnEscape = it }
            set(properties.scrimColor) { this.scrimColor = it }
            set(modifier) { this.modifier = it }
            set(effectiveStyle) { this.style = it }
        },
        content = wrappedContent,
    )
}

/**
 * Declarative `visible`-driven overload for [BasicBottomSheet].
 */
@Composable
@BirchComposable
public fun BasicBottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    detent: BottomSheetDetent = BottomSheetDetent.FitContent,
    properties: BottomSheetProperties = BottomSheetProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val state = rememberDeclarativeBottomSheetState(visible, detent, animation)
    val dismissAdapter = rememberDismissAdapter(onDismissRequest)
    BasicBottomSheet(
        state = state,
        onDismissRequest = dismissAdapter,
        modifier = modifier,
        properties = properties,
        animation = animation,
        onVisibilityChanged = onVisibilityChanged,
        style = style,
        content = content,
    )
}

/**
 * Ready-to-use slotted bottom sheet with themed surface chrome and optional
 * [dragHandle], [header], [footer], plus main [content].
 */
@Composable
@BirchComposable
public fun BottomSheet(
    state: BottomSheetState,
    onDismissRequest: (OverlayDismissReason) -> Unit = { state.dismiss(it) },
    modifier: Modifier = Modifier,
    properties: BottomSheetProperties = BottomSheetProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    dragHandle: (@Composable @BirchComposable () -> Unit)? = { BottomSheetDefaults.DragHandle() },
    header: (@Composable @BirchComposable () -> Unit)? = null,
    footer: (@Composable @BirchComposable () -> Unit)? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val surfaceStyle = slottedOverlayStyle(
        key = DefaultStyleKeys.BottomSheet,
        inline = style,
        fallback = OverlayDefaults::bottomSheetStyle,
    )
    BasicBottomSheet(
        state = state,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        properties = properties,
        animation = animation,
        onVisibilityChanged = onVisibilityChanged,
        style = surfaceStyle,
    ) {
        BottomSheetSlotsContent(
            dragHandle = if (properties.showNativeDragHandle) null else dragHandle,
            header = header,
            footer = footer,
            content = content,
        )
    }
}

/**
 * Declarative `visible`-driven overload for [BottomSheet].
 */
@Composable
@BirchComposable
public fun BottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    detent: BottomSheetDetent = BottomSheetDetent.FitContent,
    properties: BottomSheetProperties = BottomSheetProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    dragHandle: (@Composable @BirchComposable () -> Unit)? = { BottomSheetDefaults.DragHandle() },
    header: (@Composable @BirchComposable () -> Unit)? = null,
    footer: (@Composable @BirchComposable () -> Unit)? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val state = rememberDeclarativeBottomSheetState(visible, detent, animation)
    val dismissAdapter = rememberDismissAdapter(onDismissRequest)
    BottomSheet(
        state = state,
        onDismissRequest = dismissAdapter,
        modifier = modifier,
        properties = properties,
        animation = animation,
        onVisibilityChanged = onVisibilityChanged,
        style = style,
        dragHandle = dragHandle,
        header = header,
        footer = footer,
        content = content,
    )
}

@Composable
@BirchComposable
private fun BottomSheetSlotsContent(
    dragHandle: (@Composable @BirchComposable () -> Unit)?,
    header: (@Composable @BirchComposable () -> Unit)?,
    footer: (@Composable @BirchComposable () -> Unit)?,
    content: @Composable @BirchComposable () -> Unit,
) {
    Column(
        modifier = Modifier
            .safeArea(top = false, bottom = true, start = true, end = true)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        arrangement = Arrangement.spacedBy(12.dp),
        alignment = Alignment.Fill,
    ) {
        if (dragHandle != null) {
            Box(alignment = Alignment2D.Center) {
                dragHandle()
            }
        }
        if (header != null) {
            Column(arrangement = Arrangement.spacedBy(6.dp)) {
                header()
            }
        }
        Column(arrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
        if (footer != null) {
            Column(arrangement = Arrangement.spacedBy(8.dp)) {
                footer()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Popups
// ---------------------------------------------------------------------------

/**
 * Bare, unstyled popup overlay backed by native platform popover/popup primitives
 * where available (Compose `Popup`, HTML top-layer `popover="manual"`,
 * `GtkPopover`/`.popover`).
 *
 * Supplies zero forced chrome (`style ?: StyleSpec()`). Use [Popup] for themed chrome and slots.
 */
@Composable
@BirchComposable
public fun BasicPopup(
    state: OverlayState,
    onDismissRequest: (OverlayDismissReason) -> Unit = { state.dismiss(it) },
    alignment: Alignment2D = Alignment2D.Center,
    offsetX: Dp = Dp.Zero,
    offsetY: Dp = Dp.Zero,
    modifier: Modifier = Modifier,
    properties: PopupProperties = PopupProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    OverlayTransitionDriver(
        state = state,
        defaultAnimation = animation,
        onVisibilityChanged = onVisibilityChanged,
    )
    if (!state.isMounted) return

    val effectiveStyle = style ?: StyleSpec.Empty
    val effectiveAnimation = state.activeAnimation
    val wrappedContent = wrapOverlayContent(effectiveStyle, content)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Popup(
            presented = state.targetVisible,
            animationProgress = state.progress,
            animation = effectiveAnimation,
            alignment = alignment,
            offsetX = offsetX,
            offsetY = offsetY,
            onDismissRequest = onDismissRequest,
            properties = properties,
            modifier = modifier,
            style = effectiveStyle,
            content = wrappedContent,
        )
        return
    }

    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchPopupNode, BirchApplier>(
        factory = { factory.popup() },
        update = {
            set(state.targetVisible) { this.presented = it }
            set(state.progress) { this.animationProgress = it }
            set(effectiveAnimation) { this.animation = it }
            set(alignment) { this.alignment = it }
            set(offsetX) { this.offsetX = it }
            set(offsetY) { this.offsetY = it }
            set(properties.focusable) { this.focusable = it }
            set(onDismissRequest) { this.onDismissRequest = it }
            set(properties.dismissOnOutsideClick) { this.dismissOnOutsideClick = it }
            set(properties.dismissOnEscape) { this.dismissOnEscape = it }
            set(properties.scrimColor) { this.scrimColor = it }
            set(modifier) { this.modifier = it }
            set(effectiveStyle) { this.style = it }
        },
        content = wrappedContent,
    )
}

/**
 * Declarative `visible`-driven overload for [BasicPopup].
 */
@Composable
@BirchComposable
public fun BasicPopup(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    alignment: Alignment2D = Alignment2D.Center,
    offsetX: Dp = Dp.Zero,
    offsetY: Dp = Dp.Zero,
    modifier: Modifier = Modifier,
    properties: PopupProperties = PopupProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val state = rememberDeclarativeOverlayState(visible, animation)
    val dismissAdapter = rememberDismissAdapter(onDismissRequest)
    BasicPopup(
        state = state,
        onDismissRequest = dismissAdapter,
        alignment = alignment,
        offsetX = offsetX,
        offsetY = offsetY,
        modifier = modifier,
        properties = properties,
        animation = animation,
        onVisibilityChanged = onVisibilityChanged,
        style = style,
        content = content,
    )
}

/**
 * Ready-to-use slotted popup with themed surface chrome and optional [header] and [footer] slots.
 */
@Composable
@BirchComposable
public fun Popup(
    state: OverlayState,
    onDismissRequest: (OverlayDismissReason) -> Unit = { state.dismiss(it) },
    alignment: Alignment2D = Alignment2D.Center,
    offsetX: Dp = Dp.Zero,
    offsetY: Dp = Dp.Zero,
    modifier: Modifier = Modifier,
    properties: PopupProperties = PopupProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    header: (@Composable @BirchComposable () -> Unit)? = null,
    footer: (@Composable @BirchComposable () -> Unit)? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val surfaceStyle = slottedOverlayStyle(
        key = DefaultStyleKeys.Popup,
        inline = style,
        fallback = OverlayDefaults::popupStyle,
    )
    BasicPopup(
        state = state,
        onDismissRequest = onDismissRequest,
        alignment = alignment,
        offsetX = offsetX,
        offsetY = offsetY,
        modifier = modifier,
        properties = properties,
        animation = animation,
        onVisibilityChanged = onVisibilityChanged,
        style = surfaceStyle,
    ) {
        PopupSlotsContent(
            header = header,
            footer = footer,
            content = content,
        )
    }
}

/**
 * Declarative `visible`-driven overload for [Popup].
 */
@Composable
@BirchComposable
public fun Popup(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    alignment: Alignment2D = Alignment2D.Center,
    offsetX: Dp = Dp.Zero,
    offsetY: Dp = Dp.Zero,
    modifier: Modifier = Modifier,
    properties: PopupProperties = PopupProperties(),
    animation: OverlayAnimation = OverlayAnimation.PlatformDefault,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    header: (@Composable @BirchComposable () -> Unit)? = null,
    footer: (@Composable @BirchComposable () -> Unit)? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val state = rememberDeclarativeOverlayState(visible, animation)
    val dismissAdapter = rememberDismissAdapter(onDismissRequest)
    Popup(
        state = state,
        onDismissRequest = dismissAdapter,
        alignment = alignment,
        offsetX = offsetX,
        offsetY = offsetY,
        modifier = modifier,
        properties = properties,
        animation = animation,
        onVisibilityChanged = onVisibilityChanged,
        style = style,
        header = header,
        footer = footer,
        content = content,
    )
}

@Composable
@BirchComposable
private fun PopupSlotsContent(
    header: (@Composable @BirchComposable () -> Unit)?,
    footer: (@Composable @BirchComposable () -> Unit)?,
    content: @Composable @BirchComposable () -> Unit,
) {
    Column(
        modifier = Modifier.padding(16.dp),
        arrangement = Arrangement.spacedBy(10.dp),
        alignment = Alignment.Fill,
    ) {
        if (header != null) {
            Column(arrangement = Arrangement.spacedBy(4.dp)) {
                header()
            }
        }
        Column(arrangement = Arrangement.spacedBy(6.dp)) {
            content()
        }
        if (footer != null) {
            Row(
                arrangement = Arrangement.spacedBy(8.dp),
                alignment = Alignment.Center,
            ) {
                Spacer(modifier = Modifier.grow(1f))
                footer()
            }
        }
    }
}
