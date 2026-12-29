@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchMount
import dev.babananick.birch.core.BirchRuntime
import dev.babananick.birch.core.FramePulseClock
import dev.babananick.birch.core.devtools.FrameMonitor
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.interop.BirchScreen
import dev.babananick.birch.interop.BirchScreenHandle
import dev.babananick.birch.interop.mountScreen
import dev.babananick.birch.ios.swiftui.SwiftUIBridge
import dev.babananick.birch.ios.swiftui.SwiftUIKitWidgetFactory
import dev.babananick.birch.ios.swiftui.disposeSwiftUIPeer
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
 * Shared process-level Birch runtime for iOS (`birch-ios`): shares one
 * `CADisplayLink`, one `Recomposer`, and one global snapshot observer across
 * all embedded UIKit and SwiftUI screens.
 */
internal object BirchIosRuntime {
    private val clock = DisplayLinkFrameClock()
    private val localeObserver = AppleDeviceLocaleObserver()

    val runtime: BirchRuntime = BirchRuntime(
        mainDispatcher = Dispatchers.Main,
        frameClock = clock,
        deviceTheme = mutableStateOf(DeviceTheme.Light),
        deviceLocale = localeObserver.state,
        onStart = {
            localeObserver.start()
            clock.install()
        },
        onStop = {
            localeObserver.dispose()
            clock.invalidate()
        },
    )
}

/**
 * Reactive UIKit host returned by [BirchKit.mount].
 * Exposes the root [view], [BirchScreenHandle] lifecycle controls, and imperative slot swapping.
 */
public class BirchIosHost<Props : Any> internal constructor(
    public val view: UIView,
    private val handle: BirchScreenHandle<Props>,
    private val slotRegistry: UIKitSlotRegistry,
    private val isRetired: () -> Boolean,
) : BirchScreenHandle<Props> by handle {

    /** Dynamically sets or replaces the native [UIView] rendered for [name] (`null` clears it). */
    public fun setSlot(name: String, view: UIView?) {
        if (isRetired()) return
        slotRegistry.setSlotView(name, view)
    }
}

/**
 * Birch host for UIKit and SwiftUI apps.
 */
public object BirchKit {

    /**
     * Starts a standalone Birch composition pumped by the shared iOS runtime.
     */
    public fun start(content: @Composable @BirchComposable () -> Unit): BirchKitHost {
        val factory = UIKitWidgetFactory()
        val deviceTheme = mutableStateOf(DeviceTheme.Light)
        val traitObserver = TraitObservingView(deviceTheme)
        factory.rootNode.uiKitView.addSubview(traitObserver)
        traitObserver.syncCurrentTrait()

        val mount: BirchMount = try {
            BirchIosRuntime.runtime.mount(
                widgetFactory = factory,
                onDispose = {
                    traitObserver.removeFromSuperview()
                    factory.rootNode.disposeUIKitPeer()
                },
            ) {
                CompositionLocalProvider(LocalDeviceTheme provides deviceTheme.value) {
                    content()
                }
            }
        } catch (t: Throwable) {
            traitObserver.removeFromSuperview()
            factory.rootNode.disposeUIKitPeer()
            throw t
        }
        return BirchKitHost(factory.rootNode.uiKitView) {
            mount.dispose()
        }
    }

