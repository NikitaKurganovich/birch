package birch.core.image

import birch.core.BirchNode
import birch.core.NodeProp

/**
 * Leaf node rendering one image with the platform's **native** image view.
 *
 * Renderers map [source] onto their toolkit widget and never hand-draw pixels
 * on top of it: Android `ImageView` / Compose `Image`, iOS `UIImageView`,
 * SwiftUI `Image`, GTK `GtkImage`, web `<img>`, raylib texture (`DrawTexture`).
 *
 * @see ImageSource for local files, byte arrays, and remote links.
 * @see ImageNetworkEngine for overriding remote-link fetching.
 */
public abstract class BirchImageNode : BirchNode() {
    private val sourceProp = NodeProp<ImageSource>(this, ImageSource.Bytes(ByteArray(0))) { onUpdated() }
    private val contentScaleProp = NodeProp(this, ContentScale.Fit) { onUpdated() }
    private val contentDescriptionProp = NodeProp<String?>(this, null) { onUpdated() }
    private val networkEngineProp = NodeProp<ImageNetworkEngine?>(this, null) { onUpdated() }

    /** Where pixels come from; replacing it re-loads on every renderer. */
    public open var source: ImageSource
        get() = sourceProp.value
        set(value) { sourceProp.value = value }

    /** How the image scales inside its bounds; see [ContentScale]. */
    public open var contentScale: ContentScale
        get() = contentScaleProp.value
        set(value) { contentScaleProp.value = value }

    /** Accessibility label; `null` means decorative (not announced). */
    public open var contentDescription: String?
        get() = contentDescriptionProp.value
        set(value) { contentDescriptionProp.value = value }

    /** Per-node [ImageNetworkEngine] override for [ImageSource.Remote]; `null` uses [DefaultImageNetworkEngine]. */
    public open var networkEngine: ImageNetworkEngine?
        get() = networkEngineProp.value
        set(value) { networkEngineProp.value = value }
}
