package birch.core.devtools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import birch.core.LocalBirchRoot
import birch.core.style.SolidColor
import birch.core.style.style
import birch.core.ui.Color
import birch.core.ui.Alignment
import birch.core.ui.Modifier
import birch.core.ui.TextStyle
import birch.core.ui.dp
import birch.core.widgets.Column
import birch.core.widgets.Text
import kotlinx.coroutines.delay

/** One DevOverlay sample: instantaneous stats over the sliding window. */
public data class DevOverlayStats(
    public val fps: Double,
    public val frameMsP50: Double,
    public val frameMsP95: Double,
    public val applyPassesPerSec: Double,
    public val propertyUpdatesPerSec: Double,
    public val changedObjectsPerSec: Double,
    public val nodeCount: Int,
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
@Composable
public fun DevOverlay(
    visible: Boolean = true,
    modifier: Modifier = Modifier,
    pollMillis: Long = 250,
) {
    if (!visible) return
    val root = LocalBirchRoot.current
    var stats by remember { mutableStateOf<DevOverlayStats?>(null) }

    LaunchedEffect(pollMillis) {
        var lastStats = root.devStats()
        var lastApply = BirchDevTools.applyPasses
        var lastChanged = BirchDevTools.changedObjects
        val sampleInterval = pollMillis / 1000.0
        while (true) {
            delay(pollMillis)
            val now = root.devStats()
            val apply = BirchDevTools.applyPasses
            val changed = BirchDevTools.changedObjects
            stats = DevOverlayStats(
                fps = FrameMonitor.fps(),
                frameMsP50 = FrameMonitor.frameMsPercentile(0.5),
                frameMsP95 = FrameMonitor.frameMsPercentile(0.95),
                applyPassesPerSec = (apply - lastApply) / sampleInterval,
                propertyUpdatesPerSec = (now.propertyUpdates - lastStats.propertyUpdates) / sampleInterval,
                changedObjectsPerSec = (changed - lastChanged) / sampleInterval,
                nodeCount = now.nodeCount,
            )
            lastStats = now
            lastApply = apply
            lastChanged = changed
        }
    }

    val snapshot = stats
    Column(
        modifier = modifier,
        alignment = Alignment.Start,
        arrangement = birch.core.ui.Arrangement.spacedBy(2.dp),
        style = style {
            background = SolidColor(Color(alpha = 0.82f, red = 0.10f, green = 0.11f, blue = 0.13f))
            cornerRadius = 8.dp
        },
    ) {
        OverlayLine("Birch DevTools")
        if (snapshot == null) {
            OverlayLine("…")
        } else {
            OverlayLine("fps        " + snapshot.fps.toDisplay())
            OverlayLine("frame p50  " + snapshot.frameMsP50.toDisplay(fractionDigits = 1) + " ms")
            OverlayLine("frame p95  " + snapshot.frameMsP95.toDisplay(fractionDigits = 1) + " ms")
            OverlayLine("apply/s    " + snapshot.applyPassesPerSec.toDisplay())
            OverlayLine("prop/s     " + snapshot.propertyUpdatesPerSec.toDisplay())
            OverlayLine("changed/s  " + snapshot.changedObjectsPerSec.toDisplay())
            OverlayLine("nodes      " + snapshot.nodeCount)
        }
    }
}

@Composable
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
private fun Double.toDisplay(fractionDigits: Int = 0): String {
    var pow = 1.0
    repeat(fractionDigits) { pow *= 10 }
    val scaled = this * pow
    val rounded = (if (scaled < 0) scaled - 0.5 else scaled + 0.5).toLong()
    val whole = rounded / pow
    val frac = (if (rounded < 0) -rounded else rounded) % pow.toLong()
    var text = whole.toLong().toString()
    if (fractionDigits > 0) {
        text += "."
        var digits = frac.toString()
        while (digits.length < fractionDigits) digits = "0$digits"
        text += digits
    }
    return text
}
