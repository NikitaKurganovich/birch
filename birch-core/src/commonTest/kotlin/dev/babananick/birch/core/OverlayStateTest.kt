package dev.babananick.birch.core

import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.BottomSheetState
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.OverlayPhase
import dev.babananick.birch.core.widgets.OverlayState
import dev.babananick.birch.core.widgets.resolveVisualTransform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class OverlayStateTest {

    @Test
    fun showAndDismissWithNoneSettlesImmediately() {
        val s = OverlayState()
        assertFalse(s.isVisible)
        s.show(OverlayAnimation.None)
        assertTrue(s.targetVisible)
        assertEquals(OverlayPhase.Visible, s.phase)
        assertEquals(1f, s.progress)
        assertTrue(s.isMounted)
        assertTrue(s.dismiss(OverlayDismissReason.Programmatic, animation = OverlayAnimation.None))
        assertFalse(s.targetVisible)
        assertEquals(OverlayPhase.Hidden, s.phase)
        assertEquals(0f, s.progress)
        assertEquals(OverlayDismissReason.Programmatic, s.lastDismissReason)
    }

    @Test
    fun confirmDismissCanVeto() {
        val s = OverlayState(confirmDismiss = { it != OverlayDismissReason.OutsideClick })
        s.show(OverlayAnimation.None)
        assertFalse(s.dismiss(OverlayDismissReason.OutsideClick))
        assertTrue(s.targetVisible)
        assertTrue(s.dismiss(OverlayDismissReason.EscapeOrBack))
        assertFalse(s.targetVisible)
    }

    @Test
    fun forceBypassesConfirmDismiss() {
        val s = OverlayState(confirmDismiss = { false })
        s.show(OverlayAnimation.None)
        assertFalse(s.dismiss(OverlayDismissReason.Programmatic))
        assertTrue(s.targetVisible)
        assertTrue(s.dismiss(OverlayDismissReason.Programmatic, force = true))
        assertFalse(s.targetVisible)
    }

    @Test
    fun toggleSwitches() {
        val s = OverlayState()
        s.toggle(OverlayAnimation.None)
        assertTrue(s.targetVisible)
        s.toggle(OverlayAnimation.None)
        assertFalse(s.targetVisible)
    }

    @Test
    fun showImmediatelyAndDismissImmediately() {
        val s = OverlayState()
        s.showImmediately()
        assertEquals(1f, s.progress)
        assertEquals(OverlayPhase.Visible, s.phase)
        assertTrue(s.dismissImmediately(OverlayDismissReason.PlatformClose))
        assertEquals(OverlayPhase.Hidden, s.phase)
        assertEquals(OverlayDismissReason.PlatformClose, s.lastDismissReason)
    }

    @Test
    fun bottomSheetDetentControls() {
        val s = BottomSheetState(initialDetent = BottomSheetDetent.FitContent)
        assertEquals(BottomSheetDetent.FitContent, s.detent)
        s.expand()
        assertEquals(BottomSheetDetent.Expanded, s.detent)
        s.partialExpand()
        assertEquals(BottomSheetDetent.Half, s.detent)
        s.show(detent = BottomSheetDetent.Expanded, animation = OverlayAnimation.None)
        assertEquals(BottomSheetDetent.Expanded, s.detent)
        assertTrue(s.targetVisible)
    }

    @Test
    fun resolveVisualTransformClampsAndInterpolates() {
        val none = OverlayAnimation.None.resolveVisualTransform(progress = 0f)
        assertEquals(0f, none.alpha)
        val shown = OverlayAnimation.None.resolveVisualTransform(progress = 1f)
        assertEquals(1f, shown.alpha)

        val slide = OverlayAnimation.SlideFromBottom().resolveVisualTransform(progress = 0.5f)
        assertEquals(0.5f, slide.alpha)
        assertEquals(0.5f, slide.slideYFraction)

        // non-finite / out-of-range clamps safely
        val clamped = OverlayAnimation.Fade().resolveVisualTransform(progress = Float.NaN)
        assertEquals(0f, clamped.alpha)
        val over = OverlayAnimation.Fade().resolveVisualTransform(progress = 5f)
        assertEquals(1f, over.alpha)
    }

    @Test
    fun animationEasingProducesExpectedEnds() {
        assertEquals(0f, dev.babananick.birch.core.widgets.OverlayEasing.Linear.transform(0f))
        assertEquals(1f, dev.babananick.birch.core.widgets.OverlayEasing.Linear.transform(1f))
        val easeOutMid = dev.babananick.birch.core.widgets.OverlayEasing.EaseOut.transform(0.5f)
        assertTrue(easeOutMid > 0.5f && easeOutMid < 1f, "easeOut(0.5)=$easeOutMid")
    }

    @Test
    fun showAndAwaitWithoutDriverSettlesImmediately() = runTest {
        val s = OverlayState()
        assertTrue(s.showAndAwait(OverlayAnimation.Fade()))
        assertEquals(OverlayPhase.Visible, s.phase)
        assertEquals(1f, s.progress)
        assertTrue(s.dismissAndAwait(animation = OverlayAnimation.Fade()))
        assertEquals(OverlayPhase.Hidden, s.phase)
        assertEquals(0f, s.progress)
    }

    @Test
    fun cancelledShowAndAwaitRemovesWaiterFromList() = runTest {
        val s = OverlayState()
        s.attachDriver()
        try {
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                s.showAndAwait(OverlayAnimation.Fade(enterDurationMillis = 200))
            }
            assertEquals(1, s.pendingWaiterCount)
            job.cancel(CancellationException("cancelled"))
            assertEquals(0, s.pendingWaiterCount)
        } finally {
            s.detachDriver()
        }
    }
}
