package birch.animation

import androidx.compose.runtime.MonotonicFrameClock
import birch.core.ui.Color
import birch.core.ui.Dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnimatableTest {

    /** Manual frame clock: sendFrame(nanos) resumes the pending frame waiter. */
    private class ScriptedClock : MonotonicFrameClock {
        private val frames = Channel<Long>(Channel.UNLIMITED)

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(frames.receive())

        suspend fun sendFrame(nanos: Long) = frames.send(nanos)
    }

    @Test
    fun tweenCompletesAtTargetAfterEnoughFrames() = runBlocking {
        val clock = ScriptedClock()
        val anim = Animatable(0f, FloatToVector)
        val done = CompletableDeferred<Unit>()
        val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        val job = scope.launch {
            anim.animateTo(1f, TweenSpec(durationMillis = 100))
            done.complete(Unit)
        }
        var t = 0L
        while (!done.isCompleted && t < 1_000_000_000L) {
            clock.sendFrame(t)
            t += 16_000_000L
        }
        job.cancel()
        assertEquals(1f, anim.value, 0.0001f)
        assertEquals(1f, anim.targetValue)
    }

    @Test
    fun interruptionAnimatesFromCurrentValueToNewTarget() = runBlocking {
        val clock = ScriptedClock()
        val anim = Animatable(0f, FloatToVector)
        val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        val job = scope.launch {
            scope.launch { anim.animateTo(10f, TweenSpec(durationMillis = 1_000)) }
            // Tick the first animation a bit, then retarget mid-flight.
            clock.sendFrame(0L)
            clock.sendFrame(16_000_000L)
            val mid = anim.value
            assertTrue(mid > 0f && mid < 10f, "mid=$mid")
            anim.animateTo(0f, TweenSpec(durationMillis = 100))
        }
        var t = 0L
        repeat(60) {
            clock.sendFrame(t)
            t += 16_000_000L
        }
        job.cancel()
        assertEquals(0f, anim.value, 0.0001f)
    }

    @Test
    fun springSettlesAtTarget() = runBlocking {
        val clock = ScriptedClock()
        val anim = Animatable(0f, FloatToVector)
        val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        val job = scope.launch {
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
