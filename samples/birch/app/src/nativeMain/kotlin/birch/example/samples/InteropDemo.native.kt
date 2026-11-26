package birch.example.samples

import androidx.compose.runtime.Composable
import birch.core.BirchComposable
import birch.core.style.SolidColor
import birch.core.style.style
import birch.core.ui.Arrangement
import birch.core.ui.Color
import birch.core.ui.FontWeight
import birch.core.ui.Modifier
import birch.core.ui.TextStyle
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.widgets.Column
import birch.core.widgets.Text

@Composable
@BirchComposable
public actual fun InteropDemo() {
    Column(
        modifier = Modifier.padding(16.dp).grow(1f),
        arrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "CMP Interop (Native Desktop)",
            textStyle = TextStyle(fontSize = 20.dp, fontWeight = FontWeight.Bold),
        )
        Column(
            modifier = Modifier.padding(12.dp),
            arrangement = Arrangement.spacedBy(6.dp),
            style = style {
                background = SolidColor(Color(0x183D5AFEu))
                borderWidth = 1.dp
                borderColor = Color(0xFF3D5AFEu)
                cornerRadius = 8.dp
            },
        ) {
            Text(
                "Compose Multiplatform UI does not target Kotlin/Native desktop.",
                textStyle = TextStyle(fontWeight = FontWeight.Medium),
            )
            Text(
                "Birch native desktop apps (raylib & GTK4) use expect/actual at the cmpMain vs nativeMain boundary while sharing pure-Birch screens across all targets.",
                textStyle = TextStyle(fontSize = 13.dp),
            )
        }
    }
}
