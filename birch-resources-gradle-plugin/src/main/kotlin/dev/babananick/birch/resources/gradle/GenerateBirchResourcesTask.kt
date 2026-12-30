package dev.babananick.birch.resources.gradle

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.stream.Collectors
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

@CacheableTask
abstract class GenerateBirchResourcesTask : DefaultTask() {
    @get:InputFiles @get:Optional @get:IgnoreEmptyDirectories @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputDir: DirectoryProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    /** Expect-shaped common file + full-data `actual`, used when multiple targets or web targets exist. */
    @get:OutputDirectory abstract val catalogExpectOutputDir: DirectoryProperty

    /** Full-data per-source-set `actual` object (all locales, common media fallback). */
    @get:OutputDirectory abstract val catalogDataOutputDir: DirectoryProperty

    /** Android target `actual` catalog data (`R.drawable` / `R.font` handles). */
    @get:OutputDirectory abstract val androidCatalogDataOutputDir: DirectoryProperty

    /** iOS target `actual` catalog data (`UIImage` / CoreText handles). */
    @get:OutputDirectory abstract val iosCatalogDataOutputDir: DirectoryProperty

    /** Desktop native target `actual` catalog data (`BirchDesktopFileResources` handles). */
    @get:OutputDirectory abstract val desktopCatalogDataOutputDir: DirectoryProperty

    /** JVM target `actual` catalog data (classpath `ImageSource.Bytes` / `FontSource.Bytes`). */
    @get:OutputDirectory abstract val jvmCatalogDataOutputDir: DirectoryProperty

    @get:Input abstract val packageName: Property<String>
    @get:Input abstract val objectName: Property<String>
    @get:Input abstract val fallbackLocale: Property<String>
    @get:Input abstract val visibility: Property<String>

    @get:Input @get:Optional abstract val androidNamespace: Property<String>
    @get:Input abstract val androidResourcesEnabled: Property<Boolean>

    @TaskAction fun generate() {
        val input = if (inputDir.isPresent) inputDir.asFile.get().toPath() else null
        val scan = scanAndValidateResources(input, fallbackLocale.get())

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

        // Split variants: the common `Res` object references a per-source-set
        // `actual` data object so web targets inline only selected locales and
        // every platform wires its native `ResourceMediaCatalog` handles.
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

        writeCatalogActual(scan, catalogDataOutputDir, catalogDataObject, BirchResourcesGenerator.MediaBackend.Common)
        writeCatalogActual(scan, androidCatalogDataOutputDir, catalogDataObject, BirchResourcesGenerator.MediaBackend.Android)
        writeCatalogActual(scan, iosCatalogDataOutputDir, catalogDataObject, BirchResourcesGenerator.MediaBackend.Ios)
        writeCatalogActual(scan, desktopCatalogDataOutputDir, catalogDataObject, BirchResourcesGenerator.MediaBackend.Desktop)
        writeCatalogActual(scan, jvmCatalogDataOutputDir, catalogDataObject, BirchResourcesGenerator.MediaBackend.Jvm)
    }

    private fun writeCatalogActual(
        scan: BirchResourcesGenerator.ScanResult,
        targetDir: DirectoryProperty,
        catalogDataObject: String,
        mediaBackend: BirchResourcesGenerator.MediaBackend,
    ) {
        val dir = targetDir.asFile.get().toPath()
        cleanGeneratedKotlin(dir)
        Files.createDirectories(dir)
        Files.writeString(
            dir.resolve("$catalogDataObject.kt"),
            BirchResourcesGenerator.generateCatalogData(
                scanResult = scan,
                packageName = packageName.get(),
                objectName = catalogDataObject,
                fallbackLocale = fallbackLocale.get(),
                locales = null,
                mediaBackend = mediaBackend,
                resObjectName = objectName.get(),
                androidNamespace = androidNamespace.orNull,
                androidResourcesEnabled = androidResourcesEnabled.getOrElse(false),
            ),
            StandardCharsets.UTF_8,
        )
    }

    private fun cleanGeneratedKotlin(directory: java.nio.file.Path) {
        if (!Files.isDirectory(directory)) return
        Files.list(directory).use { stream ->
            val staleFiles = stream.filter { it.fileName.toString().endsWith(".kt") }.collect(Collectors.toList())
            for (stale in staleFiles) Files.deleteIfExists(stale)
        }
    }
}

/** All targets surface asset scan errors together with locale and placeholder diagnostics. */
internal fun scanAndValidateResources(input: Path?, fallbackLocale: String): BirchResourcesGenerator.ScanResult {
    val diagnostics = mutableListOf<String>()
    val scan = BirchResourcesGenerator.scan(input, fallbackLocale, diagnostics)
    diagnostics += BirchResourcesGenerator.validate(scan, fallbackLocale)
    if (diagnostics.isNotEmpty()) {
        throw GradleException("Birch resource validation failed:\n - " + diagnostics.joinToString("\n - "))
    }
    return scan
}
