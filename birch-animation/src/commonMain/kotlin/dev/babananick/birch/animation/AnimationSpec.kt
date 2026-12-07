package dev.babananick.birch.animation

import androidx.compose.runtime.Immutable
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp

/**
 * The 1-D vector math the animation engine needs. Birch deliberately does not
 * depend on `androidx.compose.animation:animation-core` and hand-rolls this
 * instead (ROADMAP E1): Google's `animation-core` only publishes `android`,
 * `jvmStubs`, and `linuxx64Stubs` (whose stubs throw `NotImplementedError`),
 * while JetBrains' fork omits `linuxX64`/`mingwX64` and pulls in Compose UI +
 * Skiko across Birch's 11 targets. Revisit only if a UI/Skiko-free
 * multiplatform `animation-core` is published for all targets.
 */
public class AnimationVector internal constructor(internal val values: FloatArray) {
    public val size: Int get() = values.size

    /** Zero vector of the same dimension — spring velocity seeding. */
    internal fun zeroed(): AnimationVector = AnimationVector(FloatArray(size))

    internal fun copy(): AnimationVector = AnimationVector(values.copyOf())

    public operator fun get(index: Int): Float = values[index]

    internal fun setFrom(other: AnimationVector) {
        other.values.copyInto(values)
    }
}

/** Creates an [AnimationVector] from the given [values] (defensively copied). */
public fun AnimationVector(vararg values: Float): AnimationVector =
    AnimationVector(values.copyOf())

/** Bridges a Birch value type to [AnimationVector] space. */
public interface TwoWayConverter<T> {
    public fun convertToVector(value: T): AnimationVector
    public fun convertFromVector(vector: AnimationVector): T
}

public val FloatToVector: TwoWayConverter<Float> = object : TwoWayConverter<Float> {
    override fun convertToVector(value: Float): AnimationVector = AnimationVector(floatArrayOf(value))
    override fun convertFromVector(vector: AnimationVector): Float = vector[0]
}

public val DpToVector: TwoWayConverter<Dp> = object : TwoWayConverter<Dp> {
    override fun convertToVector(value: Dp): AnimationVector = AnimationVector(floatArrayOf(value.value))
    override fun convertFromVector(vector: AnimationVector): Dp = Dp(vector[0])
}

/** Linear sRGB component interpolation (alpha, red, green, blue as 0..1 floats). */
public val ColorToVector: TwoWayConverter<Color> = object : TwoWayConverter<Color> {
    override fun convertToVector(value: Color): AnimationVector =
        AnimationVector(floatArrayOf(value.alpha, value.red, value.green, value.blue))

    override fun convertFromVector(vector: AnimationVector): Color =
        Color(
            alpha = vector[0].coerceIn(0f, 1f),
            red = vector[1].coerceIn(0f, 1f),
            green = vector[2].coerceIn(0f, 1f),
            blue = vector[3].coerceIn(0f, 1f),
        )
}

/**
 * Animation specs. Each spec is data — [Animatable] interprets it per frame.
 * Generic in `T` purely so [SpringSpec.visibilityThreshold] is strongly typed.
 */
@Immutable
public sealed interface AnimationSpec<T>

@Immutable
public data class TweenSpec<T>(
    public val durationMillis: Int = 300,
    public val delayMillis: Int = 0,
    public val easing: Easing = FastOutSlowInEasing,
) : AnimationSpec<T> {
    init {
        require(durationMillis >= 0) { "TweenSpec.durationMillis must be >= 0, was $durationMillis" }
        require(delayMillis >= 0) { "TweenSpec.delayMillis must be >= 0, was $delayMillis" }
    }
}

@Immutable
public data class SpringSpec<T>(
    public val dampingRatio: Float = Spring.DefaultDampingRatio,
    public val stiffness: Float = Spring.DefaultStiffness,
    /** Per-dimension displacement threshold; `null` uses [Spring.DefaultVisibilityThreshold]. */
    public val visibilityThreshold: T? = null,
) : AnimationSpec<T> {
    init {
        require(dampingRatio > 0f) { "SpringSpec.dampingRatio must be > 0, was $dampingRatio" }
        require(stiffness > 0f) { "SpringSpec.stiffness must be > 0, was $stiffness" }
    }
}

@Immutable
public data class SnapSpec<T>(public val delayMillis: Int = 0) : AnimationSpec<T> {
    init {
        require(delayMillis >= 0) { "SnapSpec.delayMillis must be >= 0, was $delayMillis" }
    }
}

/** Spring tuning constants (Compose's defaults). */
public object Spring {
    public const val DefaultDampingRatio: Float = 1f
    public const val DefaultStiffness: Float = 1500f
    public const val DefaultVisibilityThreshold: Float = 0.01f
}
