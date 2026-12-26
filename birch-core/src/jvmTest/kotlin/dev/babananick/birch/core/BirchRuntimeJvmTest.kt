package dev.babananick.birch.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BirchRuntimeJvmTest {
    // runTest reports uncaught failures synchronously on JVM.
    @Test
    fun throwingAsyncErrorCallbackEscapesOnce() {
        var calls = 0
        val callbackFailure = IllegalStateException("callback boom")
        val thrown = assertFailsWith<Throwable> {
            runTest {
                val clock = ManualFrameClock()
                var fail by mutableStateOf(false)
                val runtime = BirchRuntime(
                    mainDispatcher = Dispatchers.Unconfined,
                    frameClock = clock,
                    onError = { calls++; throw callbackFailure },
                )
                runtime.mount(TestWidgetFactory()) {
                    if (fail) error("recomposition boom") else Text("ok")
                }
                fail = true
                clock.sendFrame()
            }
        }
        assertTrue(thrown === callbackFailure || thrown.cause === callbackFailure)
        assertEquals(1, calls)
    }
}
