package birch.animation

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Single-animatable primitive (ROADMAP E1): drives [value] from the initial value
 * to a target through an [AnimationSpec], one frame at a time, via the host's
 * [MonotonicFrameClock]. Interruption is cancellation-based with Compose
 * semantics: a new `animateTo` supersedes a running one at the next frame
 * boundary, from the current value (and preserved velocity for springs).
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

    /** Interruption token: each `animateTo`/`snapTo`/`stop` bumps it; a running loop exits when stale. */
    private var generation = 0

    /** Active velocity vector preserved across mid-flight interruptions. */
    private var velocityVector: AnimationVector? = null

    /** Job of the currently running animation, if any. */
    private var activeJob: Job? = null

    private fun supersede(myJob: Job?): Int {
        val token = ++generation
        val prev = activeJob
        activeJob = myJob
        if (prev != null && prev !== myJob) {
            prev.cancel(CancellationException("Animation superseded"))
        }
        return token
    }

    public suspend fun animateTo(target: T, spec: AnimationSpec<T> = tween()) {
        targetValue = target
        val myJob = currentCoroutineContext()[Job]
        val token = supersede(myJob)
        val clock = currentCoroutineContext()[MonotonicFrameClock]
            ?: error("Animatable requires a MonotonicFrameClock; every Birch host provides one.")
        val from = converter.convertToVector(state.value)
        val to = converter.convertToVector(target)
        val vel = velocityVector?.takeIf { it.size == from.size }?.copy() ?: from.zeroed()
        velocityVector = vel
        isRunning = true
        try {
            when (spec) {
                is SnapSpec -> {
                    if (spec.delayMillis > 0) delay(spec.delayMillis.toLong())
                    if (token != generation) return
                    for (i in 0 until vel.size) vel.values[i] = 0f
                    state.value = target
                }
                is TweenSpec -> {
                    if (spec.durationMillis == 0 && spec.delayMillis == 0) {
                        for (i in 0 until vel.size) vel.values[i] = 0f
                        state.value = target
                        return
                    }
                    var startNanos = -1L
                    var lastNanos = -1L
                    val durationNanos = spec.durationMillis * 1_000_000L
                    val current = from.copy()
                    val previous = from.copy()
                    while (true) {
                        if (token != generation) return
                        val now = clock.withFrameNanos { it }
                        if (token != generation) return
                        if (startNanos < 0L) {
                            startNanos = now + spec.delayMillis * 1_000_000L
                            lastNanos = now
                            continue
                        }
                        val dt = ((now - lastNanos) / 1_000_000_000.0).toFloat()
                        lastNanos = now
                        val fraction = when {
                            now < startNanos -> 0f
                            durationNanos <= 0L -> 1f
                            else -> (now - startNanos).toFloat() / durationNanos
                        }
                        val clamped = fraction.coerceIn(0f, 1f)
                        previous.setFrom(current)
                        interpVectors(from, to, spec.easing.transform(clamped), current)
                        if (dt > 0f) {
                            for (i in 0 until vel.size) {
                                vel.values[i] = (current[i] - previous[i]) / dt
                            }
                        }
                        state.value = converter.convertFromVector(current)
                        if (clamped >= 1f) {
                            for (i in 0 until vel.size) vel.values[i] = 0f
                            state.value = target
                            return
                        }
                    }
                }
                is SpringSpec -> {
                    // Exact closed-form analytical damped harmonic oscillator per vector
                    // component — unconditionally stable for any frame step dt >= 0.
                    val threshold = spec.visibilityThreshold?.let { converter.convertToVector(it) }
                    val pos = from.copy()
                    var lastNanos = -1L
                    val omega0 = sqrt(spec.stiffness.toDouble())
                    val zeta = spec.dampingRatio.toDouble()
                    while (true) {
                        if (token != generation) return
                        val now = clock.withFrameNanos { it }
                        if (token != generation) return
                        if (lastNanos < 0L) {
                            lastNanos = now
                            continue
                        }
                        val dt = ((now - lastNanos).coerceAtLeast(0L)) / 1_000_000_000.0
                        lastNanos = now
                        var settled = true
                        for (i in 0 until pos.size) {
                            val targetVal = to[i].toDouble()
                            val x0 = pos[i].toDouble() - targetVal
                            val v0 = vel[i].toDouble()
                            val (x1, v1) = stepAnalyticalSpring(x0, v0, dt, omega0, zeta)
                            pos.values[i] = (targetVal + x1).toFloat()
                            vel.values[i] = v1.toFloat()
                            val th = threshold?.get(i) ?: Spring.DefaultVisibilityThreshold
                            // Displacement AND velocity must be inside the threshold.
                            if (abs(to[i] - pos[i]) > th || abs(vel[i]) > th) {
                                settled = false
                            }
                        }
                        state.value = converter.convertFromVector(pos)
                        if (settled) {
                            for (i in 0 until vel.size) vel.values[i] = 0f
                            state.value = target
                            return
                        }
                    }
                }
            }
        } finally {
            // Only the most recent animation owns the running flag and job slot.
            if (token == generation) {
                isRunning = false
                activeJob = null
            }
        }
    }

    /** Jumps to [target] immediately, cancelling any running animation. */
    public suspend fun snapTo(target: T) {
        supersede(null)
        isRunning = false
        velocityVector = null
        targetValue = target
        state.value = target
    }

    /** Cancels the running animation, leaving [value] where it is. */
    public suspend fun stop() {
        supersede(null)
        isRunning = false
        velocityVector = null
    }
}

/**
 * Closed-form solution for $x'' + 2 \zeta \omega_0 x' + \omega_0^2 x = 0$
 * over step [dt] from initial displacement [x0] and velocity [v0].
 */
internal fun stepAnalyticalSpring(
    x0: Double,
    v0: Double,
    dt: Double,
    omega0: Double,
    zeta: Double,
): Pair<Double, Double> {
    if (dt <= 0.0) return x0 to v0
    return when {
        zeta < 1.0 - 1e-5 -> {
            // Underdamped
            val omegaD = omega0 * sqrt(1.0 - zeta * zeta)
            val a = x0
            val b = (zeta * omega0 * x0 + v0) / omegaD
            val env = exp(-zeta * omega0 * dt)
            val c = cos(omegaD * dt)
            val s = sin(omegaD * dt)
            val x = env * (a * c + b * s)
            val v = -zeta * omega0 * x + env * (-a * omegaD * s + b * omegaD * c)
            x to v
        }
        zeta > 1.0 + 1e-5 -> {
            // Overdamped
            val gamma = omega0 * sqrt(zeta * zeta - 1.0)
            val r1 = -zeta * omega0 + gamma
            val r2 = -zeta * omega0 - gamma
            val c2 = (v0 - r1 * x0) / (r2 - r1)
            val c1 = x0 - c2
            val e1 = exp(r1 * dt)
            val e2 = exp(r2 * dt)
            val x = c1 * e1 + c2 * e2
            val v = c1 * r1 * e1 + c2 * r2 * e2
            x to v
        }
        else -> {
            // Critically damped
            val a = x0
            val b = v0 + omega0 * x0
            val env = exp(-omega0 * dt)
            val x = env * (a + b * dt)
            val v = env * (b - omega0 * (a + b * dt))
            x to v
        }
    }
}

/** [from] += ([to] - [from]) * [fraction], in place. */
private fun interpVectors(from: AnimationVector, to: AnimationVector, fraction: Float, out: AnimationVector) {
    for (i in 0 until out.size) {
        out.values[i] = from[i] + (to[i] - from[i]) * fraction
    }
}
