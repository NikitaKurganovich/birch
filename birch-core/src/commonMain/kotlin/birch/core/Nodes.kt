package birch.core

import androidx.compose.runtime.mutableStateOf
import birch.core.style.StyleSpec
import birch.core.ui.Arrangement
import birch.core.ui.Alignment2D
import birch.core.ui.Alignment
import birch.core.ui.Dp
import birch.core.ui.Modifier
import birch.core.ui.TextStyle

/**
 * Snapshot-backed, change-notifying property storage for widget nodes.
 *
 * Writes of a value equal to the current one are skipped; a real change updates the
 * snapshot state and fires [onUpdate] exactly once. [Modifier] wrappers compare by
 * identity (they are not value types), so modifier writes notify as before.
 */
private class NodeProp<T>(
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
 * Renderers therefore do *not* need to override these properties — implement the
 * hooks instead. They remain `open` so exotic hosts can intercept, but overriding
 * is not required and not recommended: skipping the snapshot write would break
 * mirror-style renderers.
 */
public abstract class BirchBoxNode : BirchContainerNode() {
    private val alignmentProp = NodeProp(this, Alignment2D.TopStart) { onUpdated() }
    private val modifierProp = NodeProp<Modifier>(this, Modifier) { onUpdated() }
    private val styleProp = NodeProp(this, StyleSpec()) { onUpdated() }

    /** How children without grow/size constraints are anchored inside the Box. */
    public open var alignment: Alignment2D
        get() = alignmentProp.value
        set(value) { alignmentProp.value = value }

    /** Structural layout instructions; see [birch.core.ui.Modifier]. */
    public open var modifier: Modifier
        get() = modifierProp.value
        set(value) { modifierProp.value = value }

    /** Paint spec (background, border, radius, opacity, textStyle, ...). */
    public open var style: StyleSpec
        get() = styleProp.value
        set(value) { styleProp.value = value }
}

public abstract class BirchColumnNode : BirchContainerNode() {
    private val arrangementProp = NodeProp<Arrangement>(this, Arrangement.spacedBy(Dp.Zero)) { onUpdated() }
    private val alignmentProp = NodeProp(this, Alignment.Fill) { onUpdated() }
    private val modifierProp = NodeProp<Modifier>(this, Modifier) { onUpdated() }
    private val styleProp = NodeProp(this, StyleSpec()) { onUpdated() }

    /** Main-axis placement of children. [birch.core.ui.Arrangement.SpacedBy] carries the gap. */
    public open var arrangement: Arrangement
        get() = arrangementProp.value
        set(value) { arrangementProp.value = value }

    /** Cross-axis placement of children. */
    public open var alignment: Alignment
        get() = alignmentProp.value
        set(value) { alignmentProp.value = value }

    public open var modifier: Modifier
        get() = modifierProp.value
        set(value) { modifierProp.value = value }

    public open var style: StyleSpec
        get() = styleProp.value
        set(value) { styleProp.value = value }
}

public abstract class BirchRowNode : BirchContainerNode() {
    private val arrangementProp = NodeProp<Arrangement>(this, Arrangement.spacedBy(Dp.Zero)) { onUpdated() }
    private val alignmentProp = NodeProp(this, Alignment.Fill) { onUpdated() }
    private val modifierProp = NodeProp<Modifier>(this, Modifier) { onUpdated() }
    private val styleProp = NodeProp(this, StyleSpec()) { onUpdated() }

    /** Main-axis placement of children. [birch.core.ui.Arrangement.SpacedBy] carries the gap. */
    public open var arrangement: Arrangement
        get() = arrangementProp.value
        set(value) { arrangementProp.value = value }

    /** Cross-axis placement of children. */
    public open var alignment: Alignment
        get() = alignmentProp.value
        set(value) { alignmentProp.value = value }

    public open var modifier: Modifier
        get() = modifierProp.value
        set(value) { modifierProp.value = value }

    public open var style: StyleSpec
        get() = styleProp.value
        set(value) { styleProp.value = value }
}

/**
 * Vertical scroll container. Children stack like [BirchColumnNode] inside a
 * viewport: content taller than the node's own height scrolls. Renderers own
 * the scrolling mechanics (DOM overflow, Compose verticalScroll, raylib
 * clipping + wheel); the node itself carries only the layout properties.
 */
public abstract class BirchScrollNode : BirchContainerNode() {
    private val arrangementProp = NodeProp<Arrangement>(this, Arrangement.spacedBy(Dp.Zero)) { onUpdated() }
    private val alignmentProp = NodeProp(this, Alignment.Fill) { onUpdated() }
    private val modifierProp = NodeProp<Modifier>(this, Modifier) { onUpdated() }
    private val styleProp = NodeProp(this, StyleSpec()) { onUpdated() }

    /** Main-axis placement of children. [birch.core.ui.Arrangement.SpacedBy] carries the gap. */
    public open var arrangement: Arrangement
        get() = arrangementProp.value
        set(value) { arrangementProp.value = value }

    /** Cross-axis placement of children. */
    public open var alignment: Alignment
        get() = alignmentProp.value
        set(value) { alignmentProp.value = value }

    public open var modifier: Modifier
        get() = modifierProp.value
        set(value) { modifierProp.value = value }

    public open var style: StyleSpec
        get() = styleProp.value
        set(value) { styleProp.value = value }
}

public abstract class BirchTextNode : BirchNode() {
    private val textProp = NodeProp(this, "") { onUpdated() }
    private val textStyleProp = NodeProp(this, TextStyle()) { onUpdated() }
    private val modifierProp = NodeProp<Modifier>(this, Modifier) { onUpdated() }
    private val styleProp = NodeProp(this, StyleSpec()) { onUpdated() }

    public open var text: String
        get() = textProp.value
        set(value) { textProp.value = value }

    public open var textStyle: TextStyle
        get() = textStyleProp.value
        set(value) { textStyleProp.value = value }

    public open var modifier: Modifier
        get() = modifierProp.value
        set(value) { modifierProp.value = value }

    public open var style: StyleSpec
        get() = styleProp.value
        set(value) { styleProp.value = value }
}

public abstract class BirchButtonNode : BirchContainerNode() {
    private val onClickProp = NodeProp<() -> Unit>(this, {}) { onUpdated() }
    private val enabledProp = NodeProp(this, true) { onUpdated() }
    private val modifierProp = NodeProp<Modifier>(this, Modifier) { onUpdated() }
    private val styleProp = NodeProp(this, StyleSpec()) { onUpdated() }

    public open var onClick: () -> Unit
        get() = onClickProp.value
        set(value) { onClickProp.value = value }

    public open var enabled: Boolean
        get() = enabledProp.value
        set(value) { enabledProp.value = value }

    public open var modifier: Modifier
        get() = modifierProp.value
        set(value) { modifierProp.value = value }

    public open var style: StyleSpec
        get() = styleProp.value
        set(value) { styleProp.value = value }
}

public abstract class BirchSpacerNode : BirchNode() {
    private val modifierProp = NodeProp<Modifier>(this, Modifier) { onUpdated() }
    private val styleProp = NodeProp(this, StyleSpec()) { onUpdated() }

    public open var modifier: Modifier
        get() = modifierProp.value
        set(value) { modifierProp.value = value }

    public open var style: StyleSpec
        get() = styleProp.value
        set(value) { styleProp.value = value }
}
