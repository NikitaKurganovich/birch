package dev.babananick.birch.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.widgets.AlertDialog
import dev.babananick.birch.core.widgets.BasicBottomSheet
import dev.babananick.birch.core.widgets.BasicDialog
import dev.babananick.birch.core.widgets.BasicPopup
import dev.babananick.birch.core.widgets.BottomSheet
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.BottomSheetState
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.OverlayPhase
import dev.babananick.birch.core.widgets.OverlayState
import dev.babananick.birch.core.widgets.Popup
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.rememberBottomSheetState
import dev.babananick.birch.core.widgets.rememberDialogState
import dev.babananick.birch.core.widgets.rememberPopupState
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class OverlayCompositionTest {
    private val h = RecompositionBudgetHarness()

    @AfterTest fun tearDown() = h.dispose()

    private fun findOverlays(node: BirchNode): List<BirchNode> {
        val out = mutableListOf<BirchNode>()
        fun walk(n: BirchNode) {
            if (n.kind.isOverlay) out += n
            n.children.forEach(::walk)
        }
        walk(node)
        return out
    }

    @Test
    fun basicDialogEmitsBirchDialogNodeWithProps() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        h.setContent {
            BasicDialog(state = state, animation = OverlayAnimation.None) { Text("hi") }
        }
        h.pumpFrames()
        val dialogs = findOverlays(h.root).filter { it.kind == BirchNodeKind.Dialog }
        assertEquals(1, dialogs.size)
        assertTrue(dialogs.single().presented)
        assertEquals(1f, dialogs.single().animationProgress)
        assertEquals(1, dialogs.single().children.size)
    }

    @Test
    fun alertDialogRendersSlots() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        h.setContent {
            AlertDialog(
                state = state,
                animation = OverlayAnimation.None,
                title = { Text("Title") },
                text = { Text("Body") },
                dismissButton = { Text("Cancel") },
                confirmButton = { Text("OK") },
            )
        }
        h.pumpFrames()
        val dialog = findOverlays(h.root).filter { it.kind == BirchNodeKind.Dialog }.single()
        // slotted content produces a column subtree inside the dialog
        assertTrue(dialog.children.isNotEmpty())
    }

    @Test
    fun basicBottomSheetEmitsBirchBottomSheetNode() {
        val state = BottomSheetState(initialDetent = BottomSheetDetent.Half)
        state.show(OverlayAnimation.None)
        h.setContent {
            BasicBottomSheet(state = state, animation = OverlayAnimation.None) { Text("sheet") }
        }
        h.pumpFrames()
        val sheet = findOverlays(h.root).filter { it.kind == BirchNodeKind.BottomSheet }.single()
        assertEquals(BottomSheetDetent.Half, sheet.detent)
    }

    @Test
    fun slottedBottomSheetEmitsSheetNode() {
        val state = BottomSheetState()
        state.show(OverlayAnimation.None)
        h.setContent {
            BottomSheet(state = state, animation = OverlayAnimation.None, header = { Text("h") }) { Text("c") }
        }
        h.pumpFrames()
        assertEquals(1, findOverlays(h.root).filter { it.kind == BirchNodeKind.BottomSheet }.size)
    }

    @Test
    fun basicPopupEmitsBirchPopupNode() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        h.setContent { BasicPopup(state = state, animation = OverlayAnimation.None) { Text("p") } }
        h.pumpFrames()
        assertEquals(1, findOverlays(h.root).filter { it.kind == BirchNodeKind.Popup }.size)
    }

    @Test
    fun slottedPopupEmitsPopupNode() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        h.setContent { Popup(state = state, animation = OverlayAnimation.None) { Text("p") } }
        h.pumpFrames()
        assertEquals(1, findOverlays(h.root).filter { it.kind == BirchNodeKind.Popup }.size)
    }

    @Test
    fun hiddenOverlayNotMounted() {
        val state = OverlayState() // hidden
        h.setContent { BasicDialog(state = state, animation = OverlayAnimation.None) { Text("x") } }
        h.pumpFrames()
        assertTrue(findOverlays(h.root).isEmpty())
    }

    @Test
    fun declarativeVisibleAnimatesWithoutChurningOnDismissRequest() = runTest {
        var visible by mutableStateOf(false)
        var dismissTag by mutableStateOf("first")
        val dismissedTags = mutableListOf<String>()
        val seenVisibility = mutableListOf<Boolean>()

        h.setContent {
            val tag = dismissTag
            BasicDialog(
                visible = visible,
                onDismissRequest = { dismissedTags += tag },
                animation = OverlayAnimation.Fade(enterDurationMillis = 32, exitDurationMillis = 32),
                onVisibilityChanged = { seenVisibility += it },
            ) {
                Text("anim-$tag")
            }
        }
        h.pumpFrames()
        assertTrue(findOverlays(h.root).isEmpty())

        visible = true
        h.sendFrame() // SyncDeclarativeVisibility LaunchedEffect calls state.show()
        h.sendFrame() // BasicDialog recomposes to mount BirchDialogNode + starts driver
        val dialog = findOverlays(h.root).filter { it.kind == BirchNodeKind.Dialog }.single()
        val initialPropUpdates = dialog.propertyUpdates
        val initialOnDismiss = dialog.onDismissRequest

        // Advance animation frames and mutate captured tag mid-transition.
        dismissTag = "second"
        h.sendFrame()
        assertSameOrFreshCheck@ run {
            assertEquals(initialOnDismiss, dialog.onDismissRequest)
        }
        h.pumpFrames()

        assertEquals(listOf(true), seenVisibility)
        assertTrue(dialog.propertyUpdates - initialPropUpdates <= 3, "unexpected prop churn: ${dialog.propertyUpdates - initialPropUpdates}")
        dialog.onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
        assertEquals(listOf("second"), dismissedTags)
    }

    @Test
    fun transitionDriverInvokesLatestOnVisibilityChangedAndImmediateCallbacks() = runTest {
        val state = OverlayState()
        var version by mutableStateOf(1)
        val callbackVersions = mutableListOf<Pair<Int, Boolean>>()

        h.setContent {
            val currentVersion = version
            BasicDialog(
                state = state,
                animation = OverlayAnimation.Fade(enterDurationMillis = 32, exitDurationMillis = 32),
                onVisibilityChanged = { visible -> callbackVersions += currentVersion to visible },
            ) {
                Text("v=$currentVersion")
            }
        }
        h.pumpFrames()

        state.show()
        h.sendFrame() // start frame
        version = 2
        h.pumpFrames()
        assertEquals(listOf(2 to true), callbackVersions)

        // showImmediately / dismissImmediately must also fire onVisibilityChanged once settled.
        state.dismissImmediately()
        h.pumpFrames()
        assertEquals(OverlayPhase.Hidden, state.phase)
        assertEquals(listOf(2 to true, 2 to false), callbackVersions)
    }

    // ---------------- Dismiss-policy freshness through remember*State helpers ----------------

    @Test
    fun rememberPopupStateAppliesLatestVetoKeepsIdentityAndStillForces() {
        var allow by mutableStateOf(true)
        var captured: OverlayState? = null
        h.setContent {
            val allowDismiss = allow
            val state = rememberPopupState(initiallyVisible = true, confirmDismiss = { allowDismiss })
            captured = state
            BasicPopup(state = state, animation = OverlayAnimation.None) { Text("popup") }
        }
        h.pumpFrames()
        val original = captured!!
        assertTrue(original.dismiss(OverlayDismissReason.OutsideClick))
        assertFalse(original.targetVisible)
        original.show(OverlayAnimation.None)

        // Policy flips to veto; the remembered controller must consult the latest lambda.
        allow = false
        h.pumpFrames()
        assertSame(original, captured)
        assertFalse(original.dismiss(OverlayDismissReason.OutsideClick))
        assertTrue(original.targetVisible)
        // Forced dismissal bypasses the veto.
        assertTrue(original.dismiss(OverlayDismissReason.Programmatic, force = true))
        assertFalse(original.targetVisible)
    }

    @Test
    fun rememberDialogStateAppliesLatestVetoKeepsIdentityAndStillForces() {
        var allow by mutableStateOf(false)
        var captured: OverlayState? = null
        h.setContent {
            val allowDismiss = allow
            val state = rememberDialogState(initiallyVisible = true, confirmDismiss = { allowDismiss })
            captured = state
            BasicDialog(state = state, animation = OverlayAnimation.None) { Text("dialog") }
        }
        h.pumpFrames()
        val original = captured!!
        assertFalse(original.dismiss(OverlayDismissReason.EscapeOrBack))
        assertTrue(original.targetVisible)

        allow = true
        h.pumpFrames()
        assertSame(original, captured)
        assertTrue(original.dismiss(OverlayDismissReason.EscapeOrBack))
        assertFalse(original.targetVisible)
    }

    @Test
    fun rememberBottomSheetStateAppliesLatestVetoKeepsIdentityAndDetentAndStillForces() {
        var allow by mutableStateOf(false)
        var captured: BottomSheetState? = null
        h.setContent {
            val allowDismiss = allow
            val state = rememberBottomSheetState(
                initiallyVisible = true,
                initialDetent = BottomSheetDetent.Half,
                confirmDismiss = { allowDismiss },
            )
            captured = state
            BasicBottomSheet(state = state, animation = OverlayAnimation.None) { Text("sheet") }
        }
        h.pumpFrames()
        val original = captured!!
        assertEquals(BottomSheetDetent.Half, original.detent)
        assertFalse(original.dismiss(OverlayDismissReason.OutsideClick))
        assertTrue(original.targetVisible)

        // Recomposition with a new policy keeps identity, visibility and detent.
        allow = true
        h.pumpFrames()
        assertSame(original, captured)
        assertEquals(BottomSheetDetent.Half, original.detent)
        assertTrue(original.targetVisible)
        assertTrue(original.dismiss(OverlayDismissReason.OutsideClick))
        assertFalse(original.targetVisible)
    }

    // ---------------- Slot outputs (node counts alone cannot detect missing slots) ----------------

    private fun textsOf(node: BirchNode): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: BirchNode) {
            if (n.kind == BirchNodeKind.Text) out += n.text
            n.children.forEach(::walk)
        }
        walk(node)
        return out
    }

    @Test
    fun alertDialogSlotOutputsContainTitleBodyAndBothButtons() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        h.setContent {
            AlertDialog(
                state = state,
                animation = OverlayAnimation.None,
                title = { Text("Title") },
                text = { Text("Body") },
                dismissButton = { Text("Cancel") },
                confirmButton = { Text("OK") },
            )
        }
        h.pumpFrames()
        val dialog = findOverlays(h.root).filter { it.kind == BirchNodeKind.Dialog }.single()
        assertEquals(listOf("Title", "Body", "Cancel", "OK"), textsOf(dialog))
    }

    @Test
    fun slottedBottomSheetSlotOutputsContainHeaderContentAndFooter() {
        val state = BottomSheetState()
        state.show(OverlayAnimation.None)
        h.setContent {
            BottomSheet(
                state = state,
                animation = OverlayAnimation.None,
                header = { Text("header") },
                footer = { Text("footer") },
            ) { Text("content") }
        }
        h.pumpFrames()
        val sheet = findOverlays(h.root).filter { it.kind == BirchNodeKind.BottomSheet }.single()
        assertEquals(listOf("header", "content", "footer"), textsOf(sheet))
    }

    @Test
    fun slottedPopupSlotOutputsContainHeaderContentAndFooter() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        h.setContent {
            Popup(
                state = state,
                animation = OverlayAnimation.None,
                header = { Text("header") },
                footer = { Text("footer") },
            ) { Text("content") }
        }
        h.pumpFrames()
        val popup = findOverlays(h.root).filter { it.kind == BirchNodeKind.Popup }.single()
        assertEquals(listOf("header", "content", "footer"), textsOf(popup))
    }

    @Test
    fun declarativeVisibleOverloadsToggleCleanlyAcrossCyclesWithoutStaleClosures() = runTest {
        var visible by mutableStateOf(false)
        var cycle by mutableStateOf(0)
        val dismissLog = mutableListOf<String>()

        h.setContent {
            val currentCycle = cycle
            BasicDialog(
                visible = visible,
                onDismissRequest = { dismissLog += "basic-dialog:$currentCycle" },
                animation = OverlayAnimation.None,
            ) { Text("bd-$currentCycle") }
            AlertDialog(
                visible = visible,
                onDismissRequest = { dismissLog += "alert-dialog:$currentCycle" },
                animation = OverlayAnimation.None,
                title = { Text("ad-title-$currentCycle") },
                confirmButton = { Text("ok") },
            )
            BasicBottomSheet(
                visible = visible,
                onDismissRequest = { dismissLog += "basic-sheet:$currentCycle" },
                animation = OverlayAnimation.None,
            ) { Text("bs-$currentCycle") }
            BottomSheet(
                visible = visible,
                onDismissRequest = { dismissLog += "sheet:$currentCycle" },
                animation = OverlayAnimation.None,
                header = { Text("sh-$currentCycle") },
            ) { Text("sc-$currentCycle") }
            BasicPopup(
                visible = visible,
                onDismissRequest = { dismissLog += "basic-popup:$currentCycle" },
                animation = OverlayAnimation.None,
            ) { Text("bp-$currentCycle") }
            Popup(
                visible = visible,
                onDismissRequest = { dismissLog += "popup:$currentCycle" },
                animation = OverlayAnimation.None,
            ) { Text("p-$currentCycle") }
        }
        h.pumpFrames()
        assertEquals(0, findOverlays(h.root).size)

        for (i in 1..5) {
            cycle = i
            visible = true
            h.pumpFrames()
            val overlays = findOverlays(h.root)
            assertEquals(6, overlays.size, "cycle $i should mount all 6 overlays")

            // Mutate captured state while mounted to verify fresh onDismissRequest closures.
            cycle = i * 10
            h.pumpFrames()
            dismissLog.clear()
            overlays.forEach { it.onDismissRequest?.invoke(OverlayDismissReason.OutsideClick) }
            assertEquals(
                listOf(
                    "basic-dialog:${i * 10}",
                    "alert-dialog:${i * 10}",
                    "basic-sheet:${i * 10}",
                    "sheet:${i * 10}",
                    "basic-popup:${i * 10}",
                    "popup:${i * 10}",
                ),
                dismissLog,
            )

            visible = false
            h.pumpFrames()
            assertEquals(0, findOverlays(h.root).size, "cycle $i hide must unmount all 6 overlays")
        }
    }
}
