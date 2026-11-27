package birch.showcase.interop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import birch.core.ui.Arrangement
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.ui.safeArea
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Row
import birch.core.widgets.Text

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