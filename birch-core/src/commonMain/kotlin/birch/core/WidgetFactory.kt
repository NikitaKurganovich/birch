package birch.core

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import birch.core.lazy.BirchLazyListNode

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
    public fun lazyList(): BirchLazyListNode
    public fun text(): BirchTextNode
    public fun button(): BirchButtonNode
    public fun spacer(): BirchSpacerNode
}

public val LocalWidgetFactory: ProvidableCompositionLocal<WidgetFactory> =
    staticCompositionLocalOf {
        error(
            "No Birch WidgetFactory provided. " +
                "Use a platform entry point (BirchView on Android, BirchWeb.start on web, " +
                "BirchRaylib.runWindow on desktop, BirchIosRoot on iOS) or provide one explicitly."
        )
    }

/**
 * The composition's root node, provided by every host (standalone
 * [BirchComposition] and the Android mirror). DevTools tools ([birch.core.devtools.DevOverlay])
 * read it to aggregate per-node counters over the tree.
 */
public val LocalBirchRoot: ProvidableCompositionLocal<BirchRootNode> =
    staticCompositionLocalOf { error("No Birch root provided; hosts provide this via CompositionLocalProvider.") }
