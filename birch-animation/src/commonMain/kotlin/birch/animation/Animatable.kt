package birch.animation

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay

/**
 * Single-animatable primitive (ROADMAP E1): drives [value] from the initial value
 * to a target through an [AnimationSpec], one frame at a time, via the host's
 * [MonotonicFrameClock]. Interruption is cancellation-based with Compose
 * semantics: a new `animateTo` supersedes a running one at the next frame
 * boundary, from the current value.
 *
 * [value] is snapshot state, so renderers observing it recompose per frame.
 */
public class Animatable<T>(initialValue: T, private val converter: TwoWayConverter<T>) : State<T> {

    private val state = mutableStateOf(initialValue)

    override val value: T get() = state.value

    /** The value currently being animated toward (the last `animateTo` target). */
    public var targetValue: T = initialValue
        private set

    public var isRunning: Boolean = false
        private set

    /** Interruption token: each `animateTo`/`stop` bumps it; a running loop exits when stale. */
    private var generation = 0

    public suspend fun animateTo(target: T, spec: AnimationSpec<T> = tween()) {
        targetValue = target
        val token = ++generation
        val clock = currentCoroutineContext()[MonotonicFrameClock]
            ?: error("Animatable requires a MonotonicFrameClock; every Birch host provides one.")
        val from = converter.convertToVector(state.value)
        val to = converter.convertToVector(target)
        isRunning = true
        try {
            when (spec) {
                is SnapSpec -> {
                    if (spec.delayMillis > 0) delay(spec.delayMillis.toLong())
                    if (token != generation) return
                    state.value = target
                }
                is TweenSpec -> {
                    var startNanos = -1L
                    val durationNanos = spec.durationMillis * 1_000_000L
                    val current = from.copy()
                    while (true) {
                        if (token != generation) return
                        val now = clock.withFrameNanos { it }
                        if (startNanos < 0L) {
                            startNanos = now + spec.delayMillis * 1_000_000L
                            continue
                        }
                        val fraction = if (now <= startNanos) {
                            0f
                        } else {
                            (now - startNanos).toFloat() / durationNanos
                        }
                        val clamped = fraction.coerceIn(0f, 1f)
                        interpVectors(from, to, spec.easing.transform(clamped), current)
                        state.value = converter.convertFromVector(current)
                        if (clamped >= 1f) return
                    }
                }
                is SpringSpec -> {
                    // Semi-implicit Euler on one dimension per vector component.
                    val threshold = spec.visibilityThreshold?.let { converter.convertToVector(it) }
                    val pos = from.copy()
                    val vel = pos.zeroed()
                    var lastNanos = -1L
                    while (true) {
                        if (token != generation) return
                        val now = clock.withFrameNanos { it }
                        if (lastNanos < 0L) {
                            lastNanos = now
                            continue
                        }
                        val dt = ((now - lastNanos) / 1_000_000_000.0).toFloat()
                        lastNanos = now
                        val damping = 2f * spec.dampingRatio * kotlin.math.sqrt(spec.stiffness)
                        var settled = true
                        for (i in 0 until pos.size) {
                            val delta = to[i] - pos[i]
                            val acc = spec.stiffness * delta - damping * vel[i]
                            vel.values[i] += acc * dt
                            pos.values[i] += vel[i] * dt
                            val th = threshold?.get(i) ?: Spring.DefaultVisibilityThreshold
                            // Displacement AND velocity must be inside the threshold:
                            // an underdamped spring can sit near zero displacement at a
                            // sample with large velocity, and would jitter forever.
                            if (kotlin.math.abs(to[i] - pos[i]) > th || kotlin.math.abs(vel[i]) > th) {
                                settled = false
                            }
                        }
                        state.value = converter.convertFromVector(pos)
                        if (settled) {
                            // Snap to the exact target so no drift lingers.
                            state.value = target
                            return
                        }
                    }
                }
            }
        } finally {
            // Only the most recent animation owns the running flag.
            if (token == generation) isRunning = false
        }
    }

    /** Jumps to [target] immediately, cancelling any running animation. */
    public suspend fun snapTo(target: T) {
        generation++
        isRunning = false
        targetValue = target
        state.value = target
    }

    /** Cancels the running animation, leaving [value] where it is. */
    public suspend fun stop() {
        generation++
        isRunning = false
    }
}

/** [from] += ([to] - [from]) * [fraction], in place. */
private fun interpVectors(from: AnimationVector, to: AnimationVector, fraction: Float, out: AnimationVector) {
    for (i in 0 until out.size) {
        out.values[i] = from[i] + (to[i] - from[i]) * fraction
    }
}
