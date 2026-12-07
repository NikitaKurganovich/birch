package dev.babananick.birch.convention

import org.gradle.api.Plugin
import org.gradle.api.Project

/** Applies the JetBrains Compose Multiplatform Gradle plugin (Skiko resources, web/desktop packaging). */
class BirchCmpPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.pluginManager.apply("org.jetbrains.compose")
    }
}
