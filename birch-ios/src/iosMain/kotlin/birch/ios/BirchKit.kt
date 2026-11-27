@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package birch.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import birch.core.BirchComposable
import birch.core.BirchComposition
import birch.core.BirchRoot
import birch.core.FramePulseClock
import birch.core.devtools.FrameMonitor
import birch.core.style.DeviceTheme
import birch.ios.swiftui.SwiftUIBridge
import birch.ios.swiftui.SwiftUIKitWidgetFactory
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.cValue
import kotlinx.coroutines.Dispatchers
import platform.CoreGraphics.CGRect
import platform.Foundation.NSRunLoop
import platform.Foundation.NSRunLoopCommonModes
import platform.QuartzCore.CADisplayLink
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UITraitCollection
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.UIKit.navigationController
import platform.darwin.NSObject
import platform.objc.sel_registerName
import kotlin.time.TimeSource

/**
 * Birch host for UIKit apps (v1). [BirchKit.start] composes the shared UI into
 * UIKit-backed widget nodes and returns the host view for the app to embed —
 * from Swift through the exported BirchKit framework:
 *
 * ```swift
 * let birch = BirchKit.Start(rootView: window?.rootView)  // see samples/birch/ios
 * window.addSubview(...)
 * ```
 */
public object BirchKit {

    /**
     * Starts a Birch composition pumped by the iOS run loop.
     * Recomposition work runs on [Dispatchers.Main]; frames come from a
     * `CADisplayLink` attached to the main run loop.
     *
     * Hosts report the OS interface style through [LocalDeviceTheme] (ROADMAP C2):
     * the returned host observes `traitCollectionDidChange` and updates it live.
     * Applying a preset theme is the app's decision (`rememberPresetTheme`).
     */
    public fun start(content: @Composable @BirchComposable () -> Unit): BirchKitHost {
        val factory = UIKitWidgetFactory()
        val clock = DisplayLinkFrameClock()
        val deviceTheme = mutableStateOf(DeviceTheme.Light)
        val traitObserver = TraitObservingView(deviceTheme)
        factory.rootNode.view.addSubview(traitObserver)
        traitObserver.syncCurrentTrait()

        clock.install()
        val root: BirchRoot = try {
            BirchComposition(factory, deviceTheme, Dispatchers.Main, clock) {
                content()
            }
        } catch (t: Throwable) {
            clock.invalidate()
            traitObserver.removeFromSuperview()
            throw t
        }
        return BirchKitHost(factory.rootNode.view) {
            root.dispose()
            traitObserver.removeFromSuperview()
            // Stop the display link: without this it keeps firing into a dead
            // composition (and pins the clock alive) for the rest of the process.
            clock.invalidate()
        }
    }

    /**
     * Composes [content] into the **SwiftUI** renderer (`birch-swiftui/`): the
     * Kotlin node tree mirrors into observable models on the Swift side through
     * [bridge], and SwiftUI renders the real native views. Returns the
     * embeddable host view.
     *
     * The Swift side implements the exported `SwiftUIBridge` (see
     * `birch-swiftui/Sources/BirchSwiftUI.swift`, class `BirchSwiftUIBridge`)
     * and passes itself in. Composables are not callable from Swift — expose a
     * Kotlin entry point that captures the content:
     *
     * ```kotlin
     * fun startApp(bridge: SwiftUIBridge): BirchKitHost = BirchKit.startSwiftUI(bridge) { App() }
     * ```
     */
    public fun startSwiftUI(
        bridge: SwiftUIBridge,
        content: @Composable @BirchComposable () -> Unit,
    ): BirchKitHost {
        val factory = SwiftUIKitWidgetFactory(bridge)
        val clock = DisplayLinkFrameClock()
        val deviceTheme = mutableStateOf(DeviceTheme.Light)
        val traitObserver = TraitObservingView(deviceTheme)
        val containerView = bridge.rootContainerView()
        // A zero-frame hidden subview of the hosting view still receives the
        // trait updates UIKit pushes down the whole hierarchy.
        containerView.addSubview(traitObserver)
        traitObserver.syncCurrentTrait()

        clock.install()
        val root: BirchRoot = try {
            BirchComposition(factory, deviceTheme, Dispatchers.Main, clock) {
                content()
            }
        } catch (t: Throwable) {
            clock.invalidate()
            traitObserver.removeFromSuperview()
            throw t
        }
        return BirchKitHost(containerView) {
            root.dispose()
            traitObserver.removeFromSuperview()
            clock.invalidate()
        }
    }

