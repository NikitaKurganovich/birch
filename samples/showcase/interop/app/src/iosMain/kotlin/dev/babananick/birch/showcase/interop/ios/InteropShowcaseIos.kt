package dev.babananick.birch.showcase.interop.ios

import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.interop.BirchScreenHandle
import dev.babananick.birch.ios.BirchIosHost
import dev.babananick.birch.ios.BirchKit
import dev.babananick.birch.ios.BirchKitHost
import dev.babananick.birch.ios.swiftui.SwiftUIBridge
import dev.babananick.birch.samples.interop.UserAreaEvents
import dev.babananick.birch.samples.interop.UserAreaIos
import dev.babananick.birch.samples.interop.UserAreaProps
import dev.babananick.birch.showcase.interop.InteropShowcaseApp
import platform.UIKit.UIView
import platform.UIKit.UIViewController

public object InteropShowcaseIos {
    public fun start(): BirchKitHost = BirchKit.start { InteropShowcaseApp() }

    public fun viewController(): UIViewController = BirchKit.viewController { InteropShowcaseApp() }

    public fun mountUIKit(
        props: UserAreaProps,
        events: UserAreaEvents,
        theme: BirchTheme? = null,
        deviceTheme: DeviceTheme? = null,
        slots: Map<String, () -> UIView> = emptyMap(),
    ): BirchIosHost<UserAreaProps> = UserAreaIos.mountUIKit(
        props = props,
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
    ): BirchScreenHandle<UserAreaProps> = UserAreaIos.mountSwiftUI(
        bridge = bridge,
        props = props,
        events = events,
        theme = theme,
        deviceTheme = deviceTheme,
    )
}