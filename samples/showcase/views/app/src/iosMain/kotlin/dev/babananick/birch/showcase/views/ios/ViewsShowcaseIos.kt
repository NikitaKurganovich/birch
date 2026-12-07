package dev.babananick.birch.showcase.views.ios

import dev.babananick.birch.ios.BirchKit
import dev.babananick.birch.ios.BirchKitHost
import dev.babananick.birch.showcase.views.ViewsShowcaseApp
import platform.UIKit.UIViewController

public object ViewsShowcaseIos {
    public fun start(): BirchKitHost = BirchKit.start { ViewsShowcaseApp() }

    public fun viewController(): UIViewController = BirchKit.viewController { ViewsShowcaseApp() }
}
