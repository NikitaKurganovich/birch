package dev.babananick.birch.core.devtools

import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import dev.babananick.birch.core.BirchNode
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.TimeSource

/**
 * DevTools data layer (ROADMAP D1). Two kinds of counters:
 *
 * - **Per-node counters** live directly on [BirchNode] as plain `Int` fields —
 *   always on, zero allocation, incremented by the node mutators on the
 *   composition thread. They are **property-write / structural-edit counters**,
 *   *not* Compose's scoped-recomposition counts (documented as such on purpose).
 * - **Global counters** live here, polled by [DevOverlay].
 */

/** Aggregated DevTools counters for a node and its subtree. */
public data class BirchNodeStats(
    public val nodeCount: Int,
    public val propertyUpdates: Int,
    public val insertions: Int,
    public val removals: Int,
    public val childMoves: Int,
)

/**
 * Walks [node]'s subtree (itself included) and aggregates the per-node counters.
 * Cheap enough to run at overlay refresh rate (a few hundred nodes typical).
 */
public fun BirchNode.devStats(): BirchNodeStats {
    var nodes = 0
    var props = 0
    var ins = 0
    var rem = 0
    var moves = 0
    fun visit(n: BirchNode) {
        nodes++
        props += n.propertyUpdates
        ins += n.insertions
        rem += n.removals
        moves += n.childMoves
        n.visitStatsChildren(::visit)
    }
    visit(this)
    return BirchNodeStats(nodes, props, ins, rem, moves)
}

/**
 * Composition-level counters. [installObserver] reference-counts a single
 * process-global snapshot apply observer across active compositions; dispose
 * the returned handle with the composition's teardown (see `BirchRoot.dispose`).
 *
 * These are deliberately **atomic fields, not snapshot state**: writing snapshot
 * state from inside an apply observer feeds the global write observer and loops
 * the apply pass forever. Observers (the DevOverlay) poll them at a low rate.
 */
@OptIn(ExperimentalAtomicApi::class)
public object BirchDevTools {

    private class ObserverState(
        val count: Int,
        val handle: ObserverHandle?,
    )

    private val applyPassesCount = AtomicInt(0)
    private val changedObjectsCount = AtomicInt(0)
    private val observerState = AtomicReference(ObserverState(0, null))

    /** Completed apply passes since process start. */
    public val applyPasses: Int get() = applyPassesCount.load()

    /** Total objects changed across all apply passes. */
    public val changedObjects: Int get() = changedObjectsCount.load()

    public fun installObserver(): ObserverHandle {
        var needInstall = false
        while (true) {
            val cur = observerState.load()
            val next = ObserverState(cur.count + 1, cur.handle)
            if (observerState.compareAndSet(cur, next)) {
                needInstall = (cur.handle == null)
                break
            }
        }
        if (needInstall) {
            val candidate = Snapshot.registerApplyObserver { changed, _ ->
                if (observerState.load().count > 0) {
                    applyPassesCount.fetchAndAdd(1)
                    changedObjectsCount.fetchAndAdd(changed.size)
                }
            }
            while (true) {
                val cur = observerState.load()
                if (cur.count == 0 || cur.handle != null) {
                    candidate.dispose()
                    break
                }
                if (observerState.compareAndSet(cur, ObserverState(cur.count, candidate))) {
                    break
                }
            }
        }
        val disposed = AtomicBoolean(false)
        return ObserverHandle {
            if (!disposed.exchange(true)) {
                var toDispose: ObserverHandle? = null
                while (true) {
                    val cur = observerState.load()
                    if (cur.count <= 0) break
                    val nextCount = cur.count - 1
                    val next = if (nextCount == 0) {
                        toDispose = cur.handle
                        ObserverState(0, null)
                    } else {
                        toDispose = null
                        ObserverState(nextCount, cur.handle)
                    }
                    if (observerState.compareAndSet(cur, next)) {
                        toDispose?.dispose()
                        break
                    }
                }
            }
        }
    }

    /** Test/teardown helper: zeroes the global counters. */
    internal fun reset() {
        applyPassesCount.store(0)
        changedObjectsCount.store(0)
    }
}

/**
 * Frame timing from hosts (ROADMAP D1). Hosts call [recordFrame] once per frame:
 * web (RAF delta), GTK4 (`GdkFrameClock` tick delta), iOS (CADisplayLink delta).
 * Android's mirror has no frame clock of its own — documented as "N/A (hosted
 * frames)". All calls must come from the host's frame thread (single-threaded
 * everywhere Birch runs, so no locking).
 *
 * [tick] is a plain version bumped at a fixed low rate (~4 Hz) — deliberately
 * not snapshot state: a per-frame state write would itself show up as apply
 * passes in the counters. Observers (the DevOverlay) poll at that rate.
 */
public object FrameMonitor {

    private const val WINDOW = 120 // ~2s at 60fps
    private const val BUMP_PERIOD_NANOS = 250_000_000L // ~4 Hz observer tick

    private val ring = LongArray(WINDOW)
    private var head = 0
    private var count = 0
    private var windowNanos = 0L
    private var tickValue = 0
    private var lastBump = TimeSource.Monotonic.markNow()

    /** Version bumped ~4×/s while frames flow; informational. */
    public val tick: Int get() = tickValue

    public fun recordFrame(durationNanos: Long) {
        if (durationNanos <= 0) return
        if (count == WINDOW) windowNanos -= ring[head]
        ring[head] = durationNanos
        head = (head + 1) % WINDOW
        if (count < WINDOW) count++
        windowNanos += durationNanos
        val now = TimeSource.Monotonic.markNow()
        if ((now - lastBump).inWholeNanoseconds > BUMP_PERIOD_NANOS) {
            lastBump = now
            tickValue++
        }
    }

    /** Frames currently in the sliding window. */
    public fun frameCount(): Int = count

    /** Average fps over the sliding window (0.0 before two frames have elapsed). */
    public fun fps(): Double {
        if (count < 2) return 0.0
        val seconds = windowNanos / 1_000_000_000.0
        return if (seconds <= 0.0) 0.0 else count / seconds
    }

    /** [p]-percentile frame duration in milliseconds over the window. */
    public fun frameMsPercentile(p: Double): Double {
        if (count == 0) return 0.0
        val sorted = ring.slice(0 until count).sorted()
        val index = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.size - 1)
        return sorted[index] / 1_000_000.0
    }

    /** Test helper: clears recorded frame timings. */
    internal fun reset() {
        ring.fill(0L)
        head = 0
        count = 0
        windowNanos = 0L
        tickValue = 0
        lastBump = TimeSource.Monotonic.markNow()
    }
}
