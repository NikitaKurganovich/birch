import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("birch.kmp")
    id("birch.android.library")
    id("birch.publish")
}

description = "Pure-KMP resource runtime: descriptors, BCP-47 locale matching, CLDR plurals, placeholder formatting."

kotlin {
    jvm()
    js(IR) {
        browser {
            testTask {
                useKarma {
                    useChromeHeadlessNoSandbox()
                }
            }
        }
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            testTask {
                useKarma {
                    useChromeHeadlessNoSandbox()
                }
            }
        }
    }
    iosArm64()
    iosSimulatorArm64()
    macosArm64()
    linuxX64()
    mingwX64()

    sourceSets {
        androidMain.dependencies {
            // Process-startup Application Context fallback for non-UI callers
            // (ViewModels, repositories, background workers).
            api(libs.androidx.startup)
        }
        commonMain.dependencies {
            // Async Web locale-chunk / file-asset reads (R4 preload + fetch).
            implementation(libs.coroutines.core)
        }
        matching { it.name == "jsMain" || it.name == "wasmJsMain" }.configureEach {
            dependencies {
                // Typed DOM interop (window.fetch, org.khronos.webgl); zero runtime code.
                implementation(libs.kotlinx.browser)
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
    }
}

// The CLDR verification test needs the pinned snapshot path even when Gradle
// runs the JVM tests from a different working directory.
tasks.withType<Test>().configureEach {
    systemProperty("birch.cldr.dir", layout.projectDirectory.dir("src/cldr").asFile.absolutePath)
}

/**
 * Regenerates the checked-in CLDR 49 tables from the pinned snapshot in
 * `src/cldr`. Run after updating the snapshot; the JVM tests then verify the
 * committed output matches it exactly.
 */
val cldrGenerate by tasks.registering(JavaExec::class) {
    group = "birch"
    description = "Regenerates GeneratedCldr*Plurals.kt from the pinned src/cldr CLDR snapshot."
    val jvmTestCompilation = kotlin.jvm().compilations.getByName("test")
    dependsOn(jvmTestCompilation.compileTaskProvider)
    classpath(files(jvmTestCompilation.output.classesDirs), jvmTestCompilation.runtimeDependencyFiles)
    mainClass.set("dev.babananick.birch.resources.cldr.CldrTableGeneratorKt")
    args(
        layout.projectDirectory.dir("src/cldr").asFile.absolutePath,
        layout.projectDirectory.dir("src/commonMain/kotlin/dev/babananick/birch/resources").asFile.absolutePath,
    )
}

tasks.withType<org.gradle.jvm.tasks.Jar>().configureEach {
    from(rootProject.file("THIRD_PARTY_LICENSES")) {
        into("META-INF")
    }
}
