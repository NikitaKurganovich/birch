package dev.babananick.birch.resources

/**
 * GENERATED from Unicode CLDR 49
 * `pluralRanges` (Unicode 16.0.0); DO NOT EDIT.
 * Source: unicode-org/cldr-json `cldr-core/supplemental/pluralRanges.json`
 * at `49.0.0` (SHA-256 `abe011d90159ccb3da91f21f879afbe7e32d7e057a8df098b15c14c90dbb5fbc`).
 * Missing range keys return `null` so the caller continues the locale fallback chain.
 *
 * Copyright © 1991-2026 Unicode, Inc. All rights reserved.
 * Distributed under the Terms of Use in https://www.unicode.org/copyright.html.
 * Licensed under the Unicode License v3 (https://www.unicode.org/license.txt).
 */
@Suppress("CyclomaticComplexMethod")
internal object GeneratedCldrPluralRanges {
    fun evaluate(
        locale: String,
        start: PluralCategory,
        end: PluralCategory,
    ): PluralCategory? = when (locale) {
        "af", "an", "bg", "ca", "en", "es", "et", "eu", "fi", "ia", "io", "nb", "no", "pcm", "sv",
        "ur", "vi" -> when (start) {
            PluralCategory.One -> if (end == PluralCategory.Other) PluralCategory.Other else null
            PluralCategory.Other -> if (end == PluralCategory.One || end == PluralCategory.Other) PluralCategory.Other else null
            else -> null
        }
        "ak", "fa", "or", "sd", "tg" -> when (start) {
            PluralCategory.One -> if (end == PluralCategory.One || end == PluralCategory.Other) PluralCategory.Other else null
            PluralCategory.Other -> when (end) {
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            else -> null
        }
        "am", "as", "bn", "fr", "gu", "hi", "hy", "kn", "mr", "ps", "pt", "zu" -> when (start) {
            PluralCategory.One -> when (end) {
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            PluralCategory.Other -> if (end == PluralCategory.Other) PluralCategory.Other else null
            else -> null
        }
        "ar" -> when (start) {
            PluralCategory.Few, PluralCategory.Many, PluralCategory.Two -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            PluralCategory.One -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.Other, PluralCategory.Two -> PluralCategory.Other
                else -> null
            }
            PluralCategory.Other -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.One, PluralCategory.Other, PluralCategory.Two -> PluralCategory.Other
                else -> null
            }
            PluralCategory.Zero -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.One, PluralCategory.Two -> PluralCategory.Zero
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
        }
        "az", "de", "el", "gl", "gsw", "hu", "it", "kk", "ky", "lij", "ml", "mn", "ne", "nl", "sc",
        "scn", "sq", "sw", "ta", "te", "tk", "tr", "ug", "uz" -> when (start) {
            PluralCategory.One -> if (end == PluralCategory.Other) PluralCategory.Other else null
            PluralCategory.Other -> when (end) {
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            else -> null
        }
        "be", "lt", "ru", "uk" -> when (start) {
            PluralCategory.Few, PluralCategory.Many, PluralCategory.One, PluralCategory.Other -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            else -> null
        }
        "bs", "hr", "sr" -> when (start) {
            PluralCategory.Few, PluralCategory.One, PluralCategory.Other -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            else -> null
        }
        "cs", "pl", "sk" -> when (start) {
            PluralCategory.Few, PluralCategory.One -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            PluralCategory.Many, PluralCategory.Other -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            else -> null
        }
        "cy" -> when (start) {
            PluralCategory.Few -> when (end) {
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            PluralCategory.Many -> if (end == PluralCategory.Other) PluralCategory.Other else null
            PluralCategory.One -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.Other -> PluralCategory.Other
                PluralCategory.Two -> PluralCategory.Two
                else -> null
            }
            PluralCategory.Other, PluralCategory.Zero -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other -> PluralCategory.Other
                PluralCategory.Two -> PluralCategory.Two
                else -> null
            }
            PluralCategory.Two -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
        }
        "da", "fil", "is", "pa" -> when (start) {
            PluralCategory.One, PluralCategory.Other -> when (end) {
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            else -> null
        }
        "ga" -> when (start) {
            PluralCategory.Few, PluralCategory.Two -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            PluralCategory.Many -> when (end) {
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            PluralCategory.One -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.Other -> PluralCategory.Other
                PluralCategory.Two -> PluralCategory.Two
                else -> null
            }
            PluralCategory.Other -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Many -> PluralCategory.Many
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other -> PluralCategory.Other
                PluralCategory.Two -> PluralCategory.Two
                else -> null
            }
            else -> null
        }
        "he" -> when (start) {
            PluralCategory.One -> if (end == PluralCategory.Other || end == PluralCategory.Two) PluralCategory.Other else null
            PluralCategory.Other -> if (end == PluralCategory.One || end == PluralCategory.Other || end == PluralCategory.Two) PluralCategory.Other else null
            PluralCategory.Two -> if (end == PluralCategory.Other) PluralCategory.Other else null
            else -> null
        }
        "id", "ja", "km", "ko", "lo", "ms", "my", "th", "yue", "zh" -> when (start) {
            PluralCategory.Other -> if (end == PluralCategory.Other) PluralCategory.Other else null
            else -> null
        }
        "ka" -> when (start) {
            PluralCategory.One -> if (end == PluralCategory.Other) PluralCategory.One else null
            PluralCategory.Other -> if (end == PluralCategory.One || end == PluralCategory.Other) PluralCategory.Other else null
            else -> null
        }
        "lv" -> when (start) {
            PluralCategory.One, PluralCategory.Other, PluralCategory.Zero -> when (end) {
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other, PluralCategory.Zero -> PluralCategory.Other
                else -> null
            }
            else -> null
        }
        "mk" -> when (start) {
            PluralCategory.One, PluralCategory.Other -> if (end == PluralCategory.One || end == PluralCategory.Other) PluralCategory.Other else null
            else -> null
        }
        "ro" -> when (start) {
            PluralCategory.Few -> when (end) {
                PluralCategory.Few, PluralCategory.One -> PluralCategory.Few
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            PluralCategory.One, PluralCategory.Other -> when (end) {
                PluralCategory.Few -> PluralCategory.Few
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            else -> null
        }
        "si" -> when (start) {
            PluralCategory.One -> when (end) {
                PluralCategory.One -> PluralCategory.One
                PluralCategory.Other -> PluralCategory.Other
                else -> null
            }
            PluralCategory.Other -> if (end == PluralCategory.One || end == PluralCategory.Other) PluralCategory.Other else null
            else -> null
        }
        "sl" -> when (start) {
            PluralCategory.Few, PluralCategory.One, PluralCategory.Other, PluralCategory.Two -> when (end) {
                PluralCategory.Few, PluralCategory.One -> PluralCategory.Few
                PluralCategory.Other -> PluralCategory.Other
                PluralCategory.Two -> PluralCategory.Two
                else -> null
            }
            else -> null
        }
        else -> null
    }
}
