package dev.babananick.birch.layout.flex

import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.size

internal val fakeTextMeasurer: LayoutMeasurer = object : LayoutMeasurer {
    override fun measureText(node: BirchNode): LayoutSize =
        LayoutSize(node.text.length * 10f, 20f)
}

internal fun spacer(width: Float, height: Float, modifier: Modifier = Modifier): BirchNode =
    BirchNode(BirchNodeKind.Spacer).apply {
        this.modifier = modifier.size(width.dp, height.dp)
    }

internal object FlexTestWidgetFactory : WidgetFactory

internal fun attach(parent: BirchNode, vararg children: BirchNode) {
    val applier = BirchApplier(BirchRootNode())
    val startIndex = parent.childCount
    applier.down(parent)
    children.forEachIndexed { index, child ->
        applier.insertBottomUp(startIndex + index, child)
    }
    applier.up()
}
