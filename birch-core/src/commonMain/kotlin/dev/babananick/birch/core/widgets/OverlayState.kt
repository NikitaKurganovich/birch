package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Color
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Current lifecycle phase of an overlay (`Dialog`, `BottomSheet`, `Popup`).
 */
public enum class OverlayPhase {
    Hidden,
    Entering,
    Visible,
    Exiting,
}

/**
 * Reason an overlay dismissal was requested or completed.
 */
public enum class OverlayDismissReason {
    Programmatic,
    OutsideClick,
    EscapeOrBack,
    SwipeGesture,
    PlatformClose,
}

/**
 * Normalized `[0f, 1f] -> [0f, 1f]` easing curve used by [OverlayAnimation].
 */
@Immutable
public fun interface OverlayEasing {
    public fun transform(fraction: Float): Float

    public companion object {
        public val Linear: OverlayEasing = OverlayEasing { fraction ->
            fraction.coerceIn(0f, 1f)
        }

        public val EaseOut: OverlayEasing = cubicBezier(0f, 0f, 0.58f, 1f)

        public val EaseIn: OverlayEasing = cubicBezier(0.42f, 0f, 1f, 1f)

        public val EaseInOut: OverlayEasing = cubicBezier(0.42f, 0f, 0.58f, 1f)

        public val FastOutSlowIn: OverlayEasing = cubicBezier(0.4f, 0f, 0.2f, 1f)

        /** Creates a CSS/Compose-style cubic-bezier easing curve. */
        public fun cubicBezier(x1: Float, y1: Float, x2: Float, y2: Float): OverlayEasing {
            require(x1 in 0f..1f && x2 in 0f..1f) {
                "CubicBezier control point X coordinates must be in [0, 1], got x1=$x1, x2=$x2"
            }
            val cx = 3f * x1
            val bx = 3f * (x2 - x1) - cx
            val ax = 1f - cx - bx
            val cy = 3f * y1
            val by = 3f * (y2 - y1) - cy
            val ay = 1f - cy - by

            fun bezierX(t: Float): Float = cx * t + bx * t * t + ax * t * t * t
            fun bezierXd(t: Float): Float = cx + 2f * bx * t + 3f * ax * t * t
            fun bezierY(t: Float): Float = cy * t + by * t * t + ay * t * t * t

            return OverlayEasing { fraction ->
                val x = fraction.coerceIn(0f, 1f)
                if (x <= 0f) return@OverlayEasing 0f
                if (x >= 1f) return@OverlayEasing 1f
                var t = x
                for (i in 0 until 8) {
                    val dx = bezierX(t) - x
                    if (abs(dx) <= 1e-6f) return@OverlayEasing bezierY(t)
                    val slope = bezierXd(t)
                    if (abs(slope) < 1e-6f) break
                    t -= dx / slope
                    if (t < 0f || t > 1f) break
                }
                if (t < 0f || t > 1f || abs(bezierX(t) - x) > 1e-5f) {
                    var lo = 0f
                    var hi = 1f
                    repeat(24) {
                        val mid = (lo + hi) / 2f
                        if (bezierX(mid) < x) lo = mid else hi = mid
                    }
                    t = (lo + hi) / 2f
                }
                bezierY(t)
            }
        }
    }
}

/**
 * Show/dismiss animation configuration for dialogs, bottom sheets, and popups.
 */
@Immutable
public sealed interface OverlayAnimation {
    public val enterDurationMillis: Int
    public val exitDurationMillis: Int
    public val easing: OverlayEasing

    /** Disables animations and snaps immediately between hidden and visible states. */
    @Immutable
    public data object None : OverlayAnimation {
        override val enterDurationMillis: Int = 0
        override val exitDurationMillis: Int = 0
        override val easing: OverlayEasing = OverlayEasing.Linear
    }

    /**
     * Signals native backends to use platform-idiomatic presentation transitions
     * while keeping composition mounted through exit.
     */
    @Immutable
    public data object PlatformDefault : OverlayAnimation {
        override val enterDurationMillis: Int = 220
        override val exitDurationMillis: Int = 180
        override val easing: OverlayEasing = OverlayEasing.FastOutSlowIn
    }

