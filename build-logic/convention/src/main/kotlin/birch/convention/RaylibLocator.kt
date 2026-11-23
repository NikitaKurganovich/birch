package birch.convention

import org.gradle.api.Project
import java.io.File

/**
 * Raylib install discovery shared by the modules that compile or link raylib
 * (birch-raylib's cinterop and the samples desktop entry). Explicit Gradle or
 * system properties (`birch.raylib.root`/`.include`/`.lib`) win; otherwise pick
 * the first conventional install prefix that actually has raylib headers, per
 * target OS. `BIRCH_RAYLIB_ROOT` env var is a fallback override.
 *
 * Why the linker flags live here: with `kotlin.mpp.enableCInteropCommonization`
 * enabled (needed for IDE resolution of `raylib.*` in shared native source
 * sets), a cinterop's `linkerOpts` no longer propagate from the library klib
 * to the consumer's link step — the consumer must add them itself.
 */

private fun Project.raylibProp(name: String): String? =
    providers.gradleProperty(name)
        .orElse(providers.systemProperty(name))
        .orNull

private fun hasRaylibHeader(dir: String): Boolean =
    File(dir, "include/raylib.h").isFile || File(dir, "src/raylib.h").isFile

public fun Project.raylibRoot(targetName: String): String {
    raylibProp("birch.raylib.root")?.let { return it }
    providers.environmentVariable("BIRCH_RAYLIB_ROOT").orNull?.let { return it }
    val candidates = when {
        targetName.startsWith("linux") -> listOf(
            "/home/linuxbrew/.linuxbrew", // Homebrew on Linux (this repo's dev box)
            "/usr/local",                 // /usr/local install
            "/usr",
        )

        targetName == "macosArm64" -> listOf("/opt/homebrew", "/usr/local")
        targetName == "macosX64" -> listOf("/usr/local", "/opt/homebrew")
        targetName.startsWith("mingw") -> listOf(
            "C:/raylib/raylib",                  // official raylib Windows release layout
            "C:/msys64/mingw64",                 // MSYS2 `pacman -S mingw-w64-x86_64-raylib` prefix
            "C:/msys64/mingw-w64-x86_64-raylib",
        )

        else -> listOf("/usr/local")
    }
    return candidates.firstOrNull { hasRaylibHeader(it) }
        ?: candidates.firstOrNull { File(it).isDirectory }
        ?: candidates.first()
}

public fun Project.raylibInclude(targetName: String): String {
    raylibProp("birch.raylib.include")?.let { return it }
    val root = raylibRoot(targetName)
    return when {
        File(root, "include/raylib.h").isFile -> "$root/include"
        File(root, "src/raylib.h").isFile -> "$root/src"
        else -> "$root/include"
    }
}

public fun Project.raylibLibDir(targetName: String): String {
    raylibProp("birch.raylib.lib")?.let { return it }
    val root = raylibRoot(targetName)
    return when {
        File(root, "lib").isDirectory -> "$root/lib"
        File(root, "src/libraylib.a").isFile -> "$root/src"
        else -> "$root/lib"
    }
}

/** Linker flags that bind a raylib-consuming binary to the static library. */
public fun Project.raylibLinkerOpts(targetName: String): List<String> = buildList {
    val libDir = raylibLibDir(targetName)
    add("-L$libDir")
    add("-lraylib")
    when {
        targetName.startsWith("linux") -> addAll(listOf("-rpath", libDir, "-rpath", "\$ORIGIN"))
        targetName.startsWith("macos") -> addAll(listOf("-rpath", libDir))
        targetName.startsWith("mingw") -> addAll(
            listOf("-lopengl32", "-lgdi32", "-lwinmm", "-luser32", "-lshell32"),
        )
    }
}
