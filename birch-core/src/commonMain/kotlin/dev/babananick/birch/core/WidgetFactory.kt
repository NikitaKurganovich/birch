package dev.babananick.birch.core

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import dev.babananick.birch.core.lazy.BirchLazyListNode

/**
 * Produces platform [BirchNode]s / [BirchPeer]s for a renderer. Each renderer module
 * ships one implementation; headless tests can use [WidgetFactory] directly (or
 * override only [createPeer]).
 */
public interface WidgetFactory {
    /** Creates the native peer for [kind], or `null` for headless/in-memory nodes. */
    public fun createPeer(kind: BirchNodeKind): BirchPeer? = null

    /** Creates the tree root node. */
    public fun createRoot(): BirchRootNode = BirchRootNode(createPeer(BirchNodeKind.Root))

    /** Creates a lazy virtualized list node. */
    public fun createLazyList(): BirchLazyListNode = BirchLazyListNode(createPeer(BirchNodeKind.LazyList))

    /** Creates a node of the requested [kind]. */
    public fun createNode(kind: BirchNodeKind): BirchNode = when (kind) {
        BirchNodeKind.Root -> createRoot()
        BirchNodeKind.LazyList -> createLazyList()
        else -> BirchNode(kind, createPeer(kind))
    }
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
 * `LinkedBirchComposition`). `null` in direct-renderer mode (`BirchView(ComposeDirect)`).
 */
public val LocalBirchRoot: ProvidableCompositionLocal<BirchRootNode?> =
    staticCompositionLocalOf { null }
