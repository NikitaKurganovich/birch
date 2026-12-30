package dev.babananick.birch.resources.gradle

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue
import org.gradle.testkit.runner.GradleRunner
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class BirchResourcesFunctionalTest {
    private fun resolveAndroidSdkDir(): String {
        val env = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
        if (!env.isNullOrBlank()) return env
        for (candidate in listOf("local.properties", "../local.properties")) {
            val rootLocalProps = java.nio.file.Paths.get(candidate)
            if (java.nio.file.Files.isRegularFile(rootLocalProps)) {
                val props = java.util.Properties().apply { java.nio.file.Files.newInputStream(rootLocalProps).use(::load) }
                val sdkDir = props.getProperty("sdk.dir")
                if (!sdkDir.isNullOrBlank()) return sdkDir
            }
        }
        org.junit.Assume.assumeTrue("Android SDK not configured (ANDROID_HOME / ANDROID_SDK_ROOT / local.properties)", false)
        error("unreachable")
    }
    @get:Rule val temp = TemporaryFolder()

    @Test fun webStage2EmitterProducesCssAssetsChunksAndTypedFacade() {
        val projectDir = temp.newFolder("kmp-web").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"web-resources\"")
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin {
                jvm()
                js(IR) { browser() }
            }
            birchResources {
                packageName.set("com.example.web.res")
                web {
                    inlineThresholdKb.set(0)
                    inlineLocales.set(listOf("en"))
                }
            }
            """.trimIndent(),
        )
        val resources = projectDir.resolve("src/commonMain/birchResources")
        resources.resolve("values/strings.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><string name=\"app_name\">Birch</string></resources>",
        )
        resources.resolve("values-fr/strings.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><string name=\"app_name\">Bouleau</string></resources>",
        )
        resources.resolve("values/colors.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><color name=\"brand_accent\">#3D5AFE</color></resources>",
        )
        resources.resolve("values-night/colors.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><color name=\"brand_accent\">#7C93FF</color></resources>",
        )
        resources.resolve("drawable/app_logo.svg").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"24\" height=\"24\"/>",
        )
        resources.resolve("drawable-night/app_logo.svg").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"24\" height=\"24\"/>",
        )
        resources.resolve("font/inter_semibold.ttf").apply { parent.toFile().mkdirs() }.toFile().writeBytes(
            byteArrayOf(0, 1, 0, 0, 4),
        )
        resources.resolve("files/onboarding.json").apply { parent.toFile().mkdirs() }.toFile().writeText("{}")

        fun run(vararg arguments: String) = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(*arguments, "--configuration-cache", "--stacktrace")
            .build()

        run(":generateBirchResources", ":generateBirchResourcesWeb")

        val distribution = projectDir.resolve("build/generated/birchResources/commonMain/web/birch-resources")
        val css = distribution.resolve("birch-resources.css")
        assertTrue(Files.isRegularFile(css), css.toString())
        val cssText = css.toFile().readText()
        assertContains(cssText, "--res-color-brand-accent: #3D5AFE;")
        assertContains(cssText, "@media (prefers-color-scheme: dark) {")
        assertContains(cssText, "--res-color-brand-accent: #7C93FF;")
        assertContains(cssText, "@font-face {")
        assertContains(cssText, "font-family: \"inter_semibold\";")

        assertTrue(Files.isRegularFile(distribution.resolve("images/app_logo.svg")), "light image asset")
        assertTrue(Files.isRegularFile(distribution.resolve("images/night/app_logo.svg")), "dark image asset")
        assertTrue(Files.isRegularFile(distribution.resolve("fonts/inter_semibold.ttf")), "font asset")
        assertTrue(Files.isRegularFile(distribution.resolve("com/example/web/res/files/onboarding.json")), "file asset")

        // inlineThresholdKb=0 + inlineLocales=[en]: base inlined, fr shipped as a chunk.
        val chunk = distribution.resolve("com/example/web/res/locales/fr.json")
        assertTrue(Files.isRegularFile(chunk), chunk.toString())
        assertContains(chunk.toFile().readText(), "\"strings\":{\"app_name\":\"Bouleau\"}")
        assertTrue(
            !Files.exists(distribution.resolve("com/example/web/res/locales/en.json")),
            "inlined base locale must not ship as a chunk",
        )

        val mjs = distribution.resolve("birch-resources.mjs")
        assertTrue(Files.isRegularFile(mjs), mjs.toString())
        val mjsText = mjs.toFile().readText()
        assertContains(mjsText, "\"app_name\":\"Birch\"")
        assertContains(mjsText, "\"fr\":\"com/example/web/res/locales/fr.json\"")
        assertContains(mjsText, "async function preloadLocale(tag)")
        assertContains(mjsText, "appName() {")
        assertContains(mjsText, "export { BirchRes };")

        val dts = distribution.resolve("birch-resources.d.ts")
        assertTrue(Files.isRegularFile(dts), dts.toString())
        assertContains(dts.toFile().readText(), "export declare const BirchRes: BirchRes;")

        val webKotlin = projectDir.resolve("build/generated/birchResources/commonMain/webKotlin/ResWeb.kt")
        assertTrue(Files.isRegularFile(webKotlin), webKotlin.toString())
        val webKotlinText = webKotlin.toFile().readText()
        assertContains(webKotlinText, "package com.example.web.res")
        assertContains(webKotlinText, "public object ResWeb : BirchWebResourcePack(")
        assertContains(webKotlinText, "\"fr\" to \"birch-resources/com/example/web/res/locales/fr.json\"")
        assertContains(webKotlinText, "\"onboarding.json\" to \"birch-resources/com/example/web/res/files/onboarding.json\"")
        assertContains(webKotlinText, "public const val stylesheetUrl: String")

        // Web targets exist: commonMain gets the expect-shaped `Res` object and
        // per-source-set catalog `actual`s, so the JS/Wasm bundle carries only
        // the inlined locales while JVM keeps everything.
        val expectKotlin = projectDir.resolve("build/generated/birchResources/commonMain/kotlinCatalogExpect/Res.kt")
        assertTrue(Files.isRegularFile(expectKotlin), expectKotlin.toString())
        val expectText = expectKotlin.toFile().readText()
        assertContains(expectText, "internal expect object ResCatalogData")
        assertContains(expectText, "val catalog: ResourceCatalog get() = ResCatalogData.catalog")
        val webData = projectDir.resolve("build/generated/birchResources/commonMain/webCatalogData/ResCatalogData.kt")
        assertTrue(Files.isRegularFile(webData), webData.toString())
        val webDataText = webData.toFile().readText()
        assertContains(webDataText, "internal actual object ResCatalogData")
        assertContains(webDataText, "\"Birch\"")
        assertTrue(!webDataText.contains("Bouleau"), "async locales must not inline into the web catalog data")
        val fullData = projectDir.resolve("build/generated/birchResources/commonMain/kotlinCatalogData/ResCatalogData.kt")
        assertTrue(Files.isRegularFile(fullData), fullData.toString())
        assertContains(fullData.toFile().readText(), "\"Bouleau\"")

        val repeated = run(":generateBirchResourcesWeb")
        assertTrue(
            repeated.output.contains("UP-TO-DATE") || repeated.output.contains("FROM-CACHE"),
            repeated.output,
        )
    }

    @Test fun appleStage2EmitterProducesLprojXcassetsSwiftAndKotlinHandles() {
        val projectDir = temp.newFolder("kmp-apple").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"apple-resources\"")
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin {
                // Apple targets exercise the appleMain/iosMain wiring on macOS CI;
                // the emitter itself is host-independent (pure JVM).
                iosArm64()
            }
            birchResources {
                packageName.set("com.example.apple.res")
                apple {
                    bundleName.set("SharedRes")
                }
            }
            """.trimIndent(),
        )
        val resources = projectDir.resolve("src/commonMain/birchResources")
        resources.resolve("values/strings.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><string name=\"app_name\">Birch</string>" +
                "<string name=\"welcome_message\">Hello, %1\$s! (%2\$d pts)</string></resources>",
        )
        resources.resolve("values-fr/strings.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><string name=\"app_name\">Bouleau</string></resources>",
        )
        resources.resolve("values/colors.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><color name=\"surface\">#FFFFFF</color></resources>",
        )
        resources.resolve("values-night/colors.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><color name=\"surface\">#121212</color></resources>",
        )
        resources.resolve("drawable/app_logo.svg").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"24\" height=\"24\"/>",
        )

        fun run(vararg arguments: String) = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(*arguments, "--configuration-cache", "--stacktrace")
            .build()

        run(":generateBirchResourcesApple")

        val bundle = projectDir.resolve("build/generated/birchResources/commonMain/appleBundle/SharedRes.bundle")
        assertTrue(Files.isDirectory(bundle), bundle.toString())

        val strings = bundle.resolve("en.lproj/Localizable.strings")
        assertTrue(Files.isRegularFile(strings), strings.toString())
        val stringsText = strings.toFile().readText()
        assertContains(stringsText, "\"app_name\" = \"Birch\";")
        assertContains(stringsText, "\"welcome_message\" = \"Hello, %1\$@! (%2\$lld pts)\";")
        assertContains(bundle.resolve("fr.lproj/Localizable.strings").toFile().readText(), "\"app_name\" = \"Bouleau\";")

        val manifest = bundle.resolve("birch-resources.json")
        assertContains(manifest.toFile().readText(), "\"bundleName\":\"SharedRes\"")

        val colorset = bundle.resolve("Assets.xcassets/Colors/surface.colorset/Contents.json")
        assertTrue(Files.isRegularFile(colorset), colorset.toString())
        val colorsetText = colorset.toFile().readText()
        assertContains(colorsetText, "\"value\" : \"dark\"")
        assertContains(colorsetText, "\"red\" : \"0.070588\"") // #121212 → 0x12/255
        val imageset = bundle.resolve("Assets.xcassets/Images/app_logo.imageset")
        assertContains(imageset.resolve("Contents.json").toFile().readText(), "\"preserves-vector-representation\" : true")
        assertTrue(Files.isRegularFile(imageset.resolve("app_logo.svg")), "imageset ships the vector file")

        val swift = bundle.resolve("BirchRes.swift")
        assertTrue(Files.isRegularFile(swift), swift.toString())
        val swiftText = swift.toFile().readText()
        assertContains(swiftText, "public enum SharedResRes {")
        assertContains(swiftText, "String(format: template, arguments: [arg1, arg2] as [CVarArg])")

        val appleKotlin = projectDir.resolve("build/generated/birchResources/commonMain/appleKotlin/ResApple.kt")
        assertTrue(Files.isRegularFile(appleKotlin), appleKotlin.toString())
        val appleKotlinText = appleKotlin.toFile().readText()
        assertContains(appleKotlinText, "package com.example.apple.res")
        assertContains(appleKotlinText, "public object ResApple : BirchAppleResourcePack(")
        assertContains(appleKotlinText, "resourceBundleName = \"SharedRes\"")
        assertTrue(Files.isRegularFile(projectDir.resolve("build/generated/birchResources/commonMain/appleKotlinIos/ResAppleIos.kt")))
        assertTrue(Files.isRegularFile(projectDir.resolve("build/generated/birchResources/commonMain/appleKotlinMacos/ResAppleMacos.kt")))

        val repeated = run(":generateBirchResourcesApple")
        assertTrue(
            repeated.output.contains("UP-TO-DATE") || repeated.output.contains("FROM-CACHE"),
            repeated.output,
        )
    }

    @Test fun appleCustomHierarchyWithoutAppleMainWiresIosMain() {
        val projectDir = temp.newFolder("kmp-apple-custom-hierarchy").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"apple-custom-hierarchy\"")
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin {
                @OptIn(ExperimentalKotlinGradlePluginApi::class)
                applyHierarchyTemplate {
                    common {
                        withCompilations { true }
                        group("ios") { withIos() }
                    }
                }
                iosArm64()
                iosSimulatorArm64()
            }
            birchResources {
                packageName.set("com.example.custom.apple")
                apple { bundleName.set("CustomRes") }
            }
            tasks.register("verifyWiring") {
                doLast {
                    val iosMain = kotlin.sourceSets.getByName("iosMain")
                    val kotlinPaths = iosMain.kotlin.srcDirs.map { it.path }
                    val resPaths = iosMain.resources.srcDirs.map { it.path }
                    check(kotlinPaths.any { it.endsWith("appleKotlin") }) { "missing appleKotlin: " + kotlinPaths }
                    check(kotlinPaths.any { it.endsWith("appleKotlinIos") }) { "missing appleKotlinIos: " + kotlinPaths }
                    check(resPaths.any { it.endsWith("appleBundleFinalIosDevice") }) { "missing appleBundleFinalIosDevice: " + resPaths }
                }
            }
            """.trimIndent(),
        )
        val resources = projectDir.resolve("src/commonMain/birchResources")
        resources.resolve("values/strings.xml").apply { parent.toFile().mkdirs() }.toFile().writeText("<resources><string name=\"app_name\">Birch</string></resources>")
        val result = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":verifyWiring", "--stacktrace")
            .build()
        assertTrue(result.output.contains("BUILD SUCCESSFUL"), result.output)
    }

    @Test fun jvmClasspathPackagingIncrementalAndConfigurationCache() {
        val projectDir = temp.newFolder("kmp-jvm").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"resources-demo\"")
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin { jvm() }
            birchResources { packageName.set("com.example.res") }
            """.trimIndent(),
        )
        val resources = projectDir.resolve("src/commonMain/birchResources/values/strings.xml")
        resources.parent.toFile().mkdirs()
        resources.toFile().writeText("<resources><string name=\"app_name\">Birch</string></resources>")

        fun run(vararg arguments: String) = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(*arguments, "--configuration-cache", "--stacktrace")
            .build()

        run(":jvmProcessResources")
        val packaged = projectDir.resolve("build/processedResources/jvm/main/birch-resources/com/example/res/values/strings.xml")
        assertTrue(Files.isRegularFile(packaged), packaged.toString())
        assertTrue(packaged.toFile().readText().contains("app_name"))

        val repeated = run(":jvmProcessResources")
        assertTrue(repeated.output.contains("Reusing configuration cache") || repeated.output.contains("Configuration cache entry reused"))
        val incremental = run(":jvmProcessResources")
        assertTrue(incremental.output.contains("UP-TO-DATE") || incremental.output.contains("FROM-CACHE"), incremental.output)
    }
    @Test fun projectWithoutResourcesDirectoryStillGeneratesEmptyCatalog() {
        val projectDir = temp.newFolder("empty").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"empty\"")
        projectDir.resolve("build.gradle.kts").toFile().writeText("plugins { id(\"dev.babananick.birch.resources\") }")
        GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":generateBirchResources")
            .build()
        assertTrue(projectDir.resolve("build/generated/birchResources/commonMain/kotlin/Res.kt").toFile().isFile)
    }

    @Test fun cacheableStage1OutputsAreRelocatableAcrossCheckouts() {
        val cacheDir = temp.newFolder("shared-build-cache").toPath()
        fun checkout(name: String): java.nio.file.Path {
            val projectDir = temp.newFolder(name).toPath()
            val cacheLocation = cacheDir.toAbsolutePath().toString().replace("\\", "/")
            projectDir.resolve("settings.gradle.kts").toFile().writeText(
                """
                rootProject.name = "cache-relocation"
                buildCache { local { directory = File("$cacheLocation") } }
                """.trimIndent(),
            )
            projectDir.resolve("build.gradle.kts").toFile().writeText(
                """
                plugins { id("dev.babananick.birch.resources") }
                birchResources { packageName.set("com.example.cache") }
                """.trimIndent(),
            )
            val resources = projectDir.resolve("src/commonMain/birchResources/values/strings.xml")
            resources.parent.toFile().mkdirs()
            resources.toFile().writeText("<resources><string name=\"app_name\">Birch</string></resources>")
            return projectDir
        }

        fun generate(projectDir: java.nio.file.Path, vararg arguments: String) = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":generateBirchResources", "--build-cache", *arguments)
            .build()

        val first = checkout("checkout-a")
        generate(first)
        val second = checkout("checkout-b")
        val result = generate(second)
        assertTrue(result.output.contains(":generateBirchResources FROM-CACHE"), result.output)
        assertTrue(second.resolve("build/generated/birchResources/commonMain/kotlin/Res.kt").toFile().readText().contains("app_name"))
    }

    @Test fun jvmMultiModuleTransitiveResourceAggregation() {
        val projectDir = temp.newFolder("multi-module").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText(
            """
            rootProject.name = "multi-module"
            include(":feature")
            include(":app")
            """.trimIndent(),
        )
        projectDir.resolve("build.gradle.kts").toFile().writeText("allprojects { repositories { mavenCentral() } }")

        val featureDir = projectDir.resolve("feature")
        featureDir.toFile().mkdirs()
        featureDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins { kotlin("multiplatform"); id("dev.babananick.birch.resources") }
            kotlin { jvm() }
            birchResources { packageName.set("com.example.feature") }
            """.trimIndent(),
        )
        val featureResource = featureDir.resolve("src/commonMain/birchResources/values/strings.xml")
        featureResource.parent.toFile().mkdirs()
        featureResource.toFile().writeText("<resources><string name=\"feature_name\">Feature</string></resources>")

        val appDir = projectDir.resolve("app")
        appDir.toFile().mkdirs()
        appDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins { kotlin("multiplatform"); id("dev.babananick.birch.resources") }
            kotlin {
                jvm()
                sourceSets.commonMain.dependencies { implementation(project(":feature")) }
            }
            birchResources { packageName.set("com.example.app") }
            """.trimIndent(),
        )
        val appResource = appDir.resolve("src/commonMain/birchResources/values/strings.xml")
        appResource.parent.toFile().mkdirs()
        appResource.toFile().writeText("<resources><string name=\"app_name\">App</string></resources>")

        GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":app:jvmProcessResources", ":feature:jvmProcessResources", "--configuration-cache")
            .build()
        // Cross-project `processResources.from(dependency)` copying was removed:
        // it broke the configuration cache and duplicated dependency resources
        // into every consumer jar. Each module now packages its OWN resources
        // (feature resources reach consumers through the published Kotlin
        // component / runtime classpath), and `jvmProcessResources` still runs
        // cleanly under the configuration cache.
        val appResources = appDir.resolve("build/processedResources/jvm/main").toFile()
        val appPackaged = appResources.walkTopDown().filter { it.isFile }.filter { it.readText().contains("app_name") }.toList()
        assertTrue(appPackaged.isNotEmpty(), "App resources were not packaged; output=" + appResources.walkTopDown().joinToString("\n") { it.path })
        val featurePackaged = appResources.walkTopDown().filter { it.isFile }.filter { it.readText().contains("feature_name") }.toList()
        assertTrue(featurePackaged.isEmpty(), "Dependency resources must not be duplicated into the consumer's processedResources")
        val featureResources = featureDir.resolve("build/processedResources/jvm/main").toFile()
        val featureOwn = featureResources.walkTopDown().filter { it.isFile }.filter { it.readText().contains("feature_name") }.toList()
        assertTrue(featureOwn.isNotEmpty(), "Feature resources were not packaged into the feature module")
    }

    @Test fun androidClassicLibraryRegistration() {
        val projectDir = temp.newFolder("android-library").toPath()
        projectDir.resolve("local.properties").toFile().writeText("sdk.dir=${resolveAndroidSdkDir()}")
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"android-library-resources\"")
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins { id("com.android.library"); id("dev.babananick.birch.resources") }
            android { namespace = "com.example.androidlibrary"; compileSdk = 36 }
            repositories { mavenCentral(); google() }
            birchResources {
                sourceSet.set("main")
                autoAddDependencies.set(false)
            }
            """.trimIndent(),
        )
        val resources = projectDir.resolve("src/main/birchResources/values/strings.xml")
        resources.parent.toFile().mkdirs()
        resources.toFile().writeText("<resources><string name=\"app_name\">Birch</string></resources>")
        writeAndroidBirchRuntimeStubs(projectDir, "android.library.resources.resources")

        GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":assembleDebug")
            .build()
        val aar = projectDir.resolve("build/outputs/aar").toFile().walkTopDown().firstOrNull { it.extension == "aar" }
        assertTrue(aar != null && aar.length() > 0, "Library AAR was not produced")
    }

    @Test fun androidKotlinMultiplatformLibraryRegistration() {
        val projectDir = temp.newFolder("android-kmp").toPath()
        projectDir.resolve("local.properties").toFile().writeText("sdk.dir=${resolveAndroidSdkDir()}")
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"android-kmp-resources\"")
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                kotlin("multiplatform")
                id("com.android.kotlin.multiplatform.library")
                id("dev.babananick.birch.resources")
            }
            kotlin {
                android {
                    namespace = "com.example.androidkmp"
                    compileSdk = 36
                    androidResources { enable = true }
                }
            }
            birchResources { sourceSet.set("commonMain") }
            """.trimIndent(),
        )
        val resources = projectDir.resolve("src/commonMain/birchResources/values/strings.xml")
        resources.parent.toFile().mkdirs()
        resources.toFile().writeText("<resources><string name=\"app_name\">Birch</string></resources>")

        val result = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":generateBirchResourcesAndroidRes", "--stacktrace")
            .build()
        assertTrue(result.output.contains("BUILD SUCCESSFUL"), result.output)
    }

    @Test fun androidGeneratedResRegistrationBuildsApkAndRFields() {
        val projectDir = temp.newFolder("android").toPath()
        projectDir.resolve("local.properties").toFile().writeText("sdk.dir=${resolveAndroidSdkDir()}")
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"android-resources-demo\"")
        val manifest = projectDir.resolve("src/main/AndroidManifest.xml")
        manifest.parent.toFile().mkdirs()
        manifest.toFile().writeText("<manifest />")
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                id("com.android.application")
                id("dev.babananick.birch.resources")
            }
            android {
                namespace = "com.example.androidresources"
                compileSdk = 36
            }
            repositories { mavenCentral(); google() }
            birchResources {
                sourceSet.set("main")
                packageName.set("com.example.androidresources.res")
                autoAddDependencies.set(false)
            }
            """.trimIndent(),
        )
        val resources = projectDir.resolve("src/main/birchResources/values/strings.xml")
        resources.parent.toFile().mkdirs()
        resources.toFile().writeText("<resources><string name=\"app_name\">Birch</string></resources>")
        writeAndroidBirchRuntimeStubs(projectDir, "com.example.androidresources.res")
        val svg = projectDir.resolve("src/main/birchResources/drawable/app_logo.svg")
        svg.parent.toFile().mkdirs()
        svg.toFile().writeText(
            """<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24"><path d="M0 0h24v24H0z"/></svg>""",
        )
        val javaProbe = projectDir.resolve("src/main/java/com/example/androidresources/ResourcesProbe.java")
        javaProbe.parent.toFile().mkdirs()
        javaProbe.toFile().writeText(
            """
            package com.example.androidresources;
            public final class ResourcesProbe {
                public static final int STRING = R.string.app_name;
                public static final int DRAWABLE = R.drawable.app_logo;
            }
            """.trimIndent(),
        )
        val layout = projectDir.resolve("src/main/res/layout/native_view.xml")
        layout.parent.toFile().mkdirs()
        layout.toFile().writeText(
            """
            <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                android:layout_width="match_parent" android:layout_height="match_parent">
                <TextView android:layout_width="wrap_content" android:layout_height="wrap_content"
                    android:text="@string/app_name" android:contentDescription="@drawable/app_logo" />
            </LinearLayout>
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":assembleDebug", "--stacktrace")
            .build()
        assertTrue(result.output.contains("BUILD SUCCESSFUL"), result.output)
        // Successful processing + APK packaging proves `R.string.app_name`, `R.drawable.app_logo`,
        // `@string/app_name`, and `@drawable/app_logo` all resolve against generated platform resources.
        val apk = projectDir.resolve("build/outputs/apk/debug").toFile().walkTopDown().firstOrNull { it.extension == "apk" }
        assertTrue(apk != null && apk.length() > 0, "Debug APK was not produced")
    }

    @Test fun pluginsDslConsumerResolvesAndAppliesPublishedPluginMarker() {
        val repo = File(
            System.getProperty("birch.test.pluginRepo")
                ?: error("birch.test.pluginRepo system property is missing; run via Gradle"),
        )
        val version = System.getProperty("birch.test.pluginVersion")
            ?: BirchResourcesPluginCoordinates.VERSION
        val projectDir = temp.newFolder("plugins-dsl-consumer").toPath()
        val markerPom = repo.resolve(
            "dev/babananick/birch/resources/dev.babananick.birch.resources.gradle.plugin/$version/" +
                "dev.babananick.birch.resources.gradle.plugin-$version.pom",
        )
        assertTrue(markerPom.isFile, "published plugin marker POM missing: $markerPom")
        assertContains(markerPom.readText(), "<artifactId>birch-resources-gradle-plugin</artifactId>")
        projectDir.resolve("settings.gradle.kts").toFile().writeText(
            """
            pluginManagement {
                repositories {
                    maven { url = uri("${repo.toURI()}") }
                    gradlePluginPortal()
                    mavenCentral()
                }
            }
            rootProject.name = "plugins-dsl-consumer"
            """.trimIndent(),
        )
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources") version "$version"
            }
            kotlin { jvm() }
            birchResources {
                packageName.set("com.example.pluginsdsl.res")
            }
            tasks.register("verifyPluginsDsl") {
                doLast {
                    val extension = project.extensions.getByType(dev.babananick.birch.resources.gradle.BirchResourcesExtension::class.java)
                    check(extension.packageName.get() == "com.example.pluginsdsl.res") {
                        "unexpected packageName: ${'$'}{extension.packageName.get()}"
                    }
                    check(project.tasks.findByName("generateBirchResources") != null) {
                        "plugin tasks were not registered"
                    }
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withArguments("verifyPluginsDsl", "--stacktrace")
            .build()
        assertTrue(result.output.contains("BUILD SUCCESSFUL"), result.output)
    }

    @Test fun autoAddsRuntimeDependenciesForExternalKmpAndOptOutAndOverride() {
        val projectDir = temp.newFolder("kmp-auto-deps").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText(
            """
            rootProject.name = "kmp-auto-deps"
            include(":default-app", ":override-app", ":optout-app")
            """.trimIndent(),
        )
        projectDir.resolve("default-app/build.gradle.kts").apply { parent.toFile().mkdirs() }.toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin { jvm() }
            tasks.register("verify") {
                doLast {
                    val coords = configurations.getByName("commonMainApi").dependencies.map { "${'$'}{it.group}:${'$'}{it.name}:${'$'}{it.version}" }
                    check("${BirchResourcesPluginCoordinates.GROUP}:birch-resources:${BirchResourcesPluginCoordinates.VERSION}" in coords) { "missing birch-resources: " + coords }
                    check("${BirchResourcesPluginCoordinates.GROUP}:birch-resources-core:${BirchResourcesPluginCoordinates.VERSION}" in coords) { "missing birch-resources-core: " + coords }
                }
            }
            """.trimIndent(),
        )
        projectDir.resolve("override-app/build.gradle.kts").apply { parent.toFile().mkdirs() }.toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin { jvm() }
            birchResources { runtimeVersion.set("9.9.9") }
            tasks.register("verify") {
                doLast {
                    val coords = configurations.getByName("commonMainApi").dependencies.map { "${'$'}{it.group}:${'$'}{it.name}:${'$'}{it.version}" }
                    check("dev.babananick.birch:birch-resources:9.9.9" in coords) { "missing override birch-resources: " + coords }
                    check("dev.babananick.birch:birch-resources-core:9.9.9" in coords) { "missing override birch-resources-core: " + coords }
                }
            }
            """.trimIndent(),
        )
        projectDir.resolve("optout-app/build.gradle.kts").apply { parent.toFile().mkdirs() }.toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin { jvm() }
            birchResources { autoAddDependencies.set(false) }
            tasks.register("verify") {
                doLast {
                    val names = configurations.getByName("commonMainApi").dependencies.map { it.name }
                    check("birch-resources" !in names && "birch-resources-core" !in names) { "unexpected deps when opted out: " + names }
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":default-app:verify", ":override-app:verify", ":optout-app:verify", "--stacktrace")
            .build()
        assertTrue(result.output.contains("BUILD SUCCESSFUL"), result.output)
    }

    @Test fun autoAddsRuntimeDependenciesForAndroidAppAndInRepoModules() {
        val androidDir = temp.newFolder("android-auto-deps").toPath()
        androidDir.resolve("local.properties").toFile().writeText("sdk.dir=${resolveAndroidSdkDir()}")
        androidDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"android-auto-deps\"")
        androidDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                id("com.android.application")
                id("dev.babananick.birch.resources")
            }
            android { namespace = "com.example.autodeps"; compileSdk = 36 }
            tasks.register("verify") {
                doLast {
                    val names = configurations.getByName("implementation").dependencies.map { "${'$'}{it.group}:${'$'}{it.name}" }
                    check("dev.babananick.birch:birch-resources" in names) { "missing birch-resources in android app implementation: " + names }
                    check("dev.babananick.birch:birch-resources-core" in names) { "missing birch-resources-core in android app implementation: " + names }
                }
            }
            """.trimIndent(),
        )
        val androidResult = GradleRunner.create()
            .withProjectDir(androidDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":verify", "--stacktrace")
            .build()
        assertTrue(androidResult.output.contains("BUILD SUCCESSFUL"), androidResult.output)

        val repoDir = temp.newFolder("in-repo-auto-deps").toPath()
        repoDir.resolve("settings.gradle.kts").toFile().writeText(
            """
            rootProject.name = "birch"
            include(":birch-resources", ":birch-resources-core", ":consumer")
            """.trimIndent(),
        )
        repoDir.resolve("birch-resources/build.gradle.kts").apply { parent.toFile().mkdirs() }.toFile().writeText("plugins { kotlin(\"multiplatform\") version \"2.3.20\" }\nkotlin { jvm() }\n")
        repoDir.resolve("birch-resources-core/build.gradle.kts").apply { parent.toFile().mkdirs() }.toFile().writeText("plugins { kotlin(\"multiplatform\") version \"2.3.20\" }\nkotlin { jvm() }\n")
        repoDir.resolve("consumer/build.gradle.kts").apply { parent.toFile().mkdirs() }.toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin { jvm() }
            tasks.register("verify") {
                doLast {
                    val paths = configurations.getByName("commonMainApi").dependencies
                        .filterIsInstance<org.gradle.api.artifacts.ProjectDependency>()
                        .map { it.path }
                    check(":birch-resources" in paths) { "expected local project(:birch-resources), got " + paths }
                    check(":birch-resources-core" in paths) { "expected local project(:birch-resources-core), got " + paths }
                }
            }
            """.trimIndent(),
        )
        val repoResult = GradleRunner.create()
            .withProjectDir(repoDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":consumer:verify", "--stacktrace")
            .build()
        assertTrue(repoResult.output.contains("BUILD SUCCESSFUL"), repoResult.output)
    }

    private fun writeAndroidBirchRuntimeStubs(projectDir: java.nio.file.Path, resPackage: String) {
        val composeStub = projectDir.resolve("src/main/kotlin/androidx/compose/runtime/Composable.kt")
        composeStub.parent.toFile().mkdirs()
        composeStub.toFile().writeText(
            """
            package androidx.compose.runtime
            @Target(AnnotationTarget.FUNCTION, AnnotationTarget.TYPE, AnnotationTarget.PROPERTY_GETTER)
            annotation class Composable
            """.trimIndent(),
        )
        val runtimeStub = projectDir.resolve("src/main/kotlin/dev/babananick/birch/resources/Stubs.kt")
        runtimeStub.parent.toFile().mkdirs()
        runtimeStub.toFile().writeText(
            """
            package dev.babananick.birch.resources
            enum class PluralCategory { Zero, One, Two, Few, Many, Other }
            class StringResource(val key: String, val moduleAnchor: String = "")
            class DrawableResource(val key: String, val moduleAnchor: String = "")
            class PluralResource(val key: String, val moduleAnchor: String = "")
            class StringArrayResource(val key: String, val moduleAnchor: String = "")
            class ResourceCatalog(
                val strings: Map<String, Map<String, String>> = emptyMap(),
                val plurals: Map<String, Map<String, Map<PluralCategory, String>>> = emptyMap(),
                val stringArrays: Map<String, Map<String, List<String>>> = emptyMap(),
                val fallbackLocale: String = "en",
                val moduleFallbacks: Map<String, String> = emptyMap(),
            )
            class ResourceMediaCatalog
            fun resourceCatalogKey(key: String, moduleAnchor: String = ""): String = key
            @androidx.compose.runtime.Composable
            fun stringResource(resource: StringResource): String = resource.key
            """.trimIndent(),
        )
        val probe = projectDir.resolve("src/main/kotlin/probe/Probe.kt")
        probe.parent.toFile().mkdirs()
        probe.toFile().writeText(
            """
            package probe
            import $resPackage.Res
            fun probeAppName() = Res.string.app_name
            """.trimIndent(),
        )
    }
}

internal fun testKitClasspath(): List<File> {
    val metadata = File(System.getProperty("user.dir"), "build/pluginUnderTestMetadata/plugin-under-test-metadata.properties")
    val properties = java.util.Properties().apply { metadata.inputStream().use { load(it) } }
    val injected = properties.getProperty("implementation-classpath").orEmpty().split(File.pathSeparator).map(::File)
    val runtime = System.getProperty("java.class.path").orEmpty().split(File.pathSeparator).map(::File)
    return (injected + runtime).filter { it.exists() }.distinct()
}
