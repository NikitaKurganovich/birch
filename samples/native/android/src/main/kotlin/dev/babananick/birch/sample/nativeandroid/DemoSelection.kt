package dev.babananick.birch.sample.nativeandroid

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun DemoSelection() {
    var currentType by remember { mutableStateOf(DemoType.COUNTER) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            Button(onClick = { currentType = DemoType.COUNTER }) {
                Text("Counter")
            }
            Button(onClick = { currentType = DemoType.ANIMATION }) {
                Text("Animation")
            }
            Button(onClick = { currentType = DemoType.LAYOUT }) {
                Text("Layout")
            }
            Button(onClick = { currentType = DemoType.SCROLL }) {
                Text("Scroll")
            }
        }

        when (currentType) {
            DemoType.COUNTER -> CounterApp(modifier = Modifier.weight(1f))
            DemoType.ANIMATION -> AnimationDemo()
            DemoType.LAYOUT -> LayoutGallery(modifier = Modifier.weight(1f))
            DemoType.SCROLL -> ScrollDemo(modifier = Modifier.weight(1f))
        }
    }
}

private enum class DemoType {
    COUNTER,
    ANIMATION,
    LAYOUT,
    SCROLL,
}
