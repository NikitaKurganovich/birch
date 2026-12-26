package dev.babananick.birch.core

/** Runs [block], suppressing any failure onto this throwable without masking it. */
internal inline fun Throwable.captureCleanup(block: () -> Unit) {
    try {
        block()
    } catch (cleanup: Throwable) {
        addSuppressed(cleanup)
    }
}

/**
 * Collects cleanup failures in processing order: the first failure is rethrown by
 * [throwIfAny] with every later failure attached as a suppressed exception.
 */
internal class CleanupFailureCollector {
    private var firstFailure: Throwable? = null

    fun attempt(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            record(t)
        }
    }

    fun record(failure: Throwable) {
        val first = firstFailure
        if (first == null) firstFailure = failure else first.addSuppressed(failure)
    }

    fun throwIfAny() {
        firstFailure?.let { throw it }
    }
}
