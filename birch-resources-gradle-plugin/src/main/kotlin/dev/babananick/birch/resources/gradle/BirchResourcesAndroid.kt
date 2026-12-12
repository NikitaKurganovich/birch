package dev.babananick.birch.resources.gradle

import com.android.build.api.variant.AndroidComponentsExtension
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
        val generate = project.tasks.register("generateBirchResourcesAndroidRes", GenerateBirchResourcesAndroidResTask::class.java) { task ->
            task.group = "birch resources"
            task.description = "Generate Android res/ output (localized values, colors, Svg2Vector drawables, fonts) from birchResources."
            task.inputDir.set(inputDir)
            task.outputDir.set(outputDir)
            task.fallbackLocale.set(fallbackLocale)
        }

        val assetsOutputPath = "generated/birchResources/" + sourceSet.get() + "/android-assets"
        val assetsOutputDir: Provider<Directory> = project.layout.buildDirectory.dir(assetsOutputPath)
        val generateAssets = project.tasks.register("generateBirchResourcesAndroidAssets", GenerateBirchResourcesAndroidAssetsTask::class.java) { task ->
            task.group = "birch resources"
            task.description = "Generate Android assets output (birchResources/files raw payloads) from birchResources."
            task.inputDir.set(inputDir)
            task.outputDir.set(assetsOutputDir)
        }

        val androidComponents = project.extensions.getByName("androidComponents") as AndroidComponentsExtension<*, *, *>
        androidComponents.onVariants(androidComponents.selector().all()) { variant ->
            variant.sources.res?.addGeneratedSourceDirectory(generate) { task -> task.outputDir }
            // Raw file payloads ship as assets (`FileResource.readBytes()` reads
            // them from `assets/birchResources/files/...`).
            variant.sources.assets?.addGeneratedSourceDirectory(generateAssets) { task -> task.outputDir }
        }

        // `addGeneratedSourceDirectory` wires both Gradle execution and Android Studio IDE source discovery.
        // Separately adding the same generated dir to `srcDir` would double-register it without task ordering.
        // [registerIdeSourceDirs] selects consumers that require generated `R.*` discovery for classic Android projects.
    }
}
