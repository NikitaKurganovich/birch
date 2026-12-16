package dev.babananick.birch.resources

/**
 * Catalog map key for a resource in [moduleAnchor]. Anchored keys are scoped
 * by the normalized module anchor so two modules shipping the same key/locale
 * never overwrite each other. An empty anchor keeps the legacy bare [key].
 */
public fun resourceCatalogKey(moduleAnchor: String, key: String): String {
    val anchor = moduleAnchor.trim()
    if (anchor.isEmpty()) return key
    val path = anchor.replace('.', '/').trim('/')
    if (path.isEmpty()) return key
    return "$path\u0000$key"
}

/** Module-scoped string translations, falling back to legacy unanchored keys. */
public fun ResourceCatalog.stringTranslations(resource: StringResource): Map<String, String>? =
    strings[resourceCatalogKey(resource.moduleAnchor, resource.key)] ?: strings[resource.key]

/** Module-scoped plural translations, falling back to legacy unanchored keys. */
public fun ResourceCatalog.pluralTranslations(resource: PluralResource): Map<String, Map<PluralCategory, String>>? =
    plurals[resourceCatalogKey(resource.moduleAnchor, resource.key)] ?: plurals[resource.key]

/** Module-scoped string-array translations, falling back to legacy unanchored keys. */
public fun ResourceCatalog.stringArrayTranslations(resource: StringArrayResource): Map<String, List<String>>? =
    stringArrays[resourceCatalogKey(resource.moduleAnchor, resource.key)] ?: stringArrays[resource.key]
