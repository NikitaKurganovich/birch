package dev.babananick.birch.resources

/**
 * Reads the raw bytes for this file resource from the platform resource pack.
 *
 * Paths are resolved relative to the generated resource root, preserving the
 * `files/...` layout from `src/<sourceSet>/birchResources/`. Generated packs
 * register their platform-specific storage behind this contract; the JVM and
 * Android backends read from classpath/resources today.
 *
 * @throws IllegalStateException when no platform payload is available for
 * [key], or when the current target has no file backend yet.
 */
public expect suspend fun FileResource.readBytes(): ByteArray
