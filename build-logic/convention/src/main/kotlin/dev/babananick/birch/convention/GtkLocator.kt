package dev.babananick.birch.convention

import org.gradle.api.Project
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.process.ExecOperations
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.konan.target.HostManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import javax.inject.Inject

internal abstract class PkgConfigValueSource : ValueSource<String, PkgConfigValueSource.Parameters> {
    interface Parameters : ValueSourceParameters {
        val candidates: ListProperty<String>
        val args: ListProperty<String>
    }

    @get:Inject
    abstract val execOperations: ExecOperations

    override fun obtain(): String? {
        val argList = parameters.args.get()
        for (candidate in parameters.candidates.get()) {
            if (File(candidate).isAbsolute && !File(candidate).isFile) continue
            val stdout = ByteArrayOutputStream()
            val result = runCatching {
                execOperations.exec {
                    executable = candidate
                    args(argList)
                    standardOutput = stdout
                    errorOutput = OutputStream.nullOutputStream()
                    isIgnoreExitValue = true
                }
            }.getOrNull() ?: continue
            if (result.exitValue == 0) {
                val text = stdout.toString(Charsets.UTF_8).trim()
                if (text.isNotEmpty()) return text
            }
        }
        return null
    }
}

/**
 * GTK4 header, define, and linker-flag discovery for `birch-gtk` and consumers
 * such as `example-gtk`.
 *
 * Overrides (checked in order):
 *  1. Gradle / system properties: `birch.gtk.cflags`, `birch.gtk.libs`, `birch.gtk.pkgConfig`
 *  2. Environment variables: `BIRCH_GTK_CFLAGS`, `BIRCH_GTK_LIBS`, `BIRCH_GTK_PKG_CONFIG`
 *  3. `pkg-config --cflags gtk4` / `pkg-config --libs gtk4` / `pkg-config --variable=libdir gtk4`
 */
private val MINGW_SYSTEM_LIBS = setOf(
    "gdi32",
    "user32",
    "kernel32",
    "ole32",
    "uuid",
    "imm32",
    "winmm",
    "dwmapi",
    "usp10",
    "comdlg32",
    "shell32",
    "advapi32",
    "ws2_32",
    "shlwapi",
    "dwrite",
    "d2d1",
    "crypt32",
    "secur32",
    "bcrypt",
    "ntdll",
    "m",
    "pthread",
)

private fun normalizePath(path: String): String =
    path.replace('\\', '/').trimEnd('/')

private fun Project.gtkProp(name: String): String? =
    providers.gradleProperty(name)
        .orElse(providers.systemProperty(name))
        .orNull

private fun Project.pkgConfigCandidates(): List<String> {
    val explicit = gtkProp("birch.gtk.pkgConfig")
        ?: providers.environmentVariable("BIRCH_GTK_PKG_CONFIG").orNull
    if (!explicit.isNullOrBlank()) return listOf(explicit)

    val osName = providers.systemProperty("os.name").orNull.orEmpty().lowercase()
    return buildList {
        add("pkg-config")
        when {
            osName.contains("windows") -> {
                add("C:/msys64/ucrt64/bin/pkg-config.exe")
                add("C:/msys64/ucrt64/bin/pkgconf.exe")
                add("C:/msys64/mingw64/bin/pkg-config.exe")
                add("C:/msys64/mingw64/bin/pkgconf.exe")
            }
            osName.contains("mac") || osName.contains("darwin") -> {
                add("/opt/homebrew/bin/pkg-config")
                add("/usr/local/bin/pkg-config")
            }
        }
    }
}

private fun Project.runPkgConfig(vararg args: String): String? {
    val candidates = pkgConfigCandidates()
    val argList = args.toList()
    return providers.of(PkgConfigValueSource::class.java) {
        parameters.candidates.set(candidates)
        parameters.args.set(argList)
    }.orNull
}

/** Returns true when [target] matches the current build host OS/architecture. */
public fun isHostNativeTarget(target: KotlinNativeTarget): Boolean =
    target.konanTarget == HostManager.hostOrNull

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
 * `pkg-config --libs` for a module other than gtk4. The explicit
 * `birch.gtk.libs` override is deliberately not consulted: it replaces only
 * the GTK4 flag set, and these libraries are discovered independently.
 */
