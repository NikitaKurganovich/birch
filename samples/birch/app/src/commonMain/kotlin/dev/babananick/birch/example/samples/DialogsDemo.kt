package dev.babananick.birch.example.samples

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.AlertDialog
import dev.babananick.birch.core.widgets.BasicDialog
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.DialogProperties
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.rememberDialogState

/**
 * Dialogs only. (Bottom sheets & popups are showcased in `samples:showcase:views`.)
 * Shows **ready-to-use slotted** [AlertDialog] vs **bare** [BasicDialog], plus
 * show/animation/dismissal control.
 */
@Composable
public fun DialogsDemo() {
    var animation by remember { mutableStateOf<OverlayAnimation>(OverlayAnimation.PlatformDefault) }
    var blockDismiss by remember { mutableStateOf(false) }

    val dialogState = rememberDialogState(confirmDismiss = { !blockDismiss })
    val bareDialogState = rememberDialogState(confirmDismiss = { !blockDismiss })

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
        Text("Dialogs", style = style { })

        Row(arrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { animation = OverlayAnimation.None }) { Text("None") }
            Button(onClick = { animation = OverlayAnimation.PlatformDefault }) { Text("Platform") }
            Button(onClick = { animation = OverlayAnimation.Fade() }) { Text("Fade") }
            Button(onClick = { animation = OverlayAnimation.ScaleFade() }) { Text("Scale") }
            Button(onClick = { animation = OverlayAnimation.SlideFromBottom() }) { Text("Slide↑") }
        }
        Text("animation = $animationLabel")
        Button(onClick = { blockDismiss = !blockDismiss }) { Text("block dismiss: $blockDismiss") }

        Row(arrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { dialogState.show(animation) }) { Text("AlertDialog (slots)") }
            Button(onClick = { bareDialogState.show(animation) }) { Text("BasicDialog (bare)") }
        }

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
    }
}
