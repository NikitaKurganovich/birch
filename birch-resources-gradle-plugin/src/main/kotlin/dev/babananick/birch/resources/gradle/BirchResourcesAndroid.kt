package dev.babananick.birch.resources.gradle

import com.android.build.api.variant.AndroidComponentsExtension
import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider

/** Optional AGP wiring; loaded only when an Android plugin is applied. */
object BirchResourcesAndroid {
    @JvmStatic fun register(
        project: Project,
        inputDir: Provider<Directory>,
        sourceSet: Provider<String>,
        fallbackLocale: Provider<String>,
        generateCatalogTask: TaskProvider<GenerateBirchResourcesTask>? = null,
    ) {
        // Output paths must stay lazy (`sourceSet.map`, never `sourceSet.get()`):
        // this wiring runs while the plugins block is evaluated, before the build
        // script's `birchResources { sourceSet = ... }` body, so an eager read
        // would silently pin the convention default.
        val outputDir: Provider<Directory> =
            project.layout.buildDirectory.dir(sourceSet.map { "generated/birchResources/$it/android-res" })
        val generate = project.tasks.register("generateBirchResourcesAndroidRes", GenerateBirchResourcesAndroidResTask::class.java) { task ->
            task.group = "birch resources"
            task.description = "Generate Android res/ output (localized values, colors, Svg2Vector drawables, fonts) from birchResources."
            task.inputDir.set(inputDir)
            task.outputDir.set(outputDir)
            task.fallbackLocale.set(fallbackLocale)
        }

        val assetsOutputDir: Provider<Directory> =
            project.layout.buildDirectory.dir(sourceSet.map { "generated/birchResources/$it/android-assets" })
        val generateAssets = project.tasks.register("generateBirchResourcesAndroidAssets", GenerateBirchResourcesAndroidAssetsTask::class.java) { task ->
            task.group = "birch resources"
            task.description = "Generate Android assets output (birchResources/files raw payloads) from birchResources."
            task.inputDir.set(inputDir)
            task.outputDir.set(assetsOutputDir)
            if (generateCatalogTask != null) {
                task.packageName.set(generateCatalogTask.flatMap { it.packageName })
            }
        }

        val androidComponents = project.extensions.getByName("androidComponents") as AndroidComponentsExtension<*, *, *>
        var catalogConfigured = false
        androidComponents.onVariants(androidComponents.selector().all()) { variant ->
            variant.sources.res?.addGeneratedSourceDirectory(generate) { task -> task.outputDir }
            // Raw file payloads ship as assets (`FileResource.readBytes()` reads
            // them from `assets/birchResources/files/...`).
            variant.sources.assets?.addGeneratedSourceDirectory(generateAssets) { task -> task.outputDir }
            if (generateCatalogTask != null && !project.plugins.hasPlugin("org.jetbrains.kotlin.multiplatform")) {
                variant.sources.kotlin?.addGeneratedSourceDirectory(generateCatalogTask) { task -> task.outputDir }
            }
            if (!catalogConfigured && generateCatalogTask != null) {
                catalogConfigured = true
                val resEnabled = variant.sources.res != null
                generateCatalogTask.configure { task ->
                    task.androidNamespace.set(variant.namespace)
                    task.androidResourcesEnabled.set(resEnabled)
                }
            }
        }

        // `addGeneratedSourceDirectory` wires both Gradle execution and Android Studio IDE source discovery.
        // Separately adding the same generated dir to `srcDir` would double-register it without task ordering.
    }
}
