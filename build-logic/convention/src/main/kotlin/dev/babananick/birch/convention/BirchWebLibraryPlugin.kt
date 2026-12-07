package dev.babananick.birch.convention

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Configures the Kotlin/JS IR browser target as an importable ES module library
 * with generated `.d.ts` TypeScript declarations for brownfield web hosts.
 */
class BirchWebLibraryPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        if (!pluginManager.hasPlugin("birch.kmp")) {
            pluginManager.apply("birch.kmp")
        }
        extensions.configure(KotlinMultiplatformExtension::class.java) {
            js(IR) {
                browser()
                useEsModules()
                generateTypeScriptDefinitions()
                binaries.library()
            }
        }
        Unit
    }
}
