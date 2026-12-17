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
internal object GeneratedCldrCardinalPlurals {
    val rules: Map<String, List<Pair<PluralCategory, String>>> = mapOf(
        "af" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ak" to listOf(
            PluralCategory.One to "n = 0..1",
        ),
        "am" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "an" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ar" to listOf(
            PluralCategory.Zero to "n = 0",
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
            PluralCategory.Few to "n % 100 = 3..10",
            PluralCategory.Many to "n % 100 = 11..99",
        ),
        "ars" to listOf(
            PluralCategory.Zero to "n = 0",
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
            PluralCategory.Few to "n % 100 = 3..10",
            PluralCategory.Many to "n % 100 = 11..99",
        ),
        "as" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "asa" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ast" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "az" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "bal" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "be" to listOf(
            PluralCategory.One to "n % 10 = 1 and n % 100 != 11",
            PluralCategory.Few to "n % 10 = 2..4 and n % 100 != 12..14",
            PluralCategory.Many to "n % 10 = 0 or n % 10 = 5..9 or n % 100 = 11..14",
        ),
        "bem" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "bez" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "bg" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "bho" to listOf(
            PluralCategory.One to "n = 0..1",
        ),
        "blo" to listOf(
            PluralCategory.Zero to "n = 0",
            PluralCategory.One to "n = 1",
        ),
        "bm" to listOf(
        ),
        "bn" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "bo" to listOf(
        ),
        "br" to listOf(
            PluralCategory.One to "n % 10 = 1 and n % 100 != 11,71,91",
            PluralCategory.Two to "n % 10 = 2 and n % 100 != 12,72,92",
            PluralCategory.Few to "n % 10 = 3..4,9 and n % 100 != 10..19,70..79,90..99",
            PluralCategory.Many to "n != 0 and n % 1000000 = 0",
        ),
        "brx" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "bs" to listOf(
            PluralCategory.One to "v = 0 and i % 10 = 1 and i % 100 != 11 or f % 10 = 1 and f % 100 != 11",
            PluralCategory.Few to "v = 0 and i % 10 = 2..4 and i % 100 != 12..14 or f % 10 = 2..4 and f % 100 != 12..14",
        ),
        "ca" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Many to "e = 0 and i != 0 and i % 1000000 = 0 and v = 0 or e != 0..5",
        ),
        "ce" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ceb" to listOf(
            PluralCategory.One to "v = 0 and i = 1,2,3 or v = 0 and i % 10 != 4,6,9 or v != 0 and f % 10 != 4,6,9",
        ),
        "cgg" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "chr" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ckb" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "cs" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Few to "i = 2..4 and v = 0",
            PluralCategory.Many to "v != 0",
        ),
        "csw" to listOf(
            PluralCategory.One to "n = 0..1",
        ),
        "cv" to listOf(
            PluralCategory.Zero to "n = 0",
            PluralCategory.One to "n = 1",
        ),
        "cy" to listOf(
            PluralCategory.Zero to "n = 0",
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
            PluralCategory.Few to "n = 3",
            PluralCategory.Many to "n = 6",
        ),
        "da" to listOf(
            PluralCategory.One to "n = 1 or t != 0 and i = 0,1",
        ),
        "de" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "doi" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "dsb" to listOf(
            PluralCategory.One to "v = 0 and i % 100 = 1 or f % 100 = 1",
            PluralCategory.Two to "v = 0 and i % 100 = 2 or f % 100 = 2",
            PluralCategory.Few to "v = 0 and i % 100 = 3..4 or f % 100 = 3..4",
        ),
        "dv" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "dz" to listOf(
        ),
        "ee" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "el" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "en" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "eo" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "es" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Many to "e = 0 and i != 0 and i % 1000000 = 0 and v = 0 or e != 0..5",
        ),
        "et" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "eu" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "fa" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "ff" to listOf(
            PluralCategory.One to "i = 0,1",
        ),
        "fi" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "fil" to listOf(
            PluralCategory.One to "v = 0 and i = 1,2,3 or v = 0 and i % 10 != 4,6,9 or v != 0 and f % 10 != 4,6,9",
        ),
        "fo" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "fr" to listOf(
            PluralCategory.One to "i = 0..1",
            PluralCategory.Many to "e = 0 and i != 0 and i % 1000000 = 0 and v = 0 or e != 0..5",
        ),
        "fur" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "fy" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "ga" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
            PluralCategory.Few to "n = 3..6",
            PluralCategory.Many to "n = 7..10",
        ),
        "gd" to listOf(
            PluralCategory.One to "n = 1,11",
            PluralCategory.Two to "n = 2,12",
            PluralCategory.Few to "n = 3..10,13..19",
        ),
        "gl" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Many to "e = 0 and i != 0 and i % 1000000 = 0 and v = 0 or e != 0..5",
        ),
        "gsw" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "gu" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "guw" to listOf(
            PluralCategory.One to "n = 0..1",
        ),
        "gv" to listOf(
            PluralCategory.One to "v = 0 and i % 10 = 1",
            PluralCategory.Two to "v = 0 and i % 10 = 2",
            PluralCategory.Few to "v = 0 and i % 100 = 0,20,40,60,80",
            PluralCategory.Many to "v != 0",
        ),
        "ha" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "haw" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "he" to listOf(
            PluralCategory.One to "i = 1 and v = 0 or i = 0 and v != 0",
            PluralCategory.Two to "i = 2 and v = 0",
        ),
        "hi" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "hnj" to listOf(
        ),
        "hr" to listOf(
            PluralCategory.One to "v = 0 and i % 10 = 1 and i % 100 != 11 or f % 10 = 1 and f % 100 != 11",
            PluralCategory.Few to "v = 0 and i % 10 = 2..4 and i % 100 != 12..14 or f % 10 = 2..4 and f % 100 != 12..14",
        ),
        "hsb" to listOf(
            PluralCategory.One to "v = 0 and i % 100 = 1 or f % 100 = 1",
            PluralCategory.Two to "v = 0 and i % 100 = 2 or f % 100 = 2",
            PluralCategory.Few to "v = 0 and i % 100 = 3..4 or f % 100 = 3..4",
        ),
        "hu" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "hy" to listOf(
            PluralCategory.One to "i = 0,1",
        ),
        "ia" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "id" to listOf(
        ),
        "ie" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "ig" to listOf(
        ),
        "ii" to listOf(
        ),
        "io" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "is" to listOf(
            PluralCategory.One to "t = 0 and i % 10 = 1 and i % 100 != 11 or t % 10 = 1 and t % 100 != 11",
        ),
        "it" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Many to "e = 0 and i != 0 and i % 1000000 = 0 and v = 0 or e != 0..5",
        ),
        "iu" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
        ),
        "ja" to listOf(
        ),
        "jbo" to listOf(
        ),
        "jgo" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "jmc" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "jv" to listOf(
        ),
        "jw" to listOf(
        ),
        "ka" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "kab" to listOf(
            PluralCategory.One to "i = 0,1",
        ),
        "kaj" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "kcg" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "kde" to listOf(
        ),
        "kea" to listOf(
        ),
        "kk" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "kkj" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "kl" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "km" to listOf(
        ),
        "kn" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "ko" to listOf(
        ),
        "kok" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "kok-Latn" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "ks" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ksb" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ksh" to listOf(
            PluralCategory.Zero to "n = 0",
            PluralCategory.One to "n = 1",
        ),
        "ku" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "kw" to listOf(
            PluralCategory.Zero to "n = 0",
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n % 100 = 2,22,42,62,82 or n % 1000 = 0 and n % 100000 = 1000..20000,40000,60000,80000 or n != 0 and n % 1000000 = 100000",
            PluralCategory.Few to "n % 100 = 3,23,43,63,83",
            PluralCategory.Many to "n != 1 and n % 100 = 1,21,41,61,81",
        ),
        "ky" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "lag" to listOf(
            PluralCategory.Zero to "n = 0",
            PluralCategory.One to "i = 0,1 and n != 0",
        ),
        "lb" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "lg" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "lij" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "lkt" to listOf(
        ),
        "lld" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Many to "e = 0 and i != 0 and i % 1000000 = 0 and v = 0 or e != 0..5",
        ),
        "ln" to listOf(
            PluralCategory.One to "n = 0..1",
        ),
        "lo" to listOf(
        ),
        "lt" to listOf(
            PluralCategory.One to "n % 10 = 1 and n % 100 != 11..19",
            PluralCategory.Few to "n % 10 = 2..9 and n % 100 != 11..19",
            PluralCategory.Many to "f != 0",
        ),
        "lv" to listOf(
            PluralCategory.Zero to "n % 10 = 0 or n % 100 = 11..19 or v = 2 and f % 100 = 11..19",
            PluralCategory.One to "n % 10 = 1 and n % 100 != 11 or v = 2 and f % 10 = 1 and f % 100 != 11 or v != 2 and f % 10 = 1",
        ),
        "mas" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "mg" to listOf(
            PluralCategory.One to "n = 0..1",
        ),
        "mgo" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "mk" to listOf(
            PluralCategory.One to "v = 0 and i % 10 = 1 and i % 100 != 11 or f % 10 = 1 and f % 100 != 11",
        ),
        "ml" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "mn" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "mo" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Few to "v != 0 or n = 0 or n != 1 and n % 100 = 1..19",
        ),
        "mr" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ms" to listOf(
        ),
        "mt" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
            PluralCategory.Few to "n = 0 or n % 100 = 3..10",
            PluralCategory.Many to "n % 100 = 11..19",
        ),
        "my" to listOf(
        ),
        "nah" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "naq" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
        ),
        "nb" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "nd" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ne" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "nl" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "nn" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "nnh" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "no" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "nqo" to listOf(
        ),
        "nr" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "nso" to listOf(
            PluralCategory.One to "n = 0..1",
        ),
        "ny" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "nyn" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "om" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "or" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "os" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "osa" to listOf(
        ),
        "pa" to listOf(
            PluralCategory.One to "n = 0..1",
        ),
        "pap" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "pcm" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "pl" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Few to "v = 0 and i % 10 = 2..4 and i % 100 != 12..14",
            PluralCategory.Many to "v = 0 and i != 1 and i % 10 = 0..1 or v = 0 and i % 10 = 5..9 or v = 0 and i % 100 = 12..14",
        ),
        "prg" to listOf(
            PluralCategory.Zero to "n % 10 = 0 or n % 100 = 11..19 or v = 2 and f % 100 = 11..19",
            PluralCategory.One to "n % 10 = 1 and n % 100 != 11 or v = 2 and f % 10 = 1 and f % 100 != 11 or v != 2 and f % 10 = 1",
        ),
        "ps" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "pt" to listOf(
            PluralCategory.One to "i = 0..1",
            PluralCategory.Many to "e = 0 and i != 0 and i % 1000000 = 0 and v = 0 or e != 0..5",
        ),
        "pt-PT" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Many to "e = 0 and i != 0 and i % 1000000 = 0 and v = 0 or e != 0..5",
        ),
        "rm" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ro" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Few to "v != 0 or n = 0 or n != 1 and n % 100 = 1..19",
        ),
        "rof" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ru" to listOf(
            PluralCategory.One to "v = 0 and i % 10 = 1 and i % 100 != 11",
            PluralCategory.Few to "v = 0 and i % 10 = 2..4 and i % 100 != 12..14",
            PluralCategory.Many to "v = 0 and i % 10 = 0 or v = 0 and i % 10 = 5..9 or v = 0 and i % 100 = 11..14",
        ),
        "rwk" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "sah" to listOf(
        ),
        "saq" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "sat" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
        ),
        "sc" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "scn" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Many to "e = 0 and i != 0 and i % 1000000 = 0 and v = 0 or e != 0..5",
        ),
        "sd" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "sdh" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "se" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
        ),
        "seh" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ses" to listOf(
        ),
        "sg" to listOf(
        ),
        "sgs" to listOf(
            PluralCategory.One to "n % 10 = 1 and n % 100 != 11",
            PluralCategory.Two to "n = 2",
            PluralCategory.Few to "n != 2 and n % 10 = 2..9 and n % 100 != 11..19",
            PluralCategory.Many to "f != 0",
        ),
        "sh" to listOf(
            PluralCategory.One to "v = 0 and i % 10 = 1 and i % 100 != 11 or f % 10 = 1 and f % 100 != 11",
            PluralCategory.Few to "v = 0 and i % 10 = 2..4 and i % 100 != 12..14 or f % 10 = 2..4 and f % 100 != 12..14",
        ),
        "shi" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
            PluralCategory.Few to "n = 2..10",
        ),
        "si" to listOf(
            PluralCategory.One to "n = 0,1 or i = 0 and f = 1",
        ),
        "sk" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Few to "i = 2..4 and v = 0",
            PluralCategory.Many to "v != 0",
        ),
        "sl" to listOf(
            PluralCategory.One to "v = 0 and i % 100 = 1",
            PluralCategory.Two to "v = 0 and i % 100 = 2",
            PluralCategory.Few to "v = 0 and i % 100 = 3..4 or v != 0",
        ),
        "sma" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
        ),
        "smi" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
        ),
        "smj" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
        ),
        "smn" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
        ),
        "sms" to listOf(
            PluralCategory.One to "n = 1",
            PluralCategory.Two to "n = 2",
        ),
        "sn" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "so" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "sq" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "sr" to listOf(
            PluralCategory.One to "v = 0 and i % 10 = 1 and i % 100 != 11 or f % 10 = 1 and f % 100 != 11",
            PluralCategory.Few to "v = 0 and i % 10 = 2..4 and i % 100 != 12..14 or f % 10 = 2..4 and f % 100 != 12..14",
        ),
        "ss" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ssy" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "st" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "su" to listOf(
        ),
        "sv" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "sw" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "syr" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ta" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "te" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "teo" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "tg" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "th" to listOf(
        ),
        "ti" to listOf(
            PluralCategory.One to "n = 0..1",
        ),
        "tig" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "tk" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "tl" to listOf(
            PluralCategory.One to "v = 0 and i = 1,2,3 or v = 0 and i % 10 != 4,6,9 or v != 0 and f % 10 != 4,6,9",
        ),
        "tn" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "to" to listOf(
        ),
        "tpi" to listOf(
        ),
        "tr" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ts" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "tzm" to listOf(
            PluralCategory.One to "n = 0..1 or n = 11..99",
        ),
        "ug" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "uk" to listOf(
            PluralCategory.One to "v = 0 and i % 10 = 1 and i % 100 != 11",
            PluralCategory.Few to "v = 0 and i % 10 = 2..4 and i % 100 != 12..14",
            PluralCategory.Many to "v = 0 and i % 10 = 0 or v = 0 and i % 10 = 5..9 or v = 0 and i % 100 = 11..14",
        ),
        "und" to listOf(
        ),
        "ur" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "uz" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "ve" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "vec" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
            PluralCategory.Many to "e = 0 and i != 0 and i % 1000000 = 0 and v = 0 or e != 0..5",
        ),
        "vi" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
        "vo" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "vun" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "wa" to listOf(
            PluralCategory.One to "n = 0..1",
        ),
        "wae" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "wo" to listOf(
        ),
        "xh" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "xog" to listOf(
            PluralCategory.One to "n = 1",
        ),
        "yi" to listOf(
            PluralCategory.One to "i = 1 and v = 0",
        ),
        "yo" to listOf(
        ),
        "yue" to listOf(
        ),
        "zh" to listOf(
        ),
        "zu" to listOf(
            PluralCategory.One to "i = 0 or n = 1",
        ),
    )
}