    @Immutable
    public data class Fade(
        override val enterDurationMillis: Int = 200,
        override val exitDurationMillis: Int = 150,
        override val easing: OverlayEasing = OverlayEasing.FastOutSlowIn,
    ) : OverlayAnimation {
        init {
            require(enterDurationMillis >= 0) { "enterDurationMillis must be >= 0" }
            require(exitDurationMillis >= 0) { "exitDurationMillis must be >= 0" }
        }
    }

    @Immutable
    public data class ScaleFade(
        public val initialScale: Float = 0.92f,
        override val enterDurationMillis: Int = 220,
        override val exitDurationMillis: Int = 160,
        override val easing: OverlayEasing = OverlayEasing.FastOutSlowIn,
    ) : OverlayAnimation {
        init {
            require(initialScale.isFinite() && initialScale > 0f) { "initialScale must be > 0 and finite" }
            require(enterDurationMillis >= 0) { "enterDurationMillis must be >= 0" }
            require(exitDurationMillis >= 0) { "exitDurationMillis must be >= 0" }
        }
    }

    @Immutable
    public data class SlideFromBottom(
        override val enterDurationMillis: Int = 260,
        override val exitDurationMillis: Int = 200,
        override val easing: OverlayEasing = OverlayEasing.FastOutSlowIn,
    ) : OverlayAnimation {
        init {
            require(enterDurationMillis >= 0) { "enterDurationMillis must be >= 0" }
            require(exitDurationMillis >= 0) { "exitDurationMillis must be >= 0" }
        }
    }

    @Immutable
    public data class SlideFromTop(
        override val enterDurationMillis: Int = 220,
        override val exitDurationMillis: Int = 160,
        override val easing: OverlayEasing = OverlayEasing.FastOutSlowIn,
    ) : OverlayAnimation {
        init {
            require(enterDurationMillis >= 0) { "enterDurationMillis must be >= 0" }
            require(exitDurationMillis >= 0) { "exitDurationMillis must be >= 0" }
        }
    }

    @Immutable
    public data class Custom(
        override val enterDurationMillis: Int = 220,
        override val exitDurationMillis: Int = 180,
        public val initialAlpha: Float = 0f,
        public val initialScale: Float = 1f,
        public val slideYFraction: Float = 0f,
        override val easing: OverlayEasing = OverlayEasing.FastOutSlowIn,
    ) : OverlayAnimation {
        init {
            require(enterDurationMillis >= 0) { "enterDurationMillis must be >= 0" }
            require(exitDurationMillis >= 0) { "exitDurationMillis must be >= 0" }
            require(initialAlpha.isFinite() && initialAlpha in 0f..1f) { "initialAlpha must be in [0, 1]" }
            require(initialScale.isFinite() && initialScale > 0f) { "initialScale must be > 0 and finite" }
            require(slideYFraction.isFinite()) { "slideYFraction must be finite" }
        }
    }
}

/**
 * Resolved per-frame visual transform values for a given `animationProgress` in `[0f, 1f]`.
 */
@Immutable
public data class OverlayVisualTransform(
    public val alpha: Float,
    public val scale: Float,
    public val slideYFraction: Float,
)

/**
 * Computes interpolated `(alpha, scale, slideYFraction)` for [progress] in `[0f, 1f]`.
 * Non-finite or out-of-range [progress] inputs are safely clamped.
 */
