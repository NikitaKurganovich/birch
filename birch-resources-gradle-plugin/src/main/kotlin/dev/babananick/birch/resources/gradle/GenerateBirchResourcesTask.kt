package dev.babananick.birch.resources.gradle

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class GenerateBirchResourcesTask : DefaultTask() {
    @get:InputDirectory @get:Optional @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputDir: DirectoryProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Input abstract val packageName: Property<String>
    @get:Input abstract val objectName: Property<String>
    @get:Input abstract val fallbackLocale: Property<String>
    @get:Input abstract val visibility: Property<String>

    @TaskAction fun generate() {
        val input = if (inputDir.isPresent) inputDir.asFile.get().toPath() else null
        val scan = BirchResourcesGenerator.scan(input, fallbackLocale.get())
        val diagnostics = BirchResourcesGenerator.validate(scan, fallbackLocale.get())
        if (diagnostics.isNotEmpty()) throw GradleException("Birch resource validation failed:\n - " + diagnostics.joinToString("\n - "))

        val output = outputDir.asFile.get().toPath()
        if (Files.isDirectory(output)) {
            Files.list(output).use { stream ->
                val staleFiles = stream.filter { it.fileName.toString().endsWith(".kt") }.toList()
                for (stale in staleFiles) Files.deleteIfExists(stale)
            }
        }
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
    }
}