private fun Project.pkgConfigLibs(module: String): List<String> =
    splitFlags(runPkgConfig("--libs", module))

/**
 * Fontconfig and PangoFT2 are required by the birch-gtk font-registration
 * bridge (`FcConfig*`, `pango_fc_font_map_config_changed`) but are not part of
 * `pkg-config --libs gtk4`. ELF links tolerate the unresolved references via
 * `--allow-shlib-undefined`; Mach-O does not, so the macOS target must link
 * them explicitly.
 */
private val BIRCH_FONT_PKG_CONFIG_MODULES = listOf("fontconfig", "pangoft2")

/** Conventional Homebrew libdirs used when pkg-config cannot see them. */
private val BIRCH_MACOS_FALLBACK_LIB_DIRS = listOf("/opt/homebrew/lib", "/usr/local/lib")

private fun macosFontLibFallback(): List<String> {
    for (dir in BIRCH_MACOS_FALLBACK_LIB_DIRS) {
        val flags = mutableListOf<String>()
        if (File(dir, "libfontconfig.dylib").isFile || File(dir, "libfontconfig.1.dylib").isFile) {
            flags.add("-L$dir")
            flags.add("-lfontconfig")
        }
        if (File(dir, "libpangoft2-1.0.dylib").isFile) {
            flags.add("-lpangoft2-1.0")
        }
        if (flags.isNotEmpty()) return flags
    }
    return emptyList()
}

private fun Project.gtkIncludeRoot(): String? =
    runPkgConfig("--variable=includedir", "gtk4")?.let(::normalizePath)

private fun isMingwRootIncludeDir(path: String, includeRoot: String?): Boolean =
    (includeRoot != null && path.equals(includeRoot, ignoreCase = true)) ||
        path.endsWith("/mingw64/include", ignoreCase = true) ||
        path.endsWith("/ucrt64/include", ignoreCase = true)

/**
 * Header include directories passed to Kotlin/Native cinterop (`-I` paths only).
 * GCC-only flags such as `-mfpmath=sse`, `-msse`, or `-pthread` are intentionally
 * omitted so cinterop's Clang frontend stays portable.
 */
public fun Project.gtkIncludeDirs(targetName: String): List<String> {
    val isMingw = targetName.startsWith("mingw")
    val includeRoot = if (isMingw) gtkIncludeRoot() else null
    val fromFlags = rawGtkCflags()
        .filter { it.startsWith("-I") && it.length > 2 }
        .map { normalizePath(it.substring(2)) }
        .filterNot { isMingw && isMingwRootIncludeDir(it, includeRoot) }
    if (fromFlags.isNotEmpty()) return fromFlags

    // Conventional fallback paths if pkg-config is unavailable during IDE/non-host config.
    val fallbackCandidates = when {
        targetName.startsWith("linux") -> listOf("/usr/include/gtk-4.0", "/usr/local/include/gtk-4.0")
        targetName == "macosArm64" -> listOf("/opt/homebrew/include/gtk-4.0", "/usr/local/include/gtk-4.0")
        targetName == "macosX64" -> listOf("/usr/local/include/gtk-4.0", "/opt/homebrew/include/gtk-4.0")
        targetName.startsWith("mingw") -> listOf("C:/msys64/ucrt64/include/gtk-4.0", "C:/msys64/mingw64/include/gtk-4.0")
        else -> emptyList()
    }
    return fallbackCandidates.filter { File(it).isDirectory }
}

/** Preprocessor `-D` options extracted from GTK4 cflags. */
public fun Project.gtkDefineOpts(): List<String> =
    rawGtkCflags().filter { it.startsWith("-D") }

/**
 * C compiler options passed to Kotlin/Native cinterop for `gtk4.def`.
 * On MinGW targets, enables `-mms-bitfields` to match GTK4's Win32 struct
 * layout and places bare MSYS2 include roots after the bundled sysroot via
 * `-idirafter` so MSYS2 CRT headers never shadow Kotlin/Native's sysroot.
 */
