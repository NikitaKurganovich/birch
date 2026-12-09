package dev.babananick.birch.core.image

/**
 * A [ImageSource] resolved to something a native image view can consume
 * directly: a local [File] reference or raw encoded [Bytes]. Remote links are
 * downloaded first (see [ImageNetworkEngine]) and become [Bytes].
 */
public sealed interface EncodedImage {

    /** Local file reference handed to the native tool (path / `file:` URL). */
    public data class File(public val path: String) : EncodedImage

    /** Raw encoded image bytes (PNG/JPEG/...); native tool decodes. */
    public class Bytes(public val bytes: ByteArray) : EncodedImage {
        override fun equals(other: Any?): Boolean = other is Bytes && bytes.contentEquals(other.bytes)
        override fun hashCode(): Int = bytes.contentHashCode()
        override fun toString(): String = "EncodedImage.Bytes(${bytes.size} bytes)"
    }
}

/**
 * Resolves [source] to an [EncodedImage], downloading remote links through
 * [engine] (falling back to [DefaultImageNetworkEngine]). [ImageSource.LocalFile]
 * and [ImageSource.Bytes] pass through without I/O.
 */
public suspend fun ImageSource.resolveEncoded(engine: ImageNetworkEngine?): EncodedImage = when (this) {
    is ImageSource.LocalFile -> EncodedImage.File(path)
    is ImageSource.Bytes -> EncodedImage.Bytes(bytes)
    is ImageSource.Remote -> EncodedImage.Bytes(fetchRemoteImageBytes(this, engine))
    is ImageSource.PlatformHandle ->
        throw UnsupportedOperationException(
            "ImageSource.PlatformHandle carries a native handle and cannot be resolved to encoded bytes",
        )
}
