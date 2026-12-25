package dev.babananick.birch.ios.swiftui

import platform.UIKit.UIView

/**
 * Swift-implemented bridge for the SwiftUI renderer (`birch-swiftui/`).
 *
 * Birch owns the node tree in Kotlin (the Compose applier mutates it); the Swift
 * renderer mirrors that tree into observable view models, and SwiftUI renders
 * real native views from them. All bridge calls arrive on the main thread.
 *
 * Insertion order note: Birch inserts nodes bottom-up after their initial properties
 * are populated, and the renderer fills the snapshot before [didCreate], so [didCreate]
 * fires with real property values and [didUpdate] follows later changes. The Swift side
 * therefore treats `didCreate` as "allocate with the filled snapshot" and `didUpdate`
 * as "re-read".
 */
public interface SwiftUIBridge {
    /** The embeddable UIKit container hosting the SwiftUI tree. */
    public fun rootContainerView(): UIView

    /** A node was created with its initial snapshot already filled; later changes arrive via [didUpdate]. */
    public fun didCreate(node: SwiftUINode)

    /** [child] was attached to [parent] at [index]. */
    public fun didAttach(parent: SwiftUINode, child: SwiftUINode, index: Int)

    /** [count] children were removed from [parent] starting at [index]. */
    public fun didRemoveChildren(parent: SwiftUINode, index: Int, count: Int)

    /** [count] children moved within [parent] to start at [to] (post-removal index). */
    public fun didMoveChildren(parent: SwiftUINode, from: Int, to: Int, count: Int)

    /** The node's property snapshot changed; re-read it. */
    public fun didUpdate(node: SwiftUINode)

    /** The node was permanently disposed; release any cached Swift-side model state. */
    public fun didDispose(node: SwiftUINode)
}
