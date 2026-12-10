package dev.babananick.birch.resources.gradle

import java.io.File
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.ComposeKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.resources.KotlinTargetResourcesPublication
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

/** Gradle plugin `dev.babananick.birch.resources`; KMP generated sources + native platform resource transport. */
@OptIn(ComposeKotlinGradlePluginApi::class)
class BirchResourcesPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("birchResources", BirchResourcesExtension::class.java)
        extension.packageName.convention(defaultPackageName(project))
        extension.objectName.convention("Res")
        extension.sourceSet.convention("commonMain")
        extension.fallbackLocale.convention("en")
        extension.visibility.convention("public")

        val inputDir: Provider<Directory> = extension.sourceSet.map { sourceSet ->
            project.layout.projectDirectory.dir("src/$sourceSet/birchResources")
        }
        val generate = project.tasks.register("generateBirchResources", GenerateBirchResourcesTask::class.java) { task ->
            task.group = "birch resources"
            task.description = "Generate Birch localized Res catalog + descriptors from src/<sourceSet>/birchResources/values*."
            task.inputDir.set(inputDir)
            task.outputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/kotlin")
            })
            task.packageName.set(extension.packageName)
            task.objectName.set(extension.objectName)
            task.fallbackLocale.set(extension.fallbackLocale)
            task.visibility.set(extension.visibility)
        }

        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            project.afterEvaluate {
                val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
                val sourceSetName = extension.sourceSet.get()
                kotlin.sourceSets.getByName(sourceSetName).kotlin.srcDir(generate)

                val resourcesPublication = project.extensions.getExtraProperties().get(KotlinTargetResourcesPublication.EXTENSION_NAME)
                    as KotlinTargetResourcesPublication
                val emptyResourceRoot = project.layout.buildDirectory.dir("generated/birchResources/empty").map { it.asFile }
                val sourceResourceRoot = inputDir.map { it.asFile }
                val relativePlacement: Provider<File> = extension.packageName.map { packageName ->
                    File("birch-resources", packageName.replace('.', File.separatorChar))
                }

                for (target in kotlin.targets.toList()) {
                    if (target !is KotlinJvmTarget) continue
                    if (!resourcesPublication.canPublishResources(target)) continue
                    resourcesPublication.publishResourcesAsKotlinComponent(
                        target,
                        { sourceSet ->
                            if (sourceSet.name == sourceSetName) {
                                KotlinTargetResourcesPublication.ResourceRoot(sourceResourceRoot, emptyList(), emptyList())
                            } else {
                                KotlinTargetResourcesPublication.ResourceRoot(emptyResourceRoot, emptyList(), emptyList())
                            }
                        },
                        relativePlacement,
                    )
                }
            }
        }

        fun registerAndroid(registerIdeSourceDirs: Boolean) {
            BirchResourcesAndroid.register(
                project,
                inputDir,
                extension.sourceSet,
                extension.fallbackLocale,
                registerIdeSourceDirs,
            )
        }
        project.plugins.withId("com.android.library") { registerAndroid(true) }
        project.plugins.withId("com.android.application") { registerAndroid(true) }
        project.plugins.withId("com.android.kotlin.multiplatform.library") { registerAndroid(false) }
    }

    private fun defaultPackageName(project: Project): String {
        val group = project.group.toString().trim()
        val module = project.name.replace('-', '.')
        val prefix = if (group.isEmpty()) module else "$group.$module"
        return "$prefix.resources"
    }
}
