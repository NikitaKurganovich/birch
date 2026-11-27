package birch.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import birch.core.style.DeviceTheme
import birch.core.style.LocalDeviceTheme
import birch.core.widgets.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BirchRuntimeTest {

    @Test
    fun multiRootMountsShareEngineAndLifecycleHooks() = runTest {
        val clock = ManualFrameClock()
        val deviceTheme = mutableStateOf(DeviceTheme.Light)
        var starts = 0
        var stops = 0
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            deviceTheme = deviceTheme,
            onStart = { starts++ },
            onStop = { stops++ },
        )

        var countA by mutableStateOf(1)
        var countB by mutableStateOf(10)

        val mountA = runtime.mount(TestWidgetFactory()) {
            Text("A:$countA:${LocalDeviceTheme.current}")
        }
        val mountB = runtime.mount(TestWidgetFactory()) {
            Text("B:$countB:${LocalDeviceTheme.current}")
        }

        assertEquals(1, starts)
        assertEquals(0, stops)
        assertEquals(2, runtime.activeMountCount)
        assertEquals("A:1:Light", (mountA.rootNode.childAt(0) as TestTextNode).text)
        assertEquals("B:10:Light", (mountB.rootNode.childAt(0) as TestTextNode).text)

        countA = 2
        deviceTheme.value = DeviceTheme.Dark
        clock.sendFrame()

        assertEquals("A:2:Dark", (mountA.rootNode.childAt(0) as TestTextNode).text)
        assertEquals("B:10:Dark", (mountB.rootNode.childAt(0) as TestTextNode).text)

        mountA.dispose()
        mountA.dispose() // idempotent
        assertEquals(1, runtime.activeMountCount)
        assertEquals(0, stops)

        countB = 11
        clock.sendFrame()
        assertEquals("B:11:Dark", (mountB.rootNode.childAt(0) as TestTextNode).text)

        mountB.dispose()
        assertEquals(0, runtime.activeMountCount)
        assertEquals(1, stops)

        // Remounting after zero restarts the shared engine cleanly.
        val mountC = runtime.mount(TestWidgetFactory()) {
            Text("C:$countB")
        }
        assertEquals(2, starts)
        assertEquals(1, runtime.activeMountCount)
        assertEquals("C:11", (mountC.rootNode.childAt(0) as TestTextNode).text)

        mountC.dispose()
        assertEquals(0, runtime.activeMountCount)
        assertEquals(2, stops)
    }

    @Test
    fun initialCompositionFailureCleansUpEngineAndInvokesOnDispose() {
        val clock = ManualFrameClock()
        var starts = 0
        var stops = 0
        var disposed = 0
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onStart = { starts++ },
            onStop = { stops++ },
        )

        assertFailsWith<IllegalStateException> {
            runtime.mount(TestWidgetFactory(), onDispose = { disposed++ }) {
                error("boom")
            }
        }

        assertEquals(1, starts)
        assertEquals(1, stops)
        assertEquals(1, disposed)
        assertEquals(0, runtime.activeMountCount)
    }
}
