package dev.babananick.birch.resources.gradle

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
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
import org.gradle.process.ExecOperations

@CacheableTask
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
abstract class GenerateBirchResourcesDesktopTask : DefaultTask() {
    @get:Inject abstract val execOperations: ExecOperations
    @get:InputFiles @get:Optional @get:IgnoreEmptyDirectories @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputDir: DirectoryProperty
    @get:Input val svgRasterizer: String
        get() = findExecutable("rsvg-convert")?.let { "rsvg-convert" }
            ?: findExecutable("resvg")?.let { "resvg" }
            ?: "none"
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Input abstract val packageName: Property<String>
    @get:Input abstract val moduleName: Property<String>
    @get:Input abstract val fallbackLocale: Property<String>
    @get:Input abstract val packagingMode: Property<String>
    @get:Input abstract val emitGResource: Property<Boolean>
    @get:Input abstract val emitCHeader: Property<Boolean>

    @TaskAction fun generate() {
        val configuredMode = packagingMode.get().lowercase()
        require(configuredMode in setOf("embedded", "external", "external-dir", "auto")) { "Desktop packagingMode must be auto, embedded, or external-dir" }
        val mode = if (configuredMode == "external-dir") "external" else configuredMode
        val input = inputDir.orNull?.asFile?.toPath()
        val diagnostics = mutableListOf<String>()
        val scan = BirchResourcesGenerator.scan(input, fallbackLocale.get(), diagnostics)
        diagnostics += BirchResourcesGenerator.validate(scan, fallbackLocale.get())
        if (diagnostics.isNotEmpty()) throw GradleException("Birch resource validation failed:\n - ${diagnostics.joinToString("\n - ")}")
        val output = outputDir.asFile.get().toPath()
        output.deleteRecursively()
        val options = BirchDesktopResourcesEmitter.DesktopOptions(
            moduleName.get(), packageName.get(), if (mode == "auto") "external" else mode,
            emitGResource.get(), emitCHeader.get(),
        )
        BirchDesktopResourcesEmitter.writeDistribution(scan, options, input, output, fallbackLocale.get(), ::rasterizeSvg)
        if (options.embedded) BirchDesktopResourcesEmitter.embedAssetBytes(output.resolve("${BirchDesktopResourcesEmitter.sanitize(options.moduleName)}_res.c"), output, scan)
    }

    private fun rasterizeSvg(source: java.nio.file.Path, destination: java.nio.file.Path, density: Float) {
        val executable = findExecutable("rsvg-convert") ?: findExecutable("resvg")
            ?: throw GradleException("SVG rasterization requires rsvg-convert or resvg on the build host (build-time only).")
        val scale = density.coerceAtLeast(1f).toString()
        val isRsvgConvert = executable.substringAfterLast('/').substringAfterLast('\\')
            .removeSuffix(".exe").equals("rsvg-convert", ignoreCase = true)
        val arguments = if (isRsvgConvert) {
            listOf(executable, "--zoom", scale, "--output", destination.toString(), source.toString())
        } else listOf(executable, "--zoom", scale, source.toString(), destination.toString())
        val output = ByteArrayOutputStream()
        val result = execOperations.exec { spec ->
            spec.commandLine(arguments)
            spec.standardOutput = output
            spec.errorOutput = output
            spec.isIgnoreExitValue = true
        }
        if (result.exitValue != 0) throw GradleException("SVG rasterization failed for $source:\n$output")
    }
}

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
abstract class CompileBirchResourcesDesktopTask : DefaultTask() {
    @get:Inject abstract val execOperations: ExecOperations
    @get:InputFiles @get:IgnoreEmptyDirectories @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputDir: DirectoryProperty
    @get:InputFiles @get:Optional @get:IgnoreEmptyDirectories @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceResourceDir: DirectoryProperty
    @get:Input abstract val packageName: Property<String>
    @get:Input abstract val emitGResource: Property<Boolean>
    @get:Input abstract val packagingMode: Property<String>
    @get:Input abstract val compileObject: Property<Boolean>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:org.gradle.api.tasks.Internal abstract val workDir: DirectoryProperty

