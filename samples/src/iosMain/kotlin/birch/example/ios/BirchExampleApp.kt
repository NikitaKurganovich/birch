package birch.example.ios

import birch.example.samples.CounterApp
import birch.ios.BirchKit
import birch.ios.BirchKitHost

/**
 * Swift-facing entry point for the iOS example app.
 *
 * `CounterApp` is a `@Composable` and therefore not expressible in Objective-C,
 * so the Xcode shell (`example-ios`) calls this object instead:
 *
 * ```swift
 * let host = BirchExampleApp.shared.start()
 * view.addSubview(host.view)
 * ```
 */
public object BirchExampleApp {

    /** Composes [CounterApp] into the UIKit renderer and returns the embeddable host. */
    public fun start(): BirchKitHost = BirchKit.start { CounterApp() }
}
