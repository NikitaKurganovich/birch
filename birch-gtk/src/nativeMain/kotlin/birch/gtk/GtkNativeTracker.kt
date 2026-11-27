@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package birch.gtk

import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Tracks active native GTK handles (`GtkWidget*`, `GtkCssProvider*`, `GtkApplication*`)
 * and `StableRef` allocations created by `birch-gtk` for leak verification in `nativeTest`.
 */
internal object GtkNativeTracker {
    private val handleCounter = AtomicInt(0)
    private val stableRefCounter = AtomicInt(0)

    val activeHandles: Int get() = handleCounter.load()
    val activeStableRefs: Int get() = stableRefCounter.load()
    val activeCount: Int get() = handleCounter.load() + stableRefCounter.load()

    fun onHandleAcquired() {
        handleCounter.fetchAndAdd(1)
    }

    fun onHandleReleased() {
        handleCounter.addAndFetch(-1)
    }

    fun <T : Any> createStableRef(value: T): StableRef<T> {
        stableRefCounter.fetchAndAdd(1)
        return StableRef.create(value)
    }

    fun disposeStableRef(ref: StableRef<*>) {
        ref.dispose()
        stableRefCounter.addAndFetch(-1)
    }

    fun disposeStableRefPointer(ptr: COpaquePointer?) {
        if (ptr == null) return
        ptr.asStableRef<Any>().dispose()
        stableRefCounter.addAndFetch(-1)
    }

    fun resetForTest() {
        handleCounter.store(0)
        stableRefCounter.store(0)
    }
}
