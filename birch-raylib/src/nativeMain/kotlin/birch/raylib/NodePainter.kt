package birch.raylib

import birch.core.BirchNode
import birch.core.style.DeviceTheme
import birch.core.style.StyleSpec
import birch.core.ui.Color

/**
 * Paint SPI (ROADMAP C5): skin individual nodes on the raylib renderer from Kotlin.
 * Return `true` when the node is fully drawn — this skips the node's own default
 * paint (background, border, label chrome). Children of the node are laid out and
 * painted afterwards regardless, so containers never lose their subtrees; a painter
 * that wants a fully custom subtree draws the children itself via
 * [BirchRaylib.runWindow]'s default painter replacement, not here.
 *
 * C-level skins are a later step: a C function pointer can back this interface
 * through the existing cinterop; Kotlin→C ABI export is experimental and deferred.
 */
public fun interface NodePainter {
    public fun draw(node: BirchNode, bounds: Frame, spec: StyleSpec): Boolean
}

/**
 * Renderer fallbacks for apps that provide no theme (inline or global). Values
 * mirror [birch.core.style.BirchPresetThemes] per device theme so a theme-less
 * window still looks like the palette Birch ships on every renderer.
 */
public object RaylibDefaults {
    public fun windowBackground(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0xFFFFFFFFu)
        DeviceTheme.Dark -> Color(0xFF1B1D22u)
    }

    public fun textColor(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0xFF1B1B1Fu)
        DeviceTheme.Dark -> Color(0xFFEAEAEAu)
    }

    public fun buttonBackground(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0xFF3D5AFFu)   // accent blue, on-surface chrome
        DeviceTheme.Dark -> Color(0xFF2E3440u)    // slate
    }

    public fun buttonBorder(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0xFF2A42C9u)
        DeviceTheme.Dark -> Color(0xFF4C566Au)
    }

    public fun buttonText(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0xFFFFFFFFu)
        DeviceTheme.Dark -> Color(0xFFECEFF4u)
    }

    public fun controlAccent(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0xFF3D5AFEu)
        DeviceTheme.Dark -> Color(0xFF7C93FFu)
    }

    public fun controlTrackOff(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0xFFCBD2DFu)
        DeviceTheme.Dark -> Color(0xFF434C5Eu)
    }

    public fun controlBorder(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0xFF757E91u)
        DeviceTheme.Dark -> Color(0xFF8892A6u)
    }

    public fun controlThumb(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0xFFFFFFFFu)
        DeviceTheme.Dark -> Color(0xFFECEFF4u)
    }

    public fun controlCheckmark(deviceTheme: DeviceTheme): Color = when (deviceTheme) {
        DeviceTheme.Light -> Color(0xFFFFFFFFu)
        DeviceTheme.Dark -> Color(0xFF10131Au)
    }
}
