package dev.babananick.birch.showcase.interop

import androidx.compose.foundation.layout.Arrangement as ComposeArrangement
import androidx.compose.foundation.layout.Column as ComposeColumn
import androidx.compose.foundation.layout.Row as ComposeRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding as composePadding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment as ComposeAlignment
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.unit.dp as composeDp
import dev.babananick.birch.compose.BirchView
import dev.babananick.birch.compose.ComposeView
import dev.babananick.birch.compose.toBirchTheme
import dev.babananick.birch.compose.toMaterialColorScheme
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.birchTheme
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier as BirchModifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Text

/**
 * Demonstrates recursive Birch -> ComposeView -> BirchView nesting with live
 * shared `mutableStateOf` state and bidirectional theme bridging.
 */
@Composable
public fun BidirectionalInteropDemo() {
    var count by remember { mutableStateOf(0) }
    var useEmeraldAccent by remember { mutableStateOf(false) }
    var sliderProgress by remember { mutableStateOf(0.5f) }

    val birchTheme = remember(useEmeraldAccent) {
        if (useEmeraldAccent) {
            birchTheme {
                token(BirchPresetThemes.Accent, Color(0xFF00897Bu))
                token(BirchPresetThemes.Surface, Color(0xFFF3FAF8u))
                token(BirchPresetThemes.OnSurface, Color(0xFF0F2924u))
                token(BirchPresetThemes.Radius, 14.dp)
                style(DefaultStyleKeys.Surface) {
                    background = SolidColor(token(BirchPresetThemes.Surface))
                    foreground = token(BirchPresetThemes.OnSurface)
                }
                style(DefaultStyleKeys.Button) {
                    background = SolidColor(token(BirchPresetThemes.Accent))
                    foreground = Color.White
                    cornerRadius = token(BirchPresetThemes.Radius)
                }
                style(DefaultStyleKeys.Text) {
                    foreground = token(BirchPresetThemes.OnSurface)
                }
            }
        } else {
            BirchPresetThemes.Light
        }
    }

    CompositionLocalProvider(LocalBirchTheme provides birchTheme) {
        ScrollableColumn(
            modifier = BirchModifier.padding(12.dp).grow(1f),
            arrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Bidirectional CMP Interop",
                textStyle = TextStyle(fontSize = 20.dp, fontWeight = FontWeight.Bold),
            )
            Text(
                "Shared reactive state across Birch -> CMP -> Birch (count = $count, slider = ${(sliderProgress * 100).toInt()}%)",
                textStyle = TextStyle(fontSize = 13.dp),
            )

            Row(arrangement = Arrangement.spacedBy(8.dp), alignment = Alignment.Center) {
                Button(onClick = { count++ }) {
                    Text("Birch +1")
                }
                Button(onClick = { useEmeraldAccent = !useEmeraldAccent }) {
                    Text(if (useEmeraldAccent) "Indigo Theme" else "Emerald Theme")
                }
            }

            ComposeView(modifier = BirchModifier.padding(vertical = 4.dp)) {
                MaterialTheme(colorScheme = LocalBirchTheme.current.toMaterialColorScheme()) {
                    ElevatedCard(modifier = ComposeModifier.fillMaxWidth()) {
                        ComposeColumn(
                            modifier = ComposeModifier.composePadding(16.composeDp),
                            verticalArrangement = ComposeArrangement.spacedBy(12.composeDp),
                        ) {
                            MaterialText(
                                text = "Material 3 Card inside ComposeView",
                                style = MaterialTheme.typography.titleMedium,
                            )

                            ComposeRow(
                                modifier = ComposeModifier.fillMaxWidth(),
                                horizontalArrangement = ComposeArrangement.SpaceBetween,
                                verticalAlignment = ComposeAlignment.CenterVertically,
                            ) {
                                MaterialText("Emerald Birch theme")
                                Switch(
                                    checked = useEmeraldAccent,
                                    onCheckedChange = { useEmeraldAccent = it },
                                )
                            }

                            Slider(
                                value = sliderProgress,
                                onValueChange = { sliderProgress = it },
                            )

                            FilledTonalButton(onClick = { count++ }) {
                                MaterialText("Material3 +1 (count=$count)")
                            }

                            BirchView(
                                modifier = ComposeModifier.fillMaxWidth(),
                                theme = MaterialTheme.colorScheme.toBirchTheme(),
                            ) {
                                Column(
                                    modifier = BirchModifier.padding(10.dp),
                                    arrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "Nested BirchView inside Material 3 Card (count = $count)",
                                        textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.Medium),
                                    )
                                    Button(onClick = { count += 5 }) {
                                        Text("Nested Birch +5")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
