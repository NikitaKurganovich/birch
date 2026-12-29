package dev.babananick.birch.resources

/** CLDR plural categories (`zero`, `one`, `two`, `few`, `many`, `other`). */
public enum class PluralCategory {
    Zero, One, Two, Few, Many, Other;

    public companion object {
        public fun fromNameOrNull(name: String, ignoreCase: Boolean = false): PluralCategory? =
            when (if (ignoreCase) name.lowercase() else name) {
                "zero" -> Zero
                "one" -> One
                "two" -> Two
                "few" -> Few
                "many" -> Many
                "other" -> Other
                else -> null
            }
    }
}
