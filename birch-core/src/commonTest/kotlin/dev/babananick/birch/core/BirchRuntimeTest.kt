package dev.babananick.birch.core

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BirchRuntimeTest {

    @Test
    fun exposesDeviceLocaleAndAllowsSubtreeOverride() = runTest {
        val clock = ManualFrameClock()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            deviceLocale = mutableStateOf(DeviceLocale(listOf("fr-CA", "en-US"))),
        )
        var provided: DeviceLocale? = null
        var overridden: DeviceLocale? = null
        val mount = runtime.mount(TestWidgetFactory()) {
            provided = LocalDeviceLocale.current
            CompositionLocalProvider(LocalDeviceLocale provides DeviceLocale(listOf("de"))) {
                overridden = LocalDeviceLocale.current
            }
        }
        assertEquals(DeviceLocale(listOf("fr-CA", "en-US")), provided)
        assertEquals(DeviceLocale(listOf("de")), overridden)
        mount.dispose()
    }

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
    fun cancellationIsNeverSwallowedByErrorPolicy() {
        val handler = birchCoroutineExceptionHandler { }

        assertFailsWith<CancellationException> {
            handler.handleException(kotlin.coroutines.EmptyCoroutineContext, CancellationException("cancelled"))
        }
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

    @Test
    fun disposalHookFailureStillReleasesSharedEngineAndIsIdempotent() = runTest {
        val clock = ManualFrameClock()
        var stops = 0
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onStop = { stops++ },
        )
        val mount = runtime.mount(
            TestWidgetFactory(),
            onDispose = { throw IllegalStateException("dispose hook") },
        ) { Text("A") }

        assertFailsWith<IllegalStateException> { mount.dispose() }
        assertEquals(0, runtime.activeMountCount)
        assertEquals(1, stops)

        mount.dispose() // A failed disposal is not repeated.
        assertEquals(1, stops)

        val remounted = runtime.mount(TestWidgetFactory()) { Text("B") }
        assertEquals(1, runtime.activeMountCount)
        remounted.dispose()
        assertEquals(0, runtime.activeMountCount)
        assertEquals(2, stops)
    }

    @Test
    fun recompositionFailureIsReportedWithoutBeingPrintedAndSwallowed() = runTest {
        val clock = ManualFrameClock()
        var fail by mutableStateOf(false)
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onError = { errors += it },
        )
        val mount = runtime.mount(TestWidgetFactory()) {
            if (fail) error("recomposition boom") else Text("ok")
        }

        fail = true
        clock.sendFrame()

        assertEquals(1, errors.size)
        assertEquals("recomposition boom", errors.single().message)
        mount.dispose()
    }
}
