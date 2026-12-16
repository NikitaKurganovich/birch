package dev.babananick.birch.resources.gradle

import java.io.File
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.attributes.Attribute
import org.gradle.api.file.Directory
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.provider.Provider

/** Gradle plugin `dev.babananick.birch.resources`; KMP generated sources + native platform resource transport. */
class BirchResourcesPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("birchResources", BirchResourcesExtension::class.java)
        extension.packageName.convention(project.provider { defaultPackageName(project) })
        extension.objectName.convention("Res")
        extension.sourceSet.convention("commonMain")
        extension.fallbackLocale.convention("en")
        extension.visibility.convention("public")
        extension.autoAddDependencies.convention(true)
        extension.runtimeVersion.convention(BirchResourcesPluginCoordinates.VERSION)
        extension.web.localizationMode.convention("hybrid")
        extension.web.inlineLocales.convention(emptyList())
        extension.web.inlineThresholdKb.convention(24)
        extension.web.emitTypeScriptFacade.convention(true)
        extension.apple.emitSwiftFacade.convention(true)
        extension.apple.bundleName.convention(defaultAppleBundleName(project))
        extension.apple.minDeploymentTarget.convention("15.0")
        extension.desktop.packagingMode.convention("auto")
        extension.desktop.emitGResource.convention(true)
        extension.desktop.emitCHeader.convention(true)

        val inputDir: Provider<Directory> = extension.sourceSet.map { sourceSet ->
            project.layout.projectDirectory.dir("src/$sourceSet/birchResources")
        }
        val generate = project.tasks.register("generateBirchResources", GenerateBirchResourcesTask::class.java) { task ->
            task.group = "birch resources"
            task.description = "Generate Birch localized Res catalog + descriptors from src/<sourceSet>/birchResources/values*."
            task.inputDir.set(inputDir)
            task.outputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/kotlin")
            })
            task.catalogExpectOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/kotlinCatalogExpect")
            })
            task.catalogDataOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/kotlinCatalogData")
            })
            task.androidCatalogDataOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/androidCatalogData")
            })
            task.iosCatalogDataOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/iosCatalogData")
            })
            task.desktopCatalogDataOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/desktopCatalogData")
            })
            task.jvmCatalogDataOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/jvmCatalogData")
            })
            task.packageName.set(extension.packageName)
            task.objectName.set(extension.objectName)
            task.fallbackLocale.set(extension.fallbackLocale)
            task.visibility.set(extension.visibility)
            task.androidResourcesEnabled.convention(false)
        }

        registerWebEmitter(project, extension, inputDir)
        registerAppleEmitter(project, extension, inputDir)
        registerDesktopEmitter(project, extension, inputDir)
        registerRuntimeDependencies(project, extension)

        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            BirchResourcesKmpWiring.wireKmp(project, extension, inputDir, generate)
        }

        fun registerAndroid() {
            BirchResourcesAndroid.register(
                project,
                inputDir,
                extension.sourceSet,
                extension.fallbackLocale,
                generate,
            )
        }
        project.plugins.withId("com.android.library") { registerAndroid() }
        project.plugins.withId("com.android.application") { registerAndroid() }
        project.plugins.withId("com.android.kotlin.multiplatform.library") { registerAndroid() }
        project.plugins.withId("org.jetbrains.kotlin.jvm") {
            if (!project.plugins.hasPlugin("org.jetbrains.kotlin.multiplatform")) {
                BirchResourcesJvmWiring.wireJvm(project, generate)
            }
        }
    }

    /**
     * Registers the Stage 2 Web emitter and wires its outputs into the
     * `js(IR)` / `wasmJs` source sets: `birch-resources/` assets as
     * packable resources (they ship next to the bundle) and `<Res>Web.kt`
     * as web-only generated Kotlin.
     */
    private fun registerWebEmitter(
        project: Project,
        extension: BirchResourcesExtension,
        inputDir: Provider<Directory>,
    ) {
        val sourceSetProvider = extension.sourceSet
        val webGenerate = project.tasks.register("generateBirchResourcesWeb", GenerateBirchResourcesWebTask::class.java) { task ->
            task.group = "birch resources"
            task.description = "Emit the birch-resources Web distribution (CSS contract, assets, hybrid locale chunks, ESM/TS facade)."
            task.inputDir.set(inputDir)
            task.webOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/web")
            })
            task.webKotlinOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/webKotlin")
            })
            task.webCatalogDataOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/webCatalogData")
            })
            task.packageName.set(extension.packageName)
            task.objectName.set(extension.objectName)
            task.fallbackLocale.set(extension.fallbackLocale)
            task.visibility.set(extension.visibility)
            task.localizationMode.set(extension.web.localizationMode)
            task.inlineLocales.set(extension.web.inlineLocales)
            task.inlineThresholdKb.set(extension.web.inlineThresholdKb)
            task.emitTypeScriptFacade.set(extension.web.emitTypeScriptFacade)
        }

        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            BirchResourcesKmpWiring.wireWeb(project, extension, webGenerate)
        }
    }

    /**
     * Registers the Stage 2 Apple bundler (R5) and wires its outputs into the
     * Apple source sets: `<Res>Apple.kt` + `<BundleName>.bundle` resources
     * into `appleMain` (falling back to `iosMain`/`macosMain` or leaf Apple
     * main source sets when a custom hierarchy template omits `appleMain`),
     * and the platform conversion files into `iosMain`/`macosMain` (or leaf
     * target source sets).
     */
    private fun registerAppleEmitter(
        project: Project,
        extension: BirchResourcesExtension,
        inputDir: Provider<Directory>,
    ) {
        val appleGenerate = project.tasks.register("generateBirchResourcesApple", GenerateBirchResourcesAppleTask::class.java) { task ->
            task.group = "birch resources"
            task.description = "Emit the Apple resource bundle (.lproj strings/stringsdict, Assets.xcassets, fonts, files, BirchRes.swift)."
            task.inputDir.set(inputDir)
            task.bundleOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/appleBundle")
            })
            task.appleKotlinOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/appleKotlin")
            })
            task.iosKotlinOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/appleKotlinIos")
            })
            task.macosKotlinOutputDir.set(extension.sourceSet.flatMap { sourceSet ->
                project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/appleKotlinMacos")
            })
            task.swiftOutputDir.set(extension.apple.swiftOutputDir)
            task.packageName.set(extension.packageName)
            task.objectName.set(extension.objectName)
            task.fallbackLocale.set(extension.fallbackLocale)
            task.visibility.set(extension.visibility)
            task.bundleName.set(extension.apple.bundleName)
            task.emitSwiftFacade.set(extension.apple.emitSwiftFacade)
            task.minDeploymentTarget.set(extension.apple.minDeploymentTarget)
        }

        fun registerPlatformBundle(
            suffix: String,
            platform: String,
            scratchName: String,
            root: Provider<Directory>,
        ): org.gradle.api.tasks.TaskProvider<*> = if (isMacOsHost()) {
            project.tasks.register(
                "compileBirchResourcesAppleAssets$suffix",
                CompileBirchResourcesAppleAssetsTask::class.java,
            ) { task ->
                task.group = "birch resources"
                task.description = "Compile Assets.xcassets for $platform via xcrun actool (macOS hosts only)."
                task.inputBundleDir.set(appleGenerate.flatMap { it.bundleOutputDir })
                task.outputBundleDir.set(root)
                task.platform.set(platform)
                task.minDeploymentTarget.set(extension.apple.minDeploymentTarget)
                task.scratchDir.set(project.layout.buildDirectory.dir("generated/birchResources/$scratchName"))
            }
        } else {
            project.tasks.register(
                "assembleBirchResourcesAppleBundle$suffix",
                org.gradle.api.tasks.Sync::class.java,
            ) { task ->
                task.group = "birch resources"
                task.description = "Stage the generated Apple bundle for $platform."
                task.from(appleGenerate.flatMap { it.bundleOutputDir })
                task.into(root)
            }
        }

        val iosDeviceBundleFinal = extension.sourceSet.flatMap { sourceSet ->
            project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/appleBundleFinalIosDevice")
        }
        val iosSimBundleFinal = extension.sourceSet.flatMap { sourceSet ->
            project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/appleBundleFinalIosSim")
        }
        val macosBundleFinal = extension.sourceSet.flatMap { sourceSet ->
            project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/appleBundleFinalMacos")
        }
        val iosDeviceBundle = registerPlatformBundle("IosDevice", "iphoneos", "apple-actool-scratch-ios-device", iosDeviceBundleFinal)
        val iosSimBundle = registerPlatformBundle("IosSim", "iphonesimulator", "apple-actool-scratch-ios-simulator", iosSimBundleFinal)
        val macosBundle = registerPlatformBundle("Macos", "macosx", "apple-actool-scratch-macos", macosBundleFinal)

        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            BirchResourcesKmpWiring.wireApple(project, appleGenerate, iosDeviceBundle, iosSimBundle, macosBundle)
        }
    }

    /** Registers debug/external and release/embedded native desktop distributions, cross-module staging, and link-time C/GResource compilation. */
    private fun registerDesktopEmitter(
        project: Project,
        extension: BirchResourcesExtension,
        inputDir: Provider<Directory>,
    ) {
        val moduleName = project.name
        val gresourceEnabled = extension.desktop.emitGResource.map { it && findExecutable("glib-compile-resources") != null && findExecutable("pkg-config") != null }
        fun librarySearchPath(packageName: String): String? = try {
            project.providers.exec { it.commandLine("pkg-config", "--variable=libdir", packageName) }
                .standardOutput.asText.get().trim().takeIf { it.isNotEmpty() }
        } catch (_: Exception) { null }

        lateinit var generateExternalTask: org.gradle.api.tasks.TaskProvider<GenerateBirchResourcesDesktopTask>
        lateinit var compileExternalTask: org.gradle.api.tasks.TaskProvider<CompileBirchResourcesDesktopTask>

        fun registerVariant(suffix: String, mode: String, release: Boolean) {
            val output = project.layout.buildDirectory.dir("generated/birchResources/desktop/$suffix")
            val generate = project.tasks.register("generateBirchResourcesDesktop${suffix.replaceFirstChar { it.uppercase() }}", GenerateBirchResourcesDesktopTask::class.java) { task ->
                task.group = "birch resources"
                task.description = "Emit $mode native desktop resources, GTK CSS/GResource inputs, and the C facade."
                task.inputDir.set(inputDir)
                task.outputDir.set(output)
                task.packageName.set(extension.packageName)
                task.moduleName.set(moduleName)
                task.fallbackLocale.set(extension.fallbackLocale)
                task.packagingMode.set(extension.desktop.packagingMode.map { if (it == "auto") mode else it })
                task.emitGResource.set(gresourceEnabled)
                task.emitCHeader.set(extension.desktop.emitCHeader)
            }
            val compiled = project.layout.buildDirectory.dir("generated/birchResources/desktopCompiled/$suffix")
            val compile = project.tasks.register("compileBirchResourcesDesktop${suffix.replaceFirstChar { it.uppercase() }}", CompileBirchResourcesDesktopTask::class.java) { task ->
                task.group = "birch resources"
                task.inputDir.set(output)
                task.sourceResourceDir.set(inputDir)
                task.outputDir.set(compiled)
                task.workDir.set(project.layout.buildDirectory.dir("tmp/birchResourcesDesktop/$suffix"))
                task.packageName.set(extension.packageName)
                task.packagingMode.set(extension.desktop.packagingMode.map { if (it == "auto") mode else it })
                task.emitGResource.set(gresourceEnabled)
                task.compileObject.set(extension.desktop.packagingMode.map { (if (it == "auto") mode else it) == "embedded" })
                task.dependsOn(generate)
            }
            if (!release) {
                generateExternalTask = generate
                compileExternalTask = compile
            }
            project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
                BirchResourcesKmpWiring.wireDesktopVariant(
                    project = project,
                    compile = compile,
                    compiled = compiled,
                    moduleName = moduleName,
                    release = release,
                    gresourceEnabled = gresourceEnabled,
                    hostCanCompileObjectFor = ::hostCanCompileObjectFor,
                    librarySearchPath = ::librarySearchPath,
                )
            }
        }
        registerVariant("external", "external", release = false)
        registerVariant("embedded", "embedded", release = true)

        val packageOwnExternal = project.tasks.register("packageBirchResourcesDesktopExternal", StageOwnBirchDesktopResourcesTask::class.java) { task ->
            task.group = "birch resources"
            task.description = "Package this module's external desktop resources for cross-module binary staging."
            task.sourceInputDir.set(inputDir)
            task.generatedDir.set(generateExternalTask.flatMap { it.outputDir })
            task.compiledDir.set(compileExternalTask.flatMap { it.outputDir })
            task.outputDir.set(project.layout.buildDirectory.dir("generated/birchResources/desktopExternalPackaged"))
        }

        val desktopAttribute = Attribute.of("dev.babananick.birch.resources.desktop", String::class.java)
        project.configurations.create("birchDesktopResourcesElements") { conf ->
            conf.isCanBeConsumed = true
            conf.isCanBeResolved = false
            conf.attributes.attribute(desktopAttribute, "external")
            conf.outgoing.artifact(packageOwnExternal.flatMap { it.outputDir }) {
                it.builtBy(packageOwnExternal)
            }
        }
        val desktopDeps = project.configurations.create("birchDesktopResources") { conf ->
            conf.isCanBeConsumed = false
            conf.isCanBeResolved = false
        }
        val desktopDepsPath = project.configurations.create("birchDesktopResourcesPath") { conf ->
            conf.isCanBeConsumed = false
            conf.isCanBeResolved = true
            conf.extendsFrom(desktopDeps)
            conf.attributes.attribute(desktopAttribute, "external")
        }

        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            BirchResourcesKmpWiring.wireDesktopStaging(project, packageOwnExternal, desktopDepsPath)
        }
    }

    /**
     * Host `cc` produces objects for the host-matching native platform only:
     * an ELF object cannot link into a mingw (PE/COFF) binary and vice versa.
     */
    private fun hostCanCompileObjectFor(targetName: String): Boolean {
        val osName = System.getProperty("os.name")?.lowercase().orEmpty()
        val osArch = System.getProperty("os.arch")?.lowercase().orEmpty()
        val hostIsLinux = osName.contains("linux")
        val hostIsWindows = osName.contains("windows")
        val hostIsX64 = osArch == "amd64" || osArch == "x86_64"
        val hostIsArm64 = osArch == "aarch64" || osArch == "arm64"
        val archMatches = when {
            targetName.endsWith("X64") -> hostIsX64
            targetName.endsWith("Arm64") -> hostIsArm64
            else -> false
        }
        return archMatches && ((targetName.startsWith("linux") && hostIsLinux) ||
            (targetName.startsWith("mingw") && hostIsWindows))
    }

    private fun registerRuntimeDependencies(
        project: Project,
        extension: BirchResourcesExtension,
    ) {
        project.afterEvaluate {
            if (!extension.autoAddDependencies.get()) return@afterEvaluate
            val version = extension.runtimeVersion.get()
            val dependenciesToAdd = listOf("birch-resources", "birch-resources-core").mapNotNull { module ->
                when {
                    project.path == ":$module" -> null
                    project.findProject(":$module") != null ->
                        project.dependencies.project(mapOf("path" to ":$module"))
                    else -> "${BirchResourcesPluginCoordinates.GROUP}:$module:$version"
                }
            }
            if (dependenciesToAdd.isEmpty()) return@afterEvaluate

            if (project.plugins.hasPlugin("org.jetbrains.kotlin.multiplatform")) {
                BirchResourcesKmpWiring.wireRuntimeDependencies(project, extension, dependenciesToAdd)
            } else {
                val isInternal = extension.visibility.get() == "internal"
                val preferApi = !isInternal && (project.plugins.hasPlugin("com.android.library") ||
                    project.plugins.hasPlugin("java-library"))
                val configName = when {
                    preferApi && project.configurations.findByName("api") != null -> "api"
                    project.configurations.findByName("implementation") != null -> "implementation"
                    project.configurations.findByName("api") != null -> "api"
                    else -> return@afterEvaluate
                }
                for (dependency in dependenciesToAdd) {
                    project.dependencies.add(configName, dependency)
                }
            }
        }
    }

    private fun defaultPackageName(project: Project): String {
        val group = project.group.toString().trim()
        val module = project.name.replace('-', '.')
        val prefix = if (group.isEmpty()) module else "$group.$module"
        return "$prefix.resources"
    }

    private fun defaultAppleBundleName(project: Project): String =
        BirchResourcesPlugin.defaultAppleBundleName(project.name)

    /** `actool` exists only on macOS; guarded here so the task never registers elsewhere. */
    private fun isMacOsHost(): Boolean =
        System.getProperty("os.name")?.lowercase()?.contains("mac") == true

    internal companion object {
        /** `shared-ui` → `SharedUiResources` (bundle file: `SharedUiResources.bundle`). */
        @JvmStatic fun defaultAppleBundleName(moduleName: String): String {
            val parts = moduleName.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }
            val pascal = parts.joinToString("") { part ->
                part.first().uppercaseChar() + part.drop(1)
            }.ifEmpty { "Birch" }
            return (if (pascal.first().isDigit()) "_$pascal" else pascal) + "Resources"
        }
    }
}