public fun Project.gtkCompilerOpts(targetName: String): List<String> = buildList {
    addAll(gtkDefineOpts())
    if (targetName.startsWith("mingw")) {
        add("-mms-bitfields")
        val includeRoot = gtkIncludeRoot()
        val seenRoots = LinkedHashSet<String>()
        val rootCandidates = buildList {
            rawGtkCflags()
                .filter { it.startsWith("-I") && it.length > 2 }
                .map { normalizePath(it.substring(2)) }
                .filterTo(this) { isMingwRootIncludeDir(it, includeRoot) }
            if (includeRoot != null) {
                add(includeRoot)
            }
        }
        for (dir in rootCandidates) {
            if (File(dir).isDirectory && seenRoots.add(dir.lowercase())) {
                add("-idirafter")
                add(dir)
            }
        }
    }
}

/**
 * Linker flags that bind a GTK4-consuming native binary to `libgtk-4` and its
 * required transitive libraries. Because `kotlin.mpp.enableCInteropCommonization`
 * stops library cinterop `linkerOpts` from propagating to executables/tests,
 * consuming modules apply this directly on their binary/test link steps.
 */
public fun Project.gtkLinkerOpts(targetName: String): List<String> = buildList {
    val rawLibs = rawGtkLibs()
    val libDir = runPkgConfig("--variable=libdir", "gtk4")?.let(::normalizePath)

    when {
        targetName.startsWith("mingw") -> {
            val searchDirs = mutableListOf<String>()
            val seenSearchDirs = LinkedHashSet<String>()
            fun addSearchDir(dir: String?) {
                if (dir.isNullOrBlank()) return
                val normalized = normalizePath(dir)
                if (normalized.isNotEmpty() && seenSearchDirs.add(normalized.lowercase())) {
                    searchDirs.add(normalized)
                }
            }
            addSearchDir(libDir)
            for (token in rawLibs) {
                if (token.startsWith("-L") && token.length > 2) {
                    addSearchDir(token.substring(2))
                }
            }

            var needsSearchDirs = false
            val resolvedFlags = mutableListOf<String>()
            if (rawLibs.isNotEmpty()) {
                for (token in rawLibs) {
                    if (!token.startsWith("-l") || token.length <= 2) continue
                    val name = token.substring(2)
                    val dllArchive = searchDirs
                        .asSequence()
                        .map { dir -> File(dir, "lib$name.dll.a") }
                        .firstOrNull { it.isFile }
                    if (dllArchive != null) {
                        val normalizedArchive = normalizePath(dllArchive.path)
                        if (normalizedArchive !in resolvedFlags) {
                            resolvedFlags.add(normalizedArchive)
                        }
                    } else {
                        resolvedFlags.add(token)
                        if (name.lowercase() !in MINGW_SYSTEM_LIBS) {
                            needsSearchDirs = true
                        }
                    }
                }
            } else {
                resolvedFlags.add("-lgtk-4")
                needsSearchDirs = true
            }

            if (needsSearchDirs) {
                for (dir in searchDirs) {
                    add("-L$dir")
                }
            }
            addAll(resolvedFlags)
        }
        else -> {
            if (rawLibs.isNotEmpty()) {
                for (token in rawLibs) {
                    if (token.startsWith("-L") || token.startsWith("-l")) {
                        add(token)
                    }
                }
            } else {
                add("-lgtk-4")
            }

            val fontLibs = if (targetName.startsWith("macos")) {
                val discovered = BIRCH_FONT_PKG_CONFIG_MODULES.flatMap { pkgConfigLibs(it) }
                discovered.ifEmpty(::macosFontLibFallback)
            } else {
                BIRCH_FONT_PKG_CONFIG_MODULES.flatMap { pkgConfigLibs(it) }
            }
            for (token in fontLibs) {
                if ((token.startsWith("-L") || token.startsWith("-l")) && token !in this) add(token)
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
                    val homebrewLib = "/opt/homebrew/lib"
                    if (File(homebrewLib).isDirectory && libDir != homebrewLib) {
                        addAll(listOf("-rpath", homebrewLib))
                    }
                }
            }
        }
    }
}
