@file:Suppress("COMPOSE_APPLIER_CALL_MISMATCH", "COMPOSE_APPLIER_PARAMETER_MISMATCH")

package birch.samples.interop

import android.content.Context
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiComposable
import birch.android.BirchAndroidView
import birch.android.BirchScreenView
import birch.core.style.BirchTheme
import birch.core.style.DeviceTheme
import birch.interop.BirchScreenHandle

@Composable
@UiComposable
public fun UserAreaBirchView(
    props: UserAreaProps,
    events: UserAreaEvents,
    modifier: Modifier = Modifier,
    theme: BirchTheme? = null,
    deviceTheme: DeviceTheme? = null,
    slots: Map<String, @Composable @UiComposable () -> Unit> = emptyMap(),
) {
    BirchScreenView(
        screen = UserAreaScreen,
        props = props,
        events = events,
        modifier = modifier,
        theme = theme,
        deviceTheme = deviceTheme,
        slots = slots,
    )
}

public fun BirchAndroidView.mountUserArea(
    initialProps: UserAreaProps,
    events: UserAreaEvents,
    theme: BirchTheme? = null,
    deviceTheme: DeviceTheme? = null,
    slots: Map<String, @Composable @UiComposable () -> Unit> = emptyMap(),
    viewSlots: Map<String, (Context) -> View> = emptyMap(),
): BirchScreenHandle<UserAreaProps> = mount(
    screen = UserAreaScreen,
    initialProps = initialProps,
    events = events,
    theme = theme,
    deviceTheme = deviceTheme,
    slots = slots,
    viewSlots = viewSlots,
)