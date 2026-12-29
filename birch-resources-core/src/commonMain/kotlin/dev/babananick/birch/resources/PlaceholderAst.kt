@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources

import kotlin.concurrent.atomics.AtomicReference

/** Runtime type required by one placeholder argument. */
public enum class PlaceholderType {
    String,
    Integer,
    Float,
}

/** One piece of a parsed format template. */
public sealed interface PlaceholderPart {
    /** Source character offset where this part begins. */
    public val sourceOffset: Int

    /** Literal template text. */
    public data class Literal(
        public val text: String,
        override val sourceOffset: Int = 0,
    ) : PlaceholderPart

    /** `%%` literal percent marker. */
    public data class Percent(override val sourceOffset: Int = 0) : PlaceholderPart

    /**
     * Consuming placeholder. [argumentIndex] is the resolved 1-based argument
     * number; explicit `n$` uses `n`, implicit placeholders use next-implicit
     * ordering without being advanced by explicitly indexed placeholders.
     * [precision] is non-null only for floating-point `%.Nf`; [type] gives
     * String / Integer / Float. [explicitlyIndexed] records whether source
     * used `n$`.
     */
    public data class Argument(
        public val argumentIndex: Int,
        public val type: PlaceholderType,
        public val precision: Int? = null,
        public val explicitlyIndexed: Boolean = false,
        override val sourceOffset: Int = 0,
    ) : PlaceholderPart
}

/**
 * Parse [template] into literal / `%%` / argument parts. Same conversions as
 * [formatPlaceholders]: `%s`, `%d`, `%f`, `%.Nf`, `%n$s`, `%n$d`, `%n$.Nf`,
 * `%n$f`. Throws [IllegalArgumentException] on malformed placeholders or
 * unsupported conversions.
 */
public fun parsePlaceholders(template: String): List<PlaceholderPart> =
    parsePlaceholdersCached(template).toList()

// Catalog templates are static strings resolved repeatedly during composition;
// memoize their parsed parts copy-on-write (bounded). Parse failures are not
// cached: a broken template keeps throwing on every use.
private val parsedTemplateCache = AtomicReference<Map<String, List<PlaceholderPart>>>(emptyMap())
private const val PARSED_TEMPLATE_CACHE_LIMIT = 512

/**
 * Memoized [parsePlaceholders] returning the cached list directly. Hot internal
 * callers only iterate, so no defensive copy; the public [parsePlaceholders]
 * keeps returning a fresh list.
 */
internal fun parsePlaceholdersCached(template: String): List<PlaceholderPart> {
    if ('%' !in template) {
        return if (template.isEmpty()) emptyList() else listOf(PlaceholderPart.Literal(template, 0))
    }
    parsedTemplateCache.load()[template]?.let { return it }
    val parsed = parsePlaceholdersUncached(template)
    while (true) {
        val current = parsedTemplateCache.load()
        if (template in current || current.size >= PARSED_TEMPLATE_CACHE_LIMIT) break
        if (parsedTemplateCache.compareAndSet(current, current + (template to parsed))) break
    }
    return parsed
}

private fun parsePlaceholdersUncached(template: String): List<PlaceholderPart> {
    val parts = mutableListOf<PlaceholderPart>()
    val literal = StringBuilder()
    var literalStart = 0
    var i = 0
    var implicitIndex = 0 // number of implicit consuming placeholders seen so far; explicit `n$` doesn't advance it.

    fun flushLiteral() {
        if (literal.isNotEmpty()) {
            parts.add(PlaceholderPart.Literal(literal.toString(), literalStart))
            literal.clear()
        }
    }

    while (i < template.length) {
        val c = template[i]
        if (c != '%') {
            if (literal.isEmpty()) literalStart = i
            literal.append(c)
            i++
            continue
        }
        val percentOffset = i
        flushLiteral()
        if (i + 1 < template.length && template[i + 1] == '%') {
            parts.add(PlaceholderPart.Percent(percentOffset))
            i += 2
            if (i < template.length) literalStart = i
            continue
        }
        var j = i + 1
        var explicitIndex: Int? = null
        val digitsStart = j
        while (j < template.length && template[j].isDigit()) j++
        if (j < template.length && template[j] == '$' && j > digitsStart) {
            explicitIndex = template.substring(digitsStart, j).toIntOrNull()
                ?.takeIf { it >= 1 }
                ?: throw IllegalArgumentException("Bad explicit argument index in placeholder at $i")
            j++
        } else {
            j = digitsStart
        }
        var precision: Int? = null
        if (j < template.length && template[j] == '.') {
            val precisionStart = j + 1
            j++
            while (j < template.length && template[j].isDigit()) j++
            precision = template.substring(precisionStart, j).toIntOrNull()
                ?.takeIf { it in 0..18 }
                ?: throw IllegalArgumentException("Bad precision in placeholder at $i")
        }
        if (j >= template.length) throw IllegalArgumentException("Truncated placeholder at $i")
        val conversion = template[j]
        val type = when (conversion) {
            's' -> PlaceholderType.String
            'd' -> PlaceholderType.Integer
            'f' -> PlaceholderType.Float
            else -> throw IllegalArgumentException("Unsupported conversion '%$conversion' at $i")
        }
        if (precision != null && type != PlaceholderType.Float) {
            throw IllegalArgumentException("Precision is only supported for floating-point placeholders at $i")
        }
        val resolvedIndex = explicitIndex ?: run {
            implicitIndex++
            implicitIndex // 1-based index among implicit consuming placeholders
        }
        parts.add(
            PlaceholderPart.Argument(
                argumentIndex = resolvedIndex,
                type = type,
                precision = precision,
                explicitlyIndexed = explicitIndex != null,
                sourceOffset = percentOffset,
            ),
        )
        i = j + 1
        if (i < template.length) literalStart = i
    }
    flushLiteral()
    return parts
}