public fun OverlayAnimation.resolveVisualTransform(
    progress: Float,
    defaultSlideYFraction: Float = 0f,
    defaultInitialScale: Float = 1f,
): OverlayVisualTransform {
    val p = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    val safeDefaultScale = if (defaultInitialScale.isFinite() && defaultInitialScale > 0f) defaultInitialScale else 1f
    val safeDefaultSlide = if (defaultSlideYFraction.isFinite()) defaultSlideYFraction else 0f
    return when (this) {
        is OverlayAnimation.None -> OverlayVisualTransform(
            alpha = if (p > 0f) 1f else 0f,
            scale = 1f,
            slideYFraction = 0f,
        )
        is OverlayAnimation.PlatformDefault -> OverlayVisualTransform(
            alpha = p,
            scale = safeDefaultScale + (1f - safeDefaultScale) * p,
            slideYFraction = safeDefaultSlide * (1f - p),
        )
        is OverlayAnimation.Fade -> OverlayVisualTransform(
            alpha = p,
            scale = 1f,
            slideYFraction = 0f,
        )
        is OverlayAnimation.ScaleFade -> OverlayVisualTransform(
            alpha = p,
            scale = initialScale + (1f - initialScale) * p,
            slideYFraction = 0f,
        )
        is OverlayAnimation.SlideFromBottom -> OverlayVisualTransform(
            alpha = p,
            scale = 1f,
            slideYFraction = 1f - p,
        )
        is OverlayAnimation.SlideFromTop -> OverlayVisualTransform(
            alpha = p,
            scale = 1f,
            slideYFraction = -(1f - p),
        )
        is OverlayAnimation.Custom -> OverlayVisualTransform(
            alpha = initialAlpha + (1f - initialAlpha) * p,
            scale = initialScale + (1f - initialScale) * p,
            slideYFraction = slideYFraction * (1f - p),
        )
    }
}

/**
 * Behavior configuration for [BasicDialog] and [AlertDialog].
 */
@Immutable
public data class DialogProperties(
    public val dismissOnOutsideClick: Boolean = true,
    public val dismissOnEscape: Boolean = true,
    public val modal: Boolean = true,
    public val alignment: Alignment2D = Alignment2D.Center,
    public val scrimColor: Color? = null,
)

/**
 * Vertical expansion detents supported by [BasicBottomSheet] and [BottomSheet].
 */
public enum class BottomSheetDetent {
    FitContent,
    Half,
    Expanded,
}

/**
 * Behavior configuration for [BasicBottomSheet] and [BottomSheet].
 */
@Immutable
public data class BottomSheetProperties(
    public val dismissOnOutsideClick: Boolean = true,
    public val dismissOnEscape: Boolean = true,
    public val dismissOnSwipe: Boolean = true,
    public val allowedDetents: List<BottomSheetDetent> = listOf(BottomSheetDetent.FitContent),
    public val scrimColor: Color? = null,
    public val showNativeDragHandle: Boolean = false,
)

/**
 * Behavior configuration for [BasicPopup] and [Popup].
 */
@Immutable
public data class PopupProperties(
    public val dismissOnOutsideClick: Boolean = true,
    public val dismissOnEscape: Boolean = true,
    public val focusable: Boolean = true,
    public val scrimColor: Color? = null,
)

/**
 * Imperative and snapshot-reactive controller for overlay visibility, animation
 * progress, and dismiss confirmation/tracking.
 */
