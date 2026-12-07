package dev.babananick.birch.convention

import org.gradle.accessors.dm.LibrariesForLibs
import org.gradle.api.Project

/**
 * Classpath workaround for https://github.com/gradle/gradle/issues/15383.
 *
 * [LibrariesForLibs] is the type-safe accessor model Gradle generates from
 * `gradle/libs.versions.toml` and registers as a project extension named `libs`
 * (exactly what generated build-script accessors do:
 * `extensions.getByName("libs") as LibrariesForLibs`). The generated class is on
 * this module's compile classpath (see build.gradle.kts), so .kt convention plugins
 * get static, compiler-checked access:
 *
 * ```
 * project.libs.versions.compileSdk.get()
 * project.libs.plugins.android.library.get().pluginId
 * ```
 */
internal val Project.libs: LibrariesForLibs
    get() = extensions.getByName("libs") as LibrariesForLibs
