package dev.babananick.birch.resources.gradle

import java.io.ByteArrayOutputStream
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.process.ExecOperations

/**
 * Link-time `Assets.car` compilation (R5): runs `xcrun actool` against the
 * `Assets.xcassets` staged inside the resource bundle. **Registered only on
 * macOS hosts** — Linux/Windows CI compiles Apple klibs without Xcode and
 * ships the raw catalog untouched (Xcode / SwiftPM compiles it at app build
 * time instead). Skips gracefully when `xcrun` is missing at execution time.
 */
@UntrackedTask(because = "Runs a host-local xcrun toolchain; outputs are only valid on this machine.")
abstract class CompileBirchResourcesAppleAssetsTask @Inject constructor(
    private val execOperations: ExecOperations,
) : DefaultTask() {

    /** Bundle staging directory containing `Assets.xcassets` (input of [GenerateBirchResourcesAppleTask]). */
    @get:Internal
    abstract val bundleDir: DirectoryProperty

    @get:Internal abstract val platform: Property<String>
    @get:Internal abstract val minDeploymentTarget: Property<String>

    /** Scratch directory for actool's partial Info.plist output (never shipped). */
    @get:Internal abstract val scratchDir: DirectoryProperty

    @TaskAction fun compile() {
        val bundle = bundleDir.asFile.get()
        val catalog = bundle.resolve(BirchAppleResourcesEmitter.ASSET_CATALOG_NAME)
        if (!catalog.isDirectory) {
            logger.lifecycle("Birch resources: no Assets.xcassets in ${bundle.name}; skipping actool.")
            return
        }
        val xcrun = listOf("/usr/bin/xcrun", "xcrun").firstOrNull { runQuiet(it, "--version") }
        if (xcrun == null) {
            logger.lifecycle(
                "Birch resources: xcrun not found; shipping raw Assets.xcassets in ${bundle.name} " +
                    "(Xcode/SwiftPM compiles it during the app build).",
            )
            return
        }

        val scratch = scratchDir.asFile.get().apply { mkdirs() }
        val partialPlist = scratch.resolve("birch-resources-partial-info.plist").absolutePath
        val arguments = BirchAppleResourcesEmitter.actoolArguments(
            platform = platform.get(),
            minDeploymentTarget = minDeploymentTarget.get(),
            assetCatalogPath = catalog.absolutePath,
            outputDirectory = bundle.absolutePath,
            partialInfoPlistPath = partialPlist,
        )
        val output = ByteArrayOutputStream()
        val result = execOperations.exec { spec ->
            spec.executable = xcrun
            spec.args = arguments
            spec.standardOutput = output
            spec.errorOutput = output
            spec.isIgnoreExitValue = true
        }
        if (result.exitValue != 0) {
            logger.warn("Birch resources: actool failed (exit ${result.exitValue}):\n${output}")
            logger.warn("Birch resources: shipping raw Assets.xcassets in ${bundle.name}.")
            return
        }
        // Compiled Assets.car replaces the raw catalog inside the bundle.
        val car = bundle.resolve("Assets.car")
        if (car.isFile) {
            catalog.deleteRecursively()
        }
        scratch.resolve("birch-resources-partial-info.plist").delete()
    }

    private fun runQuiet(executable: String, vararg args: String): Boolean = try {
        val output = ByteArrayOutputStream()
        val result = execOperations.exec { spec ->
            spec.executable = executable
            spec.args = args.toList()
            spec.standardOutput = output
            spec.errorOutput = output
            spec.isIgnoreExitValue = true
        }
        result.exitValue == 0
    } catch (_: Exception) {
        false
    }
}