@Stable
public open class OverlayState(
    initiallyVisible: Boolean = false,
    confirmDismiss: (OverlayDismissReason) -> Boolean = { true },
) {
    private var currentConfirmDismiss: (OverlayDismissReason) -> Boolean = confirmDismiss

    /** Dismiss policy consulted by [dismiss]; the latest lambda passed to `remember*State` is used. */
    public val confirmDismiss: (OverlayDismissReason) -> Boolean
        get() = currentConfirmDismiss

    internal fun updateConfirmDismiss(confirmDismiss: (OverlayDismissReason) -> Boolean) {
        currentConfirmDismiss = confirmDismiss
    }

    public var phase: OverlayPhase by mutableStateOf(
        if (initiallyVisible) OverlayPhase.Visible else OverlayPhase.Hidden,
    )
        internal set

    public var targetVisible: Boolean by mutableStateOf(initiallyVisible)
        internal set

    public var progress: Float by mutableStateOf(if (initiallyVisible) 1f else 0f)
        internal set

    public var lastDismissReason: OverlayDismissReason? by mutableStateOf(null)
        internal set

    public var activeAnimation: OverlayAnimation by mutableStateOf(OverlayAnimation.PlatformDefault)
        internal set

    internal var pendingAnimationOverride: OverlayAnimation? = null
    internal var transitionToken: Int by mutableStateOf(0)

    private class Waiter(
        val targetVisible: Boolean,
        val cont: CancellableContinuation<Boolean>,
    )

    private val waiters = mutableListOf<Waiter>()
    private var attachedDrivers: Int = 0

    internal fun attachDriver() {
        attachedDrivers++
    }

    internal fun detachDriver() {
        if (attachedDrivers > 0 && --attachedDrivers == 0) {
            cancelPendingWaiters()
        }
    }

    internal val pendingWaiterCount: Int
        get() = waiters.size

    /** True while the overlay should remain mounted in composition (including during exit animation). */
    public val isMounted: Boolean
        get() = targetVisible || phase != OverlayPhase.Hidden

    /** True when the overlay's target visibility is shown. */
    public val isVisible: Boolean
        get() = targetVisible

    /** True while an enter or exit transition is currently running. */
    public val isAnimating: Boolean
        get() = phase == OverlayPhase.Entering || phase == OverlayPhase.Exiting

    /** Shows the overlay, optionally overriding its animation for this transition. */
    public fun show(animation: OverlayAnimation? = null) {
        supersedeWaiters(false)
        targetVisible = true
        lastDismissReason = null
        pendingAnimationOverride = animation
        transitionToken++
        if (animation == OverlayAnimation.None) {
            activeAnimation = OverlayAnimation.None
            progress = 1f
            phase = OverlayPhase.Visible
            pendingAnimationOverride = null
        } else if (phase != OverlayPhase.Visible || progress < 1f) {
            phase = OverlayPhase.Entering
        }
    }

    /**
     * Requests dismissal with [reason]. Returns `false` if vetoed by [confirmDismiss]
     * (unless [force] is `true`).
     */
    public fun dismiss(
        reason: OverlayDismissReason = OverlayDismissReason.Programmatic,
        animation: OverlayAnimation? = null,
        force: Boolean = false,
    ): Boolean {
        if (!force && !confirmDismiss(reason)) {
            return false
        }
        supersedeWaiters(false)
        lastDismissReason = reason
        targetVisible = false
        pendingAnimationOverride = animation
        transitionToken++
        if (animation == OverlayAnimation.None || (phase == OverlayPhase.Hidden && progress <= 0f)) {
            if (animation != null) activeAnimation = animation
            progress = 0f
            phase = OverlayPhase.Hidden
            pendingAnimationOverride = null
        } else {
            phase = OverlayPhase.Exiting
        }
        return true
    }

    /** Shows the overlay immediately with zero transition frames. */
    public fun showImmediately() {
        show(OverlayAnimation.None)
    }

    /** Dismisses the overlay immediately with zero transition frames. */
    public fun dismissImmediately(
        reason: OverlayDismissReason = OverlayDismissReason.Programmatic,
        force: Boolean = false,
    ): Boolean = dismiss(reason = reason, animation = OverlayAnimation.None, force = force)

    /** Toggles between visible and hidden states. */
    public fun toggle(animation: OverlayAnimation? = null) {
        if (targetVisible) {
            dismiss(OverlayDismissReason.Programmatic, animation = animation)
        } else {
            show(animation = animation)
        }
    }

    /**
     * Shows the overlay and suspends until the enter transition settles (`true`),
     * or returns `false` if superseded or disposed before completing.
     */
    public suspend fun showAndAwait(animation: OverlayAnimation? = null): Boolean {
        if (targetVisible && phase == OverlayPhase.Visible && progress >= 1f && animation == null) {
            return true
        }
        show(animation)
        if (targetVisible && phase == OverlayPhase.Visible && progress >= 1f) {
            return true
        }
        if (attachedDrivers == 0) {
            showImmediately()
            return true
        }
        return suspendCancellableCoroutine { cont ->
            val waiter = Waiter(targetVisible = true, cont = cont)
            waiters += waiter
            cont.invokeOnCancellation {
                waiters.remove(waiter)
            }
        }
    }

    /**
     * Dismisses the overlay and suspends until the exit transition settles (`true`),
     * or returns `false` if vetoed, superseded, or disposed before completing.
     */
    public suspend fun dismissAndAwait(
        reason: OverlayDismissReason = OverlayDismissReason.Programmatic,
        animation: OverlayAnimation? = null,
        force: Boolean = false,
    ): Boolean {
        if (!targetVisible && phase == OverlayPhase.Hidden && progress <= 0f) {
            return true
        }
        if (!dismiss(reason = reason, animation = animation, force = force)) {
            return false
        }
        if (!targetVisible && phase == OverlayPhase.Hidden && progress <= 0f) {
            return true
        }
        if (attachedDrivers == 0) {
            dismissImmediately(reason = reason, force = true)
            return true
        }
        return suspendCancellableCoroutine { cont ->
            val waiter = Waiter(targetVisible = false, cont = cont)
            waiters += waiter
            cont.invokeOnCancellation {
                waiters.remove(waiter)
            }
        }
    }

    internal fun completeWaitersFor(reachedVisible: Boolean) {
        if (waiters.isEmpty()) return
        val matched = mutableListOf<Waiter>()
        val iterator = waiters.iterator()
        while (iterator.hasNext()) {
            val waiter = iterator.next()
            if (waiter.targetVisible == reachedVisible) {
                iterator.remove()
                matched += waiter
            }
        }
        for (waiter in matched) {
            if (waiter.cont.isActive) {
                waiter.cont.resume(true)
            }
        }
    }

    internal fun cancelPendingWaiters() {
        supersedeWaiters(false)
    }

    private fun supersedeWaiters(result: Boolean) {
        if (waiters.isEmpty()) return
        val copy = waiters.toList()
        waiters.clear()
        for (waiter in copy) {
            if (waiter.cont.isActive) {
                waiter.cont.resume(result)
            }
        }
    }
}

