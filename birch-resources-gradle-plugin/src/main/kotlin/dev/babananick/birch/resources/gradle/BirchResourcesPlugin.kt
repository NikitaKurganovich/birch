package dev.babananick.birch.resources.gradle

import java.io.File
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.attributes.Attribute
import org.gradle.api.file.Directory
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.ComposeKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.Executable
import org.jetbrains.kotlin.gradle.plugin.mpp.Framework
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.gradle.plugin.mpp.resources.KotlinTargetResourcesPublication
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

/** Gradle plugin `dev.babananick.birch.resources`; KMP generated sources + native platform resource transport. */
@OptIn(ComposeKotlinGradlePluginApi::class)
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
                // Every real target needs its platform-specific media catalog
                // (R.drawable, UIImage, file paths, ...). The old condition only
                // split for web/multi-target builds, so a single Android/iOS/
                // desktop target silently received a colors-only catalog and
                // every image/font lookup threw at runtime.
                val useSplitCatalog = nonCommonTargets.isNotEmpty()
                if (!useSplitCatalog) {
                    // Explicit dir (not the task provider): the task has extra
                    // expect/actual outputs that must not leak into commonMain
                    // when the split isn't wired.
                    kotlin.sourceSets.getByName(extension.sourceSet.get())
                        .kotlin.srcDir(generate.map { it.outputDir })
                } else {
                    // Multi-target / web projects: commonMain gets the expect-shaped
                    // `Res` object and every non-test compilation gets its target-specific
                    // catalog + native mediaCatalog `actual`.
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

        val appleBundleFinal = extension.sourceSet.flatMap { sourceSet ->
            project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/appleBundleFinal")
        }
        val stageBundle = project.tasks.register("assembleBirchResourcesAppleBundle", org.gradle.api.tasks.Sync::class.java) { task ->
            task.group = "birch resources"
            task.description = "Stage the generated Apple resource bundle into its final (optionally actool-compiled) location."
            task.from(appleGenerate.map { it.bundleOutputDir })
            task.into(appleBundleFinal)
        }
        appleGenerate.configure { it.finalizedBy(stageBundle) }

        // iOS and macOS need catalog copies compiled for their own platform:
        // a single iphoneos-compiled Assets.car is not valid inside a macOS
        // framework. Each platform stages and compiles an independent bundle.
        fun bundleDirectory(root: Provider<Directory>): Provider<Directory> = root.map { directory ->
            directory.dir(BirchAppleResourcesEmitter.bundleDirectoryName(extension.apple.bundleName.get()))
        }
        fun registerPlatformBundle(
            suffix: String,
            platform: String,
            root: Provider<Directory>,
        ): org.gradle.api.tasks.TaskProvider<org.gradle.api.tasks.Sync> {
            val stage = project.tasks.register(
                "assembleBirchResourcesAppleBundle$suffix",
                org.gradle.api.tasks.Sync::class.java,
            ) { task ->
                task.group = "birch resources"
                task.description = "Stage the generated Apple bundle for $platform."
                task.from(stageBundle)
                task.into(root)
            }
            if (isMacOsHost()) {
                val actool = project.tasks.register(
                    "compileBirchResourcesAppleAssets$suffix",
                    CompileBirchResourcesAppleAssetsTask::class.java,
                ) { task ->
                    task.group = "birch resources"
                    task.description = "Compile Assets.xcassets for $platform via xcrun actool (macOS hosts only)."
                    task.bundleDir.set(bundleDirectory(root))
                    task.platform.set(platform)
                    task.minDeploymentTarget.set(extension.apple.minDeploymentTarget)
                    task.scratchDir.set(project.layout.buildDirectory.dir("generated/birchResources/apple-actool-scratch"))
                }
                stage.configure { it.finalizedBy(actool) }
            }
            return stage
        }
        val iosBundleFinal = extension.sourceSet.flatMap { sourceSet ->
            project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/appleBundleFinalIos")
        }
        val macosBundleFinal = extension.sourceSet.flatMap { sourceSet ->
            project.layout.buildDirectory.dir("generated/birchResources/$sourceSet/appleBundleFinalMacos")
        }
        val stageIosBundle = registerPlatformBundle("Ios", "iphoneos", iosBundleFinal)
        val stageMacosBundle = registerPlatformBundle("Macos", "macosx", macosBundleFinal)

        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
            project.afterEvaluate {
                val hasIos = kotlin.targets.any {
                    it.platformType == KotlinPlatformType.native && it.name.startsWith("ios", ignoreCase = true)
                }
                val hasMacos = kotlin.targets.any {
                    it.platformType == KotlinPlatformType.native && it.name.startsWith("macos", ignoreCase = true)
                }
                val iosStage = stageIosBundle.takeIf { hasIos }
                val macosStage = stageMacosBundle.takeIf { hasMacos }
                val sourceSetNames = kotlin.sourceSets.names
                val appleMainPresent = "appleMain" in sourceSetNames
                if (appleMainPresent) {
                    val appleMain = kotlin.sourceSets.getByName("appleMain")
                    appleMain.kotlin.srcDir(appleGenerate.flatMap { it.appleKotlinOutputDir })
                    wireAppleConversionSourceSets(kotlin, sourceSetNames, "ios", appleGenerate.flatMap { it.iosKotlinOutputDir }, stageBundle = iosStage)
                    wireAppleConversionSourceSets(kotlin, sourceSetNames, "macos", appleGenerate.flatMap { it.macosKotlinOutputDir }, stageBundle = macosStage)
                } else {
                    // Custom hierarchy templates may omit appleMain; give iosMain/macosMain
                    // (or leaf ios*/macos* main source sets) both ResApple + platform conversions + bundle.
                    wireAppleConversionSourceSets(
                        kotlin,
                        sourceSetNames,
                        prefix = "ios",
                        conversionDir = appleGenerate.flatMap { it.iosKotlinOutputDir },
                        stageBundle = iosStage,
                        appleBaseDir = appleGenerate.flatMap { it.appleKotlinOutputDir },
                    )
                    wireAppleConversionSourceSets(
                        kotlin,
                        sourceSetNames,
                        prefix = "macos",
                        conversionDir = appleGenerate.flatMap { it.macosKotlinOutputDir },
                        stageBundle = macosStage,
                        appleBaseDir = appleGenerate.flatMap { it.appleKotlinOutputDir },
                    )
                }
                packageAppleBundleIntoFrameworks(project, kotlin) { targetName ->
                    when {
                        targetName.startsWith("ios", ignoreCase = true) -> iosStage
                        targetName.startsWith("macos", ignoreCase = true) -> macosStage
                        else -> null
                    }
                }
            }
        }
    }

    private fun wireAppleConversionSourceSets(
        kotlin: KotlinMultiplatformExtension,
        sourceSetNames: Set<String>,
        prefix: String,
        conversionDir: Provider<Directory>,
        stageBundle: org.gradle.api.tasks.TaskProvider<org.gradle.api.tasks.Sync>?,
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
            if (stageBundle != null) sourceSet.resources.srcDir(stageBundle)
        } else {
            for (target in kotlin.targets) {
                if (target.platformType != KotlinPlatformType.native || !target.name.startsWith(prefix, ignoreCase = true)) continue
                for (compilation in target.compilations) {
                    if (compilation.name == "test" || compilation.name.endsWith("Test")) continue
                    if (appleBaseDir != null) compilation.defaultSourceSet.kotlin.srcDir(appleBaseDir)
                    compilation.defaultSourceSet.kotlin.srcDir(conversionDir)
                    if (stageBundle != null) compilation.defaultSourceSet.resources.srcDir(stageBundle)
                }
            }
        }
    }

    /**
     * Kotlin/Native ignores `resources.srcDir` for native source sets when
     * packaging framework binaries, so `<Name>.bundle` would never reach the
     * built framework. Copy the staged bundle into each framework binary's
     * output directory after its link task (the framework `NSBundle` then
     * resolves through `allFrameworks` in [BirchAppleBundleLocator]).
     */
    private fun packageAppleBundleIntoFrameworks(
        project: Project,
        kotlin: KotlinMultiplatformExtension,
        bundleForTarget: (String) -> org.gradle.api.tasks.TaskProvider<org.gradle.api.tasks.Sync>?,
    ) {
        for (target in kotlin.targets) {
            val nativeTarget = target as? KotlinNativeTarget ?: continue
            val stageBundle = bundleForTarget(nativeTarget.name) ?: continue
            for (binary in nativeTarget.binaries) {
                if (binary !is Framework) continue
                val frameworkDir = binary.outputDirectoryProperty.dir(binary.baseName + ".framework")
                val copy = project.tasks.register(
                    "packageBirchResourcesApple${target.name.replaceFirstChar { it.uppercase() }}${binary.name.replaceFirstChar { it.uppercase() }}",
                    org.gradle.api.tasks.Copy::class.java,
                ) { task ->
                    task.group = "birch resources"
                    task.description = "Package the Birch resource bundle into the ${binary.name} framework output."
                    task.from(stageBundle)
                    task.into(frameworkDir)
                }
                binary.linkTaskProvider.configure { it.finalizedBy(copy) }
            }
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
                                    listOf("fontconfig", "gio-2.0").mapNotNull(::librarySearchPath).distinct().forEach { binary.linkerOpts("-L$it") }
                                    binary.linkerOpts("-lfontconfig", "-lgio-2.0", "-lgobject-2.0", "-lglib-2.0")
                                }
                            }
                        }
                    }
                }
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
            val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
            project.afterEvaluate {
                for (target in kotlin.targets) {
                    val isDesktop = target.platformType == KotlinPlatformType.native &&
                        (target.name.startsWith("linux") || target.name.startsWith("mingw") || target.name.startsWith("macos"))
                    if (!isDesktop) continue
                    val nativeTarget = target as KotlinNativeTarget
                    for (binary in nativeTarget.binaries) {
                        if (binary !is Executable) continue
                        // Every desktop binary keeps the external `birch-resources/`
                        // distribution next to it (also in embedded release mode).
                        // The Kotlin media catalog and FileResource readers resolve
                        // filesystem paths, so dropping it made release builds see
                        // missing images, fonts, and files.
                        val includeOwnExternal = true
                        val stage = project.tasks.register(
                            "stageBirchResources${target.name.replaceFirstChar { it.uppercase() }}${binary.name.replaceFirstChar { it.uppercase() }}",
                            org.gradle.api.tasks.Sync::class.java,
                        ) { task ->
                            task.group = "birch resources"
                            task.description = "Stage Birch desktop resources next to ${binary.name} for ${target.name}."
                            task.duplicatesStrategy = DuplicatesStrategy.INCLUDE
                            task.from(desktopDepsPath)
                            if (includeOwnExternal) {
                                task.from(packageOwnExternal.flatMap { it.outputDir })
                            }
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
                val kotlin = project.extensions.getByName("kotlin") as KotlinMultiplatformExtension
                val sourceSet = kotlin.sourceSets.findByName(extension.sourceSet.get())
                    ?: kotlin.sourceSets.findByName("commonMain")
                    ?: return@afterEvaluate
                val isInternal = extension.visibility.get() == "internal"
                val configName = if (isInternal) sourceSet.implementationConfigurationName else sourceSet.apiConfigurationName
                for (dependency in dependenciesToAdd) {
                    project.dependencies.add(configName, dependency)
                }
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

private object BirchResourcesJvmWiring {
    fun wireJvm(
        project: Project,
        generate: org.gradle.api.tasks.TaskProvider<GenerateBirchResourcesTask>,
    ) {
        val kotlinJvm = project.extensions.findByName("kotlin")
            as? org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension ?: return
        kotlinJvm.sourceSets.named("main").configure { sourceSet ->
            sourceSet.kotlin.srcDir(generate.map { it.outputDir })
        }
    }
}
