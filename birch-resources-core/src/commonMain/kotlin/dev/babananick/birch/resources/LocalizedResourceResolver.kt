package dev.babananick.birch.resources

/**
 * Resolve one localized [translations] map (canonical/BCP-47 locale tag →
 * template) for [environment]. Locale matching uses [bestLocaleMatch] with
 * [fallbackLocale]. The selected template is rendered by [formatPlaceholders]
 * with [args]. Returns `null` when no locale/template matches; placeholder
 * type/count errors inside a matching template propagate.
 */
public fun resolveString(
    translations: Map<String, String>,
    environment: ResourceEnvironment = ResourceEnvironment(),
    args: List<Any?> = emptyList(),
    fallbackLocale: String? = "en",
): String? {
    val matchingLocale = selectLocale(translations.keys, environment.localeTags, fallbackLocale) ?: return null
    val template = translations[matchingLocale] ?: return null
    return formatPlaceholders(template, args)
}

/**
 * Resolve a localized plural. [translations] maps locale tag → per-category
 * templates; per-locale maps need not contain every category but `Other`
 * should always be present. Category selection uses generated CLDR rules for
 * each candidate locale. [quantity] does not automatically become `%1$d`;
 * include it in [args], e.g. `args = listOf(quantity)`.
 *
 * Locale fallback is per key *and* per category: if the best locale lacks the
 * selected category and `Other`, the next [bestLocaleMatches] candidate is
 * tried (for example `fr-CA` → `fr`). If CLDR selects `Few` / `Many` / ...
 * but that category isn't shipped for a candidate, that candidate's `Other`
 * is used. Returns `null` when no candidate has a usable template.
 */
public fun resolvePlural(
    translations: Map<String, Map<PluralCategory, String>>,
    quantity: Int,
    environment: ResourceEnvironment = ResourceEnvironment(),
    args: List<Any?> = emptyList(),
    fallbackLocale: String? = "en",
): String? {
    for (matchingLocale in matchLocales(translations.keys, environment.localeTags, fallbackLocale)) {
        val localizedTemplates = translations[matchingLocale] ?: continue
        val category = pluralCategory(matchingLocale, quantity)
        val template = localizedTemplates[category]
            ?: localizedTemplates[PluralCategory.Other]
            ?: continue
        return formatPlaceholders(template, args)
    }
    return null
}

/**
 * Resolve a localized string array. Locale matching mirrors [resolveString];
 * individual array items are returned verbatim (no per-item placeholder
 * rendering in this baseline). Returns `null` when no locale matches.
 */
public fun resolveStringArray(
    translations: Map<String, List<String>>,
    environment: ResourceEnvironment = ResourceEnvironment(),
    fallbackLocale: String? = "en",
): List<String>? {
    val matchingLocale = selectLocale(translations.keys, environment.localeTags, fallbackLocale) ?: return null
    return translations[matchingLocale]
}

private fun selectLocale(
    availableLocales: Set<String>,
    preferredLocales: List<String>,
    fallbackLocale: String?,
): String? = bestLocaleMatch(
    preferredTags = preferredLocales,
    availableTags = availableLocales.toList(),
    fallbackTag = fallbackLocale,
)

private fun matchLocales(
    availableLocales: Set<String>,
    preferredLocales: List<String>,
    fallbackLocale: String?,
): List<String> = bestLocaleMatches(
    preferredTags = preferredLocales,
    availableTags = availableLocales.toList(),
    fallbackTag = fallbackLocale,
)