/**
 * Extended [OverlayState] adding detent control for [BasicBottomSheet] and [BottomSheet].
 */
@Stable
public class BottomSheetState(
    initiallyVisible: Boolean = false,
    initialDetent: BottomSheetDetent = BottomSheetDetent.FitContent,
    confirmDismiss: (OverlayDismissReason) -> Boolean = { true },
) : OverlayState(initiallyVisible = initiallyVisible, confirmDismiss = confirmDismiss) {

    public var detent: BottomSheetDetent by mutableStateOf(initialDetent)
        internal set

    /** Shows the bottom sheet at [detent]. */
    public fun show(
        detent: BottomSheetDetent = this.detent,
        animation: OverlayAnimation? = null,
    ) {
        this.detent = detent
        super.show(animation)
    }

    /** Updates the current bottom sheet expansion detent. */
    public fun setDetent(detent: BottomSheetDetent) {
        this.detent = detent
    }

    public fun expand() {
        detent = BottomSheetDetent.Expanded
    }

    public fun partialExpand() {
        detent = BottomSheetDetent.Half
    }
}

@Composable
public fun rememberOverlayState(
    initiallyVisible: Boolean = false,
    confirmDismiss: (OverlayDismissReason) -> Boolean = { true },
): OverlayState {
    val state = remember {
        OverlayState(initiallyVisible = initiallyVisible, confirmDismiss = confirmDismiss)
    }
    val latestConfirmDismiss = rememberUpdatedState(confirmDismiss)
    state.updateConfirmDismiss { reason -> latestConfirmDismiss.value(reason) }
    return state
}

@Composable
public fun rememberDialogState(
    initiallyVisible: Boolean = false,
    confirmDismiss: (OverlayDismissReason) -> Boolean = { true },
): OverlayState = rememberOverlayState(initiallyVisible, confirmDismiss)

@Composable
public fun rememberPopupState(
    initiallyVisible: Boolean = false,
    confirmDismiss: (OverlayDismissReason) -> Boolean = { true },
): OverlayState = rememberOverlayState(initiallyVisible, confirmDismiss)

@Composable
public fun rememberBottomSheetState(
    initiallyVisible: Boolean = false,
    initialDetent: BottomSheetDetent = BottomSheetDetent.FitContent,
    confirmDismiss: (OverlayDismissReason) -> Boolean = { true },
): BottomSheetState {
    val state = remember {
        BottomSheetState(
            initiallyVisible = initiallyVisible,
            initialDetent = initialDetent,
            confirmDismiss = confirmDismiss,
        )
    }
    val latestConfirmDismiss = rememberUpdatedState(confirmDismiss)
    state.updateConfirmDismiss { reason -> latestConfirmDismiss.value(reason) }
    return state
}

/**
 * Drives frame-clocked enter/exit progress for [state], cleanly cancelling waiters
 * if the host leaves composition.
 */
