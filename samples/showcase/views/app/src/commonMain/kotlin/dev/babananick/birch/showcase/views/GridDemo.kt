package dev.babananick.birch.showcase.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.LazyRow
import dev.babananick.birch.core.lazy.rememberLazyListState
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text

private data class GridTile(
    val id: Int,
    val title: String,
    val group: String,
    val accentArgb: UInt,
)

/**
 * Pure-Birch virtualized grid sample built by composing [LazyColumn] rows of
 * equal-weight [Row] / `Modifier.grow(1f)` cells with [Box] corner badges and a
 * horizontal [LazyRow] category filter bar.
 */
@Composable
public fun GridDemo() {
    var columns by remember { mutableStateOf(2) }
    var activeFilter by remember { mutableStateOf("All") }
    var selectedIds by remember { mutableStateOf(emptySet<Int>()) }

    val filters = remember { listOf("All", "Core", "Layout", "Paint", "Motion") }
    val allTiles = remember {
        val accents = listOf(0xFF3D5AFEu, 0xFF00897Bu, 0xFF8E24AAu, 0xFFEF6C00u)
        List(120) { idx ->
            val group = filters[1 + (idx % 4)]
            GridTile(
                id = idx,
                title = "Tile #${idx + 1}",
                group = group,
                accentArgb = accents[idx % accents.size],
            )
        }
    }
    val filteredTiles = remember(activeFilter, allTiles) {
        if (activeFilter == "All") allTiles else allTiles.filter { it.group == activeFilter }
    }
    val rowCount = (filteredTiles.size + columns - 1) / columns
    val gridState = rememberLazyListState()

    Column(
        modifier = Modifier.padding(12.dp).grow(1f),
        arrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Pure Birch Grid ($columns cols · ${filteredTiles.size} tiles · ${selectedIds.size} selected)",
            textStyle = TextStyle(fontSize = 18.dp, fontWeight = FontWeight.SemiBold),
        )

        Row(arrangement = Arrangement.spacedBy(6.dp), alignment = Alignment.Center) {
            listOf(2, 3, 4).forEach { colCount ->
                Button(
                    onClick = { columns = colCount },
                    style = if (columns == colCount) activePillStyle() else null,
                ) {
                    Text("${colCount}x Grid")
                }
            }
            Spacer(modifier = Modifier.grow(1f))
            Button(onClick = { selectedIds = emptySet() }) {
                Text("Clear")
            }
        }

        LazyRow(
            modifier = Modifier.height(42.dp),
            arrangement = Arrangement.spacedBy(6.dp),
            alignment = Alignment.Center,
        ) {
            items(filters.size, key = { filters[it] }) { idx ->
                val cat = filters[idx]
                Button(
                    onClick = { activeFilter = cat },
                    style = if (activeFilter == cat) activePillStyle() else null,
                ) {
                    Text(cat)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.grow(1f),
            state = gridState,
            arrangement = Arrangement.spacedBy(8.dp),
            estimatedItemSize = 96.dp,
        ) {
            items(
                count = rowCount,
                key = { rowIdx -> "grid-$columns-$activeFilter-$rowIdx" },
            ) { rowIdx ->
                Row(
                    arrangement = Arrangement.spacedBy(8.dp),
                    alignment = Alignment.Fill,
                ) {
                    for (col in 0 until columns) {
                        val itemIndex = rowIdx * columns + col
                        if (itemIndex < filteredTiles.size) {
                            val tile = filteredTiles[itemIndex]
                            val isSelected = tile.id in selectedIds
                            GridCell(
                                tile = tile,
                                selected = isSelected,
                                onToggle = {
                                    selectedIds = if (isSelected) selectedIds - tile.id else selectedIds + tile.id
                                },
                            )
                        } else {
                            Spacer(modifier = Modifier.grow(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GridCell(
    tile: GridTile,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    val accent = Color(tile.accentArgb)
    Box(
        modifier = Modifier.grow(1f).padding(8.dp),
        alignment = Alignment2D.TopStart,
        style = style {
            background = SolidColor(if (selected) Color(0x283D5AFEu) else Color(0x12888888u))
            borderWidth = if (selected) 2.dp else 1.dp
            borderColor = if (selected) Color(0xFF3D5AFEu) else Color(0x33888888u)
            cornerRadius = 10.dp
        },
    ) {
        Column(arrangement = Arrangement.spacedBy(6.dp)) {
            Text(tile.title, textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold))
            Text(tile.group, textStyle = TextStyle(fontSize = 11.dp, color = accent))
            Button(onClick = onToggle) {
                Text(if (selected) "Selected" else "Select")
            }
        }
        Box(
            modifier = Modifier.align(Alignment2D.TopEnd).padding(horizontal = 6.dp, vertical = 2.dp),
            style = style {
                background = SolidColor(accent)
                cornerRadius = 6.dp
            },
        ) {
            Text("#${tile.id}", textStyle = TextStyle(fontSize = 10.dp, color = Color.White))
        }
    }
}

private fun activePillStyle() = style {
    background = SolidColor(Color(0xFF00897Bu))
}
