package dev.babananick.birch.interop

/**
 * Marks a shared Birch screen composable for multi-target interop export.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
public annotation class BirchExport(public val name: String)

/**
 * Marks a boundary-safe DTO data class used as screen `Props` across FFI boundaries.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
public annotation class BirchModel

/**
 * Marks a boundary-safe callback interface used for screen `Events` across FFI boundaries.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
public annotation class BirchEvents
