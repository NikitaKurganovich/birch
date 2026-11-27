package birch.showcase.interop.ios

import birch.core.style.BirchTheme
import birch.core.style.DeviceTheme
import birch.interop.BirchScreenHandle
import birch.ios.BirchIosHost
import birch.ios.BirchKit
import birch.ios.BirchKitHost
import birch.ios.swiftui.SwiftUIBridge
import birch.samples.interop.UserAreaEvents
import birch.samples.interop.UserAreaIos
import birch.samples.interop.UserAreaProps
import birch.showcase.interop.InteropShowcaseApp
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