    @TaskAction fun compile() {
        val output = outputDir.asFile.get().toPath()
        output.deleteRecursively()
        Files.createDirectories(output)
        val input = inputDir.asFile.get().toPath()
        val sourceRoot = sourceResourceDir.orNull?.asFile?.toPath()
        if (emitGResource.get()) {
            val scratch = workDir.asFile.get().toPath()
            scratch.deleteRecursively()
            Files.createDirectories(scratch)
            if (sourceRoot != null && Files.exists(sourceRoot)) sourceRoot.toFile().copyRecursively(scratch.toFile(), overwrite = true)
            for (kind in listOf("images", "fonts", "files")) {
                val assets = input.resolve(kind)
                if (Files.exists(assets)) assets.toFile().copyRecursively(scratch.resolve(kind).toFile(), overwrite = true)
            }
            val manifest = scratch.resolve("birch-resources.gresource.xml")
            Files.copy(input.resolve("birch-resources.gresource.xml"), manifest)
            val compiler = findExecutable("glib-compile-resources")
            if (compiler != null) {
                run(listOf(compiler, manifest.toString(), "--target", output.resolve("birch-resources.gresource").toString()), scratch)
                if (packagingMode.get() == "embedded" && compileObject.get()) {
                    run(listOf(compiler, manifest.toString(), "--generate-source", "--target", output.resolve("birch-resources-gresource.c").toString()), scratch)
                }
            } else {
                logger.warn("glib-compile-resources is unavailable; using the generated portable C byte-array fallback.")
            }
        }
        val cSource = input.toFile().listFiles()?.singleOrNull { it.extension == "c" && it.name.endsWith("_res.c") }
            ?: throw GradleException("Generated desktop C source is missing")
        val copiedC = output.resolve(cSource.name)
        Files.copy(cSource.toPath(), copiedC)
        input.toFile().listFiles()?.filter { it.extension == "h" }?.forEach { Files.copy(it.toPath(), output.resolve(it.name)) }
        if (compileObject.get()) {
            val cc = findExecutable("cc") ?: findExecutable("clang") ?: findExecutable("gcc")
                ?: throw GradleException("A C compiler (cc/clang/gcc) is required for embedded desktop resources")
            val arguments = mutableListOf(cc, "-c", copiedC.toString(), "-o", output.resolve(cSource.nameWithoutExtension + ".o").toString())
            if (emitGResource.get() && findExecutable("pkg-config") != null) {
                val flags = runCapture(listOf("pkg-config", "--cflags", "gio-2.0", "fontconfig")).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                arguments.addAll(1, flags)
            }
            run(arguments, output)
            val gresourceC = output.resolve("birch-resources-gresource.c")
            if (Files.exists(gresourceC)) {
                val embeddedArguments = mutableListOf(cc, "-c", gresourceC.toString(), "-o", output.resolve("birch-resources-gresource.o").toString())
                if (findExecutable("pkg-config") != null) {
                    val flags = runCapture(listOf("pkg-config", "--cflags", "gio-2.0")).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                    embeddedArguments.addAll(1, flags)
                }
                run(embeddedArguments, output)
            }
        }
    }

    private fun run(arguments: List<String>, directory: java.nio.file.Path) {
        val output = ByteArrayOutputStream()
        val result = execOperations.exec { spec ->
            spec.commandLine(arguments)
            spec.workingDir = directory.toFile()
            spec.standardOutput = output
            spec.errorOutput = output
            spec.isIgnoreExitValue = true
        }
        if (result.exitValue != 0) throw GradleException("Native resource command failed (${arguments.joinToString(" ")}):\n$output")
    }

    private fun runCapture(arguments: List<String>): String {
        val output = ByteArrayOutputStream()
        val result = execOperations.exec { spec ->
            spec.commandLine(arguments)
            spec.standardOutput = output
            spec.errorOutput = output
            spec.isIgnoreExitValue = true
        }
        if (result.exitValue != 0) throw GradleException("Native resource command failed: $output")
        return output.toString()
    }
}

/**
 * Stages this module's external desktop resources (`images/`, `fonts/`, `files/`,
 * GTK CSS, and compiled `*.gresource`) for cross-module publication. Modules
 * without a `birchResources` directory emit an empty directory so they never
 * clobber dependency resources when combined on an executable binary.
 */
@CacheableTask
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
abstract class StageOwnBirchDesktopResourcesTask : DefaultTask() {
    @get:InputFiles @get:Optional @get:IgnoreEmptyDirectories @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceInputDir: DirectoryProperty

    @get:InputFiles @get:IgnoreEmptyDirectories @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val generatedDir: DirectoryProperty

    @get:InputFiles @get:IgnoreEmptyDirectories @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val compiledDir: DirectoryProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction fun stage() {
        val output = outputDir.asFile.get().toPath()
        output.deleteRecursively()
        Files.createDirectories(output)
        val sourceDir = sourceInputDir.orNull?.asFile?.toPath()
        if (sourceDir == null || !Files.isDirectory(sourceDir)) return

        val generated = generatedDir.asFile.get().toPath()
        if (Files.isDirectory(generated)) {
            Files.walk(generated).use { stream ->
                for (path in stream) {
                    if (!Files.isRegularFile(path)) continue
                    val name = path.fileName.toString()
                    if (name.endsWith(".c") || name.endsWith(".h") || name.endsWith(".gresource.xml")) continue
                    val target = output.resolve(generated.relativize(path).toString())
                    Files.createDirectories(target.parent)
                    Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
        val compiled = compiledDir.asFile.get().toPath()
        if (Files.isDirectory(compiled)) {
            Files.list(compiled).use { stream ->
                for (path in stream) {
                    if (Files.isRegularFile(path) && path.fileName.toString().endsWith(".gresource")) {
                        Files.copy(path, output.resolve(path.fileName), StandardCopyOption.REPLACE_EXISTING)
                    }
                }
            }
        }
    }
}

internal fun findExecutable(name: String): String? {
    val paths = System.getenv("PATH")?.split(java.io.File.pathSeparator).orEmpty()
    val extensions = if (System.getProperty("os.name").lowercase().contains("windows")) listOf(".exe", ".bat", ".cmd", "") else listOf("")
    for (path in paths) for (extension in extensions) {
        val candidate = java.io.File(path, name + extension)
        if (candidate.isFile && candidate.canExecute()) return candidate.absolutePath
    }
    return null
}
