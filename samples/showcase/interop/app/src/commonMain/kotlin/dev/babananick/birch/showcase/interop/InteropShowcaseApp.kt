package dev.babananick.birch.showcase.interop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.safeArea
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Text

private enum class InteropTab {
    NATIVE_SCREEN,
    BIDIRECTIONAL,
    CMP_HOST,
    ESCAPE_HATCH,
}

/**
 * Top-level switcher for the unified Birch Native + Compose Multiplatform interop showcase.
 */
@Composable
public fun InteropShowcaseApp() {
    var activeTab by remember { mutableStateOf(InteropTab.NATIVE_SCREEN) }

    Column(
        modifier = Modifier.safeArea().padding(8.dp).grow(1f),
        arrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(arrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { activeTab = InteropTab.NATIVE_SCREEN }) {
                Text("Native Screen")
            }
            Button(onClick = { activeTab = InteropTab.BIDIRECTIONAL }) {
                Text("Bidirectional")
            }
            Button(onClick = { activeTab = InteropTab.CMP_HOST }) {
                Text("CMP Host")
            }
            Button(onClick = { activeTab = InteropTab.ESCAPE_HATCH }) {
                Text("M3 Escape")
            }
        }
        when (activeTab) {
            InteropTab.NATIVE_SCREEN -> NativeScreenInteropDemo()
            InteropTab.BIDIRECTIONAL -> BidirectionalInteropDemo()
            InteropTab.CMP_HOST -> CmpHostingBirchDemo()
            InteropTab.ESCAPE_HATCH -> EscapeHatchWidgetsDemo()
        }
    }
}