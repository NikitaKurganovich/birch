package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ComposableTargetMarker

/**
 * `@ComposableTargetMarker` that tags `@Composable` functions and lambdas
 * targeting [BirchApplier] (or an active [BirchDirectRenderer]) rather than
 * Compose UI's `UiApplier` (analogous to `androidx.compose.ui.UiComposable`).
 *
 * Because this is a target marker rather than a replacement for `@Composable`,
 * composable functions must still be annotated with `@Composable`. Ordinary
 * application composables and reusable slot containers only need `@Composable`
 * — the Compose compiler infers the Birch target automatically from the Birch
 * widgets they invoke, while still emitting compile-time target mismatch
 * diagnostics if Birch and Compose UI widgets are mixed without an explicit
 * `BirchView` / `ComposeView` boundary.
 *
 * For declarations without a function body to infer from:
 * - Add `@file:BirchComposable` once at the top of a file declaring
 *   `interface` / `abstract` / `expect` composables or custom `ComposeNode`
 *   primitives so each function still only writes `@Composable`.
 * - Use [BirchContent] when storing or passing Birch composable lambdas in
 *   properties, data models, or custom host entry-point wrappers.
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

/**
 * Convenience typealias for a Birch-targeted composable lambda
 * (`@Composable @BirchComposable () -> Unit`), useful for stored UI slots,
 * data models, interfaces, and custom host entry-point wrappers.
 */
public typealias BirchContent = @Composable @BirchComposable () -> Unit
