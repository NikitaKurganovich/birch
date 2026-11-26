package birch.core

import androidx.compose.runtime.ComposableTargetMarker

/**
 * Marks `@Composable` functions and lambdas that target [BirchApplier] (or an
 * active [BirchDirectRenderer]) rather than Compose UI's `UiApplier`.
 *
 * Mixing `@BirchComposable` calls with Compose UI widgets without crossing an
 * explicit `BirchView` / `ComposeView` boundary produces a compile-time target
 * mismatch diagnostic.
 */
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.FILE,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY_GETTER,
    AnnotationTarget.TYPE,
    AnnotationTarget.TYPE_PARAMETER,
)
@ComposableTargetMarker(description = "Birch Composable")
public annotation class BirchComposable
