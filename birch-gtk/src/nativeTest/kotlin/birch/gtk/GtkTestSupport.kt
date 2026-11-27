@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package birch.gtk

import birch.core.FramePulseClock
import birch.gtk.cinterop.birch_gtk_init_check
import birch.gtk.cinterop.birch_gtk_main_context_iteration
import kotlinx.cinterop.toKString
import platform.posix.getenv

internal fun requireGtkDisplay(): Boolean {
    val initialized = birch_gtk_init_check() != 0
    if (!initialized) {
        val required = getenv("BIRCH_REQUIRE_GTK_DISPLAY")?.toKString() == "1"
        if (required) {
            throw AssertionError(
                "BIRCH_REQUIRE_GTK_DISPLAY=1 is set, but birch_gtk_init_check() returned 0 (no GTK display available)"
            )
        }
    }
    return initialized
}

internal fun drainGtkLoop(maxIterations: Int = 64) {
    var remaining = maxIterations
    while (remaining > 0 && birch_gtk_main_context_iteration(0) != 0) {
        remaining--
    }
}

internal class GtkTestFrameClock : FramePulseClock() {
    private var nowNanos: Long = 0L

    fun pump(steps: Int = 2, stepNanos: Long = 16_666_666L) {
        repeat(steps) {
            drainGtkLoop()
            nowNanos += stepNanos
            pulse(nowNanos)
            drainGtkLoop()
        }
    }
}
