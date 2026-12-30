package dev.babananick.birch.resources.apple

import dev.babananick.birch.resources.ColorResource
import dev.babananick.birch.resources.DrawableResource
import dev.babananick.birch.resources.FontResource
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIImage
import platform.UIKit.UITraitCollection
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.colorNamed

/** UIKit image lookup backed by this pack's compiled asset catalog / bundled WebP fallback. */
public fun BirchAppleResourcePack.toUIImage(image: DrawableResource): UIImage? {
    val assetName = imageAssetName(image)
    UIImage.imageNamed(assetName, inBundle = bundle, compatibleWithTraitCollection = null)?.let { return it }
    val webpPath = bundle.pathForResource(assetName, ofType = "webp", inDirectory = "images") ?: return null
    return UIImage.imageWithContentsOfFile(webpPath)
}

/** UIKit light/dark image lookup backed by this pack's compiled asset catalog / bundled WebP fallback. */
public fun BirchAppleResourcePack.toUIImage(image: DrawableResource, darkMode: Boolean): UIImage? {
    val assetName = imageAssetName(image)
    val style = if (darkMode) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight
    val traits = UITraitCollection.traitCollectionWithUserInterfaceStyle(style)
    UIImage.imageNamed(assetName, inBundle = bundle, compatibleWithTraitCollection = traits)?.let { return it }
    val webpPath = (if (darkMode) bundle.pathForResource("$assetName-dark", ofType = "webp", inDirectory = "images") else null)
        ?: bundle.pathForResource(assetName, ofType = "webp", inDirectory = "images")
        ?: return null
    return UIImage.imageWithContentsOfFile(webpPath)
}

/** UIKit color lookup backed by this pack's compiled asset catalog. */
public fun BirchAppleResourcePack.toUIColor(color: ColorResource): UIColor? =
    UIColor.colorNamed(colorAssetName(color), inBundle = bundle, compatibleWithTraitCollection = null)

/** UIKit light/dark color lookup backed by this pack's compiled asset catalog. */
public fun BirchAppleResourcePack.toUIColor(color: ColorResource, darkMode: Boolean): UIColor? {
    val style = if (darkMode) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight
    val traits = UITraitCollection.traitCollectionWithUserInterfaceStyle(style)
    return UIColor.colorNamed(colorAssetName(color), inBundle = bundle, compatibleWithTraitCollection = traits)
}

/** UIKit font lookup after idempotent CoreText registration for this pack. */
public fun BirchAppleResourcePack.toUIFont(font: FontResource, size: Double): UIFont? {
    val family = fontFamily(font) ?: return null
    return UIFont.fontWithName(family, size)
}
