package dev.babananick.birch.resources.gradle

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.gradle.api.DefaultTask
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
        val fallback = fallbackLocale.get()
        val scan = scanAndValidateResources(input, fallback)
        val pkg = packageName.get()
        val obj = objectName.get()
        val vis = visibility.get()

        val output = outputDir.asFile.get().toPath()
        cleanGeneratedKotlinFiles(output)
        Files.createDirectories(output)
        Files.writeString(
            output.resolve("$obj.kt"),
            BirchResourcesGenerator.generateKotlin(
                scanResult = scan,
                packageName = pkg,
                objectName = obj,
                visibility = vis,
                fallbackLocale = fallback,
            ),
            StandardCharsets.UTF_8,
        )

        // Split variants: the common `Res` object references a per-source-set
        // `actual` data object so web targets inline only selected locales and
        // every platform wires its native `ResourceMediaCatalog` handles.
        val catalogDataObject = "${obj}CatalogData"
        val expectOutput = catalogExpectOutputDir.asFile.get().toPath()
        cleanGeneratedKotlinFiles(expectOutput)
        Files.createDirectories(expectOutput)
        Files.writeString(
            expectOutput.resolve("$obj.kt"),
            BirchResourcesGenerator.generateKotlin(
                scanResult = scan,
                packageName = pkg,
                objectName = obj,
                visibility = vis,
                fallbackLocale = fallback,
                catalogDataObjectName = catalogDataObject,
            ),
            StandardCharsets.UTF_8,
        )

        // Pre-render the shared ResourceCatalog + chunk helpers once and reuse
        // across all 5 non-Web platform actuals instead of re-emitting 5×.
        val preRenderedCatalog = BirchResourcesGenerator.renderCatalogMembers(
            strings = scan.strings,
            plurals = scan.plurals,
            stringArrays = scan.stringArrays,
            packageName = pkg,
            fallbackLocale = fallback,
        )

        writeCatalogActual(scan, catalogDataOutputDir, catalogDataObject, BirchResourcesGenerator.MediaBackend.Common, preRenderedCatalog)
        writeCatalogActual(scan, androidCatalogDataOutputDir, catalogDataObject, BirchResourcesGenerator.MediaBackend.Android, preRenderedCatalog)
        writeCatalogActual(scan, iosCatalogDataOutputDir, catalogDataObject, BirchResourcesGenerator.MediaBackend.Ios, preRenderedCatalog)
        writeCatalogActual(scan, desktopCatalogDataOutputDir, catalogDataObject, BirchResourcesGenerator.MediaBackend.Desktop, preRenderedCatalog)
        writeCatalogActual(scan, jvmCatalogDataOutputDir, catalogDataObject, BirchResourcesGenerator.MediaBackend.Jvm, preRenderedCatalog)
    }

    private fun writeCatalogActual(
        scan: BirchResourcesGenerator.ScanResult,
        targetDir: DirectoryProperty,
        catalogDataObject: String,
        mediaBackend: BirchResourcesGenerator.MediaBackend,
        preRenderedCatalog: BirchResourcesGenerator.RenderedCatalogMembers,
    ) {
        val dir = targetDir.asFile.get().toPath()
        cleanGeneratedKotlinFiles(dir)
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
                preRenderedCatalog = preRenderedCatalog,
            ),
            StandardCharsets.UTF_8,
        )
    }
}
