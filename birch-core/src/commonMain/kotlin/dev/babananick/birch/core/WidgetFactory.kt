package dev.babananick.birch.core

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import dev.babananick.birch.core.BirchLayoutNode
import dev.babananick.birch.core.image.BirchImageNode
import dev.babananick.birch.core.lazy.BirchLazyListNode

/**
 * Produces the platform widget nodes for a renderer. Each renderer module ships one
 * implementation; tests ship their own in-memory one. The factory is provided to
 * composition through [LocalWidgetFactory].
 */
public interface WidgetFactory {
    public fun root(): BirchRootNode
    public fun box(): BirchBoxNode
    public fun column(): BirchColumnNode
    public fun row(): BirchRowNode
    public fun scrollColumn(): BirchScrollNode

    /**
     * Creates a custom-layout container ([BirchLayoutNode]; `dev.babananick.birch.core.widgets.Layout`).
     * Default throws so existing custom and test factories remain source-compatible
     * until they opt in; renderers without custom-layout support can return a
     * plain container that lays out children at intrinsic size overlay-at-top-start.
     */
    public fun layout(): BirchLayoutNode =
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "WidgetFactory"} does not support BirchLayoutNode.",
        )

    /**
     * Creates a flow-row container (children wrap onto new lines). Default
     * implementation throws so existing custom and test factories remain
     * source-compatible until they opt in; renderers without flow support can
     * return a plain [row] subclass.
     */
    public fun flowRow(): BirchFlowRowNode =
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "WidgetFactory"} does not support BirchFlowRowNode.",
        )

    /**
     * Creates a flow-column container (children wrap onto new columns). Default
     * implementation throws so existing custom and test factories remain
     * source-compatible until they opt in; renderers without flow support can
     * return a plain [column] subclass.
     */
    public fun flowColumn(): BirchFlowColumnNode =
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "WidgetFactory"} does not support BirchFlowColumnNode.",
        )
    public fun lazyList(): BirchLazyListNode
    public fun text(): BirchTextNode
    /** Creates a native editing leaf. Renderers opt in by overriding this factory. */
    public fun textField(): BirchTextFieldNode =
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "WidgetFactory"} does not support BirchTextFieldNode.",
        )

    public fun button(): BirchButtonNode
    public fun switch(): BirchSwitchNode
    public fun checkbox(): BirchCheckboxNode
    public fun radioButton(): BirchRadioButtonNode
    public fun spacer(): BirchSpacerNode

    /**
     * Creates a top-layer dialog overlay node. Default throws so existing custom
     * and test factories remain source-compatible until they opt in.
     */
    public fun dialog(): BirchDialogNode =
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "WidgetFactory"} does not support BirchDialogNode.",
        )

    /**
     * Creates a top-layer bottom-sheet overlay node. Default throws so existing
     * custom and test factories remain source-compatible until they opt in.
     */
    public fun bottomSheet(): BirchBottomSheetNode =
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "WidgetFactory"} does not support BirchBottomSheetNode.",
        )

    /**
     * Creates a top-layer popup overlay node. Default throws so existing custom
     * and test factories remain source-compatible until they opt in.
     */
    public fun popup(): BirchPopupNode =
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "WidgetFactory"} does not support BirchPopupNode.",
        )

    /**
     * Creates a foreign host leaf node. Default implementation throws so existing
     * custom and test factories remain source-compatible until they opt in.
     */
    public fun host(): BirchHostNode =
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "WidgetFactory"} does not support BirchHostNode.",
        )

    /**
     * Creates an image leaf node rendered with the platform's native image view.
     * Default implementation throws so existing custom and test factories remain
     * source-compatible until they opt in.
     */
    public fun image(): BirchImageNode =
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "WidgetFactory"} does not support BirchImageNode.",
        )
}

public val LocalWidgetFactory: ProvidableCompositionLocal<WidgetFactory> =
    staticCompositionLocalOf {
        error(
            "No Birch WidgetFactory provided. " +
                "Use a platform entry point (BirchView on Android, BirchWeb.start on web, " +
                "BirchGtk.runWindow on desktop, BirchIosRoot on iOS) or provide one explicitly."
        )
    }

/**
 * The composition's root node, provided by standalone hosts (`BirchComposition`,
 * `LinkedBirchComposition`). `null` in direct-renderer mode (`BirchView(ComposeDirect)`)
 * where widgets emit directly into the host toolkit's applier without allocating
 * a `BirchNode` tree.
 */
public val LocalBirchRoot: ProvidableCompositionLocal<BirchRootNode?> =
    staticCompositionLocalOf { null }
