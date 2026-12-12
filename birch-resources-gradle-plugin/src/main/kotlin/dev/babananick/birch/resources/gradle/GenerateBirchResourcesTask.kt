package dev.babananick.birch.resources.gradle

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class GenerateBirchResourcesTask : DefaultTask() {
    @get:InputFiles @get:Optional @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputDir: DirectoryProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    /** Expect-shaped common file + full-data `actual`, used only when web targets exist. */
    @get:OutputDirectory abstract val catalogExpectOutputDir: DirectoryProperty

    /** Full-data per-source-set `actual` object (all locales). */
    @get:OutputDirectory abstract val catalogDataOutputDir: DirectoryProperty

    @get:Input abstract val packageName: Property<String>
    @get:Input abstract val objectName: Property<String>
    @get:Input abstract val fallbackLocale: Property<String>
    @get:Input abstract val visibility: Property<String>

    @TaskAction fun generate() {
        val input = if (inputDir.isPresent) inputDir.asFile.get().toPath() else null
        // Asset-scan diagnostics (unsupported drawable extension, duplicate font,
        // unresolved @color/, night-only color, ...) must fail the build exactly
        // like the Web/Apple/Desktop generators instead of being dropped.
        val diagnostics = mutableListOf<String>()
        val scan = BirchResourcesGenerator.scan(input, fallbackLocale.get(), diagnostics)
        diagnostics += BirchResourcesGenerator.validate(scan, fallbackLocale.get())
        if (diagnostics.isNotEmpty()) throw GradleException("Birch resource validation failed:\n - " + diagnostics.joinToString("\n - "))

        val output = outputDir.asFile.get().toPath()
        cleanGeneratedKotlin(output)
        val outputFile = output.resolve(objectName.get() + ".kt")
        Files.createDirectories(output)
        val source = BirchResourcesGenerator.generateKotlin(
            scanResult = scan,
            packageName = packageName.get(),
            objectName = objectName.get(),
            visibility = visibility.get(),
            fallbackLocale = fallbackLocale.get(),
        )
        Files.writeString(outputFile, source, StandardCharsets.UTF_8)

        // Web-aware split variants: the common `Res` object references a
        // per-source-set `actual` data object, so web compilations ship only
        // the inlined locales while every other target keeps the full catalog.
        val catalogDataObject = objectName.get() + "CatalogData"
        val expectOutput = catalogExpectOutputDir.asFile.get().toPath()
        cleanGeneratedKotlin(expectOutput)
        Files.createDirectories(expectOutput)
        Files.writeString(
            expectOutput.resolve(objectName.get() + ".kt"),
            BirchResourcesGenerator.generateKotlin(
                scanResult = scan,
                packageName = packageName.get(),
                objectName = objectName.get(),
                visibility = visibility.get(),
                fallbackLocale = fallbackLocale.get(),
                catalogDataObjectName = catalogDataObject,
            ),
            StandardCharsets.UTF_8,
        )
        val dataOutput = catalogDataOutputDir.asFile.get().toPath()
        cleanGeneratedKotlin(dataOutput)
        Files.createDirectories(dataOutput)
        Files.writeString(
            dataOutput.resolve(catalogDataObject + ".kt"),
            BirchResourcesGenerator.generateCatalogData(
                scanResult = scan,
                packageName = packageName.get(),
                objectName = catalogDataObject,
                fallbackLocale = fallbackLocale.get(),
                locales = null,
            ),
            StandardCharsets.UTF_8,
        )
    }

    private fun cleanGeneratedKotlin(directory: java.nio.file.Path) {
        if (!Files.isDirectory(directory)) return
        Files.list(directory).use { stream ->
            val staleFiles = stream.filter { it.fileName.toString().endsWith(".kt") }.toList()
            for (stale in staleFiles) Files.deleteIfExists(stale)
        }
    }
}
