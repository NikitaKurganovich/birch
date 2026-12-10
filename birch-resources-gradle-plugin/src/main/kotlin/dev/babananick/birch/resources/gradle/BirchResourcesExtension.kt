package dev.babananick.birch.resources.gradle

import org.gradle.api.provider.Property

abstract class BirchResourcesExtension {
    /** Generated Kotlin package; baseline default `<group>.<module>.resources`. */
    abstract val packageName: Property<String>

    /** Generated root object name; default `Res`. */
    abstract val objectName: Property<String>

    /** KMP source set containing `birchResources`; default `commonMain`. */
    abstract val sourceSet: Property<String>

    /** Locale assigned to base `values/`; default `en`. */
    abstract val fallbackLocale: Property<String>

    /** Kotlin visibility: `public` or `internal`. */
    abstract val visibility: Property<String>
}
