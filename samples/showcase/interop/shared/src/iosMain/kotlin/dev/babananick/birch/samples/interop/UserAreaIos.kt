package dev.babananick.birch.samples.interop

import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.interop.BirchScreenHandle
import dev.babananick.birch.ios.BirchIosHost
import dev.babananick.birch.ios.BirchKit
import dev.babananick.birch.ios.swiftui.SwiftUIBridge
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