    /**
     * Mounts a typed [BirchScreen] into an embeddable UIKit [BirchIosHost] with
     * reactive prop updates, in-screen `BackHandler`, and `UIView` slot support.
     */
    public fun <Props : Any, Events : Any> mount(
        screen: BirchScreen<Props, Events>,
        initialProps: Props,
        events: Events,
        theme: BirchTheme? = null,
        deviceTheme: DeviceTheme? = null,
        slots: Map<String, () -> UIView> = emptyMap(),
    ): BirchIosHost<Props> {
        val slotRegistry = UIKitSlotRegistry(slots)
        val factory = UIKitWidgetFactory(slotRegistry)
        val traitTheme = mutableStateOf(DeviceTheme.Light)
        val traitObserver = TraitObservingView(traitTheme)
        factory.rootNode.uiKitView.addSubview(traitObserver)
        traitObserver.syncCurrentTrait()

        var retired = false
        val mounted = try {
            BirchIosRuntime.runtime.mountScreen(
                screen = screen,
                widgetFactory = factory,
                initialProps = initialProps,
                events = events,
                initialTheme = theme,
                initialDeviceTheme = deviceTheme,
                onDispose = {
                    retired = true
                    traitObserver.removeFromSuperview()
                    slotRegistry.clear()
                    factory.rootNode.disposeUIKitPeer()
                },
                wrapContent = { body ->
                    if (deviceTheme == null) {
                        CompositionLocalProvider(LocalDeviceTheme provides traitTheme.value) {
                            body()
                        }
                    } else {
                        body()
                    }
                },
            )
        } catch (t: Throwable) {
            traitObserver.removeFromSuperview()
            slotRegistry.clear()
            factory.rootNode.disposeUIKitPeer()
            throw t
        }
        return BirchIosHost(
            view = factory.rootNode.uiKitView,
            handle = mounted.handle,
            slotRegistry = slotRegistry,
            isRetired = { retired },
        )
    }

    /**
     * Composes [content] into the **SwiftUI** renderer (`birch-swiftui/`) wrapped
     * in a UIKit container (`bridge.rootContainerView()`).
     */
    public fun startSwiftUI(
        bridge: SwiftUIBridge,
        content: @Composable @BirchComposable () -> Unit,
    ): BirchKitHost {
        val factory = SwiftUIKitWidgetFactory(bridge)
        val deviceTheme = mutableStateOf(DeviceTheme.Light)
        val traitObserver = TraitObservingView(deviceTheme)
        val containerView = bridge.rootContainerView()
        containerView.addSubview(traitObserver)
        traitObserver.syncCurrentTrait()

        val mount: BirchMount = try {
            BirchIosRuntime.runtime.mount(
                widgetFactory = factory,
                onDispose = {
                    traitObserver.removeFromSuperview()
                    factory.rootNode.disposeSwiftUIPeer()
                },
            ) {
                CompositionLocalProvider(LocalDeviceTheme provides deviceTheme.value) {
                    content()
                }
            }
        } catch (t: Throwable) {
            traitObserver.removeFromSuperview()
            factory.rootNode.disposeSwiftUIPeer()
            throw t
        }
        return BirchKitHost(containerView) {
            mount.dispose()
        }
    }

    /**
     * Mounts a typed [BirchScreen] into **Direct SwiftUI Mode** (`BirchDirectScreenView`),
     * bypassing `UIHostingController` and publishing the node tree directly to [bridge].
     */
    public fun <Props : Any, Events : Any> mountSwiftUI(
        bridge: SwiftUIBridge,
        screen: BirchScreen<Props, Events>,
        initialProps: Props,
        events: Events,
        theme: BirchTheme? = null,
        deviceTheme: DeviceTheme? = null,
    ): BirchScreenHandle<Props> {
        val factory = SwiftUIKitWidgetFactory(bridge)
        val mounted = BirchIosRuntime.runtime.mountScreen(
            screen = screen,
            widgetFactory = factory,
            initialProps = initialProps,
            events = events,
            initialTheme = theme,
            initialDeviceTheme = deviceTheme,
            onDispose = { factory.rootNode.disposeSwiftUIPeer() },
        )
        return mounted.handle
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
 * `traitCollectionDidChange` and window attachment down the view hierarchy,
 * so light/dark overrides on parent `UIViewController`s sync automatically.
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

    override fun didMoveToWindow() {
        super.didMoveToWindow()
        if (window != null) {
            syncCurrentTrait()
        }
    }

    override fun traitCollectionDidChange(previousTraitCollection: UITraitCollection?) {
        super.traitCollectionDidChange(previousTraitCollection)
        syncCurrentTrait()
    }
}

/**
 * [MonotonicFrameClock] pulse fired from a CADisplayLink on the main run loop.
 */
internal class DisplayLinkFrameClock : FramePulseClock() {

    private val started = TimeSource.Monotonic.markNow()
    private var lastFrameNanos = -1L

    private var displayLink: CADisplayLink? = null

    internal inner class Ticker : NSObject() {
        @ObjCAction
        fun tick() {
            val nowNanos = started.elapsedNow().inWholeNanoseconds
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
        if (displayLink != null) return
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
}
