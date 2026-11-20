import birch.build.raylibInclude
import birch.build.raylibLinkerOpts
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import java.util.Base64

plugins {
    id("birch.kmp")
    id("birch.compose")
}

/** Registers the raylib cinterop natively using Gradle's built-in DSL. */
fun KotlinNativeTarget.addRaylibCinterop(targetName: String) {
    val incDir = raylibInclude(targetName)
    compilations.getByName("main").cinterops.create("raylib") {
        // Point directly to your static def file
        definitionFile.set(project.file("src/nativeInterop/cinterop/raylib.def"))
        includeDirs(incDir)
        // Same flags the consumer's link step needs (shared in build-logic so
        // they stay in sync).
        linkerOpts(raylibLinkerOpts(targetName))
    }
}

/** Registers the fonts source generation before the targets below consume it. */
val generatedFontDir = layout.buildDirectory.dir("generated/fonts")

val generateFonts by tasks.registering {
    description = ""
    val outDir = generatedFontDir
    inputs.dir("fonts")
    outputs.dir(outDir)
    doLast {
        val fonts = file("fonts").listFiles { f -> f.name.endsWith(".ttf") }
            .orEmpty().sortedBy { it.name }
        check(fonts.isNotEmpty()) { "birch-raylib: no .ttf fonts found in fonts/" }
        val dst = outDir.get().file("birch/raylib/BirchFontsData.kt")
        val members = fonts.joinToString("\n\n") { font ->
            val id = font.name.removeSuffix(".ttf").replace("-", "_")
            val b64 = Base64.getEncoder().encodeToString(font.readBytes())
            "    /** ${font.name} — embedded at build time (OFL 1.1, see fonts/LICENSE-OFL.txt). */\n" +
                    "    val $id: String = \"$b64\""
        }
        dst.asFile.parentFile.mkdirs()
        dst.asFile.writeText(buildString {
            appendLine("package birch.raylib")
            appendLine()
            appendLine("// GENERATED from fonts/*.ttf by the generateFonts task in birch-raylib/build.gradle.kts.")
            appendLine("// Do not edit by hand; font bytes live there, licensing lives in fonts/LICENSE-OFL.txt.")
            appendLine()
            appendLine("internal object BirchFontsData {")
            append(members)
            appendLine()
            appendLine("}")
        })
    }
}

tasks.withType(KotlinNativeCompile::class).configureEach {
    dependsOn(generateFonts)
}

kotlin {
    linuxX64 { addRaylibCinterop("linuxX64") }
    mingwX64 { addRaylibCinterop("mingwX64") }
    macosX64 { addRaylibCinterop("macosX64") }
    macosArm64 { addRaylibCinterop("macosArm64") }

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
        }
        nativeMain {
            kotlin.srcDir(generatedFontDir)
        }
    }
}