package dev.babananick.birch.resources.gradle

import java.io.File
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.tasks.Copy
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.ComposeKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.resources.KotlinTargetResourcesPublication
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

/** Gradle plugin `dev.babananick.birch.resources`; KMP generated sources + native platform resource transport. */
@OptIn(ComposeKotlinGradlePluginApi::class)
class BirchResourcesPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("birchResources", BirchResourcesExtension::class.java)
        extension.packageName.convention(defaultPackageName(project))
        extension.objectName.convention("Res")
        extension.sourceSet.convention("commonMain")
        extension.fallbackLocale.convention("en")
        extension.visibility.convention("public")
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
            task.packageName.set(extension.packageName)
            task.objectName.set(extension.objectName)
            task.fallbackLocale.set(extension.fallbackLocale)
            task.visibility.set(extension.visibility)
        }

        registerWebEmitter(project, extension, inputDir)
        registerAppleEmitter(project, extension, inputDir)
        registerDesktopEmitter(project, extension, inputDir)

        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
            val resourcesPublication = project.extensions.getExtraProperties().get(KotlinTargetResourcesPublication.EXTENSION_NAME)
                as KotlinTargetResourcesPublication
            val emptyResourceRoot = project.layout.buildDirectory.dir("generated/birchResources/empty").map { it.asFile }
            val sourceResourceRoot = inputDir.map { it.asFile }
            val relativePlacement: Provider<File> = extension.packageName.map { packageName ->
                File("birch-resources", packageName.replace('.', File.separatorChar))
            }

            kotlin.targets.all { target ->
                if (target !is KotlinJvmTarget) return@all
                if (!resourcesPublication.canPublishResources(target)) return@all
                resourcesPublication.publishResourcesAsKotlinComponent(
                    target,
                    { sourceSet ->
                        if (sourceSet.name == extension.sourceSet.get()) {
                            KotlinTargetResourcesPublication.ResourceRoot(sourceResourceRoot, emptyList(), emptyList())
                        } else {
                            KotlinTargetResourcesPublication.ResourceRoot(emptyResourceRoot, emptyList(), emptyList())
                        }
                    },
                    relativePlacement,
                )
            }

            project.afterEvaluate {
                kotlin.sourceSets.getByName(extension.sourceSet.get()).kotlin.srcDir(generate)
            }

            project.rootProject.gradle.projectsEvaluated {
                for (target in kotlin.targets.filterIsInstance<KotlinJvmTarget>()) {
                    val processResourcesName = target.name + "ProcessResources"
                    val processResources = project.tasks.findByName(processResourcesName)
                    if (processResources !is Copy) continue
                    for (dependencyProject in transitiveProjectDependencies(project)) {
                        if (!dependencyProject.plugins.hasPlugin("dev.babananick.birch.resources")) continue
                        if (dependencyProject.tasks.findByName(processResourcesName) == null) continue
                        processResources.from(dependencyProject.tasks.named(processResourcesName))
                    }
                }
            }
        }

        fun registerAndroid(registerIdeSourceDirs: Boolean) {
            BirchResourcesAndroid.register(
                project,
                inputDir,
                extension.sourceSet,
                extension.fallbackLocale,
                registerIdeSourceDirs,
            )
        }
        project.plugins.withId("com.android.library") { registerAndroid(true) }
        project.plugins.withId("com.android.application") { registerAndroid(true) }
        project.plugins.withId("com.android.kotlin.multiplatform.library") { registerAndroid(false) }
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
            task.packageName.set(extension.packageName)
            task.objectName.set(extension.objectName)
            task.fallbackLocale.set(extension.fallbackLocale)
            task.localizationMode.set(extension.web.localizationMode)
            task.inlineLocales.set(extension.web.inlineLocales)
            task.inlineThresholdKb.set(extension.web.inlineThresholdKb)
            task.emitTypeScriptFacade.set(extension.web.emitTypeScriptFacade)
        }

        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
            project.afterEvaluate {
                val webSourceSets = webTargetSourceSets(kotlin)
                if (webSourceSets.isEmpty()) return@afterEvaluate
                for (name in webSourceSets) {
                    val sourceSet = kotlin.sourceSets.getByName(name)
                    sourceSet.kotlin.srcDir(webGenerate.map { it.webKotlinOutputDir })
                    sourceSet.resources.srcDir(webGenerate.map { it.webOutputDir })
                }
            }
            // Touch the provider so the task wiring participates even when the
            // consumer only reads the extension (keeps lazy resolution honest).
            project.afterEvaluate { sourceSetProvider.get() }
        }
    }

    /**
     * Registers the Stage 2 Apple bundler (R5) and wires its outputs into the
     * Apple source sets: `<Res>Apple.kt` + `<BundleName>.bundle` resources
     * into `appleMain` (falling back to `iosMain`/`macosMain` when a custom
     * hierarchy template has no `appleMain`), and the platform conversion
     * files into `iosMain` / `macosMain` when those exist. On macOS hosts the
     * generator is finalized by `compileBirchResourcesAppleAssets`
     * (`xcrun actool` → `Assets.car`); on Linux/Windows the raw
     * `Assets.xcassets` ships untouched so klib builds need no Xcode.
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
            task.bundleName.set(extension.apple.bundleName)
            task.emitSwiftFacade.set(extension.apple.emitSwiftFacade)
            task.minDeploymentTarget.set(extension.apple.minDeploymentTarget)
        }

        var actoolTask: org.gradle.api.tasks.TaskProvider<CompileBirchResourcesAppleAssetsTask>? = null
        if (isMacOsHost()) {
            actoolTask = project.tasks.register("compileBirchResourcesAppleAssets", CompileBirchResourcesAppleAssetsTask::class.java) { task ->
                task.group = "birch resources"
                task.description = "Compile the staged Assets.xcassets into Assets.car via xcrun actool (macOS hosts only)."
                task.bundleDir.set(appleGenerate.flatMap { it.bundleOutputDir })
                task.minDeploymentTarget.set(extension.apple.minDeploymentTarget)
                task.scratchDir.set(project.layout.buildDirectory.dir("generated/birchResources/apple-actool-scratch"))
            }
            appleGenerate.configure { it.finalizedBy(actoolTask) }
        }

        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
            project.afterEvaluate {
                // actool compiles once per host build; prefer the iOS platform when any
                // iOS target exists (universal assets in the car work for both device
                // and simulator), otherwise the macOS platform.
                if (actoolTask != null) {
                    val hasIos = kotlin.targets.names.any { it.startsWith("ios", ignoreCase = true) }
                    actoolTask.get().platform.set(if (hasIos) "iphoneos" else "macosx")
                }
                val sourceSetNames = kotlin.sourceSets.names
                val appleMainPresent = "appleMain" in sourceSetNames
                for (name in sourceSetNames) {
                    val sourceSet = kotlin.sourceSets.getByName(name)
                    when (name) {
                        "appleMain" -> {
                            sourceSet.kotlin.srcDir(appleGenerate.map { it.appleKotlinOutputDir })
                            sourceSet.resources.srcDir(appleGenerate.map { it.bundleOutputDir })
                        }
                        // Custom hierarchy templates may lack appleMain; then the bundle
                        // rides per-platform source sets instead (no duplication).
                        "iosMain" -> {
                            sourceSet.kotlin.srcDir(appleGenerate.map { it.iosKotlinOutputDir })
                            if (!appleMainPresent) sourceSet.resources.srcDir(appleGenerate.map { it.bundleOutputDir })
                        }
                        "macosMain" -> {
                            sourceSet.kotlin.srcDir(appleGenerate.map { it.macosKotlinOutputDir })
                            if (!appleMainPresent) sourceSet.resources.srcDir(appleGenerate.map { it.bundleOutputDir })
                        }
                    }
                }
            }
        }
    }

    /** Registers debug/external and release/embedded native desktop distributions and link-time C/GResource compilation. */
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
            project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
                val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
                project.afterEvaluate {
                    for (target in kotlin.targets) {
                        if (target.platformType.name != "native" || (!target.name.startsWith("linux") && !target.name.startsWith("mingw"))) continue
                        val nativeTarget = target as org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
                        for (binary in nativeTarget.binaries) {
                            if ((binary.buildType == org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType.RELEASE) == release) {
                                binary.linkTaskProvider.configure { it.dependsOn(compile) }
                                val cName = BirchDesktopResourcesEmitter.sanitize(moduleName) + "_res.o"
                                binary.linkerOpts(compiled.map { it.file(cName).asFile.absolutePath }.get())
                                if (release && gresourceEnabled.get()) {
                                    binary.linkerOpts(compiled.map { it.file("birch-resources-gresource.o").asFile.absolutePath }.get())
                                }
                                if (target.name.startsWith("linux") && gresourceEnabled.get()) {
                                    listOf("fontconfig", "gio-2.0").mapNotNull(::librarySearchPath).distinct().forEach { binary.linkerOpts("-L$it") }
                                    binary.linkerOpts("-lfontconfig", "-lgio-2.0", "-lgobject-2.0", "-lglib-2.0")
                                }
                                if (!release) {
                                    val stage = project.tasks.register(
                                        "stageBirchResources${target.name.replaceFirstChar { it.uppercase() }}${binary.name.replaceFirstChar { it.uppercase() }}",
                                        org.gradle.api.tasks.Sync::class.java,
                                    ) { task ->
                                        task.from(output) { it.exclude("*.c", "*.h", "*.gresource.xml") }
                                        task.from(compiled) { it.include("*.gresource") }
                                        task.into(binary.outputDirectoryProperty.dir("birch-resources"))
                                        task.dependsOn(compile)
                                    }
                                    binary.linkTaskProvider.configure { it.finalizedBy(stage) }
                                }
                            }
                        }
                    }
                }
            }
        }
        registerVariant("external", "external", release = false)
        registerVariant("embedded", "embedded", release = true)
    }

    /**
     * Web target main source sets to wire. Prefers an existing shared
     * `webMain` (custom hierarchy templates); otherwise registers into
     * `jsMain` and `wasmJsMain` directly (each compilation sees one copy).
     */
    private fun webTargetSourceSets(kotlin: KotlinMultiplatformExtension): List<String> {
        val targetNames = kotlin.targets.names
        val hasJs = "js" in targetNames
        val hasWasmJs = "wasmJs" in targetNames
        if (!hasJs && !hasWasmJs) return emptyList()
        val existing = kotlin.sourceSets.names
        return when {
            "webMain" in existing -> listOf("webMain")
            else -> buildList {
                if (hasJs && "jsMain" in existing) add("jsMain")
                if (hasWasmJs && "wasmJsMain" in existing) add("wasmJsMain")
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


private fun transitiveProjectDependencies(project: Project, visited: MutableSet<Project> = mutableSetOf()): Set<Project> {
    if (project in visited) return emptySet()
    visited += project
    val result = mutableSetOf<Project>()
    for (configuration in project.configurations) {
        for (dependency in configuration.dependencies.withType(ProjectDependency::class.java)) {
            val dependencyProject = project.rootProject.project(dependency.path)
            if (dependencyProject == project || !result.add(dependencyProject)) continue
            result += transitiveProjectDependencies(dependencyProject, visited)
        }
    }
    return result
}
