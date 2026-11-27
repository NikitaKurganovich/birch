package birch.showcase.views.ios

import birch.ios.BirchKit
import birch.ios.BirchKitHost
import birch.showcase.views.ViewsShowcaseApp
import platform.UIKit.UIViewController

public object ViewsShowcaseIos {
    public fun start(): BirchKitHost = BirchKit.start { ViewsShowcaseApp() }

    public fun viewController(): UIViewController = BirchKit.viewController { ViewsShowcaseApp() }
}
