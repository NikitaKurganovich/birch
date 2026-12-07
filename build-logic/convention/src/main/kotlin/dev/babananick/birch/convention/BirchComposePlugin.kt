package dev.babananick.birch.convention

import org.gradle.api.Plugin
import org.gradle.api.Project

/** Applies the Compose compiler Gradle plugin (Kotlin 2.x compiler switch). */
class BirchComposePlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
    }
}
