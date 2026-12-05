package birch.core

import androidx.compose.runtime.mutableStateOf
import birch.core.layout.LayoutPolicy
import birch.core.style.StyleSpec
import birch.core.ui.Arrangement
import birch.core.ui.Alignment2D
import birch.core.ui.Alignment
import birch.core.ui.Dp
import birch.core.ui.TextStyle

/**
 * Snapshot-backed, change-notifying property storage for widget nodes.
 *
 * Writes of a value equal to the current one are skipped; a real change updates the
 * snapshot state and fires [onUpdate] exactly once.
 */
internal class NodeProp<T>(
    private val owner: BirchNode,
    initial: T,
    private val onUpdate: () -> Unit,
) {
    private val state = mutableStateOf(initial)

    var value: T
        get() = state.value
        set(value) {
            if (value != state.value) {
                state.value = value
                owner.propertyUpdates++  // DevTools counter (ROADMAP D1)
                onUpdate()
                owner.parent?.onChildUpdated(owner)
            }
        }
}

/**
 * Widget node contracts. Platform renderer modules subclass these, holding their
 * native peer (DOM element, UIView, Android state holder, raylib scene object) and
 * syncing it inside [BirchNode.onInserted] / [BirchNode.onChildInserted] /
 * [BirchNode.onUpdated].
 *
 * Every declared property is backed by Compose snapshot state:
 *  - reads subscribe observers automatically (mirrors that read inside composition,
 *    like the one in birch-android, recompose on change with no extra wiring),
 *  - writes fire [BirchNode.onUpdated], which peer-sync renderers already use.
 *
 * `modifier` and `style` live on [BirchNode] itself; subclasses declare only their
 * extra properties.
 */
public abstract class BirchBoxNode : BirchContainerNode() {
    private val alignmentProp = NodeProp(this, Alignment2D.TopStart) { onUpdated() }

    /** How children without grow/size constraints are anchored inside the Box. */
    public open var alignment: Alignment2D
        get() = alignmentProp.value
        set(value) { alignmentProp.value = value }
}

/**
 * Shared property set of the stack-shaped containers: main-axis arrangement and
 * cross-axis alignment. [BirchColumnNode], [BirchRowNode] and [BirchScrollNode]
 * differ only in the axis semantics their renderer assigns to them.
 */
public abstract class BirchStackNode : BirchContainerNode() {
    private val arrangementProp = NodeProp<Arrangement>(this, Arrangement.spacedBy(Dp.Zero)) { onUpdated() }
    private val alignmentProp = NodeProp(this, Alignment.Fill) { onUpdated() }

    /** Main-axis placement of children. [birch.core.ui.Arrangement.SpacedBy] carries the gap. */
    public open var arrangement: Arrangement
        get() = arrangementProp.value
        set(value) { arrangementProp.value = value }

    /** Cross-axis placement of children. */
    public open var alignment: Alignment
        get() = alignmentProp.value
        set(value) { alignmentProp.value = value }
}

public abstract class BirchColumnNode : BirchStackNode()

public abstract class BirchRowNode : BirchStackNode()

/**
 * Flow container extending [BirchRowNode]: children lay out horizontally and
 * **wrap onto new lines** when they outgrow the container's inner width.
 * [arrangement] spaces items along each line (a [Arrangement.SpacedBy] gap;
 * other arrangements degrade to packed start); [alignment] aligns items within
 * each line on the cross axis; [crossAxisSpacing] separates stacked lines.
 * Renderers without flow support render it as a plain [BirchRowNode].
 */
public abstract class BirchFlowRowNode : BirchRowNode() {
    private val crossAxisSpacingProp = NodeProp(this, Dp.Zero) { onUpdated() }

    /** Gap between wrapped lines (cross axis). */
    public open var crossAxisSpacing: Dp
        get() = crossAxisSpacingProp.value
        set(value) { crossAxisSpacingProp.value = value }
}

/**
 * Flow container extending [BirchColumnNode]: children lay out vertically and
 * **wrap onto new columns** when they outgrow the container's inner height.
 * [arrangement] spaces items along each column; [alignment] aligns items within
 * each column on the cross axis; [crossAxisSpacing] separates stacked columns.
 * Renderers without flow support render it as a plain [BirchColumnNode].
 */
public abstract class BirchFlowColumnNode : BirchColumnNode() {
    private val crossAxisSpacingProp = NodeProp(this, Dp.Zero) { onUpdated() }

    /** Gap between wrapped columns (cross axis). */
    public open var crossAxisSpacing: Dp
        get() = crossAxisSpacingProp.value
        set(value) { crossAxisSpacingProp.value = value }
}

