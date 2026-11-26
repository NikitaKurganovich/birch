package birch.showcase.interop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import birch.core.BirchComposable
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
    BIDIRECTIONAL,
    CMP_HOST,
    ESCAPE_HATCH,
}

/**
 * Top-level switcher for the Birch <-> Compose Multiplatform interop showcase.
 */
@Composable
@BirchComposable
public fun InteropShowcaseApp() {
    var activeTab by remember { mutableStateOf(InteropTab.BIDIRECTIONAL) }

    Column(
        modifier = Modifier.safeArea().padding(8.dp).grow(1f),
        arrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(arrangement = Arrangement.SpaceAround) {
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
            InteropTab.BIDIRECTIONAL -> BidirectionalInteropDemo()
            InteropTab.CMP_HOST -> CmpHostingBirchDemo()
            InteropTab.ESCAPE_HATCH -> EscapeHatchWidgetsDemo()
        }
    }
}
