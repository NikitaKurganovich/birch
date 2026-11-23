package birch.convention

import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import java.util.Base64

@CacheableTask
abstract class GenerateFontsTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val fontsDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val fonts = fontsDir.get().asFile.listFiles { f -> f.name.endsWith(".ttf") }
            .orEmpty().sortedBy { it.name }
        check(fonts.isNotEmpty()) { "birch-raylib: no .ttf fonts found in fonts/" }
        val dst = outputDir.get().file("birch/raylib/BirchFontsData.kt").asFile
        val members = fonts.joinToString("\n\n") { font ->
            val id = font.name.removeSuffix(".ttf").replace("-", "_")
            val b64 = Base64.getEncoder().encodeToString(font.readBytes())
            "    /** ${font.name} — embedded at build time (OFL 1.1, see fonts/LICENSE-OFL.txt). */\n" +
                "    val $id: String = \"$b64\""
        }
        dst.parentFile.mkdirs()
        dst.writeText(
            buildString {
                appendLine("package birch.raylib")
                appendLine()
                appendLine("// GENERATED from fonts by the birch.raylib convention plugin (build-logic).")
                appendLine("// Do not edit by hand; font bytes live there, licensing lives in fonts/LICENSE-OFL.txt.")
                appendLine()
                appendLine("internal object BirchFontsData {")
                append(members)
                appendLine()
                appendLine("}")
            },
        )
    }
}

/**
 * Registers the raylib cinterop on every native target (header/linker discovery
 * via RaylibLocator.kt) and generates `BirchFontsData.kt` from the module's
 * `fonts` directory before compilation. Applies `birch.kmp` itself.
 */
class BirchRaylibPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("birch.kmp")

        val generatedFontDir = layout.buildDirectory.dir("generated/fonts")

        val generateFonts = tasks.register("generateFonts", GenerateFontsTask::class.java) {
            group = "build"
            description = "Embeds the fonts directory (ttf files) as base64 into BirchFontsData.kt."
            fontsDir.set(layout.projectDirectory.dir("fonts"))
            outputDir.set(generatedFontDir)
        }

        tasks.withType(KotlinNativeCompile::class.java).configureEach {
            dependsOn(generateFonts)
        }

        extensions.configure(KotlinMultiplatformExtension::class.java) {
            sourceSets.invokeWhenCreated("nativeMain") {
                kotlin.srcDir(generateFonts.flatMap { it.outputDir })
            }
            targets.withType(KotlinNativeTarget::class.java).configureEach {
                compilations.getByName("main").cinterops.create("raylib") {
                    definitionFile.set(project.file("src/nativeInterop/cinterop/raylib.def"))
                    includeDirs(raylibInclude(targetName))
                    linkerOpts(raylibLinkerOpts(targetName))
                }
            }
        }
        Unit
    }
}
