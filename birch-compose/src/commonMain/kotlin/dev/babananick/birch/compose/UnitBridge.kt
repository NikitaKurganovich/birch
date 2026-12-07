package dev.babananick.birch.compose

import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.unit.Dp as ComposeDp
import dev.babananick.birch.core.ui.Color as BirchColor
import dev.babananick.birch.core.ui.Dp as BirchDp

/** Converts a Birch [BirchColor] into a Compose UI [ComposeColor]. */
public fun BirchColor.toComposeColor(): ComposeColor =
    ComposeColor(red = red, green = green, blue = blue, alpha = alpha)

/** Converts a Compose UI [ComposeColor] into a Birch [BirchColor]. */
public fun ComposeColor.toBirchColor(): BirchColor =
    BirchColor(alpha = alpha, red = red, green = green, blue = blue)

/** Converts a Birch [BirchDp] into a Compose UI [ComposeDp]. */
public fun BirchDp.toComposeDp(): ComposeDp =
    if (isSpecified) ComposeDp(value) else ComposeDp.Unspecified

/** Converts a Compose UI [ComposeDp] into a Birch [BirchDp]. */
public fun ComposeDp.toBirchDp(): BirchDp =
    if (this == ComposeDp.Unspecified) BirchDp.Unspecified else BirchDp(value)