/**
 * Required argument map for [template]: 1-based index → [PlaceholderType].
 * Reusing one index for two types is an [IllegalArgumentException]; unused
 * argument indices between `1` and the highest referenced index are not
 * inferred. `%%` consumes no argument. [precision] does not affect type.
 */
public fun placeholderSignature(template: String): Map<Int, PlaceholderType> =
    collectRequirements(template, label = "template").requirements

/**
 * Build-time translation validation. Compares [localizedTemplate] against
 * [baseTemplate]: same referenced argument indices and same type per index.
 * Explicit placeholder order and `%1$.2f` precision rendering may differ;
 * missing/extra arguments, `%s` vs `%d`, `%s` vs `%f`, `%d` vs `%f`, malformed
 * placeholders, and conflicts *within* either template are diagnostics.
 * Returns human-readable messages prefixed with [key] when non-empty; empty
 * list means compatible. `%%` needs no argument in either template.
 */
public fun validatePlaceholderCompatibility(
    baseTemplate: String,
    localizedTemplate: String,
    key: String = "",
): List<String> {
    val prefix = if (key.isEmpty()) "" else "$key: "
    val diagnostics = mutableListOf<String>()
    val base = try {
        collectRequirements(baseTemplate, label = "base")
    } catch (e: IllegalArgumentException) {
        diagnostics.add(prefix + (e.message ?: "Invalid base placeholder template"))
        return diagnostics
    }
    val localized = try {
        collectRequirements(localizedTemplate, label = "localized")
    } catch (e: IllegalArgumentException) {
        diagnostics.add(prefix + (e.message ?: "Invalid localized placeholder template"))
        return diagnostics
    }
    diagnostics.addAll(base.conflicts.map { prefix + it })
    diagnostics.addAll(localized.conflicts.map { prefix + it })

    val baseArgs = base.requirements
    val localizedArgs = localized.requirements
    for ((index, type) in baseArgs) {
        val localizedType = localizedArgs[index]
        when {
            localizedType == null -> diagnostics.add(prefix + "missing argument ${index} (${type.displayName})")
            localizedType != type -> diagnostics.add(
                prefix + "argument ${index} type mismatch: base ${type.displayName}, localized ${localizedType.displayName}",
            )
        }
    }
    for ((index, type) in localizedArgs) {
        if (index !in baseArgs) diagnostics.add(prefix + "extra argument ${index} (${type.displayName})")
    }
    return diagnostics
}

private data class RequirementScan(
    val requirements: Map<Int, PlaceholderType>,
    val conflicts: List<String>,
)

private fun collectRequirements(template: String, label: String): RequirementScan {
    val requirements = LinkedHashMap<Int, PlaceholderType>()
    val conflicts = mutableListOf<String>()
    for (part in parsePlaceholdersCached(template)) {
        if (part !is PlaceholderPart.Argument) continue
        val previous = requirements[part.argumentIndex]
        if (previous == null) {
            requirements[part.argumentIndex] = part.type
        } else if (previous != part.type) {
            conflicts.add(
                "$label argument ${part.argumentIndex} used as both ${previous.displayName} and ${part.type.displayName}",
            )
        }
    }
    if (conflicts.isNotEmpty() && label == "template") throw IllegalArgumentException(conflicts.first())
    return RequirementScan(requirements, conflicts)
}

private val PlaceholderType.displayName: String
    get() = when (this) {
        PlaceholderType.String -> "String"
        PlaceholderType.Integer -> "Integer"
        PlaceholderType.Float -> "Float"
    }
