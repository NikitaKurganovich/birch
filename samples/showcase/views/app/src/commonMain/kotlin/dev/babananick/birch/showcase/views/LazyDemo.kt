package dev.babananick.birch.showcase.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.babananick.birch.animation.animateScrollToItem
import dev.babananick.birch.animation.tween
import dev.babananick.birch.core.LocalBirchRoot
import dev.babananick.birch.core.devtools.devStats
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.LazyRow
import dev.babananick.birch.core.lazy.rememberLazyListState
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.launch

/**
 * Lazy virtualization demo: combines a horizontal [LazyRow] tag strip with a
 * 1,000 / 10,000-item [LazyColumn] featuring mixed section headers, variable-height
 * expandable cards, instant/smooth programmatic jumps, and live DevTools node counts.
 */
@Composable
public fun LazyDemo() {
    var itemCount by remember { mutableStateOf(10_000) }
    var selectedTag by remember { mutableStateOf(0) }
    var expandedIds by remember { mutableStateOf(emptySet<Int>()) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val root = LocalBirchRoot.current
    val visibleCount = listState.layoutInfo.visibleItemsInfo.size
    val treeNodes = root?.devStats()?.nodeCount?.toString() ?: "direct"

    Column(
        modifier = Modifier.padding(12.dp).grow(1f),
        arrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Lazy demo ($itemCount items)",
            textStyle = TextStyle(fontSize = 18.dp, fontWeight = FontWeight.SemiBold),
        )

        Text(
            "first=${listState.firstVisibleItemIndex} · visible=$visibleCount · mountedNodes=$treeNodes · tag=$selectedTag",
            textStyle = TextStyle(fontSize = 12.dp),
        )

        Row(arrangement = Arrangement.spacedBy(6.dp), alignment = Alignment.Center) {
            Button(onClick = { itemCount = if (itemCount == 10_000) 1_000 else 10_000 }) {
                Text(if (itemCount == 10_000) "1k" else "10k")
            }
            Button(onClick = { scope.launch { listState.scrollToItem(0) } }) {
                Text("Top")
            }
            Button(onClick = { scope.launch { listState.scrollToItem(itemCount / 2) } }) {
                Text("Mid")
            }
            Button(onClick = { scope.launch { listState.scrollToItem((itemCount - 1).coerceAtLeast(0)) } }) {
                Text("End")
            }
            Button(
                onClick = {
                    scope.launch {
                        listState.animateScrollToItem(
                            index = 250.coerceAtMost((itemCount - 1).coerceAtLeast(0)),
                            spec = tween(durationMillis = 450),
                        )
                    }
                },
            ) {
                Text("Anim #250")
            }
        }

        LazyRow(
            modifier = Modifier.height(44.dp),
            arrangement = Arrangement.spacedBy(6.dp),
            alignment = Alignment.Center,
        ) {
            items(
                count = 100,
                key = { "chip-$it" },
                contentType = { "chip" },
            ) { tag ->
                val selected = tag == selectedTag
                Button(
                    onClick = {
                        selectedTag = tag
                        scope.launch {
                            listState.animateScrollToItem((tag * 25).coerceAtMost(itemCount - 1))
                        }
                    },
                    style = if (selected) selectedChipStyle() else null,
                ) {
                    Text("Sec $tag")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.grow(1f),
            state = listState,
            arrangement = Arrangement.spacedBy(6.dp),
            estimatedItemSize = 52.dp,
            style = viewportBorderStyle(),
        ) {
            items(
                count = itemCount,
                key = { "row-$it" },
                contentType = { idx -> if (idx % 25 == 0) "header" else "row" },
            ) { idx ->
                if (idx % 25 == 0) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        style = sectionHeaderStyle(),
                    ) {
                        Text(
                            "Section ${idx / 25} (items $idx–${(idx + 24).coerceAtMost(itemCount - 1)})",
                            textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.SemiBold),
                        )
                    }
                } else {
                    val isExpanded = idx in expandedIds
                    Column(
                        modifier = Modifier.padding(10.dp),
                        arrangement = Arrangement.spacedBy(4.dp),
                        style = cardStyle(),
                    ) {
                        Row(
                            arrangement = Arrangement.SpaceBetween,
                            alignment = Alignment.Center,
                        ) {
                            Text("Row #$idx (tag $selectedTag)")
                            Button(
                                onClick = {
                                    expandedIds = if (isExpanded) expandedIds - idx else expandedIds + idx
                                },
                            ) {
                                Text(if (isExpanded) "Less" else "More")
                            }
                        }
                        if (isExpanded) {
                            Text(
                                "Expanded details for item #$idx — demonstrates dynamic variable-height measurement and scroll anchoring.",
                                textStyle = TextStyle(fontSize = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun viewportBorderStyle(): StyleSpec = style {
    borderWidth = 1.dp
    borderColor = Color(0xFF3D5AFEu)
}

private fun sectionHeaderStyle(): StyleSpec = style {
    background = SolidColor(Color(0x223D5AFEu))
    cornerRadius = 6.dp
}

private fun cardStyle(): StyleSpec = style {
    borderWidth = 1.dp
    borderColor = Color(0x33888888u)
    cornerRadius = 6.dp
}

private fun selectedChipStyle(): StyleSpec = style {
    background = SolidColor(Color(0xFF1E88E5u))
}
