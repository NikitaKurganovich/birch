package dev.babananick.birch.convention

import org.gradle.api.Project
import java.io.File

/**
 * GTK4 header, define, and linker-flag discovery for `birch-gtk` and consumers
 * such as `example-gtk`.
 *
 * Overrides (checked in order):
 *  1. Gradle / system properties: `birch.gtk.cflags`, `birch.gtk.libs`, `birch.gtk.pkgConfig`
 *  2. Environment variables: `BIRCH_GTK_CFLAGS`, `BIRCH_GTK_LIBS`
 *  3. `pkg-config --cflags gtk4` / `pkg-config --libs gtk4` / `pkg-config --variable=libdir gtk4`
 */
private fun Project.gtkProp(name: String): String? =
    providers.gradleProperty(name)
        .orElse(providers.systemProperty(name))
        .orNull

private fun Project.runPkgConfig(vararg args: String): String? {
    val pkgConfig = gtkProp("birch.gtk.pkgConfig") ?: "pkg-config"
    return runCatching {
        val process = ProcessBuilder(pkgConfig, *args)
            .redirectErrorStream(false)
            .start()
        val output = process.inputStream.bufferedReader().readText().trim()
        val exitCode = process.waitFor()
        if (exitCode == 0 && output.isNotEmpty()) output else null
    }.getOrNull()
}

private fun splitFlags(raw: String?): List<String> =
    raw?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }.orEmpty()

private fun Project.rawGtkCflags(): List<String> {
    val explicit = gtkProp("birch.gtk.cflags")
        ?: providers.environmentVariable("BIRCH_GTK_CFLAGS").orNull
    if (explicit != null) return splitFlags(explicit)
    return splitFlags(runPkgConfig("--cflags", "gtk4"))
}

private fun Project.rawGtkLibs(): List<String> {
    val explicit = gtkProp("birch.gtk.libs")
        ?: providers.environmentVariable("BIRCH_GTK_LIBS").orNull
    if (explicit != null) return splitFlags(explicit)
    return splitFlags(runPkgConfig("--libs", "gtk4"))
}

/**
 * Header include directories passed to Kotlin/Native cinterop (`-I` paths only).
 * GCC-only flags such as `-mfpmath=sse`, `-msse`, or `-pthread` are intentionally
 * omitted so cinterop's Clang frontend stays portable.
 */
public fun Project.gtkIncludeDirs(targetName: String): List<String> {
    val fromFlags = rawGtkCflags()
        .filter { it.startsWith("-I") && it.length > 2 }
        .map { it.substring(2) }
    if (fromFlags.isNotEmpty()) return fromFlags

    // Conventional fallback paths if pkg-config is unavailable during IDE/non-host config.
    val fallbackCandidates = when {
        targetName.startsWith("linux") -> listOf("/usr/include/gtk-4.0", "/usr/local/include/gtk-4.0")
        targetName == "macosArm64" -> listOf("/opt/homebrew/include/gtk-4.0", "/usr/local/include/gtk-4.0")
        targetName == "macosX64" -> listOf("/usr/local/include/gtk-4.0", "/opt/homebrew/include/gtk-4.0")
        targetName.startsWith("mingw") -> listOf("C:/msys64/mingw64/include/gtk-4.0")
        else -> emptyList()
    }
    return fallbackCandidates.filter { File(it).isDirectory }
}

/** Preprocessor `-D` options extracted from GTK4 cflags. */
public fun Project.gtkDefineOpts(): List<String> =
    rawGtkCflags().filter { it.startsWith("-D") }

/**
 * Linker flags that bind a GTK4-consuming native binary to `libgtk-4` and its
 * required transitive libraries. Because `kotlin.mpp.enableCInteropCommonization`
 * stops library cinterop `linkerOpts` from propagating to executables/tests,
 * consuming modules apply this directly on their binary/test link steps.
 */
public fun Project.gtkLinkerOpts(targetName: String): List<String> = buildList {
    val rawLibs = rawGtkLibs()
    val libDir = runPkgConfig("--variable=libdir", "gtk4")

    if (rawLibs.isNotEmpty()) {
        for (token in rawLibs) {
            if (token.startsWith("-L") || token.startsWith("-l")) {
                add(token)
            }
        }
    } else {
        add("-lgtk-4")
    }

    if (!libDir.isNullOrBlank()) {
        val flag = "-L$libDir"
        if (flag !in this) add(0, flag)
    }

    when {
        targetName.startsWith("linux") -> {
            // Kotlin/Native's bundled ld.lld runs against its own sysroot; ensure
            // system libdir is searchable and unresolved transitive shlib symbols
            // inside system shared libraries don't abort the link.
            if ("-L/usr/lib" !in this && File("/usr/lib").isDirectory) add("-L/usr/lib")
            if ("-L/usr/lib64" !in this && File("/usr/lib64").isDirectory) add("-L/usr/lib64")
            add("--allow-shlib-undefined")
            if (!libDir.isNullOrBlank() && libDir != "/usr/lib" && libDir != "/usr/lib64") {
                addAll(listOf("-rpath", libDir))
            }
        }
        targetName.startsWith("macos") -> {
            if (!libDir.isNullOrBlank()) {
                addAll(listOf("-rpath", libDir))
            }
        }
        targetName.startsWith("mingw") -> Unit
    }
}
