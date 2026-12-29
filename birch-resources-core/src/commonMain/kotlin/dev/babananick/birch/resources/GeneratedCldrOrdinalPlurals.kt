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
@Suppress("ComplexCondition", "CyclomaticComplexMethod")
internal object GeneratedCldrOrdinalPlurals {
    fun evaluate(locale: String, i: Long): PluralCategory? = when (locale) {
        "af" -> when {
            (i % 100L) in 2L..19L -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "am", "an", "ar", "ast", "bs", "ce", "cs", "cv", "da", "de", "dsb", "el", "et", "eu", "fa",
        "fi", "fy", "gl", "gsw", "he", "hr", "hsb", "ia", "id", "ie", "is", "ja", "km", "kn", "ko",
        "ky", "lt", "lv", "ml", "mn", "my", "nb", "nl", "no", "pa", "pl", "prg", "ps", "pt", "ru",
        "sd", "sh", "si", "sk", "sl", "sr", "sw", "ta", "te", "tg", "th", "tpi", "tr", "und", "ur",
        "uz", "yue", "zh", "zu" -> PluralCategory.Other
        "as", "bn" -> when {
            when (i) { 1L, 5L, 7L, 8L, 9L, 10L -> true; else -> false } -> PluralCategory.One
            when (i) { 2L, 3L -> true; else -> false } -> PluralCategory.Two
            i == 4L -> PluralCategory.Few
            i == 6L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "az" -> when {
            when ((i % 10L)) { 1L, 2L, 5L, 7L, 8L -> true; else -> false } || when ((i % 100L)) { 20L, 50L, 70L, 80L -> true; else -> false } -> PluralCategory.One
            when ((i % 10L)) { 3L, 4L -> true; else -> false } || when ((i % 1000L)) { 100L, 200L, 300L, 400L, 500L, 600L, 700L, 800L, 900L -> true; else -> false } -> PluralCategory.Few
            i == 0L || (i % 10L) == 6L || when ((i % 100L)) { 40L, 60L, 90L -> true; else -> false } -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "bal", "fil", "fr", "ga", "hy", "lo", "mo", "ms", "ro", "tl", "vi" -> when {
            i == 1L -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "be" -> when {
            when ((i % 10L)) { 2L, 3L -> true; else -> false } && when ((i % 100L)) { 12L, 13L -> false; else -> true } -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "bg" -> when {
            (i % 10L) == 1L && (i % 100L) != 11L -> PluralCategory.One
            (i % 10L) == 2L && (i % 100L) != 12L -> PluralCategory.Two
            when ((i % 10L)) { 3L, 4L -> true; else -> false } && when ((i % 100L)) { 13L, 14L -> false; else -> true } -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "blo" -> when {
            i == 0L -> PluralCategory.Zero
            i == 1L -> PluralCategory.One
            when (i) { 2L, 3L, 4L, 5L, 6L -> true; else -> false } -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "ca" -> when {
            when (i) { 1L, 3L -> true; else -> false } -> PluralCategory.One
            i == 2L -> PluralCategory.Two
            i == 4L -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "cy" -> when {
            when (i) { 0L, 7L, 8L, 9L -> true; else -> false } -> PluralCategory.Zero
            i == 1L -> PluralCategory.One
            i == 2L -> PluralCategory.Two
            when (i) { 3L, 4L -> true; else -> false } -> PluralCategory.Few
            when (i) { 5L, 6L -> true; else -> false } -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "en" -> when {
            (i % 10L) == 1L && (i % 100L) != 11L -> PluralCategory.One
            (i % 10L) == 2L && (i % 100L) != 12L -> PluralCategory.Two
            (i % 10L) == 3L && (i % 100L) != 13L -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "es" -> when {
            when ((i % 10L)) { 1L, 3L -> true; else -> false } && (i % 100L) != 11L -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "gd" -> when {
            when (i) { 1L, 11L -> true; else -> false } -> PluralCategory.One
            when (i) { 2L, 12L -> true; else -> false } -> PluralCategory.Two
            when (i) { 3L, 13L -> true; else -> false } -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "gu", "hi" -> when {
            i == 1L -> PluralCategory.One
            when (i) { 2L, 3L -> true; else -> false } -> PluralCategory.Two
            i == 4L -> PluralCategory.Few
            i == 6L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "hu" -> when {
            when (i) { 1L, 5L -> true; else -> false } -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "it", "lld", "sc", "vec" -> when {
            when (i) { 11L, 8L, 80L, 800L -> true; else -> false } -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "ka" -> when {
            i == 1L -> PluralCategory.One
            i == 0L || when ((i % 100L)) { in 2L..20L, 40L, 60L, 80L -> true; else -> false } -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "kk" -> when {
            (i % 10L) == 6L || (i % 10L) == 9L || ((i % 10L) == 0L && i != 0L) -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "kok", "kok-Latn", "mr" -> when {
            i == 1L -> PluralCategory.One
            when (i) { 2L, 3L -> true; else -> false } -> PluralCategory.Two
            i == 4L -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "kw" -> when {
            i in 1L..4L || when ((i % 100L)) { in 1L..4L, in 21L..24L, in 41L..44L, in 61L..64L, in 81L..84L -> true; else -> false } -> PluralCategory.One
            i == 5L || (i % 100L) == 5L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "lij", "scn" -> when {
            when (i) { 11L, 8L, in 80L..89L, in 800L..899L -> true; else -> false } -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "mk" -> when {
            (i % 10L) == 1L && (i % 100L) != 11L -> PluralCategory.One
            (i % 10L) == 2L && (i % 100L) != 12L -> PluralCategory.Two
            when ((i % 10L)) { 7L, 8L -> true; else -> false } && when ((i % 100L)) { 17L, 18L -> false; else -> true } -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "ne" -> when {
            i in 1L..4L -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "or" -> when {
            when (i) { 1L, 5L, in 7L..9L -> true; else -> false } -> PluralCategory.One
            when (i) { 2L, 3L -> true; else -> false } -> PluralCategory.Two
            i == 4L -> PluralCategory.Few
            i == 6L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "sq" -> when {
            i == 1L -> PluralCategory.One
            (i % 10L) == 4L && (i % 100L) != 14L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "sv" -> when {
            when ((i % 10L)) { 1L, 2L -> true; else -> false } && when ((i % 100L)) { 11L, 12L -> false; else -> true } -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "tk" -> when {
            when ((i % 10L)) { 6L, 9L -> true; else -> false } || i == 10L -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "uk" -> when {
            (i % 10L) == 3L && (i % 100L) != 13L -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        else -> null
    }
}
