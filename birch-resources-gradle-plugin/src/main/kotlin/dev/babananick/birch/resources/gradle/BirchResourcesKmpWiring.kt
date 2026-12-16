package dev.babananick.birch.resources.gradle

import java.io.File
import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Copy
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.ComposeKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.Executable
import org.jetbrains.kotlin.gradle.plugin.mpp.Framework
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.gradle.plugin.mpp.resources.KotlinTargetResourcesPublication
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

/**
 * Isolates all `org.jetbrains.kotlin.gradle.*` references away from [BirchResourcesPlugin]
 * so Gradle class decoration on pure Android/Java projects never throws `NoClassDefFoundError`
 * when KGP is absent from the buildscript classpath.
 */
@OptIn(ComposeKotlinGradlePluginApi::class)
internal object BirchResourcesKmpWiring {

    fun wireKmp(
        project: Project,
        extension: BirchResourcesExtension,
        inputDir: Provider<Directory>,
        generate: TaskProvider<GenerateBirchResourcesTask>,
    ) {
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
            val nonCommonTargets = kotlin.targets.filter {
                it.platformType != KotlinPlatformType.common
            }
            val webTargetsPresent = nonCommonTargets.any {
                it.platformType == KotlinPlatformType.js || it.platformType == KotlinPlatformType.wasm
            }
            val useSplitCatalog = nonCommonTargets.isNotEmpty()
            if (!useSplitCatalog) {
                kotlin.sourceSets.getByName(extension.sourceSet.get())
                    .kotlin.srcDir(generate.map { it.outputDir })
            } else {
                kotlin.sourceSets.getByName(extension.sourceSet.get())
                    .kotlin.srcDir(generate.map { it.catalogExpectOutputDir })
                val webGenerateTask = if (webTargetsPresent) {
                    project.tasks.named("generateBirchResourcesWeb", GenerateBirchResourcesWebTask::class.java)
                } else {
                    null
                }
                for (target in nonCommonTargets) {
                    val catalogData = when {
                        target.platformType == KotlinPlatformType.js ||
                            target.platformType == KotlinPlatformType.wasm ->
                            webGenerateTask!!.map { it.webCatalogDataOutputDir }
                        target.platformType == KotlinPlatformType.androidJvm ->
                            generate.map { it.androidCatalogDataOutputDir }
                        target.platformType == KotlinPlatformType.jvm ->
                            generate.map { it.jvmCatalogDataOutputDir }
                        target.platformType == KotlinPlatformType.native &&
                            target.name.startsWith("ios", ignoreCase = true) ->
                            generate.map { it.iosCatalogDataOutputDir }
                        target.platformType == KotlinPlatformType.native &&
                            (target.name.startsWith("linux", ignoreCase = true) ||
                                target.name.startsWith("mingw", ignoreCase = true) ||
                                target.name.startsWith("macos", ignoreCase = true)) ->
                            generate.map { it.desktopCatalogDataOutputDir }
                        else -> generate.map { it.catalogDataOutputDir }
                    }
                    for (compilation in target.compilations) {
                        if (compilation.name == "test" || compilation.name.endsWith("Test")) continue
                        compilation.defaultSourceSet.kotlin.srcDir(catalogData)
                    }
                }
            }
        }
    }

    fun wireWeb(
        project: Project,
        extension: BirchResourcesExtension,
        webGenerate: TaskProvider<GenerateBirchResourcesWebTask>,
    ) {
        val sourceSetProvider = extension.sourceSet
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
        project.afterEvaluate { sourceSetProvider.get() }
    }

    fun wireApple(
        project: Project,
        appleGenerate: TaskProvider<GenerateBirchResourcesAppleTask>,
        iosDeviceBundle: TaskProvider<*>,
        iosSimBundle: TaskProvider<*>,
        macosBundle: TaskProvider<*>,
    ) {
        val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
        project.afterEvaluate {
            val hasIos = kotlin.targets.any {
                it.platformType == KotlinPlatformType.native && it.name.startsWith("ios", ignoreCase = true)
            }
            val hasMacos = kotlin.targets.any {
                it.platformType == KotlinPlatformType.native && it.name.startsWith("macos", ignoreCase = true)
            }
            val iosBundleForSourceSets = iosDeviceBundle.takeIf { hasIos }
            val macosBundleForSourceSets = macosBundle.takeIf { hasMacos }
            val sourceSetNames = kotlin.sourceSets.names
            val appleMainPresent = "appleMain" in sourceSetNames
            if (appleMainPresent) {
                val appleMain = kotlin.sourceSets.getByName("appleMain")
                appleMain.kotlin.srcDir(appleGenerate.flatMap { it.appleKotlinOutputDir })
                wireAppleConversionSourceSets(kotlin, sourceSetNames, "ios", appleGenerate.flatMap { it.iosKotlinOutputDir }, bundleTask = iosBundleForSourceSets)
                wireAppleConversionSourceSets(kotlin, sourceSetNames, "macos", appleGenerate.flatMap { it.macosKotlinOutputDir }, bundleTask = macosBundleForSourceSets)
            } else {
                wireAppleConversionSourceSets(
                    kotlin,
                    sourceSetNames,
                    prefix = "ios",
                    conversionDir = appleGenerate.flatMap { it.iosKotlinOutputDir },
                    bundleTask = iosBundleForSourceSets,
                    appleBaseDir = appleGenerate.flatMap { it.appleKotlinOutputDir },
                )
                wireAppleConversionSourceSets(
                    kotlin,
                    sourceSetNames,
                    prefix = "macos",
                    conversionDir = appleGenerate.flatMap { it.macosKotlinOutputDir },
                    bundleTask = macosBundleForSourceSets,
                    appleBaseDir = appleGenerate.flatMap { it.appleKotlinOutputDir },
                )
            }
            packageAppleBundleIntoFrameworks(project, kotlin) { targetName ->
                when {
                    targetName.equals("iosArm64", ignoreCase = true) -> iosDeviceBundle
                    targetName.startsWith("ios", ignoreCase = true) -> iosSimBundle
                    targetName.startsWith("macos", ignoreCase = true) -> macosBundle
                    else -> null
                }
            }
        }
    }

    private fun wireAppleConversionSourceSets(
        kotlin: KotlinMultiplatformExtension,
        sourceSetNames: Set<String>,
        prefix: String,
        conversionDir: Provider<Directory>,
        bundleTask: TaskProvider<*>?,
        appleBaseDir: Provider<Directory>? = null,
    ) {
        val groupName = "${prefix}Main"
        val targetsPresent = kotlin.targets.any {
            it.platformType == KotlinPlatformType.native && it.name.startsWith(prefix, ignoreCase = true)
        }
        if (!targetsPresent) return
        if (groupName in sourceSetNames) {
            val sourceSet = kotlin.sourceSets.getByName(groupName)
            if (appleBaseDir != null) sourceSet.kotlin.srcDir(appleBaseDir)
            sourceSet.kotlin.srcDir(conversionDir)
            if (bundleTask != null) sourceSet.resources.srcDir(bundleTask)
        } else {
            for (target in kotlin.targets) {
                if (target.platformType != KotlinPlatformType.native || !target.name.startsWith(prefix, ignoreCase = true)) continue
                for (compilation in target.compilations) {
                    if (compilation.name == "test" || compilation.name.endsWith("Test")) continue
                    if (appleBaseDir != null) compilation.defaultSourceSet.kotlin.srcDir(appleBaseDir)
                    compilation.defaultSourceSet.kotlin.srcDir(conversionDir)
                    if (bundleTask != null) compilation.defaultSourceSet.resources.srcDir(bundleTask)
                }
            }
        }
    }

    private fun packageAppleBundleIntoFrameworks(
        project: Project,
        kotlin: KotlinMultiplatformExtension,
        bundleForTarget: (String) -> TaskProvider<*>?,
    ) {
        for (target in kotlin.targets) {
            val nativeTarget = target as? KotlinNativeTarget ?: continue
            val bundleTask = bundleForTarget(nativeTarget.name) ?: continue
            val isMacos = nativeTarget.name.startsWith("macos", ignoreCase = true)
            for (binary in nativeTarget.binaries) {
                if (binary !is Framework) continue
                val frameworkDir = binary.outputDirectoryProperty.dir(binary.baseName + ".framework")
                val destinationDir = if (isMacos) frameworkDir.map { it.dir("Versions/A/Resources") } else frameworkDir
                val copy = project.tasks.register(
                    "packageBirchResourcesApple${target.name.replaceFirstChar { it.uppercase() }}${binary.name.replaceFirstChar { it.uppercase() }}",
                    Copy::class.java,
                ) { task ->
                    task.group = "birch resources"
                    task.description = "Package the Birch resource bundle into the ${binary.name} framework output."
                    task.from(bundleTask)
                    task.into(destinationDir)
                }
                binary.linkTaskProvider.configure { it.finalizedBy(copy) }
            }
        }
    }

    fun wireDesktopVariant(
        project: Project,
        compile: TaskProvider<CompileBirchResourcesDesktopTask>,
        compiled: Provider<Directory>,
        moduleName: String,
        release: Boolean,
        gresourceEnabled: Provider<Boolean>,
        hostCanCompileObjectFor: (String) -> Boolean,
        librarySearchPath: (String) -> String?,
    ) {
        val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
        project.afterEvaluate {
            for (target in kotlin.targets) {
                if (target.platformType != KotlinPlatformType.native || (!target.name.startsWith("linux") && !target.name.startsWith("mingw"))) continue
                val nativeTarget = target as KotlinNativeTarget
                for (binary in nativeTarget.binaries) {
                    if ((binary.buildType == NativeBuildType.RELEASE) == release) {
                        binary.linkTaskProvider.configure { it.dependsOn(compile) }
                        val objectCompatible = hostCanCompileObjectFor(target.name)
                        val embeddedLinked = compile.get().compileObject.get() && objectCompatible
                        if (embeddedLinked) {
                            val cName = BirchDesktopResourcesEmitter.sanitize(moduleName) + "_res.o"
                            binary.linkerOpts(compiled.map { it.file(cName).asFile.absolutePath }.get())
                            if (gresourceEnabled.get()) {
                                binary.linkerOpts(compiled.map { it.file("birch-resources-gresource.o").asFile.absolutePath }.get())
                            }
                        } else if (compile.get().compileObject.get() && !objectCompatible) {
                            project.logger.warn(
                                "Birch resources: embedded desktop resources are compiled with the host toolchain, " +
                                    "which cannot produce objects for native target '${target.name}' on this host. " +
                                    "The ${binary.name} binary links without embedded resource objects.",
                            )
                        }
                        if (target.name.startsWith("linux") && gresourceEnabled.get() && embeddedLinked) {
                            listOf("fontconfig", "gio-2.0").mapNotNull(librarySearchPath).distinct().forEach { binary.linkerOpts("-L$it") }
                            binary.linkerOpts("-lfontconfig", "-lgio-2.0", "-lgobject-2.0", "-lglib-2.0")
                        }
                    }
                }
            }
        }
    }

    fun wireDesktopStaging(
        project: Project,
        packageOwnExternal: TaskProvider<StageOwnBirchDesktopResourcesTask>,
        desktopDepsPath: org.gradle.api.artifacts.Configuration,
    ) {
        val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
        project.afterEvaluate {
            for (target in kotlin.targets) {
                val isDesktop = target.platformType == KotlinPlatformType.native &&
                    (target.name.startsWith("linux") || target.name.startsWith("mingw") || target.name.startsWith("macos"))
                if (!isDesktop) continue
                val nativeTarget = target as KotlinNativeTarget
                for (binary in nativeTarget.binaries) {
                    if (binary !is Executable) continue
                    val stage = project.tasks.register(
                        "stageBirchResources${target.name.replaceFirstChar { it.uppercase() }}${binary.name.replaceFirstChar { it.uppercase() }}",
                        org.gradle.api.tasks.Sync::class.java,
                    ) { task ->
                        task.group = "birch resources"
                        task.description = "Stage desktop birch-resources next to ${binary.name}."
                        task.duplicatesStrategy = org.gradle.api.file.DuplicatesStrategy.INCLUDE
                        task.from(packageOwnExternal.flatMap { it.outputDir })
                        task.from(desktopDepsPath)
                        task.into(binary.outputDirectoryProperty.dir("birch-resources"))
                    }
                    binary.linkTaskProvider.configure { it.finalizedBy(stage) }
                    val runTaskName = "run${binary.name.replaceFirstChar { it.uppercase() }}${target.name.replaceFirstChar { it.uppercase() }}"
                    project.tasks.matching { it.name == runTaskName }.configureEach {
                        it.dependsOn(stage)
                    }
                }
            }
        }
    }

    fun wireRuntimeDependencies(
        project: Project,
        extension: BirchResourcesExtension,
        dependenciesToAdd: List<Any>,
    ) {
        val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
        val sourceSet = kotlin.sourceSets.findByName(extension.sourceSet.get())
            ?: kotlin.sourceSets.findByName("commonMain")
            ?: return
        val isInternal = extension.visibility.get() == "internal"
        val configName = if (isInternal) sourceSet.implementationConfigurationName else sourceSet.apiConfigurationName
        for (dependency in dependenciesToAdd) {
            project.dependencies.add(configName, dependency)
        }
    }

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
}
