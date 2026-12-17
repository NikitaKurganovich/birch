package dev.babananick.birch.resources

/**
 * Minimal BCP-47 tag handling: `language[-Script][-REGION]`, case-normalized.
 * Region may be ISO-3166 alpha-2 / UN M.49 numeric, or Android `rXX` form.
 */
public data class LocaleTag(
    public val language: String,
    public val script: String? = null,
    public val region: String? = null,
) {
    /** Canonical `language[-Script][-REGION]` rendering. */
    public fun toCanonicalString(): String = buildString {
        append(language)
        if (script != null) append('-').append(script)
        if (region != null) append('-').append(region)
    }

    public companion object {
        public fun parse(rawTag: String): LocaleTag? {
            val trimmed = rawTag.trim()
            if (trimmed.isEmpty()) return null
            // Accept `_` separators and Android `b+sr+Latn` style minimally.
            val normalized = trimmed.replace('_', '-')
            if (normalized.startsWith("b+") || normalized.startsWith("B+")) {
                val parts = normalized.drop(2).split('+').filter { it.isNotEmpty() }
                if (parts.isEmpty()) return null
                val language = normalizeLanguage(parts[0]) ?: return null
                if (language.length !in 2..3) return null
                var script: String? = null
                var region: String? = null
                for (part in parts.drop(1)) {
                    if (part.length == 1) break
                    when {
                        script == null && region == null && part.length == 4 && part.all { it.isAsciiLetter() } ->
                            script = part.first().uppercaseChar() + part.drop(1).lowercase()
                        region == null -> region = normalizeRegion(part)
                        else -> { /* extra variants ignored in baseline */ }
                    }
                }
                return LocaleTag(language, script, region)
            }
            val parts = normalized.split('-').filter { it.isNotEmpty() }
            if (parts.isEmpty()) return null
            val language = normalizeLanguage(parts[0]) ?: return null
            var script: String? = null
            var region: String? = null
            for (part in parts.drop(1)) {
                if (part.length == 1) break
                when {
                    script == null && region == null && part.length == 4 && part.all { it.isAsciiLetter() } ->
                        script = part.first().uppercaseChar() + part.drop(1).lowercase()
                    region == null -> region = normalizeRegion(part)
                    else -> { /* variants / extensions ignored in baseline */ }
                }
            }
            return LocaleTag(language, script, region)
        }

        private fun normalizeLanguage(raw: String): String? {
            val lower = raw.lowercase()
            if (lower.length !in 2..8 || !lower.all { it.isAsciiLetter() }) return null
            return when (lower) {
                "iw" -> "he"
                "in" -> "id"
                "ji" -> "yi"
                else -> lower
            }
        }

        private fun normalizeRegion(raw: String): String? {
            val cleaned = if (raw.length == 3 && raw.first().lowercaseChar() == 'r' &&
                raw.drop(1).all { it.isAsciiLetter() }
            ) {
                raw.drop(1)
            } else {
                raw
            }
            return when {
                cleaned.length == 2 && cleaned.all { it.isAsciiLetter() } -> cleaned.uppercase()
                cleaned.length == 3 && cleaned.all { it.isAsciiDigit() } -> cleaned
                else -> null
            }
        }

        private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'
        private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
    }
}

/** Canonical rendering of [rawTag], or `null` if it can't be parsed. */
public fun normalizeLocaleTag(rawTag: String): String? = LocaleTag.parse(rawTag)?.toCanonicalString()

/**
 * Ordered fallback chain for [rawTag], most specific first, without duplicates:
 * `zh-Hans-CN` → `zh-Hans-CN`, `zh-Hans`, `zh-CN`, `zh`. `fr-CA` → `fr-CA`, `fr`.
 * When the tag carries no script, a small CLDR likely-subtag table adds the
 * script-implied candidates for multi-script languages, so a `zh-TW` user
 * matches `zh-Hant` resources instead of falling back to scriptless `zh`
 * (which typically means Simplified). Returns an empty list if [rawTag] can't
 * be parsed. No `root`/wildcard entry; callers append their own base-locale
 * fallback.
 */
public fun localeFallbackChain(rawTag: String): List<String> {
    val tag = LocaleTag.parse(rawTag) ?: return emptyList()
    val chain = mutableListOf<String>()
    fun add(candidate: LocaleTag) {
        val rendered = candidate.toCanonicalString()
        if (rendered !in chain) chain.add(rendered)
    }
    add(tag)
    if (tag.script == null) {
        val likely = likelyScript(tag.language, tag.region)
        if (likely != null) {
            if (tag.region != null) add(LocaleTag(tag.language, likely, tag.region))
            add(LocaleTag(tag.language, likely))
        }
    }
    if (tag.script != null && tag.region != null) {
        add(tag.copy(region = null))   // language + script
        add(tag.copy(script = null))   // language + region
    }
    if (tag.script != null || tag.region != null) {
        add(LocaleTag(tag.language))
    }
    return chain
}

/**
 * CLDR likely-script entries for languages whose default script varies by
 * region or whose common resource tagging uses an explicit script. Languages
 * with a single script (en, fr, de, ...) are omitted: a scriptless user tag
 * already matches scriptless catalog entries.
 */
private fun likelyScript(language: String, region: String?): String? = when (language) {
    "zh" -> when (region) {
        "TW", "HK", "MO" -> "Hant"
        else -> "Hans"
    }
    "yue" -> "Hant"
    "pa" -> if (region == "PK") "Arab" else "Guru"
    "sr" -> "Cyrl"
    "uz" -> if (region == "AF") "Arab" else "Latn"
    "az", "bs" -> "Latn"
    "tt", "tg" -> "Cyrl"
    else -> null
}

/**
 * Best [availableTags] match for [preferredTags] (OS priority order):
 * for each preferred tag, walk [localeFallbackChain]; first available hit
 * wins. Matching is case-insensitive; [fallbackTag] is tried last. Returns
 * the available tag *as provided*, or `null`. `availableTags` entries that
 * can't be parsed are skipped.
 */
public fun bestLocaleMatch(
    preferredTags: List<String>,
    availableTags: List<String>,
    fallbackTag: String? = null,
): String? = bestLocaleMatches(preferredTags, availableTags, fallbackTag).firstOrNull()

/**
 * Every available match for [preferredTags], most specific first, without
 * duplicates — the plural resolver uses this to fall back per category
 * across locales (`fr-CA` templates missing `Other` fall through to `fr`).
 * Each preferred tag contributes its whole [localeFallbackChain] in order
 * before the next preferred tag, and [fallbackTag] is appended last.
 * Entries return the available tag *as provided*; unparseable available tags
 * are skipped.
 */
public fun bestLocaleMatches(
    preferredTags: List<String>,
    availableTags: List<String>,
    fallbackTag: String? = null,
): List<String> {
    if (availableTags.isEmpty()) return emptyList()
    // canonical -> first-provided original spelling
    val available = LinkedHashMap<String, String>()
    for (tag in availableTags) {
        val canonical = normalizeLocaleTag(tag) ?: continue
        if (canonical !in available) available[canonical] = tag
    }
    if (available.isEmpty()) return emptyList()

    val matches = mutableListOf<String>()
    val matchedCanonicals = mutableSetOf<String>()

    fun matchChain(rawTag: String) {
        for (candidate in localeFallbackChain(rawTag)) {
            val original = available[candidate] ?: continue
            if (matchedCanonicals.add(candidate)) matches += original
        }
    }

    for (preferred in preferredTags) matchChain(preferred)
    if (fallbackTag != null) matchChain(fallbackTag)
    return matches
}
