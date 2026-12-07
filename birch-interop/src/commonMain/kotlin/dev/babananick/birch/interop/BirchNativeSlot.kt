package dev.babananick.birch.interop

/**
 * Payload carried by [dev.babananick.birch.core.BirchHostNode.spec] when a Birch screen embeds
 * a host-provided native slot via [BirchScreenScope.NativeSlot].
 */
public data class BirchNativeSlotSpec(public val name: String)
