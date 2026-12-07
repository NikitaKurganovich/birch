package dev.babananick.birch.example.ios

import dev.babananick.birch.example.samples.CounterApp
import dev.babananick.birch.example.samples.DemoSelection
import dev.babananick.birch.ios.BirchKit
import dev.babananick.birch.ios.BirchKitHost
import dev.babananick.birch.ios.swiftui.SwiftUIBridge

/**
 * Swift-facing entry point for the iOS example app.
 *
 * `CounterApp` is a `@Composable` and therefore not expressible in Objective-C,
 * so the Xcode shell (`samples/birch/ios`) calls this object instead:
 *
 * ```swift
 * let host = BirchExampleApp.shared.start()
 * view.addSubview(host.view)
 * ```
 */
public object BirchExampleApp {

    /** Composes [CounterApp] into the UIKit renderer and returns the embeddable host. */
    public fun start(): BirchKitHost = BirchKit.start { CounterApp() }

    /**
     * Composes the shared demo gallery into the **SwiftUI** renderer
     * (`birch-swiftui/`). The bridge instance is created on the Swift side:
     *
     * ```swift
     * let bridge = BirchSwiftUIBridge()
     * let host = BirchExampleApp.shared.startSwiftUI(bridge: bridge)
     * ```
     */
    public fun startSwiftUI(bridge: SwiftUIBridge): BirchKitHost =
        BirchKit.startSwiftUI(bridge) { DemoSelection() }
}
