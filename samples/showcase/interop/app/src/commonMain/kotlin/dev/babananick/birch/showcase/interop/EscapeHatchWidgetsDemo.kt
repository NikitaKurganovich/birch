package dev.babananick.birch.showcase.interop

import androidx.compose.foundation.layout.Arrangement as ComposeArrangement
import androidx.compose.foundation.layout.Box as ComposeBox
import androidx.compose.foundation.layout.Column as ComposeColumn
import androidx.compose.foundation.layout.Row as ComposeRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height as composeHeight
import androidx.compose.foundation.layout.padding as composePadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment as ComposeAlignment
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.unit.dp as composeDp
import dev.babananick.birch.compose.ComposeView
import dev.babananick.birch.compose.toMaterialColorScheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier as BirchModifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Text

/**
 * Demonstrates using [ComposeView] as an escape hatch inside a Birch screen for
 * mature Material 3 inputs, filter chips, progress indicators, and a bounded
 * CMP [LazyVerticalGrid].
 */
@Composable
public fun EscapeHatchWidgetsDemo() {
    var query by remember { mutableStateOf("Birch") }
    var selectedCategory by remember { mutableStateOf("All") }
    var onlyFeatured by remember { mutableStateOf(false) }

    val catalog = remember {
        listOf(
            "Birch Core" to "Core",
            "Theme Tokens" to "Style",
            "FlexLite" to "Layout",
            "ComposeView" to "Interop",
            "BirchView" to "Interop",
            "LazyColumn" to "Core",
        )
    }
    val categories = listOf("All", "Core", "Interop", "Style")
    val filtered = catalog.filter { (name, cat) ->
        (selectedCategory == "All" || cat == selectedCategory) &&
            name.contains(query, ignoreCase = true) &&
            (!onlyFeatured || cat == "Interop")
    }
    val progress = filtered.size.toFloat() / catalog.size.toFloat()

    ScrollableColumn(
        modifier = BirchModifier.padding(12.dp).grow(1f),
        arrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "CMP Material 3 Escape Hatches",
            textStyle = TextStyle(fontSize = 20.dp, fontWeight = FontWeight.Bold),
        )
        Text(
            "Birch header tracking M3 state: '${query.ifBlank { "<empty>" }}' · $selectedCategory · ${filtered.size}/${catalog.size} items",
            textStyle = TextStyle(fontSize = 13.dp),
        )

        ComposeView(modifier = BirchModifier.padding(vertical = 4.dp)) {
            MaterialTheme(colorScheme = LocalBirchTheme.current.toMaterialColorScheme()) {
                ElevatedCard(modifier = ComposeModifier.fillMaxWidth()) {
                    ComposeColumn(
                        modifier = ComposeModifier.composePadding(14.composeDp),
                        verticalArrangement = ComposeArrangement.spacedBy(10.composeDp),
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { MaterialText("Filter components") },
                            singleLine = true,
                            modifier = ComposeModifier.fillMaxWidth(),
                        )

                        ComposeRow(horizontalArrangement = ComposeArrangement.spacedBy(6.composeDp)) {
                            categories.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { MaterialText(cat) },
                                )
                            }
                        }

                        ComposeRow(
                            verticalAlignment = ComposeAlignment.CenterVertically,
                            horizontalArrangement = ComposeArrangement.spacedBy(8.composeDp),
                        ) {
                            Checkbox(
                                checked = onlyFeatured,
                                onCheckedChange = { onlyFeatured = it },
                            )
                            MaterialText("Only interop modules")
                        }

                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = ComposeModifier.fillMaxWidth(),
                        )

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = ComposeModifier.fillMaxWidth().composeHeight(210.composeDp),
                            verticalArrangement = ComposeArrangement.spacedBy(8.composeDp),
                            horizontalArrangement = ComposeArrangement.spacedBy(8.composeDp),
                        ) {
                            items(filtered.size) { idx ->
                                val (name, cat) = filtered[idx]
                                Surface(
                                    tonalElevation = 4.composeDp,
                                    shape = MaterialTheme.shapes.medium,
                                ) {
                                    ComposeBox(
                                        modifier = ComposeModifier.composePadding(12.composeDp),
                                    ) {
                                        ComposeColumn(
                                            verticalArrangement = ComposeArrangement.spacedBy(4.composeDp),
                                        ) {
                                            MaterialText(name, style = MaterialTheme.typography.titleSmall)
                                            MaterialText(cat, style = MaterialTheme.typography.labelSmall)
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
}
