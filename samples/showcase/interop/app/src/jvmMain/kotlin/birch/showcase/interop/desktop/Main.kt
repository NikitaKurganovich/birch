package birch.showcase.interop.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.singleWindowApplication
import birch.compose.BirchView
import birch.showcase.interop.InteropShowcaseApp

public fun main() = singleWindowApplication(
    title = "Birch Interop Showcase (JVM)",
    state = WindowState(width = 460.dp, height = 680.dp),
) {
    MaterialTheme {
        BirchView(modifier = ComposeModifier.fillMaxSize()) {
            InteropShowcaseApp()
        }
    }
}
