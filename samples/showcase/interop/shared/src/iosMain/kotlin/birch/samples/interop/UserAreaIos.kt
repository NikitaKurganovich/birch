package birch.samples.interop

import birch.core.style.BirchTheme
import birch.core.style.DeviceTheme
import birch.interop.BirchScreenHandle
import birch.ios.BirchIosHost
import birch.ios.BirchKit
import birch.ios.swiftui.SwiftUIBridge
import platform.UIKit.UIView

/**
 * Swift-callable entry points for UIKit (`mountUIKit`) and Direct SwiftUI Mode (`mountSwiftUI`).
 */
public object UserAreaIos {

    public fun mountUIKit(
        props: UserAreaProps,
        events: UserAreaEvents,
        theme: BirchTheme? = null,
        deviceTheme: DeviceTheme? = null,
        slots: Map<String, () -> UIView> = emptyMap(),
    ): BirchIosHost<UserAreaProps> = BirchKit.mount(
        screen = UserAreaScreen,
        initialProps = props,
        events = events,
        theme = theme,
        deviceTheme = deviceTheme,
        slots = slots,
    )

    public fun mountSwiftUI(
        bridge: SwiftUIBridge,
        props: UserAreaProps,
        events: UserAreaEvents,
        theme: BirchTheme? = null,
        deviceTheme: DeviceTheme? = null,
    ): BirchScreenHandle<UserAreaProps> = BirchKit.mountSwiftUI(
        bridge = bridge,
        screen = UserAreaScreen,
        initialProps = props,
        events = events,
        theme = theme,
        deviceTheme = deviceTheme,
    )
}
