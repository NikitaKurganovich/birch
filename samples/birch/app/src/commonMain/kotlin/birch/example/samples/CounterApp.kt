package birch.example.samples

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import birch.core.BirchComposable
import birch.core.ui.Arrangement
import birch.core.ui.Alignment
import birch.core.ui.FontWeight
import birch.core.ui.Modifier
import birch.core.ui.TextStyle
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Row
import birch.core.widgets.Text

/**
 * The one UI used by every platform demo: pure common code, no renderer imports.
 */
@Composable
@BirchComposable
internal fun CounterApp() {
    var count by remember { mutableStateOf(0) }
    Column(
        modifier = Modifier.padding(all = 24.dp).grow(1f),
        arrangement = Arrangement.spacedBy(16.dp),
        alignment = Alignment.Center
    ) {
        Text(
            "Birch Counter",
            textStyle = TextStyle(fontSize = 28.dp, fontWeight = FontWeight.Bold),
        )
        Text(
            "Taps: $count",
            textStyle = TextStyle(fontSize = 18.dp),
        )
        Row(
            modifier = Modifier.padding(10.dp),
            arrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(onClick = { count-- }) {
                Text("Decrement")
            }

            Button(onClick = { count++ }) {
                Text("Increment")
            }
        }
    }
}
