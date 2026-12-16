package dev.babananick.birch.resources

/**
 * GENERATED from Unicode CLDR 49
 * `plurals-type-ordinal` (Unicode 16.0.0); DO NOT EDIT.
 * Source: unicode-org/cldr-json `cldr-core/supplemental/ordinals.json`
 * at `49.0.0` (SHA-256 `3d2b2e70009e0d655f459683d1a32a124b13e75438c7ddc084e6597d3b460e6a`).
 * Empty `other` rules are the evaluator default.
 *
 * Copyright © 1991-2026 Unicode, Inc. All rights reserved.
 * Distributed under the Terms of Use in https://www.unicode.org/copyright.html.
 * Licensed under the Unicode License v3 (https://www.unicode.org/license.txt).
 */
internal object GeneratedCldrOrdinalPlurals {
    val rules: Map<String, List<Pair<PluralCategory, String>>> = mapOf(
        "af" to listOf(
            PluralCategory.Few to "i % 100 = 2..19",
        ),
        "am" to listOf(
        ),
        "an" to listOf(
        ),
        "ar" to listOf(
        ),
        "as" to listOf(
            PluralCategory.One to "n = 1,5,7,8,9,10",
            PluralCategory.Two to "n = 2,3",
            PluralCategory.Few to "n = 4",
            PluralCategory.Many to "n = 6",
        ),
        "ast" to listOf(
        ),
        "az" to listOf(
            PluralCategory.One to "i % 10 = 1,2,5,7,8 or i % 100 = 20,50,70,80",
            PluralCategory.Few to "i % 10 = 3,4 or i % 1000 = 100,200,300,400,500,600,700,800,900",
            PluralCategory.Many to "i = 0 or i % 10 = 6 or i % 100 = 40,60,90",
        ),
        "bal" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "be" to listOf(
            PluralCategory.Few to "n % 10 = 2,3 and n % 100 != 12,13",
        ),
        "bg" to listOf(
            PluralCategory.One to "i % 10 = 1 and i % 100 != 11",
            PluralCategory.Two to "i % 10 = 2 and i % 100 != 12",
            PluralCategory.Few to "i % 10 = 3,4 and i % 100 != 13,14",
        ),
        "blo" to listOf(
            PluralCategory.Zero to "i = 0",
            PluralCategory.One to "i = 1",
            PluralCategory.Few to "i = 2,3,4,5,6",
        ),
        "bn" to listOf(
            PluralCategory.One to "n = 1,5,7,8,9,10",
            PluralCategory.Two to "n = 2,3",
            PluralCategory.Few to "n = 4",
            PluralCategory.Many to "n = 6",
        ),
        "bs" to listOf(
        ),
        "ca" to listOf(
            PluralCategory.One to "n = 1,3",
            PluralCategory.Two to "n = 2",
            PluralCategory.Few to "n = 4",
        ),
        "ce" to listOf(
        ),
        "cs" to listOf(
        ),
        "cv" to listOf(
        ),
        "cy" to listOf(
            PluralCategory.Zero to "n = 0,7,8,9",
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
            PluralCategory.Few to "n = 3,4",
            PluralCategory.Many to "n = 5,6",
        ),
        "da" to listOf(
        ),
        "de" to listOf(
        ),
        "dsb" to listOf(
        ),
        "el" to listOf(
        ),
        "en" to listOf(
            PluralCategory.One to "n % 10 = 1 and n % 100 != 11",
            PluralCategory.Two to "n % 10 = 2 and n % 100 != 12",
            PluralCategory.Few to "n % 10 = 3 and n % 100 != 13",
        ),
        "es" to listOf(
            PluralCategory.One to "n % 10 = 1,3 and n % 100 != 11",
        ),
        "et" to listOf(
        ),
        "eu" to listOf(
        ),
        "fa" to listOf(
        ),
        "fi" to listOf(
        ),
        "fil" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "fr" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "fy" to listOf(
        ),
        "ga" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "gd" to listOf(
            PluralCategory.One to "n = 1,11",
            PluralCategory.Two to "n = 2,12",
            PluralCategory.Few to "n = 3,13",
        ),
        "gl" to listOf(
        ),
        "gsw" to listOf(
        ),
        "gu" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2,3",
            PluralCategory.Few to "n = 4",
            PluralCategory.Many to "n = 6",
        ),
        "he" to listOf(
        ),
        "hi" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2,3",
            PluralCategory.Few to "n = 4",
            PluralCategory.Many to "n = 6",
        ),
        "hr" to listOf(
        ),
        "hsb" to listOf(
        ),
        "hu" to listOf(
            PluralCategory.One to "n = 1,5",
        ),
        "hy" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ia" to listOf(
        ),
        "id" to listOf(
        ),
        "ie" to listOf(
        ),
        "is" to listOf(
        ),
        "it" to listOf(
            PluralCategory.Many to "n = 11,8,80,800",
        ),
        "ja" to listOf(
        ),
        "ka" to listOf(
            PluralCategory.One to "i = 1",
            PluralCategory.Many to "i = 0 or i % 100 = 2..20,40,60,80",
        ),
        "kk" to listOf(
            PluralCategory.Many to "n % 10 = 6 or n % 10 = 9 or n % 10 = 0 and n != 0",
        ),
        "km" to listOf(
        ),
        "kn" to listOf(
        ),
        "ko" to listOf(
        ),
        "kok" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2,3",
            PluralCategory.Few to "n = 4",
        ),
        "kok-Latn" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2,3",
            PluralCategory.Few to "n = 4",
        ),
        "kw" to listOf(
            PluralCategory.One to "n = 1..4 or n % 100 = 1..4,21..24,41..44,61..64,81..84",
            PluralCategory.Many to "n = 5 or n % 100 = 5",
        ),
        "ky" to listOf(
        ),
        "lij" to listOf(
            PluralCategory.Many to "n = 11,8,80..89,800..899",
        ),
        "lld" to listOf(
            PluralCategory.Many to "n = 11,8,80,800",
        ),
        "lo" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "lt" to listOf(
        ),
        "lv" to listOf(
        ),
        "mk" to listOf(
            PluralCategory.One to "i % 10 = 1 and i % 100 != 11",
            PluralCategory.Two to "i % 10 = 2 and i % 100 != 12",
            PluralCategory.Many to "i % 10 = 7,8 and i % 100 != 17,18",
        ),
        "ml" to listOf(
        ),
        "mn" to listOf(
        ),
        "mo" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "mr" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2,3",
            PluralCategory.Few to "n = 4",
        ),
        "ms" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "my" to listOf(
        ),
        "nb" to listOf(
        ),
        "ne" to listOf(
            PluralCategory.One to "n = 1..4",
        ),
        "nl" to listOf(
        ),
        "no" to listOf(
        ),
        "or" to listOf(
            PluralCategory.One to "n = 1,5,7..9",
            PluralCategory.Two to "n = 2,3",
            PluralCategory.Few to "n = 4",
            PluralCategory.Many to "n = 6",
        ),
        "pa" to listOf(
        ),
        "pl" to listOf(
        ),
        "prg" to listOf(
        ),
        "ps" to listOf(
        ),
        "pt" to listOf(
        ),
        "ro" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ru" to listOf(
        ),
        "sc" to listOf(
            PluralCategory.Many to "n = 11,8,80,800",
        ),
        "scn" to listOf(
            PluralCategory.Many to "n = 11,8,80..89,800..899",
        ),
        "sd" to listOf(
        ),
        "sh" to listOf(
        ),
        "si" to listOf(
        ),
        "sk" to listOf(
        ),
        "sl" to listOf(
        ),
        "sq" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Many to "n % 10 = 4 and n % 100 != 14",
        ),
        "sr" to listOf(
        ),
        "sv" to listOf(
            PluralCategory.One to "n % 10 = 1,2 and n % 100 != 11,12",
        ),
        "sw" to listOf(
        ),
        "ta" to listOf(
        ),
        "te" to listOf(
        ),
        "tg" to listOf(
        ),
        "th" to listOf(
        ),
        "tk" to listOf(
            PluralCategory.Few to "n % 10 = 6,9 or n = 10",
        ),
        "tl" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "tpi" to listOf(
        ),
        "tr" to listOf(
        ),
        "uk" to listOf(
            PluralCategory.Few to "n % 10 = 3 and n % 100 != 13",
        ),
        "und" to listOf(
        ),
        "ur" to listOf(
        ),
        "uz" to listOf(
        ),
        "vec" to listOf(
            PluralCategory.Many to "n = 11,8,80,800",
        ),
        "vi" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "yue" to listOf(
        ),
        "zh" to listOf(
        ),
        "zu" to listOf(
        ),
    )
}
