package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme

@Composable
@UiComposable
internal actual fun BirchNativeView(
    modifier: ComposeModifier,
    theme: BirchTheme?,
    deviceTheme: DeviceTheme,
    slots: Map<String, @Composable @UiComposable () -> Unit>,
    content: @Composable @BirchComposable () -> Unit,
) {
    BirchDirectContent(
        modifier = modifier,
        theme = theme,
        deviceTheme = deviceTheme,
        slots = slots,
        content = content,
    )
}

internal actual fun createNativeComposeHostSpec(
    bridgedLocals: Array<ProvidedValue<*>>,
    content: @Composable @UiComposable () -> Unit,
): Any = ComposeHostPayload(locals = bridgedLocals, content = content)
