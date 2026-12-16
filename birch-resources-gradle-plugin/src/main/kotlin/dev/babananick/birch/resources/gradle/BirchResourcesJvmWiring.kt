package dev.babananick.birch.resources.gradle

import org.gradle.api.Project
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

internal object BirchResourcesJvmWiring {
    fun wireJvm(
        project: Project,
        generate: TaskProvider<GenerateBirchResourcesTask>,
    ) {
        val kotlinJvm = project.extensions.findByName("kotlin") as? KotlinJvmProjectExtension ?: return
        kotlinJvm.sourceSets.named("main").configure { sourceSet ->
            sourceSet.kotlin.srcDir(generate.map { it.outputDir })
        }
    }
}
