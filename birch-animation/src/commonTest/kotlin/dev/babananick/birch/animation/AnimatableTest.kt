package dev.babananick.birch.animation

import androidx.compose.runtime.MonotonicFrameClock
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnimatableTest {

    /** Manual frame clock: sendFrame(nanos) resumes the pending frame waiter. */
    private class ScriptedClock : MonotonicFrameClock {
        private val frames = Channel<Long>(Channel.UNLIMITED)

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(frames.receive())

        suspend fun sendFrame(nanos: Long) = frames.send(nanos)
    }

    @Test
    fun tweenCompletesAtTargetAfterEnoughFrames() = runTest {
        val clock = ScriptedClock()
        val anim = Animatable(0f, FloatToVector)
        val done = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Unconfined + clock) {
            anim.animateTo(1f, TweenSpec(durationMillis = 100))
            done.complete(Unit)
        }
        var t = 0L
        while (!done.isCompleted && t < 1_000_000_000L) {
            clock.sendFrame(t)
            t += 16_000_000L
        }
        job.join()
        assertFalse(anim.isRunning)
        assertEquals(1f, anim.value, 0.0001f)
        assertEquals(1f, anim.targetValue)
    }

    @Test
    fun interruptionAnimatesFromCurrentValueToNewTarget() = runTest {
        val clock = ScriptedClock()
        val anim = Animatable(0f, FloatToVector)

        val first = launch(Dispatchers.Unconfined + clock) {
            anim.animateTo(10f, TweenSpec(durationMillis = 1_000))
        }
        // Anchor startNanos, then advance 200ms into the 1s tween.
        clock.sendFrame(0L)
        clock.sendFrame(200_000_000L)
        val mid = anim.value
        assertTrue(mid > 1f && mid < 9f, "expected mid-flight value in (1, 9), got mid=$mid")
        assertEquals(10f, anim.targetValue)

        // Supersede the active animation mid-flight from `mid` toward 0f.
        val second = launch(Dispatchers.Unconfined + clock) {
            anim.animateTo(0f, TweenSpec(durationMillis = 100))
        }
        assertFalse(first.isCancelled, "superseding an animation must not cancel its caller")
        assertEquals(0f, anim.targetValue)

        var t = 216_000_000L
        var sawIntermediate = false
        var ticks = 0
        while (!second.isCompleted && ticks < 60) {
            clock.sendFrame(t)
            if (anim.value > 0f && anim.value < mid) {
                sawIntermediate = true
            }
            t += 16_000_000L
            ticks++
        }
        second.join()
        assertTrue(sawIntermediate, "expected smooth intermediate value in (0, $mid)")
        assertFalse(anim.isRunning)
        assertEquals(0f, anim.value, 0.0001f)
    }

    @Test
    fun supersedingAnimationDoesNotCancelOuterCallerJob() = runTest {
        val clock = ScriptedClock()
        val anim = Animatable(0f, FloatToVector)
        var callerContinued = false
        val first = launch(Dispatchers.Unconfined + clock) {
            anim.animateTo(10f, TweenSpec(durationMillis = 1_000))
            callerContinued = true
        }

        clock.sendFrame(0L)
        anim.snapTo(42f)
        clock.sendFrame(16_000_000L)
        first.join()

        assertFalse(first.isCancelled, "library supersession must not cancel the caller")
        assertTrue(first.isCompleted)
        assertTrue(callerContinued, "code after animateTo must still run")
        assertEquals(42f, anim.value)
        assertFalse(anim.isRunning)
    }

    @Test
    fun setupFailureClearsRunning() = runTest {
        val anim = Animatable(0f, FloatToVector)

        assertFailsWith<IllegalStateException> {
            anim.animateTo(1f)
        }

        assertFalse(anim.isRunning)
    }

    @Test
    fun externalCancellationClearsRunning() = runTest {
        val clock = ScriptedClock()
        val anim = Animatable(0f, FloatToVector)
        val job = launch(Dispatchers.Unconfined + clock) {
            anim.animateTo(1f, TweenSpec(durationMillis = 1_000))
        }
        clock.sendFrame(0L)
        assertTrue(anim.isRunning)

        job.cancel()
        job.join()

        assertFalse(anim.isRunning)
        assertTrue(job.isCancelled, "caller cancellation itself must remain cancellation")
    }

    @Test
    fun springSettlesAtTarget() = runTest {
        val clock = ScriptedClock()
        val anim = Animatable(0f, FloatToVector)
        val job = launch(Dispatchers.Unconfined + clock) {
            anim.animateTo(5f, SpringSpec(stiffness = 300f))
        }
        var t = 0L
        repeat(200) {
            clock.sendFrame(t)
            t += 16_000_000L
        }
        job.cancel()
        assertEquals(5f, anim.value, 0.05f)
    }

    @Test
    fun defaultSpringRemainsStableAcrossDroppedFrames() = runTest {
        val clock = ScriptedClock()
        val anim = Animatable(0f, FloatToVector)
        val job = launch(Dispatchers.Unconfined + clock) {
            anim.animateTo(100f, SpringSpec()) // stiffness = 1500f, dampingRatio = 1f
        }
        var t = 0L
        // Simulate 50ms and 250ms frame spikes (well above 21.4ms Euler limit)
        val steps = listOf(0L, 50_000_000L, 300_000_000L, 350_000_000L, 400_000_000L, 500_000_000L)
        for (nanos in steps) {
            clock.sendFrame(nanos)
            assertTrue(anim.value.isFinite(), "spring diverged to ${anim.value} at t=$nanos")
            t = nanos
        }
        repeat(30) {
            t += 33_000_000L
            clock.sendFrame(t)
            assertTrue(anim.value.isFinite())
        }
        job.cancel()
        assertEquals(100f, anim.value, 0.05f)
    }

    @Test
    fun snapToWhileSuspendedIsNotOverwrittenOnNextFrame() = runTest {
        val clock = ScriptedClock()
        val anim = Animatable(0f, FloatToVector)
        val job = launch(Dispatchers.Unconfined + clock) {
            anim.animateTo(10f, TweenSpec(durationMillis = 300))
        }
        clock.sendFrame(0L)
        clock.sendFrame(50_000_000L)
        anim.snapTo(42f)
        // Delivering the next frame must not overwrite snapTo(42f)
        clock.sendFrame(100_000_000L)
        job.cancel()
        assertEquals(42f, anim.value)
    }

    @Test
    fun colorAndDpConvertersRoundTrip() {
        val c = Color(alpha = 0.5f, red = 0.25f, green = 0.5f, blue = 0.75f)
        val vec = ColorToVector.convertToVector(c)
        assertEquals(4, vec.size)
        assertEquals(0.5f, vec[0], 0.01f)
        // Components quantize to 8 bits, so compare with tolerance.
        val back = ColorToVector.convertFromVector(vec)
        assertEquals(0.5f, back.alpha, 0.01f)
        assertEquals(0.25f, back.red, 0.01f)
        assertEquals(0.5f, back.green, 0.01f)
        assertEquals(0.75f, back.blue, 0.01f)

        val dp = DpToVector.convertToVector(Dp(16f))
        assertEquals(16f, dp[0])
        assertEquals(Dp(16f), DpToVector.convertFromVector(dp))
    }

    @Test
    fun easingsMapEndpointsAndAreMonotone() {
        for (easing in listOf<Easing>(LinearEasing, FastOutSlowInEasing, EaseOutEasing)) {
            assertEquals(0f, easing.transform(0f))
            assertEquals(1f, easing.transform(1f))
            var previous = easing.transform(0f)
            for (i in 1..20) {
                val next = easing.transform(i / 20f)
                assertTrue(next >= previous, "not monotone at i=$i for $easing")
                previous = next
            }
        }
    }
}
