package dev.babananick.birch.core.ui

import androidx.compose.runtime.Immutable

/**
 * Where a [TextStyle] gets its typeface. Kept resource-library-agnostic:
 * apps can point at system families, named installed families, font bytes,
 * a local file, or an opaque platform-native handle supplied by a host or
 * resource pack. Renderers that don't (yet) recognize a variant fall back to
 * [FontFamily] / the platform default.
 *
 * The existing [FontFamily] enum remains supported; [TextStyle.fontSource]
 * is additive and takes precedence when both are set.
 */
@Immutable
public sealed interface FontSource {

    /** Platform family mirroring [FontFamily]; [family] selects the typeface. */
    @Immutable
    public data class System(public val family: FontFamily = FontFamily.Default) : FontSource

    /** Installed family selected by [familyName] (e.g. `"Inter SemiBold"`). */
    @Immutable
    public data class Named(public val familyName: String) : FontSource

    /**
     * Raw font [data] (TTF/OTF/...); [familyHint] names the embedded family
     * when known. [data] is never mutated. Equality is by content.
     */
    @Immutable
    public class Bytes(
        public val data: ByteArray,
        public val familyHint: String? = null,
    ) : FontSource {
        private val cachedHashCode: Int = data.contentHashCode() * 31 + (familyHint?.hashCode() ?: 0)

        /**
         * Opaque renderer cache key for the immutable bytes, independent of [familyHint].
         * Keep the unsigned decimal hash and size used by the iOS font file cache.
         */
        public val payloadKey: String by lazy {
            var hash = 0xcbf29ce484222325uL
            for (byte in data) {
                hash = (hash xor byte.toUByte().toULong()) * 0x100000001b3uL
            }
            "${hash}_${data.size}"
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Bytes) return false
            if (cachedHashCode != other.cachedHashCode) return false
            if (familyHint != other.familyHint) return false
            return data.contentEquals(other.data)
        }

        override fun hashCode(): Int = cachedHashCode

        override fun toString(): String = "FontSource.Bytes(${data.size} bytes, familyHint=$familyHint)"
    }

    /** Font at [path] on local storage; [path] is interpreted by the platform. */
    @Immutable
    public data class FilePath(public val path: String) : FontSource

    /**
     * Opaque native platform [handle] (Android `Typeface`, Apple `UIFont`/
     * `NSFont`/`CTFont`, GTK `PangoFont`, web `FontFace`, ...). Renderers
     * that recognize the type use it directly.
     */
    @Immutable
    public data class PlatformHandle(public val handle: Any) : FontSource
}
