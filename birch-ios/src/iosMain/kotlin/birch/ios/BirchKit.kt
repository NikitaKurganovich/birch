@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package birch.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import birch.core.BirchComposition
import birch.core.BirchRoot
import birch.core.devtools.FrameMonitor
import birch.core.style.DeviceTheme
import birch.core.style.LocalDeviceTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.cinterop.ObjCAction
import platform.darwin.NSObject
import platform.Foundation.NSRunLoop
import platform.Foundation.NSRunLoopCommonModes
import platform.QuartzCore.CADisplayLink
import platform.UIKit.UIView
import platform.UIKit.UITraitCollection
import platform.UIKit.UIUserInterfaceStyle
import platform.objc.sel_registerName
import platform.CoreGraphics.CGRect
import kotlin.time.TimeSource
import kotlinx.cinterop.cValue

/**
 * Birch host for UIKit apps (v1). [BirchKit.start] composes the shared UI into
 * UIKit-backed widget nodes and returns the host view for the app to embed —
 * from Swift through the exported BirchKit framework:
 *
 * ```swift
 * let birch = BirchKit.Start(rootView: window?.rootView)  // see example-ios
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
    public fun start(content: @Composable () -> Unit): BirchKitHost {
        val factory = UIKitWidgetFactory()
        val clock = DisplayLinkFrameClock()
        clock.install()
        val deviceTheme = mutableStateOf(DeviceTheme.Light)
        val traitObserver = TraitObservingView(deviceTheme)
        factory.rootNode.view.addSubview(traitObserver)

        val root = BirchComposition(factory, Dispatchers.Main, clock) {
            CompositionLocalProvider(LocalDeviceTheme provides deviceTheme.value) {
                content()
            }
        }
        return BirchKitHost(factory.rootNode.view, root)
    }
}

/** Bridge value handed back from [BirchKit.start]; [view] is the embeddable root view. */
public class BirchKitHost(public val view: UIView, private val root: BirchRoot) {
    public fun dispose() {
        root.dispose()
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
    override fun traitCollectionDidChange(previousTraitCollection: UITraitCollection?) {
        super.traitCollectionDidChange(previousTraitCollection)
        state.value = when (traitCollection.userInterfaceStyle) {
            UIUserInterfaceStyle.UIUserInterfaceStyleDark -> DeviceTheme.Dark
            else -> DeviceTheme.Light
        }
    }
}

/**
 * [MonotonicFrameClock] pulse fired from a CADisplayLink on the main run loop.
 * Compose's Recomposer suspends in [withFrameNanos] between frames; [tick] resumes
 * the pending waiters.
 */
internal class DisplayLinkFrameClock : MonotonicFrameClock {

    private val waiters = mutableListOf<CompletableDeferred<ULong>>()

    /** Needs an NSObject receiver for CADisplayLink's target/selector pair. */
    internal inner class Ticker : NSObject() {
        @ObjCAction
        fun tick() {
            val now = TimeSource.Monotonic.markNow()
            val nanos = now - lastTick
            lastTick = now
            // DevTools frame stat (ROADMAP D1); deltas start sane after the first tick.
            if (frameCount++ > 0) FrameMonitor.recordFrame(nanos.inWholeNanoseconds)
            val toResume = waiters.toList()
            waiters.clear()
            for (deferred in toResume) deferred.complete(nanos.inWholeNanoseconds.toULong())
        }
    }

    private val ticker = Ticker()
    private var lastTick: kotlin.time.TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow()
    private var frameCount = 0

    internal fun install() {
        val displayLink = CADisplayLink.displayLinkWithTarget(ticker, selector = sel_registerName("tick"))
        displayLink?.addToRunLoop(NSRunLoop.mainRunLoop, forMode = NSRunLoopCommonModes)
    }

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        val deferred = CompletableDeferred<ULong>()
        waiters.add(deferred)
        return onFrame(deferred.await().toLong())
    }
}
