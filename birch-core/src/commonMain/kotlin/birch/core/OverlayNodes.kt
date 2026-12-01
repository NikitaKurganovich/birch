package birch.core

import birch.core.ui.Alignment2D
import birch.core.ui.Color
import birch.core.ui.Dp
import birch.core.widgets.BottomSheetDetent
import birch.core.widgets.OverlayAnimation
import birch.core.widgets.OverlayDismissReason

/**
 * Shared contract for top-layer overlay nodes ([BirchDialogNode], [BirchBottomSheetNode],
 * [BirchPopupNode]). Overlays do not participate in normal flow layout inside their
 * parent container; renderers present their children on an overlay/modal surface.
 */
public abstract class BirchOverlayNode : BirchContainerNode() {
    private val presentedProp = NodeProp(this, false) { onUpdated() }
    private val animationProgressProp = NodeProp(this, 0f) { onUpdated() }
    private val animationProp = NodeProp<OverlayAnimation>(this, OverlayAnimation.PlatformDefault) { onUpdated() }
    private val onDismissRequestProp = NodeProp<((OverlayDismissReason) -> Unit)?>(this, null) { onUpdated() }
    private val dismissOnOutsideClickProp = NodeProp(this, true) { onUpdated() }
    private val dismissOnEscapeProp = NodeProp(this, true) { onUpdated() }
    private val scrimColorProp = NodeProp<Color?>(this, null) { onUpdated() }

    public open var presented: Boolean
        get() = presentedProp.value
        set(value) { presentedProp.value = value }

    public open var animationProgress: Float
        get() = animationProgressProp.value
        set(value) { animationProgressProp.value = value }

    public open var animation: OverlayAnimation
        get() = animationProp.value
        set(value) { animationProp.value = value }

    public open var onDismissRequest: ((OverlayDismissReason) -> Unit)?
        get() = onDismissRequestProp.value
        set(value) { onDismissRequestProp.value = value }

    public open var dismissOnOutsideClick: Boolean
        get() = dismissOnOutsideClickProp.value
        set(value) { dismissOnOutsideClickProp.value = value }

    public open var dismissOnEscape: Boolean
        get() = dismissOnEscapeProp.value
        set(value) { dismissOnEscapeProp.value = value }

    public open var scrimColor: Color?
        get() = scrimColorProp.value
        set(value) { scrimColorProp.value = value }
}

/** Modal or non-modal dialog overlay node (`BasicDialog`, `AlertDialog`). */
public abstract class BirchDialogNode : BirchOverlayNode() {
    private val alignmentProp = NodeProp(this, Alignment2D.Center) { onUpdated() }
    private val modalProp = NodeProp(this, true) { onUpdated() }

    public open var alignment: Alignment2D
        get() = alignmentProp.value
        set(value) { alignmentProp.value = value }

    public open var modal: Boolean
        get() = modalProp.value
        set(value) { modalProp.value = value }
}

/** Bottom-sheet overlay node (`BasicBottomSheet`, `BottomSheet`). */
public abstract class BirchBottomSheetNode : BirchOverlayNode() {
    private val detentProp = NodeProp(this, BottomSheetDetent.FitContent) { onUpdated() }
    private val allowedDetentsProp = NodeProp(this, listOf(BottomSheetDetent.FitContent)) { onUpdated() }
    private val dismissOnSwipeProp = NodeProp(this, true) { onUpdated() }
    private val showNativeDragHandleProp = NodeProp(this, false) { onUpdated() }

    public open var detent: BottomSheetDetent
        get() = detentProp.value
        set(value) { detentProp.value = value }

    public open var allowedDetents: List<BottomSheetDetent>
        get() = allowedDetentsProp.value
        set(value) { allowedDetentsProp.value = value }

    public open var dismissOnSwipe: Boolean
        get() = dismissOnSwipeProp.value
        set(value) { dismissOnSwipeProp.value = value }

    public open var showNativeDragHandle: Boolean
        get() = showNativeDragHandleProp.value
        set(value) { showNativeDragHandleProp.value = value }
}

/** Anchored/positioned popup overlay node (`BasicPopup`, `Popup`). */
public abstract class BirchPopupNode : BirchOverlayNode() {
    private val alignmentProp = NodeProp(this, Alignment2D.Center) { onUpdated() }
    private val offsetXProp = NodeProp(this, Dp.Zero) { onUpdated() }
    private val offsetYProp = NodeProp(this, Dp.Zero) { onUpdated() }
    private val focusableProp = NodeProp(this, true) { onUpdated() }

    public open var alignment: Alignment2D
        get() = alignmentProp.value
        set(value) { alignmentProp.value = value }

    public open var offsetX: Dp
        get() = offsetXProp.value
        set(value) { offsetXProp.value = value }

    public open var offsetY: Dp
        get() = offsetYProp.value
        set(value) { offsetYProp.value = value }

    public open var focusable: Boolean
        get() = focusableProp.value
        set(value) { focusableProp.value = value }
}
