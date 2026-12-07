package dev.babananick.birch.showcase.interop

import androidx.compose.foundation.layout.Arrangement as ComposeArrangement
import androidx.compose.foundation.layout.Column as ComposeColumn
import androidx.compose.foundation.layout.Row as ComposeRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding as composePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.unit.dp as composeDp
import dev.babananick.birch.compose.BirchRenderMode
import dev.babananick.birch.compose.BirchView
import dev.babananick.birch.compose.ComposeView
import dev.babananick.birch.compose.toBirchTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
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
import dev.babananick.birch.core.widgets.Text

/**
 * Showcases hosting Birch components inside an enclosing Compose Multiplatform
 * screen using [BirchView], including toggling [BirchRenderMode].
 */
@Composable
public fun CmpHostingBirchDemo() {
    var totalClicks by remember { mutableStateOf(0) }
    var renderMode by remember { mutableStateOf(BirchRenderMode.ComposeDirect) }

    Column(
        modifier = BirchModifier.padding(12.dp).grow(1f),
        arrangement = Arrangement.spacedBy(8.dp),
    ) {
        ComposeView(modifier = BirchModifier.grow(1f)) {
            MaterialTheme {
                ComposeColumn(
                    modifier = ComposeModifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .composePadding(8.composeDp),
                    verticalArrangement = ComposeArrangement.spacedBy(12.composeDp),
                ) {
                    MaterialText(
                        text = "CMP Screen Hosting BirchView Islands",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    MaterialText(
                        text = "Total shared clicks: $totalClicks",
                        style = MaterialTheme.typography.bodyMedium,
                    )

                    ComposeRow(horizontalArrangement = ComposeArrangement.spacedBy(8.composeDp)) {
                        FilterChip(
                            selected = renderMode == BirchRenderMode.ComposeDirect,
                            onClick = { renderMode = BirchRenderMode.ComposeDirect },
                            label = { MaterialText("ComposeDirect") },
                        )
                        FilterChip(
                            selected = renderMode == BirchRenderMode.NativeIfAvailable,
                            onClick = { renderMode = BirchRenderMode.NativeIfAvailable },
                            label = { MaterialText("NativeIfAvailable") },
                        )
                    }

                    ElevatedCard(modifier = ComposeModifier.fillMaxWidth()) {
                        ComposeColumn(
                            modifier = ComposeModifier.composePadding(14.composeDp),
                            verticalArrangement = ComposeArrangement.spacedBy(10.composeDp),
                        ) {
                            MaterialText(
                                text = "Island 1 — Derived M3 Theme",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            BirchView(
                                modifier = ComposeModifier.fillMaxWidth(),
                                renderMode = renderMode,
                                theme = MaterialTheme.colorScheme.toBirchTheme(),
                            ) {
                                Column(
                                    modifier = BirchModifier.padding(8.dp),
                                    arrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "Active mode: $renderMode",
                                        textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.Medium),
                                    )
                                    Row(
                                        arrangement = Arrangement.spacedBy(8.dp),
                                        alignment = Alignment.Center,
                                    ) {
                                        Button(onClick = { totalClicks++ }) {
                                            Text("Birch +1")
                                        }
                                        Button(onClick = { totalClicks = 0 }) {
                                            Text("Reset")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedCard(modifier = ComposeModifier.fillMaxWidth()) {
                        ComposeColumn(
                            modifier = ComposeModifier.composePadding(14.composeDp),
                            verticalArrangement = ComposeArrangement.spacedBy(10.composeDp),
                        ) {
                            MaterialText(
                                text = "Island 2 — Custom Birch Card + CMP Action",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            BirchView(
                                modifier = ComposeModifier.fillMaxWidth(),
                                renderMode = renderMode,
                            ) {
                                val theme = LocalBirchTheme.current
                                Column(
                                    modifier = BirchModifier.padding(12.dp),
                                    arrangement = Arrangement.spacedBy(6.dp),
                                    style = style {
                                        background = SolidColor(Color(0x143D5AFEu))
                                        borderWidth = 1.dp
                                        borderColor = Color(0xFF3D5AFEu)
                                        cornerRadius = 10.dp
                                    },
                                ) {
                                    Text(
                                        "Birch summary reads shared state: $totalClicks",
                                        textStyle = TextStyle(fontWeight = FontWeight.SemiBold),
                                    )
                                    Text(
                                        "Theme accent inherited: ${theme}",
                                        textStyle = TextStyle(fontSize = 12.dp),
                                    )
                                }
                            }
                            MaterialButton(onClick = { totalClicks += 3 }) {
                                MaterialText("CMP +3 ($totalClicks)")
                            }
                        }
                    }
                }
            }
        }
    }
}