    /**
     * Creates a [UIViewController] hosting [content] in UIKit with proper child
     * controller containment for any embedded `ComposeView` islands.
     */
    public fun viewController(content: @Composable @BirchComposable () -> Unit): UIViewController =
        BirchKitViewController(content)
}

private class BirchKitViewController(
    private val content: @Composable @BirchComposable () -> Unit,
) : UIViewController(nibName = null, bundle = null) {
    private var host: BirchKitHost? = null

    override fun viewDidLoad() {
        super.viewDidLoad()
        ensureStarted()
    }

    override fun viewWillAppear(animated: Boolean) {
        super.viewWillAppear(animated)
        ensureStarted()
    }

    override fun viewDidDisappear(animated: Boolean) {
        super.viewDidDisappear(animated)
        if (isBeingDismissed() || isMovingFromParentViewController() || navigationController?.isBeingDismissed() == true) {
            host?.dispose()
            host = null
        }
    }

    private fun ensureStarted() {
        if (host != null) return
        val started = BirchKit.start(content)
        val rootView = started.view
        rootView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(rootView)
        NSLayoutConstraint.activateConstraints(
            listOf(
                rootView.leadingAnchor.constraintEqualToAnchor(view.leadingAnchor),
                rootView.trailingAnchor.constraintEqualToAnchor(view.trailingAnchor),
                rootView.topAnchor.constraintEqualToAnchor(view.topAnchor),
                rootView.bottomAnchor.constraintEqualToAnchor(view.bottomAnchor),
            ),
        )
        host = started
    }
}

/** Bridge value handed back from [BirchKit.start]; [view] is the embeddable root view. */
public class BirchKitHost(public val view: UIView, private val disposeBlock: () -> Unit) {
    public fun dispose() {
        disposeBlock()
    }
}

/**
 * Tiny hidden subview whose only job is trait observation: UIKit pushes
 * `traitCollectionDidChange` down the whole view hierarchy, so the app's light/dark
 * switch reaches it wherever the host root view ends up.
 */
private class TraitObservingView(
    private val state: MutableState<DeviceTheme>,
) : UIView(frame = cValue<CGRect> { }) {
    fun syncCurrentTrait() {
        state.value = when (traitCollection.userInterfaceStyle) {
            UIUserInterfaceStyle.UIUserInterfaceStyleDark -> DeviceTheme.Dark
            else -> DeviceTheme.Light
        }
    }

    override fun traitCollectionDidChange(previousTraitCollection: UITraitCollection?) {
        super.traitCollectionDidChange(previousTraitCollection)
        syncCurrentTrait()
    }
}

/**
 * [MonotonicFrameClock] pulse fired from a CADisplayLink on the main run loop.
 * Compose's Recomposer suspends in [withFrameNanos] between frames; [tick] resumes
 * the pending waiters. Pauses the display link whenever no waiters remain so idle
 * screens do not wake at 60/120Hz.
 */
internal class DisplayLinkFrameClock : FramePulseClock() {

    // Frame times handed to waiters must be a monotonic timestamp, not a per-frame
    // delta: Animatable's TweenSpec treats withFrameNanos values as absolute time
    // (startNanos = now + delay). Anchored at clock creation.
    private val started = TimeSource.Monotonic.markNow()
    private var lastFrameNanos = -1L

    private var displayLink: CADisplayLink? = null

    /** Needs an NSObject receiver for CADisplayLink's target/selector pair. */
    internal inner class Ticker : NSObject() {
        @ObjCAction
        fun tick() {
            val nowNanos = started.elapsedNow().inWholeNanoseconds
            // DevTools frame stat (ROADMAP D1); deltas start sane after the first tick.
            if (lastFrameNanos >= 0) FrameMonitor.recordFrame(nowNanos - lastFrameNanos)
            lastFrameNanos = nowNanos
            pulse(nowNanos)
            if (!hasWaiters) {
                displayLink?.paused = true
                lastFrameNanos = -1L
            }
        }
    }

    private val ticker = Ticker()

    override fun onWaiterRegistered() {
        displayLink?.paused = false
    }

    internal fun install() {
        displayLink = CADisplayLink.displayLinkWithTarget(ticker, selector = sel_registerName("tick"))
            ?.also {
                it.paused = !hasWaiters
                it.addToRunLoop(NSRunLoop.mainRunLoop, forMode = NSRunLoopCommonModes)
            }
    }

    internal fun invalidate() {
        displayLink?.invalidate()
        displayLink = null
        lastFrameNanos = -1L
    }

    // withFrameNanos (waiter list + cancellation cleanup) is inherited from [FramePulseClock].
}
