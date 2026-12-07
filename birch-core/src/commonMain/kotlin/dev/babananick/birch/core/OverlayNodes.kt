package dev.babananick.birch.core

import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayDismissReason

/**
 * Shared contract for top-layer overlay nodes ([BirchDialogNode], [BirchBottomSheetNode],
 * [BirchPopupNode]). Overlays do not participate in normal flow layout inside their
 * parent container; renderers present their children on an overlay/modal surface.
 */
public abstract class BirchOverlayNode : BirchContainerNode() {
    public open var presented: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var animationProgress: Float = 0f
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var animation: OverlayAnimation = OverlayAnimation.PlatformDefault
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var onDismissRequest: ((OverlayDismissReason) -> Unit)? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var dismissOnOutsideClick: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var dismissOnEscape: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var scrimColor: Color? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/** Modal or non-modal dialog overlay node (`BasicDialog`, `AlertDialog`). */
public abstract class BirchDialogNode : BirchOverlayNode() {
    public open var alignment: Alignment2D = Alignment2D.Center
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var modal: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/** Bottom-sheet overlay node (`BasicBottomSheet`, `BottomSheet`). */
public abstract class BirchBottomSheetNode : BirchOverlayNode() {
    public open var detent: BottomSheetDetent = BottomSheetDetent.FitContent
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var allowedDetents: List<BottomSheetDetent> = listOf(BottomSheetDetent.FitContent)
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var dismissOnSwipe: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var showNativeDragHandle: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}

/** Anchored/positioned popup overlay node (`BasicPopup`, `Popup`). */
public abstract class BirchPopupNode : BirchOverlayNode() {
    public open var alignment: Alignment2D = Alignment2D.Center
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var offsetX: Dp = Dp.Zero
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var offsetY: Dp = Dp.Zero
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    public open var focusable: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}
