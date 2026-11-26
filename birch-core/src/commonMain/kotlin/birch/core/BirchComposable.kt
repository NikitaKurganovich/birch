package birch.core

import androidx.compose.runtime.ComposableTargetMarker

/**
 * `@ComposableTargetMarker` that tags `@Composable` functions and lambdas
 * targeting [BirchApplier] (or an active [BirchDirectRenderer]) rather than
 * Compose UI's `UiApplier` (analogous to `androidx.compose.ui.UiComposable`).
 *
 * Because this is a target marker rather than a replacement for `@Composable`,
 * composable functions must still be annotated with `@Composable`. Ordinary
 * application composables only need `@Composable` — the Compose compiler
 * infers the Birch target automatically from the Birch widgets they invoke,
 * while still emitting compile-time target mismatch diagnostics if Birch and
 * Compose UI widgets are mixed without an explicit `BirchView` / `ComposeView`
 * boundary. Explicit `@BirchComposable` is only needed on Birch primitives,
 * host entry-point lambdas, and abstract/`expect`/higher-order signatures.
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
