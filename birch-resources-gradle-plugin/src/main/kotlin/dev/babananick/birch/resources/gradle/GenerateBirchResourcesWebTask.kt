package dev.babananick.birch.resources.gradle

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.stream.Collectors
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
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
 * Stage 2 Web emitter: produces the `birch-resources/` distribution (CSS
 * contract, static assets, hybrid locale chunks, ESM/TS facade) plus the
 * web-source-set Kotlin twin, from `src/<sourceSet>/birchResources/`.
 */
@CacheableTask
abstract class GenerateBirchResourcesWebTask : DefaultTask() {
    @get:InputFiles
    @get:Optional
    @get:IgnoreEmptyDirectories
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputDir: DirectoryProperty

    /** Distribution output: `birch-resources/...` consumable by JS/Wasm and native hosts. */
    @get:OutputDirectory abstract val webOutputDir: DirectoryProperty

    /** Kotlin output: `<Res>Web.kt` registered into the js/wasmJs source sets. */
    @get:OutputDirectory abstract val webKotlinOutputDir: DirectoryProperty

    /** Filtered catalog `actual` (inlined locales only) for web source sets. */
    @get:OutputDirectory abstract val webCatalogDataOutputDir: DirectoryProperty

    @get:Input abstract val packageName: Property<String>
    @get:Input abstract val objectName: Property<String>
    @get:Input abstract val fallbackLocale: Property<String>
    @get:Input abstract val localizationMode: Property<String>
    @get:Input abstract val inlineLocales: ListProperty<String>
    @get:Input abstract val inlineThresholdKb: Property<Int>
    @get:Input abstract val emitTypeScriptFacade: Property<Boolean>
    @get:Input @get:Optional abstract val visibility: Property<String>

    @TaskAction fun generate() {
        val input = if (inputDir.isPresent) inputDir.asFile.get().toPath() else null
        val diagnostics = mutableListOf<String>()
        val scan = BirchResourcesGenerator.scan(input, fallbackLocale.get(), diagnostics)
        diagnostics += BirchResourcesGenerator.validate(scan, fallbackLocale.get())
        if (diagnostics.isNotEmpty()) {
            throw GradleException("Birch resource validation failed:\n - " + diagnostics.joinToString("\n - "))
        }

        val options = BirchWebResourcesEmitter.WebOptions(
            localizationMode = localizationMode.get(),
            inlineLocales = inlineLocales.get().toSet(),
            inlineThresholdKb = inlineThresholdKb.get(),
            emitTypeScriptFacade = emitTypeScriptFacade.get(),
        )
        val outputRoot = webOutputDir.asFile.get().toPath()
        if (Files.isDirectory(outputRoot)) {
            Files.walk(outputRoot).use { stream ->
                val entries = stream.sorted(Comparator.reverseOrder()).collect(Collectors.toList())
                for (stale in entries) {
                    if (stale != outputRoot) {
                        Files.deleteIfExists(stale)
                    }
                }
            }
        }
        val split = BirchWebResourcesEmitter.writeDistribution(
            scan = scan,
            options = options,
            fallbackLocale = fallbackLocale.get(),
            resourceRoot = input ?: outputRoot, // absent input: empty scan, nothing to copy
            outputRoot = outputRoot,
            packageName = packageName.get(),
        )
        BirchWebResourcesEmitter.writeWebKotlin(
            scan = scan,
            split = split,
            packageName = packageName.get(),
            objectName = objectName.get(),
            fallbackLocale = fallbackLocale.get(),
            outputDirectory = webKotlinOutputDir.asFile.get().toPath(),
            visibility = visibility.orNull ?: "public",
        )
        // Web compilations get a catalog `actual` holding only the inlined
        // locales; async locales load through `preloadLocale` chunks instead of
        // inflating the Kotlin/JS bundle.
        val dataOutput = webCatalogDataOutputDir.asFile.get().toPath()
        Files.createDirectories(dataOutput)
        Files.walk(dataOutput).use { stream ->
            val entries = stream.sorted(Comparator.reverseOrder()).filter { Files.isRegularFile(it) }.collect(Collectors.toList())
            for (stale in entries) {
                Files.deleteIfExists(stale)
            }
        }
        Files.writeString(
            dataOutput.resolve(objectName.get() + "CatalogData.kt"),
            BirchResourcesGenerator.generateCatalogData(
                scanResult = scan,
                packageName = packageName.get(),
                objectName = objectName.get() + "CatalogData",
                fallbackLocale = fallbackLocale.get(),
                locales = split.inlinedLocales,
                mediaBackend = BirchResourcesGenerator.MediaBackend.Web,
                resObjectName = objectName.get(),
            ),
            StandardCharsets.UTF_8,
        )
    }
}
