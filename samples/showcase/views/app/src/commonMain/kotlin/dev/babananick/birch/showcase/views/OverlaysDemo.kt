package dev.babananick.birch.showcase.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.AlertDialog
import dev.babananick.birch.core.widgets.BasicBottomSheet
import dev.babananick.birch.core.widgets.BasicDialog
import dev.babananick.birch.core.widgets.BasicPopup
import dev.babananick.birch.core.widgets.BottomSheet
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.BottomSheetProperties
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.DialogProperties
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.Popup
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.rememberBottomSheetState
import dev.babananick.birch.core.widgets.rememberDialogState
import dev.babananick.birch.core.widgets.rememberPopupState

/**
 * Showcases dialogs, bottom sheets, and popups: **ready-to-use slotted** APIs
 * ([AlertDialog], [BottomSheet], [Popup]) vs **bare** APIs ([BasicDialog],
 * [BasicBottomSheet], [BasicPopup]); plus show/animation/dismissal control.
 */
@Composable
public fun OverlaysDemo() {
    var animation by remember { mutableStateOf<OverlayAnimation>(OverlayAnimation.PlatformDefault) }
    var blockDismiss by remember { mutableStateOf(false) }

    // Slotted dialog
    val dialogState = rememberDialogState(confirmDismiss = { !blockDismiss })
    // Bare dialog
    val bareDialogState = rememberDialogState(confirmDismiss = { !blockDismiss })
    // Slotted bottom sheet
    val sheetState = rememberBottomSheetState(initialDetent = BottomSheetDetent.Half, confirmDismiss = { !blockDismiss })
    // Bare bottom sheet
    val bareSheetState = rememberBottomSheetState(confirmDismiss = { !blockDismiss })
    // Slotted popup
    val popupState = rememberPopupState(confirmDismiss = { !blockDismiss })
    // Bare popup
    val barePopupState = rememberPopupState(confirmDismiss = { !blockDismiss })
    val animationLabel = when (animation) {
        OverlayAnimation.None -> "None"
        OverlayAnimation.PlatformDefault -> "PlatformDefault"
        is OverlayAnimation.Fade -> "Fade"
        is OverlayAnimation.ScaleFade -> "ScaleFade"
        is OverlayAnimation.SlideFromBottom -> "SlideFromBottom"
        is OverlayAnimation.SlideFromTop -> "SlideFromTop"
        is OverlayAnimation.Custom -> "Custom"
    }

    Column(
        modifier = Modifier.padding(8.dp),
        arrangement = Arrangement.spacedBy(8.dp),
        alignment = Alignment.Fill,
    ) {
        Text("Overlays: dialogs, bottom sheets, popups", style = style { })

        // --- animation control ---
        Row(arrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { animation = OverlayAnimation.None }) { Text("None") }
            Button(onClick = { animation = OverlayAnimation.PlatformDefault }) { Text("Platform") }
            Button(onClick = { animation = OverlayAnimation.Fade() }) { Text("Fade") }
            Button(onClick = { animation = OverlayAnimation.ScaleFade() }) { Text("Scale") }
            Button(onClick = { animation = OverlayAnimation.SlideFromBottom() }) { Text("Slide Up") }
        }
        Text("animation = $animationLabel")
        Row(arrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { blockDismiss = !blockDismiss }) {
                Text("block dismiss: $blockDismiss")
            }
        }

        // --- ready-to-use slotted dialog ---
        Row(arrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { dialogState.show(animation) }) { Text("AlertDialog (slots)") }
            Button(onClick = { bareDialogState.show(animation) }) { Text("BasicDialog (bare)") }
        }

        // --- bottom sheets ---
        Row(arrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { sheetState.show(detent = BottomSheetDetent.Half, animation = animation) }) {
                Text("BottomSheet (slots)")
            }
            Button(onClick = { sheetState.expand() }) { Text("expand") }
            Button(onClick = { sheetState.partialExpand() }) { Text("half") }
        }
        Row(arrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { bareSheetState.show(animation = animation) }) { Text("BasicBottomSheet (bare)") }
        }

        // --- popups ---
        Row(arrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { popupState.show(animation) }) { Text("Popup (slots)") }
            Button(onClick = { barePopupState.show(animation) }) { Text("BasicPopup (bare)") }
        }

        Spacer(modifier = Modifier.size(8.dp, 8.dp))

        // ---- Ready-to-use slotted AlertDialog ----
        AlertDialog(
            state = dialogState,
            animation = animation,
            properties = DialogProperties(dismissOnOutsideClick = !blockDismiss, dismissOnEscape = !blockDismiss),
            title = { Text("AlertDialog") },
            text = { Text("Ready-to-use slots: icon / title / text / dismissButton / confirmButton.") },
            dismissButton = {
                Button(onClick = { dialogState.dismiss(OverlayDismissReason.Programmatic, animation = animation) }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(onClick = { dialogState.dismiss(OverlayDismissReason.Programmatic, animation = animation) }) {
                    Text("OK")
                }
            },
        )

        // ---- Bare BasicDialog ----
        BasicDialog(
            state = bareDialogState,
            animation = animation,
            style = style {
                background = SolidColor(Color(0xFF202432u))
                foreground = Color.White
                cornerRadius = 16.dp
                borderWidth = 1.dp
                borderColor = Color(0x33FFFFFFu)
            },
            modifier = Modifier.padding(24.dp),
        ) {
            Column(modifier = Modifier.padding(20.dp), arrangement = Arrangement.spacedBy(10.dp)) {
                Text("Bare BasicDialog")
                Text("No forced chrome — you style & lay out everything.")
                Button(onClick = { bareDialogState.dismiss(animation = animation) }) { Text("Close") }
            }
        }

        // ---- Ready-to-use slotted BottomSheet ----
        BottomSheet(
            state = sheetState,
            animation = animation,
            properties = BottomSheetProperties(dismissOnSwipe = !blockDismiss, showNativeDragHandle = true),
            header = { Text("BottomSheet header") },
            footer = {
                Button(onClick = { sheetState.dismiss(animation = animation) }) { Text("Done") }
            },
        ) {
            Column(arrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ready-to-use slots: dragHandle / header / footer / content.")
                Text("detent = ${sheetState.detent}")
            }
        }

        // ---- Bare BasicBottomSheet ----
        BasicBottomSheet(
            state = bareSheetState,
            animation = animation,
            style = style {
                background = SolidColor(Color(0xFF202432u))
                foreground = Color.White
                cornerRadius = 20.dp
            },
        ) {
            Column(modifier = Modifier.padding(20.dp), arrangement = Arrangement.spacedBy(10.dp)) {
                Text("Bare BasicBottomSheet")
                Text("Fully custom content, no forced drag handle/header.")
                Button(onClick = { bareSheetState.dismiss(animation = animation) }) { Text("Close") }
            }
        }

        // ---- Ready-to-use slotted Popup ----
        Popup(
            state = popupState,
            animation = animation,
            alignment = Alignment2D.Center,
            header = { Text("Popup header") },
            footer = { Button(onClick = { popupState.dismiss(animation = animation) }) { Text("Close") } },
        ) {
            Text("Ready-to-use slotted popup.")
        }

        // ---- Bare BasicPopup ----
        BasicPopup(
            state = barePopupState,
            animation = animation,
            alignment = Alignment2D.TopEnd,
            offsetX = (-8).dp,
            offsetY = 8.dp,
            style = style {
                background = SolidColor(Color(0xFF262A33u))
                foreground = Color.White
                cornerRadius = 12.dp
            },
        ) {
            Box(
                modifier = Modifier.padding(12.dp),
                alignment = Alignment2D.Center,
            ) {
                Column(arrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Bare BasicPopup")
                    Button(onClick = { barePopupState.dismiss(animation = animation) }) { Text("x") }
                }
            }
        }
    }
}
