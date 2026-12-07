package dev.babananick.birch.core.devtools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.LocalBirchRoot
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.delay

/** One DevOverlay sample: instantaneous stats over the sliding window. */
public data class DevOverlayStats(
    public val fps: Double,
    public val frameMsP50: Double,
    public val frameMsP95: Double,
    public val applyPassesPerSec: Double,
    public val propertyUpdatesPerSec: Double?,
    public val changedObjectsPerSec: Double,
    public val nodeCount: Int?,
)

/**
 * DevTools overlay (ROADMAP D2): a small translucent panel rendering the common
 * counters with Birch's own widgets — zero per-renderer work, runs on every host.
 *
 * Apps opt in by placing `<DevOverlay/>` in their tree. The overlay is refreshed at
 * ~4 Hz (driven by [FrameMonitor.tick]); rates are deltas between samples. The
 * **observer effect is admitted**: the overlay's own recompositions appear in the
 * counters it displays (they remain exact).
 */
private class RootTracker {
    var root: BirchRootNode? = null
    private var epoch: Int = 0

    fun update(next: BirchRootNode?): Int {
        if (root !== next) {
            root = next
            epoch++
        }
        return epoch
    }
}

@Composable
@BirchComposable
public fun DevOverlay(
    visible: Boolean = true,
    modifier: Modifier = Modifier,
    pollMillis: Long = 250,
) {
    if (!visible) return
    val root = LocalBirchRoot.current
    val tracker = remember { RootTracker() }
    val epoch = tracker.update(root)
    var stats by remember { mutableStateOf<DevOverlayStats?>(null) }

    LaunchedEffect(epoch, pollMillis) {
        val currentRoot = tracker.root
        var lastStats = currentRoot?.devStats()
        var lastApply = BirchDevTools.applyPasses
        var lastChanged = BirchDevTools.changedObjects
        val sampleInterval = pollMillis / 1000.0
        while (true) {
            delay(pollMillis)
            val now = tracker.root?.devStats()
            val apply = BirchDevTools.applyPasses
            val changed = BirchDevTools.changedObjects
            val propRate = if (now != null && lastStats != null) {
                (now.propertyUpdates - lastStats.propertyUpdates).coerceAtLeast(0) / sampleInterval
            } else {
                null
            }
            stats = DevOverlayStats(
                fps = FrameMonitor.fps(),
                frameMsP50 = FrameMonitor.frameMsPercentile(0.5),
                frameMsP95 = FrameMonitor.frameMsPercentile(0.95),
                applyPassesPerSec = (apply - lastApply).coerceAtLeast(0) / sampleInterval,
                propertyUpdatesPerSec = propRate,
                changedObjectsPerSec = (changed - lastChanged).coerceAtLeast(0) / sampleInterval,
                nodeCount = now?.nodeCount,
            )
            lastStats = now
            lastApply = apply
            lastChanged = changed
        }
    }

    val snapshot = stats
    val hostedFrames = root == null && FrameMonitor.frameCount() == 0
    Column(
        modifier = modifier,
        alignment = Alignment.Start,
        arrangement = dev.babananick.birch.core.ui.Arrangement.spacedBy(2.dp),
        style = style {
            background = SolidColor(Color(alpha = 0.82f, red = 0.10f, green = 0.11f, blue = 0.13f))
            cornerRadius = 8.dp
        },
    ) {
        OverlayLine("Birch DevTools")
        if (snapshot == null) {
            OverlayLine("…")
        } else {
            OverlayLine(
                if (hostedFrames) "fps        N/A (hosted)"
                else "fps        " + snapshot.fps.toDisplay(),
            )
            OverlayLine(
                if (hostedFrames) "frame p50  N/A"
                else "frame p50  " + snapshot.frameMsP50.toDisplay(fractionDigits = 1) + " ms",
            )
            OverlayLine(
                if (hostedFrames) "frame p95  N/A"
                else "frame p95  " + snapshot.frameMsP95.toDisplay(fractionDigits = 1) + " ms",
            )
            OverlayLine("apply/s    " + snapshot.applyPassesPerSec.toDisplay())
            OverlayLine(
                "prop/s     " + (snapshot.propertyUpdatesPerSec?.toDisplay() ?: "N/A (direct)"),
            )
            OverlayLine("changed/s  " + snapshot.changedObjectsPerSec.toDisplay())
            OverlayLine(
                "nodes      " + (snapshot.nodeCount?.toString() ?: "N/A (direct)"),
            )
        }
    }
}

@Composable
@BirchComposable
private fun OverlayLine(text: String) {
    Text(
        text,
        textStyle = TextStyle(
            fontSize = 12.dp,
            color = Color(0xFFE8EAEEu),
        ),
    )
}

/** Common-stdlib-safe number formatting (no JVM String.format). */
internal fun Double.toDisplay(fractionDigits: Int = 0): String {
    var pow = 1L
    repeat(fractionDigits) { pow *= 10L }
    val scaled = this * pow.toDouble()
    val rounded = (if (scaled < 0.0) scaled - 0.5 else scaled + 0.5).toLong()
    val negative = rounded < 0L
    val absRounded = if (negative) -rounded else rounded
    val whole = absRounded / pow
    val frac = absRounded % pow
    val sign = if (negative) "-" else ""
    var text = "$sign$whole"
    if (fractionDigits > 0) {
        text += "."
        var digits = frac.toString()
        while (digits.length < fractionDigits) digits = "0$digits"
        text += digits
    }
    return text
}
