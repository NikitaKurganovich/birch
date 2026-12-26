package dev.babananick.birch.core

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import dev.babananick.birch.core.devtools.BirchDevTools
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.LazyItemSlot
import dev.babananick.birch.core.lazy.items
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
import kotlin.test.assertTrue

class BirchRuntimeTest {

    @Test
    fun standaloneDisposeDrainsRootEvenWhenDisposableEffectThrows() {
        var root: BirchRootNode? = null
        val factory = object : WidgetFactory by TestWidgetFactory() {
            override fun root(): BirchRootNode = TestRootNode().also { root = it }
        }
        var effectDisposals = 0
        val handle = BirchComposition(
            widgetFactory = factory,
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = ManualFrameClock(),
        ) {
            DisposableEffect(Unit) {
                onDispose {
                    effectDisposals++
                    error("standalone effect cleanup")
                }
            }
            Text("standalone")
        }

        val thrown = assertFailsWith<IllegalStateException> { handle.dispose() }
        assertEquals("standalone effect cleanup", thrown.message)
        assertEquals(1, effectDisposals)
        assertEquals(0, root!!.childCount)
        handle.dispose()
        assertEquals(1, effectDisposals)
    }

    @Test
    fun standaloneInitialCompositionFailureRemainsPrimaryWhenCleanupAlsoThrows() {
        var root: BirchRootNode? = null
        val factory = object : WidgetFactory by TestWidgetFactory() {
            override fun root(): BirchRootNode = TestRootNode().also { root = it }
        }

        val thrown = assertFailsWith<IllegalStateException> {
            BirchComposition(
                widgetFactory = factory,
                mainDispatcher = Dispatchers.Unconfined,
                frameClock = ManualFrameClock(),
                onDispose = { error("cleanup after initial failure") },
            ) {
                error("initial content failure")
            }
        }

        assertEquals("initial content failure", thrown.message)
        assertTrue(thrown.suppressedExceptions.any { it.message == "cleanup after initial failure" })
        assertEquals(0, root!!.childCount)
    }

    @Test
    fun sharedMountDisposalDrainsRootWhenDisposableEffectThrows() = runTest {
        val runtime = BirchRuntime(mainDispatcher = Dispatchers.Unconfined, frameClock = ManualFrameClock())
        var effectDisposals = 0
        val mount = runtime.mount(TestWidgetFactory()) {
            DisposableEffect(Unit) {
                onDispose {
                    effectDisposals++
                    error("shared effect cleanup")
                }
            }
            Text("shared")
        }

        val thrown = assertFailsWith<IllegalStateException> { mount.dispose() }
        assertEquals("shared effect cleanup", thrown.message)
        assertEquals(1, effectDisposals)
        assertEquals(0, mount.rootNode.childCount)
        assertEquals(0, runtime.activeMountCount)
    }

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

    @Test
    fun initialCompositionFailureDoesNotPoisonSharedRecomposer() = runTest {
        // Pinned Compose 1.11.2 records a NONRECOVERABLE errorState on the Recomposer
        // (processCompositionError) when an initial composition fails: the shared
        // recompose loop is no longer usable. Nothing else is mounted when the failure
        // happens here, so the whole generation is torn down and the later mount below
        // starts a fresh engine generation that must recompose. The surviving-mount case
        // is covered by initialCompositionFailureWithSurvivingMountTerminatesGeneration.
        val clock = ManualFrameClock()
        var starts = 0
        var stops = 0
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onStart = { starts++ },
            onStop = { stops++ },
        )

        assertFailsWith<IllegalStateException> {
            runtime.mount(TestWidgetFactory()) { error("initial boom") }
        }
        assertEquals(1, starts)
        assertEquals(1, stops)
        assertEquals(0, runtime.activeMountCount)

        var value by mutableStateOf(1)
        val mount = runtime.mount(TestWidgetFactory()) {
            Text("B:$value")
        }
        assertEquals(2, starts)
        assertEquals("B:1", (mount.rootNode.childAt(0) as TestTextNode).text)

        value = 2
        clock.sendFrame()
        assertEquals("B:2", (mount.rootNode.childAt(0) as TestTextNode).text)

