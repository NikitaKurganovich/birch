package birch.core.image

import birch.core.BirchNode

private val EmptyImageSource: ImageSource = ImageSource.Bytes(ByteArray(0))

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
    /** Where pixels come from; replacing it re-loads on every renderer. */
    public open var source: ImageSource = EmptyImageSource
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    /** How the image scales inside its bounds; see [ContentScale]. */
    public open var contentScale: ContentScale = ContentScale.Fit
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    /** Accessibility label; `null` means decorative (not announced). */
    public open var contentDescription: String? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    /** Per-node [ImageNetworkEngine] override for [ImageSource.Remote]; `null` uses [DefaultImageNetworkEngine]. */
    public open var networkEngine: ImageNetworkEngine? = null
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }
}
