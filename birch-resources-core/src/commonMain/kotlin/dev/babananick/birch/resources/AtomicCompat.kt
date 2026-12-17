@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources

import kotlin.concurrent.atomics.AtomicReference

/** Kotlin 2.1-compatible atomic CAS update loop (`AtomicReference.update` requires Kotlin 2.2+). */
internal inline fun <T> AtomicReference<T>.updateCompat(transform: (T) -> T) {
    while (true) {
        val current = load()
        if (compareAndSet(current, transform(current))) return
    }
}