        mount.dispose()
        assertEquals(2, stops)
        assertEquals(0, runtime.activeMountCount)
    }

    @Test
    fun asyncRecompositionFailureShutsDownGenerationNotifiesOnceAndAllowsCleanRemount() = runTest {
        val clock = ManualFrameClock()
        var failA by mutableStateOf(false)
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onError = { errors += it },
        )
        var disposedA = 0
        var disposedB = 0
        val mountA = runtime.mount(TestWidgetFactory(), onDispose = { disposedA++ }) {
            if (failA) error("shared boom") else Text("A")
        }
        val mountB = runtime.mount(TestWidgetFactory(), onDispose = { disposedB++ }) {
            Text("B")
        }
        assertEquals(2, runtime.activeMountCount)

        failA = true
        clock.sendFrame()

        // One notification with the original error; every mount of the dead generation is
        // torn down and never appears active again.
        assertEquals(1, errors.size)
        assertEquals("shared boom", errors.single().message)
        assertEquals(0, runtime.activeMountCount)
        assertEquals(1, disposedA)
        assertEquals(1, disposedB)
        assertEquals(0, mountA.rootNode.childCount)
        assertEquals(0, mountB.rootNode.childCount)

        // Stale handles are inert: no crash, no double dispose hook, no mount count drift.
        mountA.dispose()
        mountB.dispose()
        assertEquals(1, disposedA)
        assertEquals(1, disposedB)
        assertEquals(0, runtime.activeMountCount)

        // A fresh mount starts a clean generation and recomposes normally.
        var valueC by mutableStateOf(1)
        val mountC = runtime.mount(TestWidgetFactory()) {
            Text("C:$valueC")
        }
        assertEquals(1, runtime.activeMountCount)
        assertEquals("C:1", (mountC.rootNode.childAt(0) as TestTextNode).text)
        valueC = 2
        clock.sendFrame()
        assertEquals("C:2", (mountC.rootNode.childAt(0) as TestTextNode).text)
        mountC.dispose()
        assertEquals(0, runtime.activeMountCount)
    }

    @Test
    fun remountInsideDisposeHookDuringFailureKeepsNewGenerationAlive() = runTest {
        // Deterministic sequence for a terminal failure whose onDispose hook remounts:
        // 1. mount A opens the host facility bracket (onStart #1, holders 0 -> 1).
        // 2. The async recomposition failure terminates the generation; during A's
        //    teardown the hook remounts C. The new generation joins the still-running
        //    facility (holders 1 -> 2) instead of starting it again: hosts such as
        //    Web.startObservers / GTK.start register theme/locale observers in onStart
        //    and overwrite previously returned handles, so a second start during a
        //    handoff would strand the first generation's observers forever (the old
        //    bug asserted starts=2/stops=1, an unbalanced bracket).
        // 3. The old generation finishes disposing (holders 2 -> 1, no stop) and its
        //    observer handles are disposed; the surviving generation owns the bracket.
        // 4. C disposes last (holders 1 -> 0, onStop #1): exactly one start/stop pair
        //    across the handoff.
        val clock = ManualFrameClock()
        var failA by mutableStateOf(false)
        val errors = mutableListOf<Throwable>()
        var starts = 0
        var stops = 0
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onStart = { starts++ },
            onStop = { stops++ },
            onError = { errors += it },
        )
        var valueC by mutableStateOf(1)
        var remounted: BirchMount? = null
        var remountedDisposed = 0
        val mountA = runtime.mount(
            TestWidgetFactory(),
            onDispose = {
                // Reentrant remount while the failing generation is being torn down: the
                // old generation's onStop must not stop host facilities the new mount uses.
                remounted = runtime.mount(TestWidgetFactory(), onDispose = { remountedDisposed++ }) {
                    Text("C:$valueC")
                }
            },
        ) {
            if (failA) error("shared boom") else Text("A")
        }

        failA = true
        clock.sendFrame()

        assertEquals(1, errors.size)
        assertEquals("shared boom", errors.single().message)
        assertTrue(remounted != null)
        assertEquals(1, runtime.activeMountCount)
        // Balanced host facility lifetime across the handoff: one start so far, no stop
        // while the surviving generation is alive.
        assertEquals(1, starts)
        assertEquals(0, stops)

        val fresh = remounted!!
        assertEquals("C:1", (fresh.rootNode.childAt(0) as TestTextNode).text)
        valueC = 2
        clock.sendFrame()
        assertEquals("C:2", (fresh.rootNode.childAt(0) as TestTextNode).text)

        // The stale generation-A handle is inert: dispose is a no-op that must not touch
        // the surviving generation's mount count, hooks, or host facility bracket.
        mountA.dispose()
        assertEquals(1, runtime.activeMountCount)
        assertEquals(1, starts)
        assertEquals(0, stops)

        fresh.dispose()
        assertEquals(0, runtime.activeMountCount)
        assertEquals(1, remountedDisposed)
        fresh.dispose() // idempotent
        assertEquals(1, remountedDisposed)
        // The handoff closed the bracket exactly once.
        assertEquals(1, stops)

        // Stale observer handles from both generations are disposed: after full teardown
        // no leaked apply observer increments the process-global DevTools counters.
        val changedBefore = BirchDevTools.changedObjects
        valueC = 3 // global write with no live runtime or write observer left
        Snapshot.sendApplyNotifications()
        assertEquals(changedBefore, BirchDevTools.changedObjects)
    }

    @Test
    fun initialCompositionFailureWithSurvivingMountTerminatesGeneration() = runTest {
        // Pinned Compose 1.11.2 (verified against runtime-1.11.2 sources): when an
        // initial composition fails, Recomposer.composeInitial catches the error and
        // processCompositionError records a NONRECOVERABLE errorState on the shared
        // Recomposer before rethrowing (the recoverable flag only matters for hot
        // reload). deriveStateLocked then reports State.Inactive instead of waking
        // pending work, so a surviving mount on the same generation would freeze
        // forever, and any later composition error would rethrow this stale cause.
        // The generation is therefore terminal: surviving mounts are invalidated for a
        // clean remount, and the original error propagates synchronously exactly once —
        // never duplicated through onError.
        val clock = ManualFrameClock()
        var valueA by mutableStateOf(1)
        var starts = 0
        var stops = 0
        var disposedA = 0
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onStart = { starts++ },
            onStop = { stops++ },
            onError = { errors += it },
        )
        val mountA = runtime.mount(TestWidgetFactory(), onDispose = { disposedA++ }) {
            Text("A:$valueA")
        }
        assertEquals(1, runtime.activeMountCount)

        val failure = assertFailsWith<IllegalStateException> {
            runtime.mount(TestWidgetFactory()) { error("initial boom") }
        }

        // Synchronous propagation of the original throwable, reported exactly once.
        assertEquals("initial boom", failure.message)
        assertTrue(errors.isEmpty())

        // The poisoned generation is gone: A was invalidated for a clean remount.
        assertEquals(0, runtime.activeMountCount)
        assertEquals(1, disposedA)
        assertEquals(0, mountA.rootNode.childCount)
        assertEquals(1, starts)
        assertEquals(1, stops)

        // The stale generation handle is inert.
        mountA.dispose()
        assertEquals(1, disposedA)
        assertEquals(0, runtime.activeMountCount)
        assertEquals(1, stops)

        // A fresh mount starts a clean generation and recomposes normally.
        val mountC = runtime.mount(TestWidgetFactory()) {
            Text("C:$valueA")
        }
        assertEquals(1, runtime.activeMountCount)
        assertEquals("C:1", (mountC.rootNode.childAt(0) as TestTextNode).text)
        valueA = 2
        clock.sendFrame()
        assertEquals("C:2", (mountC.rootNode.childAt(0) as TestTextNode).text)
        mountC.dispose()
        assertEquals(0, runtime.activeMountCount)
        assertEquals(2, starts)
        assertEquals(2, stops)
    }

    @Test
    fun initialCompositionFailureWithThrowingDisposeHookKeepsOriginalErrorAndBalancesHooks() = runTest {
        // A failed mount's onDispose hook throwing during the synchronous setContent
        // unwind must not mask the original initial composition error: every cleanup
        // stage (composition disposal, root clearing, generation teardown, the hook)
        // runs, the original error propagates with its identity, and the hook failure
        // is suppressed onto it. The generation is still terminated, the surviving
        // mount is invalidated for a clean remount, onError stays silent (no
        // duplication), and the host facility bracket stays balanced.
        val clock = ManualFrameClock()
        var valueA by mutableStateOf(1)
        var starts = 0
        var stops = 0
        var disposedA = 0
        var failedHookRuns = 0
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onStart = { starts++ },
            onStop = { stops++ },
            onError = { errors += it },
        )
        val mountA = runtime.mount(TestWidgetFactory(), onDispose = { disposedA++ }) {
            Text("A:$valueA")
        }
        assertEquals(1, runtime.activeMountCount)

        val failure = assertFailsWith<IllegalStateException> {
            runtime.mount(TestWidgetFactory(), onDispose = {
                failedHookRuns++
                error("dispose hook boom")
            }) { error("initial boom") }
        }

        // The original composition error keeps its identity; the hook failure is suppressed.
        assertEquals("initial boom", failure.message)
        assertTrue(
            failure.suppressedExceptions.any { it.message == "dispose hook boom" },
            "the failed mount's dispose hook must be suppressed, suppressed=${failure.suppressedExceptions}",
        )
        // Synchronous failures are never duplicated through onError.
        assertTrue(errors.isEmpty())
        // Every stage ran: the failed mount's hook and the surviving mount's teardown.
        assertEquals(1, failedHookRuns)
        assertEquals(1, disposedA)
        assertEquals(0, runtime.activeMountCount)
        assertEquals(0, mountA.rootNode.childCount)
        // Balanced bracket for the terminated generation.
        assertEquals(1, starts)
        assertEquals(1, stops)

        // The stale surviving handle is inert.
        mountA.dispose()
        assertEquals(1, disposedA)
        assertEquals(1, stops)

        // A fresh mount starts a clean generation and recomposes normally.
        val mountC = runtime.mount(TestWidgetFactory()) {
            Text("C:$valueA")
        }
        assertEquals(1, runtime.activeMountCount)
        assertEquals("C:1", (mountC.rootNode.childAt(0) as TestTextNode).text)
        valueA = 2
        clock.sendFrame()
        assertEquals("C:2", (mountC.rootNode.childAt(0) as TestTextNode).text)
        mountC.dispose()
        assertEquals(0, runtime.activeMountCount)
        assertEquals(2, starts)
        assertEquals(2, stops)
    }

    @Test
    fun factoryRootFailureDoesNotDisturbSurvivingMount() = runTest {
        // A factory.root() throw happens before Compose has seen anything: no errorState
        // is recorded on the shared Recomposer, so the surviving mount's generation must
        // stay alive and keep recomposing (unlike the terminal initial-composition
        // failure above).
        val clock = ManualFrameClock()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
        )
        var valueA by mutableStateOf(1)
        val mountA = runtime.mount(TestWidgetFactory()) {
            Text("A:$valueA")
        }

        val badFactory = object : WidgetFactory by TestWidgetFactory() {
            override fun root(): BirchRootNode = error("factory boom")
        }
        assertFailsWith<IllegalStateException> {
            runtime.mount(badFactory) { Text("B") }
        }

        // Compose never observed the failure: A's generation is untouched.
        assertEquals(1, runtime.activeMountCount)
        valueA = 2
        clock.sendFrame()
        assertEquals("A:2", (mountA.rootNode.childAt(0) as TestTextNode).text)

        mountA.dispose()
        assertEquals(0, runtime.activeMountCount)
    }

    @Test
    fun lazySubcompositionFailureRetiresBothMountsAndFreshRemountIsResponsive() = runTest {
        val clock = ManualFrameClock()
        var starts = 0
        var stops = 0
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onStart = { starts++ },
            onStop = { stops++ },
            onError = { errors += it },
        )
        var otherValue by mutableStateOf(1)
        var otherDisposed = 0
        val other = runtime.mount(TestWidgetFactory(), onDispose = { otherDisposed++ }) {
            Text("other:$otherValue")
        }
        var fail = true
        var lazyDisposed = 0
        val lazyMount = runtime.mount(TestWidgetFactory(), onDispose = { lazyDisposed++ }) {
            LazyColumn {
                items(2) { if (fail) error("lazy boom") else Text("ok") }
            }
        }
        assertEquals(2, runtime.activeMountCount)
        assertEquals(1, starts)
        assertEquals(0, stops)

        val list = lazyMount.rootNode.childAt(0) as TestLazyListNode
        // The failing ReusableComposition.setContent poisons the shared Recomposer. The
        // failure must retire the whole generation before unwinding to the caller.
        val failure = assertFailsWith<IllegalStateException> { list.bindWindow(0..0) }
        assertEquals("lazy boom", failure.message)
        assertTrue(errors.isEmpty(), "synchronous failure must not be duplicated through onError")
        assertEquals(0, runtime.activeMountCount)
        assertEquals(1, otherDisposed)
        assertEquals(1, lazyDisposed)
        assertEquals(0, other.rootNode.childCount)
        assertEquals(0, lazyMount.rootNode.childCount)
        assertEquals(1, stops)

        // Stale handles are inert and hooks never run twice.
        other.dispose()
        lazyMount.dispose()
        assertEquals(1, otherDisposed)
        assertEquals(1, lazyDisposed)
        assertEquals(0, runtime.activeMountCount)

        // Never retry the dead lazy list: a fresh mount starts a clean generation and
        // recomposes on the next frame.
        fail = false
        var freshValue by mutableStateOf(1)
        val fresh = runtime.mount(TestWidgetFactory()) {
            Text("fresh:$freshValue")
        }
        assertEquals(1, runtime.activeMountCount)
        assertEquals(2, starts)
        assertEquals("fresh:1", (fresh.rootNode.childAt(0) as TestTextNode).text)
        freshValue = 2
        clock.sendFrame()
        assertEquals("fresh:2", (fresh.rootNode.childAt(0) as TestTextNode).text)
        fresh.dispose()
        assertEquals(0, runtime.activeMountCount)
        assertEquals(2, stops)
    }

    @Test
    fun cancellationExceptionCompositionFailureRetiresGenerationOnceAndAllowsFreshRemount() = runTest {
        val clock = ManualFrameClock()
        var starts = 0
        var stops = 0
        var disposedA = 0
        var disposedB = 0
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onStart = { starts++ },
            onStop = { stops++ },
            onError = { errors += it },
        )
        var fail by mutableStateOf(false)
        val mountA = runtime.mount(TestWidgetFactory(), onDispose = { disposedA++ }) {
            if (fail) throw CancellationException("cancel boom") else Text("A")
        }
        val mountB = runtime.mount(TestWidgetFactory(), onDispose = { disposedB++ }) {
            Text("B")
        }
        assertEquals(2, runtime.activeMountCount)

        fail = true
        clock.sendFrame()

        // Coroutine cancellation semantics must not silently kill the recomposer loop while
        // leaving the generation live: the failure is reported once and every mount retires.
        assertEquals(1, errors.size)
        assertTrue(errors.single() is CancellationException)
        assertEquals("cancel boom", errors.single().message)
        assertEquals(0, runtime.activeMountCount)
        assertEquals(1, disposedA)
        assertEquals(1, disposedB)
        assertEquals(0, mountA.rootNode.childCount)
        assertEquals(0, mountB.rootNode.childCount)
        assertEquals(1, stops)

        mountA.dispose()
        mountB.dispose()
        assertEquals(1, disposedA)
        assertEquals(1, disposedB)
        assertEquals(0, runtime.activeMountCount)

        var freshValue by mutableStateOf(1)
        val fresh = runtime.mount(TestWidgetFactory()) {
            Text("fresh:$freshValue")
        }
        assertEquals(1, runtime.activeMountCount)
        assertEquals(2, starts)
        assertEquals("fresh:1", (fresh.rootNode.childAt(0) as TestTextNode).text)
        freshValue = 2
        clock.sendFrame()
        assertEquals("fresh:2", (fresh.rootNode.childAt(0) as TestTextNode).text)
        fresh.dispose()
        assertEquals(0, runtime.activeMountCount)
        assertEquals(2, stops)
    }

    @Test
    fun remountInsideDisposeHookDuringInitialFailureKeepsNewGenerationAlive() = runTest {
        val clock = ManualFrameClock()
        var starts = 0
        var stops = 0
        var failedMountDisposeRuns = 0
        var freshDisposed = 0
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onStart = { starts++ },
            onStop = { stops++ },
            onError = { errors += it },
        )
        var fresh: BirchMount? = null
        var freshValue by mutableStateOf(1)
        val failure = assertFailsWith<IllegalStateException> {
            runtime.mount(TestWidgetFactory(), onDispose = { failedMountDisposeRuns++ }) {
                DisposableEffect(Unit) {
                    onDispose {
                        // Dispose runs during the failed mount's unwind. Because the poisoned
                        // generation is retired first, this mount lands on a fresh generation
                        // instead of joining the one being torn down.
                        fresh = runtime.mount(TestWidgetFactory(), onDispose = { freshDisposed++ }) {
                            Text("fresh:$freshValue")
                        }
                    }
                }
                SideEffect { error("side effect boom") }
            }
        }
        assertEquals("side effect boom", failure.message)
        assertTrue(errors.isEmpty(), "initial composition failure stays synchronous-only")
        assertTrue(fresh != null)
        assertEquals(1, runtime.activeMountCount)
        assertEquals(1, failedMountDisposeRuns)
        assertEquals(1, starts)
        assertEquals(0, stops)

        val mounted = fresh!!
        assertEquals("fresh:1", (mounted.rootNode.childAt(0) as TestTextNode).text)
        freshValue = 2
        clock.sendFrame()
        assertEquals("fresh:2", (mounted.rootNode.childAt(0) as TestTextNode).text)

        mounted.dispose()
        mounted.dispose() // idempotent
        assertEquals(0, runtime.activeMountCount)
        assertEquals(1, freshDisposed)
        assertEquals(1, starts)
        assertEquals(1, stops)
    }

    @Test
    fun engineInvalidatedDuringSetContentDoesNotReturnLiveHandle() = runTest {
        // With an Unconfined main dispatcher a LaunchedEffect that fails synchronously
        // runs the terminal failure path reentrantly: the engine generation is closed
        // while mount() is still inside setContent. mount() must check the generation on
        // return and explicitly unwind (dispose the just-composed content, invoke the
        // hook, surface a clear failure) instead of returning a handle that looks live
        // but is backed by a canceled Recomposer and disposed observers. The async
        // engine failure is classified terminally exactly once; the unwind must not
        // double-clean observers or hooks.
        val clock = ManualFrameClock()
        val errors = mutableListOf<Throwable>()
        var starts = 0
        var stops = 0
        var hookRuns = 0
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onStart = { starts++ },
            onStop = { stops++ },
            onError = { errors += it },
        )

        val failure = assertFailsWith<IllegalStateException> {
            runtime.mount(TestWidgetFactory(), onDispose = { hookRuns++ }) {
                LaunchedEffect(Unit) { error("engine killed during setContent") }
                Text("B")
            }
        }
        assertTrue(failure.message!!.contains("invalidated"))
        // The async engine failure itself was reported through onError exactly once.
        assertEquals(1, errors.size)
        assertEquals("engine killed during setContent", errors.single().message)
        assertEquals(0, runtime.activeMountCount)
        assertEquals(1, hookRuns)
        // Balanced bracket for the aborted generation.
        assertEquals(1, starts)
        assertEquals(1, stops)

        // A later mount starts a clean generation.
        var valueC by mutableStateOf(1)
        val mountC = runtime.mount(TestWidgetFactory()) {
            Text("C:$valueC")
        }
        assertEquals("C:1", (mountC.rootNode.childAt(0) as TestTextNode).text)
        valueC = 2
        clock.sendFrame()
        assertEquals("C:2", (mountC.rootNode.childAt(0) as TestTextNode).text)
        mountC.dispose()
        assertEquals(0, runtime.activeMountCount)
        assertEquals(2, stops)
    }

    @Test
    fun lazyRemountDuringSynchronousBindFailureLandsOnFreshGeneration() = runTest {
        val clock = ManualFrameClock()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onError = { error("synchronous lazy failure must not be reported through onError: $it") },
        )
        var fresh: BirchMount? = null
        val mount = runtime.mount(TestWidgetFactory()) {
            LazyColumn {
                items(2) { idx ->
                    if (idx == 0) {
                        DisposableEffect(Unit) {
                            onDispose {
                                // Rollback of the failed bind disposes the already-composed item;
                                // its cleanup remounts and must land on a clean generation because
                                // the poisoned generation was unpublished before cleanup ran.
                                fresh = runtime.mount(TestWidgetFactory()) { Text("fresh") }
                            }
                        }
                    } else {
                        error("lazy boom")
                    }
                }
            }
        }
        try {
            val list = mount.rootNode.childAt(0) as TestLazyListNode
            val failure = assertFailsWith<IllegalStateException> { list.bindWindow(0..1) }
            assertEquals("lazy boom", failure.message)
            assertTrue(fresh != null)
            assertEquals(1, runtime.activeMountCount)
        } finally {
            mount.dispose()
            fresh?.dispose()
        }
    }

    @Test
    fun asyncLazyFailureEscapingRecompositionRetiresGenerationAndReportsOnce() = runTest {
        val clock = ManualFrameClock()
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onError = { errors += it },
        )
        var bind by mutableStateOf(false)
        val mount = runtime.mount(TestWidgetFactory()) {
            val root = LocalBirchRoot.current!!
            LazyColumn { items(2) { error("lazy boom") } }
            if (bind) {
                SideEffect {
                    (root.childAt(0) as TestLazyListNode).bindWindow(0..0)
                }
            }
        }
        try {
            bind = true
            clock.sendFrame()
            assertEquals(0, runtime.activeMountCount)
            assertEquals(listOf("lazy boom"), errors.map { it.message })
            assertEquals(1, errors.size)
        } finally {
            mount.dispose()
        }
    }

    @Test
    fun nestedLazyCommitFailureDuringOuterPromotionDetachesBeforeRuntimeTeardown() = runTest {
        val clock = ManualFrameClock()
        val events = mutableListOf<String>()
        var lazyListsCreated = 0
        val factory = object : WidgetFactory by TestWidgetFactory() {
            override fun lazyList(): BirchLazyListNode =
                RecordingLazyListNode(events, bindOnCommit = lazyListsCreated++ > 0)
        }
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onError = { errors += it },
        )
        val mount = runtime.mount(factory) {
            LazyColumn {
                items(2, key = { "k$it" }) { idx ->
                    if (idx == 0) {
                        Text("outer-0")
                    } else {
                        LazyColumn {
                            items(1, key = { "n0" }) { error("nested boom") }
                        }
                    }
                }
            }
        }
        try {
            val outer = mount.rootNode.childAt(0) as RecordingLazyListNode
            // Prefetch only item 0: its slot is later promoted while item 1 is freshly
            // composed. During item 1's setContent the nested lazy list commits and fails,
            // notifying the coordinator while the outer bind operation is still in flight.
            outer.prefetchRange(0..0)
            val failure = assertFailsWith<IllegalStateException> { outer.bindWindow(0..1) }
            assertEquals("nested boom", failure.message)
            assertTrue(errors.isEmpty(), "synchronous bind failure must not notify onError")
            assertEquals(0, runtime.activeMountCount)
            assertEquals(
                listOf("attach:k0", "detach:k0", "dispose:k0"),
                events.filter { it.endsWith(":k0") },
                "promoted slot must be detached once by outer rollback before runtime teardown disposes it",
            )
        } finally {
            mount.dispose()
        }
    }

    @Test
    fun lazyLaunchedEffectFailureDuringBindRetiresAfterUnwindingSlots() = runTest {
        val clock = ManualFrameClock()
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onError = { errors += it },
        )
        val mount = runtime.mount(TestWidgetFactory()) {
            LazyColumn {
                items(2) { index ->
                    if (index == 1) LaunchedEffect(Unit) { error("failed effect") }
                    Text("row $index")
                }
            }
        }
        val list = mount.rootNode.childAt(0) as TestLazyListNode
        try {
            val failure = assertFailsWith<IllegalStateException> { list.bindWindow(0..1) }
            assertEquals("failed effect", failure.message)
            assertEquals(0, runtime.activeMountCount)
            assertEquals(0, list.slotManager.activeSlotCount)
            assertEquals(list.slotManager.createdSlotsCount, list.slotManager.disposedSlotsCount)
            assertEquals(2, list.slotManager.createdSlotsCount)
            assertEquals(listOf("failed effect"), errors.map { it.message })
        } finally {
            mount.dispose()
            list.slotManager.disposeAll()
        }
    }

    @Test
    fun lazyLaunchedEffectFailureWithDisposeInOnErrorDoesNotClearHostEagerly() = runTest {
        // Regression: onError calling mount.dispose() while the terminal-failure teardown
        // is still deferred (nested lazy slot operation in flight) must not clear the host
        // prematurely. MountImpl.dispose() is inert on the retired generation; the
        // coordinator's deferred disposal (disposeAfterTerminalFailure) exclusively owns
        // the queued mount teardown.
        val clock = ManualFrameClock()
        val errors = mutableListOf<Throwable>()
        var hookRuns = 0
        lateinit var mount: BirchMount
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onError = { errors += it; mount.dispose() },
        )
        mount = runtime.mount(TestWidgetFactory(), onDispose = { hookRuns++ }) {
            LazyColumn {
                items(2) { index ->
                    if (index == 1) LaunchedEffect(Unit) { error("failed effect") }
                    Text("row $index")
                }
            }
        }
        val list = mount.rootNode.childAt(0) as TestLazyListNode
        try {
            val failure = assertFailsWith<IllegalStateException> { list.bindWindow(0..1) }
            assertEquals("failed effect", failure.message)
            // The host was not cleared eagerly by the onError-driven dispose: no owned slots.
            assertEquals(0, runtime.activeMountCount)
            assertEquals(0, list.slotManager.activeSlotCount)
            assertEquals(0, list.slotManager.prefetchedSlotCount)
            // Every created slot is disposed exactly once; hook and onError fire exactly once.
            assertEquals(2, list.slotManager.createdSlotsCount)
            assertEquals(list.slotManager.createdSlotsCount, list.slotManager.disposedSlotsCount)
            assertEquals(1, hookRuns)
            assertEquals(listOf("failed effect"), errors.map { it.message })
        } finally {
            mount.dispose()
            list.slotManager.disposeAll()
        }
        // Stale handle stays inert: no double hook, no double onError.
        mount.dispose()
        assertEquals(1, hookRuns)
        assertEquals(1, errors.size)
    }

    @Test
    fun staleAcquireSlotFailsInsteadOfReturningDisposedSlot() = runTest {
        val clock = ManualFrameClock()
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onError = { errors += it },
        )
        val mount = runtime.mount(TestWidgetFactory()) {
            LazyColumn {
                items(1) { index ->
                    if (index == 0) LaunchedEffect(Unit) { error("failed acquire effect") }
                    Text("row $index")
                }
            }
        }
        val list = mount.rootNode.childAt(0) as TestLazyListNode
        try {
            val failure = assertFailsWith<IllegalStateException> { list.acquireSlot(0) }
            assertEquals("failed acquire effect", failure.message)
            assertEquals(0, runtime.activeMountCount)
            assertEquals(0, list.slotManager.activeSlotCount)
            assertEquals(1, list.slotManager.createdSlotsCount)
            assertEquals(1, list.slotManager.disposedSlotsCount)
            assertEquals(listOf("failed acquire effect"), errors.map { it.message })
        } finally {
            mount.dispose()
            list.slotManager.disposeAll()
        }
    }

    @Test
    fun failingMountDuringRecompositionSideEffectRetiresAndReportsOnce() = runTest {
        val clock = ManualFrameClock()
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onError = { errors += it },
        )
        var trigger by mutableStateOf(false)
        val mount = runtime.mount(TestWidgetFactory()) {
            if (trigger) {
                SideEffect {
                    runtime.mount(TestWidgetFactory()) { error("mount boom") }
                }
            }
        }
        try {
            trigger = true
            clock.sendFrame()
            assertEquals(0, runtime.activeMountCount)
            assertEquals(listOf("mount boom"), errors.map { it.message })
        } finally {
            mount.dispose()
        }
    }

    @Test
    fun nestedFailingMountDuringPromotionUnwindsBeforeRuntimeTeardown() = runTest {
        val clock = ManualFrameClock()
        val events = mutableListOf<String>()
        val factory = object : WidgetFactory by TestWidgetFactory() {
            override fun lazyList(): BirchLazyListNode =
                RecordingLazyListNode(events, bindOnCommit = false)
        }
        val errors = mutableListOf<Throwable>()
        val runtime = BirchRuntime(
            mainDispatcher = Dispatchers.Unconfined,
            frameClock = clock,
            onError = { errors += it },
        )
        val mount = runtime.mount(factory) {
            LazyColumn {
                items(2, key = { "k$it" }) { index ->
                    if (index == 0) {
                        Text("outer-0")
                    } else {
                        SideEffect {
                            // Fails while the outer bind is still composing k1, after k0
                            // was already promoted and attached in this same bind pass.
                            runtime.mount(TestWidgetFactory()) { error("nested mount boom") }
                        }
                    }
                }
            }
        }
        try {
            val outer = mount.rootNode.childAt(0) as RecordingLazyListNode
            outer.prefetchRange(0..0)
            val failure = assertFailsWith<IllegalStateException> { outer.bindWindow(0..1) }
            assertEquals("nested mount boom", failure.message)
            assertTrue(errors.isEmpty(), "synchronous mount failure must not notify onError")
            assertEquals(0, runtime.activeMountCount)
            assertEquals(
                listOf("attach:k0", "detach:k0", "dispose:k0"),
                events.filter { it.endsWith(":k0") },
                "promoted slot must be detached by rollback before runtime teardown disposes it",
            )
        } finally {
            mount.dispose()
        }
    }
}

private class RecordingLazyListNode(
    private val events: MutableList<String>,
    private val bindOnCommit: Boolean,
) : BirchLazyListNode() {
    override fun onSlotAttached(slot: LazyItemSlot) {
        events += "attach:${slot.key}"
    }

    override fun onSlotDetached(slot: LazyItemSlot) {
        events += "detach:${slot.key}"
    }

    override fun onSlotDisposed(slot: LazyItemSlot) {
        events += "dispose:${slot.key}"
    }

    override fun onCommitted() {
        if (bindOnCommit) bindWindow(0..0)
    }
}
