@file:Suppress("unused", "UNUSED_VARIABLE")

package dev.babananick.birch.resources

import androidx.compose.runtime.Composable
import androidx.compose.ui.UiComposable
import dev.babananick.birch.compose.BirchView
import dev.babananick.birch.compose.ComposeView
import dev.babananick.birch.core.BirchComposable

/**
 * Compile-time verification that the resource helpers are open-target: the
 * same calls are valid inside a pure Birch tree, inside a `ComposeView`, and
 * inside `BirchView` / Compose UI interop boundaries.
 */
@Composable
@BirchComposable
private fun ResourceBirchScreen() {
    val label = stringResource(StringResource("welcome"), "Alice", 42)
    val apples = pluralStringResource(PluralResource("apples"), quantity = 2, args = arrayOf<Any?>(2))
    val colors = stringArrayResource(StringArrayResource("colors"))
    check(label.isNotEmpty() && apples.isNotEmpty() && colors.isNotEmpty())

    ComposeView {
        val composeLabel = stringResource(StringResource("welcome"), "Alice", 42)
        val composeColor = colorResource(ColorResource("brand"))
        val composeImage = imageResource(DrawableResource("logo"))
        val composeFont = fontResource(FontResource("body"))
        val composeBytes = fileBytesResource(FileResource("files/onboarding.json"))
        check(composeLabel.isNotEmpty())
    }
}

@Composable
@UiComposable
private fun ResourceComposeHost() {
    BirchView {
        ResourceBirchScreen()
    }
}
