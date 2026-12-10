package dev.babananick.birch.resources.gradle

import com.android.build.api.dsl.CommonExtension
import com.android.build.api.variant.AndroidComponentsExtension
import java.io.File
import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider

/** Optional AGP wiring; loaded only when an Android plugin is applied. */
object BirchResourcesAndroid {
    @JvmStatic fun register(
        project: Project,
        inputDir: Provider<Directory>,
        sourceSet: Provider<String>,
        fallbackLocale: Provider<String>,
        registerIdeSourceDirs: Boolean,
    ) {
        val outputPath = "generated/birchResources/" + sourceSet.get() + "/android-res"
        val outputDir: Provider<Directory> = project.layout.buildDirectory.dir(outputPath)
        val outputFile: Provider<File> = outputDir.map { it.asFile }
        val generate = project.tasks.register("generateBirchResourcesAndroidRes", GenerateBirchResourcesAndroidResTask::class.java) { task ->
            task.group = "birch resources"
            task.description = "Generate Android res/ output (localized values, Svg2Vector drawables, fonts) from birchResources."
            task.inputDir.set(inputDir)
            task.outputDir.set(outputDir)
            task.fallbackLocale.set(fallbackLocale)
        }

        val androidComponents = project.extensions.getByName("androidComponents") as AndroidComponentsExtension<*, *, *>
        androidComponents.onVariants(androidComponents.selector().all()) { variant ->
            variant.sources.res?.addGeneratedSourceDirectory(generate) { task -> task.outputDir }
        }

        if (!registerIdeSourceDirs) return
        val android = project.extensions.findByName("android") as? CommonExtension ?: return
        android.sourceSets.getByName("main").res.srcDir(outputFile.get().absolutePath)
    }
}
