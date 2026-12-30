package dev.babananick.birch.core

import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.effectiveAlignment
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformation
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.TextFieldBuffer
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.VisualTransformation
import dev.babananick.birch.core.widgets.VisualTransformations

/**
 * Widget node contracts. Platform renderer modules subclass these, holding their
 * native peer (DOM element, UIView, GTK widget) and
 * syncing it inside [BirchNode.onInserted] / [BirchNode.onChildInserted] /
 * [BirchNode.onUpdated].
 *
 * Every declared property is equality-guarded and notifies [BirchNode.notifyPropertyChanged],
 * batching [BirchNode.onUpdated] / [BirchNode.onChildUpdated] per apply pass.
 *
 * `modifier` and `style` live on [BirchNode] itself; subclasses declare only their
 * extra properties.
 */
public abstract class BirchBoxNode : BirchContainerNode() {
    /** How children without grow/size constraints are anchored inside the Box. */
    public open var alignment: Alignment2D = Alignment2D.TopStart
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/**
 * Shared property set of the stack-shaped containers: main-axis arrangement and
 * cross-axis alignment. [BirchColumnNode], [BirchRowNode] and [BirchScrollNode]
 * differ only in the axis semantics their renderer assigns to them.
 */
public abstract class BirchStackNode : BirchContainerNode() {
    public val effectiveAlignment: Alignment get() = arrangement.effectiveAlignment(alignment)

    /** Main-axis placement of children. [dev.babananick.birch.core.ui.Arrangement.SpacedBy] carries the gap. */
    public open var arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero)
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    /** Cross-axis placement of children. */
    public open var alignment: Alignment = Alignment.Fill
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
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
    /** Gap between wrapped lines (cross axis). */
    public open var crossAxisSpacing: Dp = Dp.Zero
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/**
 * Flow container extending [BirchColumnNode]: children lay out vertically and
 * **wrap onto new columns** when they outgrow the container's inner height.
 * [arrangement] spaces items along each column; [alignment] aligns items within
 * each column on the cross axis; [crossAxisSpacing] separates stacked columns.
 * Renderers without flow support render it as a plain [BirchColumnNode].
 */
public abstract class BirchFlowColumnNode : BirchColumnNode() {
    /** Gap between wrapped columns (cross axis). */
    public open var crossAxisSpacing: Dp = Dp.Zero
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/**
 * Vertical scroll container. Children stack like [BirchColumnNode] inside a
 * viewport: content taller than the node's own height scrolls. Renderers own
 * the scrolling mechanics (DOM overflow, Compose verticalScroll, GTK
 * `GtkScrolledWindow`); the node itself carries only the layout properties.
 */
public abstract class BirchScrollNode : BirchStackNode()

public abstract class BirchTextNode : BirchNode() {
    public open var text: String = ""
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var textStyle: TextStyle = TextStyle()
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

public abstract class BirchButtonNode : BirchContainerNode() {
    public open var onClick: () -> Unit = {}
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var enabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/** Leaf node for a two-state toggle switch (`Switch`). */
public abstract class BirchSwitchNode : BirchNode() {
    public open var checked: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var onCheckedChange: ((Boolean) -> Unit)? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var enabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/** Leaf node for a two-state checkbox (`Checkbox`). */
public abstract class BirchCheckboxNode : BirchNode() {
    public open var checked: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var onCheckedChange: ((Boolean) -> Unit)? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var enabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/** Leaf node for a single radio button (`RadioButton`). */
public abstract class BirchRadioButtonNode : BirchNode() {
    public open var selected: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var onClick: (() -> Unit)? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var enabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/**
 * Custom-layout container — Birch's analogue of Compose `Layout`. Children are
 * composed normally; a [LayoutPolicy] measures them and reports this node's
 * own size plus per-child placement. See `dev.babananick.birch.core.widgets.Layout`.
 *
 * A [dev.babananick.birch.core.ui.ScrollableElement] in [BirchNode.modifier] requests a
 * scrollable viewport around the custom content (renderer-dependent).
 */
public abstract class BirchLayoutNode : BirchContainerNode() {
    /** The custom measure/place policy; re-run when children or constraints change. */
    public open var layoutPolicy: LayoutPolicy = LayoutPolicy.Default
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/** No properties of its own; sizing comes entirely from [BirchNode.modifier]. */
public abstract class BirchSpacerNode : BirchNode()

/**
 * Leaf node hosting foreign/platform UI inside a Birch tree (such as a Compose
 * Multiplatform island, raw HTMLElement, UIView, or GtkWidget).
 *
 * [spec] is an opaque payload interpreted by the active renderer's
 * [BirchHostNode] subclass. `birch-core` never imports platform UI types.
 */
public abstract class BirchHostNode : BirchNode() {
    public open var spec: Any? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/**
 * Editing leaf for a native text control. For committed text edits while [enabled] and
 * writable, use [TextFieldBuffer.prepareUserEdit] with [inputTransformation] and [singleLine].
 * Reconcile the peer's display text and selection before invoking [onValueChange], then
 * [onSelectionChange], for the respective changes in raw UTF-16 coordinates.
 * Sync programmatic changes to [value] and [selection] without filtering or dispatching callbacks.
 */
public abstract class BirchTextFieldNode : BirchNode() {
    internal fun reconcileControlledValue() {
        notifyPropertyChanged()
    }

    public open var value: String = ""
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    /** Reports changed text after the peer has applied input filters and reconciled its display. */
    public open var onValueChange: (String) -> Unit = {}
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var enabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var readOnly: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var isError: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var singleLine: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var minLines: Int = 1
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var maxLines: Int = Int.MAX_VALUE
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var textStyle: TextStyle = TextStyle()
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var keyboardOptions: KeyboardOptions = KeyboardOptions.Default
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var onImeAction: ((ImeAction) -> Boolean)? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    /** Filter applied by the peer to committed user text edits. */
    public open var inputTransformation: InputTransformation? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var visualTransformation: VisualTransformation = VisualTransformations.None
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var placeholder: String? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var placeholderColor: Color? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var cursorColor: Color? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var selectionColor: Color? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var contentDescription: String? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var selection: TextRange? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var onSelectionChange: ((TextRange) -> Unit)? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var onFocusChanged: ((Boolean) -> Unit)? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    /** Monotonic request counters triggered by TextFieldFocusRequester. */
    public open var requestFocusVersion: Int = 0
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var clearFocusVersion: Int = 0
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}
