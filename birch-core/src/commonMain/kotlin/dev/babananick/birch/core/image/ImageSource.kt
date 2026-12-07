package dev.babananick.birch.core.image

/**
 * Where a [dev.babananick.birch.core.BirchImageNode] / [dev.babananick.birch.core.widgets.Image] gets its
 * picture. Every renderer feeds these into the platform's *native* image view
 * (Android `ImageView`/Compose `Image`, iOS `UIImageView`, SwiftUI `Image`,
 * GTK `GtkImage`, web `<img>`); Birch never hand-decodes
 * pixels itself on top of the native tool.
 *
 * - [LocalFile]: a path on the local filesystem (or a `file:` / bundle-local
 *   URL on platforms that treat local references as URLs, e.g. web).
 * - [Bytes]: already-encoded image bytes (PNG, JPEG, ...); decoded by the
 *   native image tool.
 * - [Remote]: an `http(s)` URL. Bytes are fetched through
 *   [ImageNetworkEngine] (see [LocalBirchImageNetworkEngine]) and handed to the
 *   native view; renderers with native remote loading (web `<img src>`) use it
 *   when no custom engine is installed.
 */
public sealed interface ImageSource {

    /** Image at [path] on local storage; [path] is interpreted by the platform. */
    public data class LocalFile(public val path: String) : ImageSource

    /** Already-encoded image [bytes] (PNG/JPEG/...); [bytes] is never mutated. */
    public class Bytes(public val bytes: ByteArray) : ImageSource {
        override fun equals(other: Any?): Boolean =
            other is Bytes && bytes.contentEquals(other.bytes)

        override fun hashCode(): Int = bytes.contentHashCode()

        override fun toString(): String = "ImageSource.Bytes(${bytes.size} bytes)"
    }

    /**
     * Remote image at [url]. [headers] are sent with the fetch when Birch
     * performs the network request through [ImageNetworkEngine].
     */
    public data class Remote(
        public val url: String,
        public val headers: Map<String, String> = emptyMap(),
    ) : ImageSource
}

/**
 * How the image is scaled inside the view bounds. Mapped to each platform's
 * native scaling mode; defaults to [ContentScale.Fit].
 */
public enum class ContentScale {
    /** Scale to fit inside bounds preserving aspect ratio; letterbox. */
    Fit,

    /** Scale to fill bounds preserving aspect ratio; crop overflow. */
    Crop,

    /** Scale to fill bounds exactly, ignoring aspect ratio. */
    FillBounds,

    /** Like [Fit] but never scale up beyond intrinsic size. */
    Inside,

    /** No scaling; draw at intrinsic size. */
    None,
}
