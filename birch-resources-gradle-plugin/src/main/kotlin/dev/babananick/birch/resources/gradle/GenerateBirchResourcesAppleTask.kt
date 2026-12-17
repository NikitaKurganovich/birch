package dev.babananick.birch.resources.gradle

import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.IgnoreEmptyDirectories
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Stage 2 Apple bundler (R5): emits `<BundleName>.bundle` (`*.lproj`
 * strings/stringsdict, `Assets.xcassets`, `fonts/`, `files/`, `BirchRes.swift`)
 * plus the appleMain/iosMain/macosMain generated Kotlin handles, from
 * `src/<sourceSet>/birchResources/`.
 */
@CacheableTask
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
abstract class GenerateBirchResourcesAppleTask : DefaultTask() {
    @get:InputFiles @get:Optional @get:IgnoreEmptyDirectories @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputDir: DirectoryProperty

    /** Bundle staging output: `<BundleName>.bundle/...` shipped as Apple-target resources. */
    @get:OutputDirectory abstract val bundleOutputDir: DirectoryProperty

    /** Kotlin output: `<Res>Apple.kt` registered into the appleMain source set. */
    @get:OutputDirectory abstract val appleKotlinOutputDir: DirectoryProperty

    /** Kotlin output: `<Res>AppleIos.kt` registered into iosMain (when present). */
    @get:OutputDirectory abstract val iosKotlinOutputDir: DirectoryProperty

    /** Kotlin output: `<Res>AppleMacos.kt` registered into macosMain (when present). */
    @get:OutputDirectory abstract val macosKotlinOutputDir: DirectoryProperty

    /** Optional extra copy destination for `BirchRes.swift` (Xcode/SPM source dir). */
    @get:OutputDirectory @get:Optional abstract val swiftOutputDir: DirectoryProperty

    @get:Input abstract val packageName: Property<String>
    @get:Input abstract val objectName: Property<String>
    @get:Input abstract val fallbackLocale: Property<String>
    @get:Input abstract val bundleName: Property<String>
    @get:Input abstract val emitSwiftFacade: Property<Boolean>
    @get:Input abstract val minDeploymentTarget: Property<String>
    @get:Input @get:Optional abstract val visibility: Property<String>

    @TaskAction fun generate() {
        val input = if (inputDir.isPresent) inputDir.asFile.get().toPath() else null
        val diagnostics = mutableListOf<String>()
        val scan = BirchResourcesGenerator.scan(input, fallbackLocale.get(), diagnostics)
        diagnostics += BirchResourcesGenerator.validate(scan, fallbackLocale.get())
        if (diagnostics.isNotEmpty()) {
            throw GradleException("Birch resource validation failed:\n - " + diagnostics.joinToString("\n - "))
        }

        val options = BirchAppleResourcesEmitter.AppleOptions(
            bundleName = bundleName.get(),
            emitSwiftFacade = emitSwiftFacade.get(),
            minDeploymentTarget = minDeploymentTarget.get(),
        )
        val outputRoot = bundleOutputDir.asFile.get().toPath()
        outputRoot.deleteRecursively() // stale outputs (renamed assets, dropped locales) must not survive
        val bundle = BirchAppleResourcesEmitter.writeBundle(
            scan = scan,
            options = options,
            fallbackLocale = fallbackLocale.get(),
            resourceRoot = input, // absent input: empty scan, nothing to copy
            outputRoot = outputRoot,
        )
        if (options.emitSwiftFacade) {
            val swift = bundle.resolve(BirchAppleResourcesEmitter.SWIFT_FACADE_NAME)
            Files.writeString(
                swift,
                BirchAppleResourcesEmitter.buildSwiftFacade(scan, options, fallbackLocale.get()),
                Charsets.UTF_8,
            )
            if (swiftOutputDir.isPresent) {
                val target = swiftOutputDir.asFile.get().toPath().resolve(BirchAppleResourcesEmitter.SWIFT_FACADE_NAME)
                Files.createDirectories(target.parent)
                Files.copy(swift, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
        }

        val vis = visibility.orNull ?: "public"
        writeKotlinFile(
            appleKotlinOutputDir.asFile.get().toPath(),
            "${objectName.get()}Apple.kt",
            BirchAppleResourcesEmitter.generateAppleKotlin(
                scan = scan,
                packageName = packageName.get(),
                objectName = objectName.get(),
                options = options,
                fallbackLocale = fallbackLocale.get(),
                visibility = vis,
            ),
        )
        writeKotlinFile(
            iosKotlinOutputDir.asFile.get().toPath(),
            "${objectName.get()}AppleIos.kt",
            BirchAppleResourcesEmitter.generateIosKotlin(
                scan = scan,
                packageName = packageName.get(),
                objectName = objectName.get(),
                visibility = vis,
            ),
        )
        writeKotlinFile(
            macosKotlinOutputDir.asFile.get().toPath(),
            "${objectName.get()}AppleMacos.kt",
            BirchAppleResourcesEmitter.generateMacosKotlin(
                scan = scan,
                packageName = packageName.get(),
                objectName = objectName.get(),
                visibility = vis,
            ),
        )
    }

    private fun writeKotlinFile(outputDirectory: java.nio.file.Path, fileName: String, source: String) {
        outputDirectory.deleteRecursively()
        Files.createDirectories(outputDirectory)
        Files.writeString(outputDirectory.resolve(fileName), source, Charsets.UTF_8)
    }
}