/**
 * Vertical scroll container. Children stack like [BirchColumnNode] inside a
 * viewport: content taller than the node's own height scrolls. Renderers own
 * the scrolling mechanics (DOM overflow, Compose verticalScroll, raylib
 * clipping + wheel); the node itself carries only the layout properties.
 */
public abstract class BirchScrollNode : BirchStackNode()

public abstract class BirchTextNode : BirchNode() {
    private val textProp = NodeProp(this, "") { onUpdated() }
    private val textStyleProp = NodeProp(this, TextStyle()) { onUpdated() }

    public open var text: String
        get() = textProp.value
        set(value) { textProp.value = value }

    public open var textStyle: TextStyle
        get() = textStyleProp.value
        set(value) { textStyleProp.value = value }
}

public abstract class BirchButtonNode : BirchContainerNode() {
    private val onClickProp = NodeProp<() -> Unit>(this, {}) { onUpdated() }
    private val enabledProp = NodeProp(this, true) { onUpdated() }

    public open var onClick: () -> Unit
        get() = onClickProp.value
        set(value) { onClickProp.value = value }

    public open var enabled: Boolean
        get() = enabledProp.value
        set(value) { enabledProp.value = value }
}

/** Leaf node for a two-state toggle switch (`Switch`). */
public abstract class BirchSwitchNode : BirchNode() {
    private val checkedProp = NodeProp(this, false) { onUpdated() }
    private val onCheckedChangeProp = NodeProp<((Boolean) -> Unit)?>(this, null) { onUpdated() }
    private val enabledProp = NodeProp(this, true) { onUpdated() }

    public open var checked: Boolean
        get() = checkedProp.value
        set(value) { checkedProp.value = value }

    public open var onCheckedChange: ((Boolean) -> Unit)?
        get() = onCheckedChangeProp.value
        set(value) { onCheckedChangeProp.value = value }

    public open var enabled: Boolean
        get() = enabledProp.value
        set(value) { enabledProp.value = value }
}

/** Leaf node for a two-state checkbox (`Checkbox`). */
public abstract class BirchCheckboxNode : BirchNode() {
    private val checkedProp = NodeProp(this, false) { onUpdated() }
    private val onCheckedChangeProp = NodeProp<((Boolean) -> Unit)?>(this, null) { onUpdated() }
    private val enabledProp = NodeProp(this, true) { onUpdated() }

    public open var checked: Boolean
        get() = checkedProp.value
        set(value) { checkedProp.value = value }

    public open var onCheckedChange: ((Boolean) -> Unit)?
        get() = onCheckedChangeProp.value
        set(value) { onCheckedChangeProp.value = value }

    public open var enabled: Boolean
        get() = enabledProp.value
        set(value) { enabledProp.value = value }
}

/** Leaf node for a single radio button (`RadioButton`). */
public abstract class BirchRadioButtonNode : BirchNode() {
    private val selectedProp = NodeProp(this, false) { onUpdated() }
    private val onClickProp = NodeProp<(() -> Unit)?>(this, null) { onUpdated() }
    private val enabledProp = NodeProp(this, true) { onUpdated() }

    public open var selected: Boolean
        get() = selectedProp.value
        set(value) { selectedProp.value = value }

    public open var onClick: (() -> Unit)?
        get() = onClickProp.value
        set(value) { onClickProp.value = value }

    public open var enabled: Boolean
        get() = enabledProp.value
        set(value) { enabledProp.value = value }
}

/**
 * Custom-layout container — Birch's analogue of Compose `Layout`. Children are
 * composed normally; a [LayoutPolicy] measures them and reports this node's
 * own size plus per-child placement. See `birch.core.widgets.Layout`.
 *
 * A [birch.core.ui.ScrollableElement] in [BirchNode.modifier] requests a
 * scrollable viewport around the custom content (renderer-dependent).
 */
public abstract class BirchLayoutNode : BirchContainerNode() {
    private val policyProp = NodeProp<LayoutPolicy>(this, LayoutPolicy.Default) { onUpdated() }

    /** The custom measure/place policy; re-run when children or constraints change. */
    public open var layoutPolicy: LayoutPolicy
        get() = policyProp.value
        set(value) { policyProp.value = value }
}

/** No properties of its own; sizing comes entirely from [BirchNode.modifier]. */
public abstract class BirchSpacerNode : BirchNode()

/**
 * Leaf node hosting foreign/platform UI inside a Birch tree (such as a Compose
 * Multiplatform island, raw HTMLElement, UIView, or GtkWidget).
 *
 * [spec] is an opaque, snapshot-backed payload interpreted by the active
 * renderer's [BirchHostNode] subclass. `birch-core` never imports platform UI types.
 */
public abstract class BirchHostNode : BirchNode() {
    private val specProp = NodeProp<Any?>(this, null) { onUpdated() }

    public open var spec: Any?
        get() = specProp.value
        set(value) { specProp.value = value }
}
