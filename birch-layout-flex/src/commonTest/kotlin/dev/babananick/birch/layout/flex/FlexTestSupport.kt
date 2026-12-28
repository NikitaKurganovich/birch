package dev.babananick.birch.layout.flex

import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchFlowColumnNode
import dev.babananick.birch.core.BirchFlowRowNode
import dev.babananick.birch.core.BirchLayoutNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.BirchLazyListNode

internal class FlexTestRootNode : BirchRootNode()
internal class FlexTestBoxNode : BirchBoxNode()
internal class FlexTestColumnNode : BirchColumnNode()
internal class FlexTestRowNode : BirchRowNode()
internal class FlexTestScrollNode : BirchScrollNode()
internal class FlexTestFlowRowNode : BirchFlowRowNode()
internal class FlexTestFlowColumnNode : BirchFlowColumnNode()
internal class FlexTestLazyListNode : BirchLazyListNode()
internal class FlexTestTextNode : BirchTextNode()
internal class FlexTestButtonNode : BirchButtonNode()
private class FlexTestSwitchNode : BirchSwitchNode()
private class FlexTestCheckboxNode : BirchCheckboxNode()
private class FlexTestRadioButtonNode : BirchRadioButtonNode()
internal class FlexTestSpacerNode : BirchSpacerNode()
private class FlexTestLayoutNode : BirchLayoutNode()

internal object FlexTestWidgetFactory : WidgetFactory {
    override fun root(): BirchRootNode = FlexTestRootNode()
    override fun box(): BirchBoxNode = FlexTestBoxNode()
    override fun column(): BirchColumnNode = FlexTestColumnNode()
    override fun row(): BirchRowNode = FlexTestRowNode()
    override fun scrollColumn(): BirchScrollNode = FlexTestScrollNode()
    override fun flowRow(): BirchFlowRowNode = FlexTestFlowRowNode()
    override fun flowColumn(): BirchFlowColumnNode = FlexTestFlowColumnNode()
    override fun lazyList(): BirchLazyListNode = FlexTestLazyListNode()
    override fun text(): BirchTextNode = FlexTestTextNode()
    override fun button(): BirchButtonNode = FlexTestButtonNode()
    override fun switch(): BirchSwitchNode = FlexTestSwitchNode()
    override fun checkbox(): BirchCheckboxNode = FlexTestCheckboxNode()
    override fun radioButton(): BirchRadioButtonNode = FlexTestRadioButtonNode()
    override fun spacer(): BirchSpacerNode = FlexTestSpacerNode()
    override fun layout(): BirchLayoutNode = FlexTestLayoutNode()
}

internal fun attach(parent: BirchNode, vararg children: BirchNode) {
    val applier = BirchApplier(FlexTestRootNode())
    val startIndex = parent.childCount
    applier.down(parent)
    children.forEachIndexed { index, child ->
        applier.insertBottomUp(startIndex + index, child)
    }
    applier.up()
}
