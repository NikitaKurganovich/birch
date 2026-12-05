package birch.raylib

import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals

class RaylibFrameDispatcherTest {
    @Test
    fun dispatchQueuesAndDrainPreservesFifoOrder() {
        val dispatcher = RaylibFrameDispatcher()
        val events = mutableListOf<String>()

        dispatcher.dispatch(EmptyCoroutineContext) { events += "first" }
        dispatcher.dispatch(EmptyCoroutineContext) { events += "second" }

        assertEquals(emptyList(), events, "dispatch must not execute inline")
        dispatcher.drain()
        assertEquals(listOf("first", "second"), events)
    }

    @Test
    fun drainRunsSingleWaveAndDefersNestedTasksToNextDrain() {
        val dispatcher = RaylibFrameDispatcher()
        val events = mutableListOf<String>()

        dispatcher.dispatch(EmptyCoroutineContext) {
            events += "first"
            dispatcher.dispatch(EmptyCoroutineContext) { events += "nested" }
        }

        dispatcher.drain()
        assertEquals(listOf("first"), events)

        dispatcher.drain()
        assertEquals(listOf("first", "nested"), events)
    }

    @Test
    fun selfReEnqueuingTaskDoesNotLivelockDrain() {
        val dispatcher = RaylibFrameDispatcher()
        var iterations = 0

        fun reschedule() {
            dispatcher.dispatch(EmptyCoroutineContext) {
                iterations++
                if (iterations < 10) reschedule()
            }
        }

        reschedule()
        dispatcher.drain()
        assertEquals(1, iterations)

        dispatcher.drain()
        assertEquals(2, iterations)
    }
}
