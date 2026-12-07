package dev.babananick.birch.example.samples

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Checkbox
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.RadioButton
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Switch
import dev.babananick.birch.core.widgets.Text

/**
 * The one UI used by every platform demo: pure common code, no renderer imports.
 */
@Composable
internal fun CounterApp() {
    var count by remember { mutableStateOf(0) }
    var controlsEnabled by remember { mutableStateOf(true) }
    var allowNegative by remember { mutableStateOf(true) }
    var step by remember { mutableStateOf(1) }

    Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp).grow(1f),
        arrangement = Arrangement.spacedBy(12.dp),
        alignment = Alignment.Center,
    ) {
        Text(
            "Birch Counter",
            textStyle = TextStyle(fontSize = 24.dp, fontWeight = FontWeight.Bold),
        )
        Text(
            "Taps: $count",
            textStyle = TextStyle(fontSize = 18.dp),
        )
        Row(
            modifier = Modifier.padding(4.dp),
            arrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = {
                    val next = count - step
                    count = if (allowNegative) next else maxOf(0, next)
                },
                enabled = controlsEnabled,
            ) {
                Text("Decrement")
            }

            Button(
                onClick = { count += step },
                enabled = controlsEnabled,
            ) {
                Text("Increment")
            }
        }

        Column(
            modifier = Modifier.padding(vertical = 4.dp),
            arrangement = Arrangement.spacedBy(10.dp),
            alignment = Alignment.Center,
        ) {
            Text(
                "Native Controls",
                textStyle = TextStyle(fontSize = 16.dp, fontWeight = FontWeight.SemiBold),
            )
            Row(
                arrangement = Arrangement.spacedBy(10.dp),
                alignment = Alignment.Center,
            ) {
                Switch(
                    checked = controlsEnabled,
                    onCheckedChange = { controlsEnabled = it },
                )
                Text("Enable counter controls")
            }
            Row(
                arrangement = Arrangement.spacedBy(10.dp),
                alignment = Alignment.Center,
            ) {
                Checkbox(
                    checked = allowNegative,
                    onCheckedChange = { checked ->
                        allowNegative = checked
                        if (!checked && count < 0) count = 0
                    },
                    enabled = controlsEnabled,
                )
                Text("Allow negative count")
            }
            Row(
                arrangement = Arrangement.spacedBy(12.dp),
                alignment = Alignment.Center,
            ) {
                Text("Step:")
                for (option in listOf(1, 5, 10)) {
                    Row(
                        arrangement = Arrangement.spacedBy(4.dp),
                        alignment = Alignment.Center,
                    ) {
                        RadioButton(
                            selected = step == option,
                            onClick = { step = option },
                            enabled = controlsEnabled,
                        )
                        Text("+$option")
                    }
                }
            }
            Text(
                "Controls: ${if (controlsEnabled) "on" else "off"} | Negative: ${if (allowNegative) "on" else "off"} | Step: +$step",
                textStyle = TextStyle(fontSize = 13.dp),
            )
        }
    }
}
