package birch.showcase.interop.ios

import birch.ios.BirchKit
import birch.ios.BirchKitHost
import birch.showcase.interop.InteropShowcaseApp
import platform.UIKit.UIViewController

public object InteropShowcaseIos {
    public fun start(): BirchKitHost = BirchKit.start { InteropShowcaseApp() }

    public fun viewController(): UIViewController = BirchKit.viewController { InteropShowcaseApp() }
}