@Composable
internal fun OverlayTransitionDriver(
    state: OverlayState,
    defaultAnimation: OverlayAnimation,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
) {
    val lastNotified = remember(state) { arrayOf<Boolean?>(if (state.phase == OverlayPhase.Visible) true else null) }
    val currentOnVisibilityChanged by rememberUpdatedState(onVisibilityChanged)

    DisposableEffect(state) {
        state.attachDriver()
        onDispose {
            state.detachDriver()
        }
    }

    LaunchedEffect(state, state.targetVisible, state.transitionToken, defaultAnimation) {
        val target = state.targetVisible
        val override = state.pendingAnimationOverride
        state.pendingAnimationOverride = null
        val anim = override ?: defaultAnimation
        state.activeAnimation = anim

        fun settle(visible: Boolean) {
            state.progress = if (visible) 1f else 0f
            state.phase = if (visible) OverlayPhase.Visible else OverlayPhase.Hidden
            state.completeWaitersFor(visible)
            if (lastNotified[0] != visible && (visible || lastNotified[0] != null)) {
                lastNotified[0] = visible
                currentOnVisibilityChanged?.invoke(visible)
            }
        }

        if (target && state.phase == OverlayPhase.Visible && state.progress >= 1f) {
            settle(true)
            return@LaunchedEffect
        }
        if (!target && state.phase == OverlayPhase.Hidden && state.progress <= 0f) {
            settle(false)
            return@LaunchedEffect
        }

        val currentP = if (state.progress.isFinite()) state.progress.coerceIn(0f, 1f) else 0f
        val fullDurationMs = if (target) anim.enterDurationMillis else anim.exitDurationMillis
        val remainingRatio = if (target) (1f - currentP) else currentP
        val durationMs = (fullDurationMs * remainingRatio).roundToInt()
        val clock = currentCoroutineContext()[MonotonicFrameClock]

        if (anim == OverlayAnimation.None || durationMs <= 0 || clock == null) {
            settle(target)
            return@LaunchedEffect
        }

        state.phase = if (target) OverlayPhase.Entering else OverlayPhase.Exiting
        val durationNanos = durationMs.toLong() * 1_000_000L
        var startNanos = -1L
        try {
            while (true) {
                val now = clock.withFrameNanos { it }
                if (startNanos < 0L) {
                    startNanos = now
                    continue
                }
                val fraction = ((now - startNanos).toFloat() / durationNanos.toFloat()).coerceIn(0f, 1f)
                val eased = anim.easing.transform(fraction).let {
                    if (it.isFinite()) it.coerceIn(0f, 1f) else fraction
                }
                state.progress = if (target) {
                    (currentP + (1f - currentP) * eased).coerceIn(0f, 1f)
                } else {
                    (currentP * (1f - eased)).coerceIn(0f, 1f)
                }
                if (fraction >= 1f) {
                    settle(target)
                    return@LaunchedEffect
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        }
    }
}

/**
 * Synchronizes a declarative `visible: Boolean` parameter onto an internal [OverlayState]
 * without mutating snapshot state during initial composition.
 */
@Composable
internal fun SyncDeclarativeVisibility(
    visible: Boolean,
    state: OverlayState,
    animation: OverlayAnimation,
) {
    LaunchedEffect(state, visible) {
        if (visible) {
            if (!state.targetVisible) {
                if (animation == OverlayAnimation.None) {
                    state.showImmediately()
                } else {
                    state.show(animation)
                }
            }
        } else if (state.targetVisible || state.phase != OverlayPhase.Hidden) {
            if (animation == OverlayAnimation.None) {
                state.dismissImmediately(OverlayDismissReason.Programmatic, force = true)
            } else {
                state.dismiss(OverlayDismissReason.Programmatic, animation = animation, force = true)
            }
        }
    }
}

/**
 * Synchronizes a declarative `detent` parameter onto a [BottomSheetState] without
 * mutating snapshot state during composition.
 */
@Composable
internal fun SyncDeclarativeDetent(detent: BottomSheetDetent, state: BottomSheetState) {
    LaunchedEffect(detent) {
        state.setDetent(detent)
    }
}
