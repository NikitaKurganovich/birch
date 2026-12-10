package dev.babananick.birch.resources.gradle

import java.io.File
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.tasks.Copy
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
            val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
            val resourcesPublication = project.extensions.getExtraProperties().get(KotlinTargetResourcesPublication.EXTENSION_NAME)
                as KotlinTargetResourcesPublication
            val emptyResourceRoot = project.layout.buildDirectory.dir("generated/birchResources/empty").map { it.asFile }
            val sourceResourceRoot = inputDir.map { it.asFile }
            val relativePlacement: Provider<File> = extension.packageName.map { packageName ->
                File("birch-resources", packageName.replace('.', File.separatorChar))
            }

            kotlin.targets.all { target ->
                if (target !is KotlinJvmTarget) return@all
                if (!resourcesPublication.canPublishResources(target)) return@all
                resourcesPublication.publishResourcesAsKotlinComponent(
                    target,
                    { sourceSet ->
                        if (sourceSet.name == extension.sourceSet.get()) {
                            KotlinTargetResourcesPublication.ResourceRoot(sourceResourceRoot, emptyList(), emptyList())
                        } else {
                            KotlinTargetResourcesPublication.ResourceRoot(emptyResourceRoot, emptyList(), emptyList())
                        }
                    },
                    relativePlacement,
                )
            }

            project.afterEvaluate {
                kotlin.sourceSets.getByName(extension.sourceSet.get()).kotlin.srcDir(generate)
            }

            project.rootProject.gradle.projectsEvaluated {
                for (target in kotlin.targets.filterIsInstance<KotlinJvmTarget>()) {
                    val processResourcesName = target.name + "ProcessResources"
                    val processResources = project.tasks.findByName(processResourcesName)
                    if (processResources !is Copy) continue
                    for (dependencyProject in transitiveProjectDependencies(project)) {
                        if (!dependencyProject.plugins.hasPlugin("dev.babananick.birch.resources")) continue
                        if (dependencyProject.tasks.findByName(processResourcesName) == null) continue
                        processResources.from(dependencyProject.tasks.named(processResourcesName))
                    }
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


private fun transitiveProjectDependencies(project: Project, visited: MutableSet<Project> = mutableSetOf()): Set<Project> {
    if (project in visited) return emptySet()
    visited += project
    val result = mutableSetOf<Project>()
    for (configuration in project.configurations) {
        for (dependency in configuration.dependencies.withType(ProjectDependency::class.java)) {
            val dependencyProject = project.rootProject.project(dependency.path)
            if (dependencyProject == project || !result.add(dependencyProject)) continue
            result += transitiveProjectDependencies(dependencyProject, visited)
        }
    }
    return result
}
