package dev.babananick.birch.resources

/**
 * GENERATED from Unicode CLDR 49
 * `plurals-type-cardinal` (Unicode 16.0.0); DO NOT EDIT.
 * Source: unicode-org/cldr-json `cldr-core/supplemental/plurals.json`
 * at `49.0.0` (SHA-256 `166cc4c4d7f45a3888c781e4e48974aab40f50bd42e592eacdcc79419f280353`).
 * Empty `other` rules are the evaluator default; `root` has no cardinal rules in CLDR.
 *
 * Copyright © 1991-2026 Unicode, Inc. All rights reserved.
 * Distributed under the Terms of Use in https://www.unicode.org/copyright.html.
 * Licensed under the Unicode License v3 (https://www.unicode.org/license.txt).
 */
@Suppress("UNUSED_PARAMETER", "ComplexCondition", "CyclomaticComplexMethod")
internal object GeneratedCldrCardinalPlurals {
    fun evaluate(
        locale: String,
        i: Long,
        v: Int,
        w: Int,
        f: Long,
        t: Long,
        c: Int,
    ): PluralCategory? = when (locale) {
        "af", "an", "asa", "az", "bal", "bem", "bez", "bg", "brx", "ce", "cgg", "chr", "ckb", "dv",
        "ee", "el", "eo", "eu", "fo", "fur", "gsw", "ha", "haw", "hu", "jgo", "jmc", "ka", "kaj",
        "kcg", "kk", "kkj", "kl", "ks", "ksb", "ku", "ky", "lb", "lg", "mas", "mgo", "ml", "mn",
        "mr", "nah", "nb", "nd", "ne", "nn", "nnh", "no", "nr", "ny", "nyn", "om", "or", "os",
        "pap", "ps", "rm", "rof", "rwk", "saq", "sd", "sdh", "seh", "sn", "so", "sq", "ss", "ssy",
        "st", "syr", "ta", "te", "teo", "tig", "tk", "tn", "tr", "ts", "ug", "uz", "ve", "vo",
        "vun", "wae", "xh", "xog" -> when {
            t == 0L && i == 1L -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "ak", "bho", "csw", "guw", "ln", "mg", "nso", "pa", "ti", "wa" -> when {
            t == 0L && i in 0L..1L -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "am", "as", "bn", "doi", "fa", "gu", "hi", "kn", "kok", "kok-Latn", "pcm", "tg", "vi", "zu" -> when {
            i == 0L || t == 0L && i == 1L -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "ar", "ars" -> when {
            t == 0L && i == 0L -> PluralCategory.Zero
            t == 0L && i == 1L -> PluralCategory.One
            t == 0L && i == 2L -> PluralCategory.Two
            t == 0L && (i % 100L) in 3L..10L -> PluralCategory.Few
            t == 0L && (i % 100L) in 11L..99L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "ast", "de", "en", "et", "fi", "fy", "ia", "ie", "io", "lij", "nl", "sc", "sv", "sw", "ur",
        "yi" -> when {
            i == 1L && v == 0 -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "be" -> when {
            t == 0L && (i % 10L) == 1L && (t != 0L || (i % 100L) != 11L) -> PluralCategory.One
            t == 0L && (i % 10L) in 2L..4L && (t != 0L || (i % 100L) !in 12L..14L) -> PluralCategory.Few
            t == 0L && (i % 10L) == 0L || t == 0L && (i % 10L) in 5L..9L || t == 0L && (i % 100L) in 11L..14L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "blo", "cv", "ksh" -> when {
            t == 0L && i == 0L -> PluralCategory.Zero
            t == 0L && i == 1L -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "bm", "bo", "dz", "hnj", "id", "ig", "ii", "ja", "jbo", "jv", "jw", "kde", "kea", "km",
        "ko", "lkt", "lo", "ms", "my", "nqo", "osa", "sah", "ses", "sg", "su", "th", "to", "tpi",
        "und", "wo", "yo", "yue", "zh" -> PluralCategory.Other
        "br" -> when {
            t == 0L && (i % 10L) == 1L && (t != 0L || when ((i % 100L)) { 11L, 71L, 91L -> false; else -> true }) -> PluralCategory.One
            t == 0L && (i % 10L) == 2L && (t != 0L || when ((i % 100L)) { 12L, 72L, 92L -> false; else -> true }) -> PluralCategory.Two
            t == 0L && when ((i % 10L)) { in 3L..4L, 9L -> true; else -> false } && (t != 0L || when ((i % 100L)) { in 10L..19L, in 70L..79L, in 90L..99L -> false; else -> true }) -> PluralCategory.Few
            (t != 0L || i != 0L) && t == 0L && (i % 1000000L) == 0L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "bs", "hr", "sh", "sr" -> when {
            (v == 0 && (i % 10L) == 1L && (i % 100L) != 11L) || ((f % 10L) == 1L && (f % 100L) != 11L) -> PluralCategory.One
            (v == 0 && (i % 10L) in 2L..4L && (i % 100L) !in 12L..14L) || ((f % 10L) in 2L..4L && (f % 100L) !in 12L..14L) -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "ca", "gl", "it", "lld", "pt-PT", "scn", "vec" -> when {
            i == 1L && v == 0 -> PluralCategory.One
            (c == 0 && i != 0L && (i % 1000000L) == 0L && v == 0) || c !in 0..5 -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "ceb", "fil", "tl" -> when {
            (v == 0 && when (i) { 1L, 2L, 3L -> true; else -> false }) || (v == 0 && when ((i % 10L)) { 4L, 6L, 9L -> false; else -> true }) || (v != 0 && when ((f % 10L)) { 4L, 6L, 9L -> false; else -> true }) -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "cs", "sk" -> when {
            i == 1L && v == 0 -> PluralCategory.One
            i in 2L..4L && v == 0 -> PluralCategory.Few
            v != 0 -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "cy" -> when {
            t == 0L && i == 0L -> PluralCategory.Zero
            t == 0L && i == 1L -> PluralCategory.One
            t == 0L && i == 2L -> PluralCategory.Two
            t == 0L && i == 3L -> PluralCategory.Few
            t == 0L && i == 6L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "da" -> when {
            t == 0L && i == 1L || (t != 0L && when (i) { 0L, 1L -> true; else -> false }) -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "dsb", "hsb" -> when {
            (v == 0 && (i % 100L) == 1L) || (f % 100L) == 1L -> PluralCategory.One
            (v == 0 && (i % 100L) == 2L) || (f % 100L) == 2L -> PluralCategory.Two
            (v == 0 && (i % 100L) in 3L..4L) || (f % 100L) in 3L..4L -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "es" -> when {
            t == 0L && i == 1L -> PluralCategory.One
            (c == 0 && i != 0L && (i % 1000000L) == 0L && v == 0) || c !in 0..5 -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "ff", "hy", "kab" -> when {
            when (i) { 0L, 1L -> true; else -> false } -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "fr", "pt" -> when {
            i in 0L..1L -> PluralCategory.One
            (c == 0 && i != 0L && (i % 1000000L) == 0L && v == 0) || c !in 0..5 -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "ga" -> when {
            t == 0L && i == 1L -> PluralCategory.One
            t == 0L && i == 2L -> PluralCategory.Two
            t == 0L && i in 3L..6L -> PluralCategory.Few
            t == 0L && i in 7L..10L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "gd" -> when {
            t == 0L && when (i) { 1L, 11L -> true; else -> false } -> PluralCategory.One
            t == 0L && when (i) { 2L, 12L -> true; else -> false } -> PluralCategory.Two
            t == 0L && when (i) { in 3L..10L, in 13L..19L -> true; else -> false } -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "gv" -> when {
            v == 0 && (i % 10L) == 1L -> PluralCategory.One
            v == 0 && (i % 10L) == 2L -> PluralCategory.Two
            v == 0 && when ((i % 100L)) { 0L, 20L, 40L, 60L, 80L -> true; else -> false } -> PluralCategory.Few
            v != 0 -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "he" -> when {
            (i == 1L && v == 0) || (i == 0L && v != 0) -> PluralCategory.One
            i == 2L && v == 0 -> PluralCategory.Two
            else -> PluralCategory.Other
        }
        "is" -> when {
            (t == 0L && (i % 10L) == 1L && (i % 100L) != 11L) || ((t % 10L) == 1L && (t % 100L) != 11L) -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "iu", "naq", "sat", "se", "sma", "smi", "smj", "smn", "sms" -> when {
            t == 0L && i == 1L -> PluralCategory.One
            t == 0L && i == 2L -> PluralCategory.Two
            else -> PluralCategory.Other
        }
        "kw" -> when {
            t == 0L && i == 0L -> PluralCategory.Zero
            t == 0L && i == 1L -> PluralCategory.One
            t == 0L && when ((i % 100L)) { 2L, 22L, 42L, 62L, 82L -> true; else -> false } || (t == 0L && (i % 1000L) == 0L && t == 0L && when ((i % 100000L)) { in 1000L..20000L, 40000L, 60000L, 80000L -> true; else -> false }) || ((t != 0L || i != 0L) && t == 0L && (i % 1000000L) == 100000L) -> PluralCategory.Two
            t == 0L && when ((i % 100L)) { 3L, 23L, 43L, 63L, 83L -> true; else -> false } -> PluralCategory.Few
            (t != 0L || i != 1L) && t == 0L && when ((i % 100L)) { 1L, 21L, 41L, 61L, 81L -> true; else -> false } -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "lag" -> when {
            t == 0L && i == 0L -> PluralCategory.Zero
            when (i) { 0L, 1L -> true; else -> false } && (t != 0L || i != 0L) -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "lt" -> when {
            t == 0L && (i % 10L) == 1L && (t != 0L || (i % 100L) !in 11L..19L) -> PluralCategory.One
            t == 0L && (i % 10L) in 2L..9L && (t != 0L || (i % 100L) !in 11L..19L) -> PluralCategory.Few
            f != 0L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "lv", "prg" -> when {
            t == 0L && (i % 10L) == 0L || t == 0L && (i % 100L) in 11L..19L || (v == 2 && (f % 100L) in 11L..19L) -> PluralCategory.Zero
            (t == 0L && (i % 10L) == 1L && (t != 0L || (i % 100L) != 11L)) || (v == 2 && (f % 10L) == 1L && (f % 100L) != 11L) || (v != 2 && (f % 10L) == 1L) -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "mk" -> when {
            (v == 0 && (i % 10L) == 1L && (i % 100L) != 11L) || ((f % 10L) == 1L && (f % 100L) != 11L) -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "mo", "ro" -> when {
            i == 1L && v == 0 -> PluralCategory.One
            v != 0 || t == 0L && i == 0L || ((t != 0L || i != 1L) && t == 0L && (i % 100L) in 1L..19L) -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "mt" -> when {
            t == 0L && i == 1L -> PluralCategory.One
            t == 0L && i == 2L -> PluralCategory.Two
            t == 0L && i == 0L || t == 0L && (i % 100L) in 3L..10L -> PluralCategory.Few
            t == 0L && (i % 100L) in 11L..19L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "pl" -> when {
            i == 1L && v == 0 -> PluralCategory.One
            v == 0 && (i % 10L) in 2L..4L && (i % 100L) !in 12L..14L -> PluralCategory.Few
            (v == 0 && i != 1L && (i % 10L) in 0L..1L) || (v == 0 && (i % 10L) in 5L..9L) || (v == 0 && (i % 100L) in 12L..14L) -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "ru", "uk" -> when {
            v == 0 && (i % 10L) == 1L && (i % 100L) != 11L -> PluralCategory.One
            v == 0 && (i % 10L) in 2L..4L && (i % 100L) !in 12L..14L -> PluralCategory.Few
            (v == 0 && (i % 10L) == 0L) || (v == 0 && (i % 10L) in 5L..9L) || (v == 0 && (i % 100L) in 11L..14L) -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "sgs" -> when {
            t == 0L && (i % 10L) == 1L && (t != 0L || (i % 100L) != 11L) -> PluralCategory.One
            t == 0L && i == 2L -> PluralCategory.Two
            (t != 0L || i != 2L) && t == 0L && (i % 10L) in 2L..9L && (t != 0L || (i % 100L) !in 11L..19L) -> PluralCategory.Few
            f != 0L -> PluralCategory.Many
            else -> PluralCategory.Other
        }
        "shi" -> when {
            i == 0L || t == 0L && i == 1L -> PluralCategory.One
            t == 0L && i in 2L..10L -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "si" -> when {
            t == 0L && when (i) { 0L, 1L -> true; else -> false } || (i == 0L && f == 1L) -> PluralCategory.One
            else -> PluralCategory.Other
        }
        "sl" -> when {
            v == 0 && (i % 100L) == 1L -> PluralCategory.One
            v == 0 && (i % 100L) == 2L -> PluralCategory.Two
            (v == 0 && (i % 100L) in 3L..4L) || v != 0 -> PluralCategory.Few
            else -> PluralCategory.Other
        }
        "tzm" -> when {
            t == 0L && i in 0L..1L || t == 0L && i in 11L..99L -> PluralCategory.One
            else -> PluralCategory.Other
        }
        else -> null
    }
}
