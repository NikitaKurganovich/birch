package dev.babananick.birch.resources.apple

import dev.babananick.birch.resources.ColorResource
import dev.babananick.birch.resources.FontResource
import platform.AppKit.NSColor
import platform.AppKit.NSFont

/** AppKit color lookup backed by this pack's compiled asset catalog. */
public fun BirchAppleResourcePack.toNSColor(color: ColorResource): NSColor? =
    NSColor.Companion.colorNamed(colorAssetName(color), bundle = bundle)

/** AppKit font lookup after idempotent CoreText registration for this pack. */
public fun BirchAppleResourcePack.toNSFont(font: FontResource, size: Double): NSFont? {
    val family = fontFamily(font) ?: return null
    return NSFont.fontWithName(family, size)
}
