@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package birch.raylib

import birch.core.ui.FontWeight
import kotlinx.cinterop.CValue
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cValue
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.refTo
import kotlinx.cinterop.set
import kotlinx.cinterop.useContents
import kotlinx.cinterop.UByteVar
import raylib.Font
import raylib.IsFontValid
import raylib.LoadFontFromMemory
import raylib.SetTextureFilter
import raylib.TEXTURE_FILTER_BILINEAR
import raylib.UnloadFont

/**
 * Noto Sans, bundled at build time (ROADMAP C4; bytes generated into
 * BirchFontsData from the TTFs in fonts/, OFL 1.1 — see fonts/LICENSE-OFL.txt).
 * Loaded lazily on first use via `LoadFontFromMemory` at a generous base size
 * with bilinear filtering; **any load failure falls back to `GetFontDefault`**
 * (the renderer treats `null` everywhere as "use the built-in font").
 *
 * Weight split per the plan: `FontWeight >= SemiBold` (600) renders the
 * SemiBold cut, everything else — including Medium (500) — renders Regular.
 */
// Renderer-internal: the raylib host loads and draws text with it; the public
// surface of birch-raylib is BirchRaylib.runWindow + the NodePainter SPI.
internal object BirchFonts {

    internal const val BASE_SIZE: Int = 64
    private val CODEPOINTS: IntArray = (
        (32..126) + (160..255) + listOf(0x2013, 0x2014, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022, 0x2026)
        ).toIntArray()
    // raylib's Font is a by-value struct, so the cinterop exposes it as CValue.
    private var regular: CValue<Font>? = null
    private var semiBold: CValue<Font>? = null
    private var attempted = false
    private var refCount = 0

    internal fun acquire() {
        refCount++
    }

    internal fun release() {
        if (refCount <= 0) return
        refCount--
        if (refCount == 0) {
            discard()
        }
    }

    /**
     * Font for [weight], or `null` when the bundled font is unavailable
     * (callers must then fall back to `GetFontDefault`).
     */
    internal fun forWeight(weight: FontWeight?): CValue<Font>? {
        if (!attempted) {
            attempted = true
            // Base64 decode is ~600 KB per file; cheap enough for one-shot startup.
            regular = load(kotlin.io.encoding.Base64.decode(BirchFontsData.NotoSans_Regular))
            semiBold = load(kotlin.io.encoding.Base64.decode(BirchFontsData.NotoSans_SemiBold))
        }
        return if (weight != null && weight.ordinal >= FontWeight.SemiBold.ordinal) {
            semiBold
        } else {
            regular
        }
    }

    private fun load(bytes: ByteArray): CValue<Font>? = try {
        val font = memScoped {
            val data = allocArray<UByteVar>(bytes.size)
            platform.posix.memcpy(data, bytes.refTo(0), bytes.size.toULong())
            val cps = allocArray<IntVar>(CODEPOINTS.size)
            for (i in CODEPOINTS.indices) {
                cps[i] = CODEPOINTS[i]
            }
            LoadFontFromMemory(
                // raylib sniffs the format from this extension, not the bytes.
                fileType = ".ttf",
                fileData = data,
                dataSize = bytes.size,
                fontSize = BASE_SIZE,
                codepoints = cps,
                codepointCount = CODEPOINTS.size,
            )
        }
        if (IsFontValid(font)) {
            // raylib 6 structs materialize to plain values; round-trip through cValue
            // so the texture-pointer API call can accept the atlas texture.
            font.useContents {
                val tex = texture
                SetTextureFilter(
                    cValue {
                        id = tex.id
                        width = tex.width
                        height = tex.height
                        mipmaps = tex.mipmaps
                        format = tex.format
                    },
                    TEXTURE_FILTER_BILINEAR.toInt(),
                )
            }
            font
        } else {
            null
        }
    } catch (_: Throwable) {
        null
    }

    internal fun discard() {
        regular?.let { UnloadFont(it) }
        semiBold?.let { UnloadFont(it) }
        regular = null
        semiBold = null
        attempted = false
    }
}
