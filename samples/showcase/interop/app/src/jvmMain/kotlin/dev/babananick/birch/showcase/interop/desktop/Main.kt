package dev.babananick.birch.showcase.interop.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.singleWindowApplication
import dev.babananick.birch.compose.BirchView
import dev.babananick.birch.showcase.interop.InteropShowcaseApp

public fun main() = singleWindowApplication(
    title = "Birch Interop Showcase (JVM)",
    state = WindowState(width = 620.dp, height = 800.dp),
) {
    MaterialTheme {
        BirchView(modifier = ComposeModifier.fillMaxSize()) {
            InteropShowcaseApp()
        }
    }
}
