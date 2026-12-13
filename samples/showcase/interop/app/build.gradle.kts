import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    id("birch.kmp")
    id("birch.compose")
    id("birch.cmp")
    id("birch.android.library")
}

kotlin {
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyHierarchyTemplate {
        common {
            withCompilations { true }
            group("web") {
                withJs()
                withWasmJs()
            }
            group("ios") {
                withIos()
            }
        }
    }

    jvm()
    js(IR) {
        browser {
            binaries.executable()
        }
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            binaries.executable()
        }
    }
    iosArm64()
    iosSimulatorArm64()

    val hostOs = System.getProperty("os.name").lowercase()
    val hostArch = System.getProperty("os.arch").lowercase()
    val desktopRuntime = when {
        hostOs.contains("linux") && (hostArch == "aarch64" || hostArch == "arm64") ->
            libs.cmp.desktop.linux.arm64
        hostOs.contains("linux") ->
            libs.cmp.desktop.linux.x64
        hostOs.contains("mac") && (hostArch == "aarch64" || hostArch == "arm64") ->
            libs.cmp.desktop.macos.arm64
        hostOs.contains("mac") ->
            libs.cmp.desktop.macos.x64
        else ->
            libs.cmp.desktop.windows.x64
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
            api(project(":birch-interop"))
            api(project(":birch-animation"))
            api(project(":birch-compose"))
            api(project(":samples:showcase:interop:shared"))
        }
        jvmMain.dependencies {
            implementation(desktopRuntime)
        }
        matching { it.name == "webMain" }.configureEach {
            dependencies {
                implementation(project(":birch-web"))
            }
        }
        matching { it.name == "iosMain" }.configureEach {
            dependencies {
                api(project(":birch-ios"))
            }
        }
    }

    targets.withType<KotlinNativeTarget>()
        .matching { it.targetName.startsWith("ios") }
        .configureEach {
            binaries.framework {
                baseName = "BirchInteropShowcase"
                isStatic = false
                export(project(":birch-core"))
                export(project(":birch-interop"))
                export(project(":birch-ios"))
                export(project(":birch-compose"))
                export(project(":samples:showcase:interop:shared"))
            }
        }
}

tasks.register<JavaExec>("runDesktop") {
    group = "application"
    description = "Runs the Birch Interop Showcase on Desktop JVM"
    mainClass.set("dev.babananick.birch.showcase.interop.desktop.MainKt")
    classpath = files(
        kotlin.jvm().compilations.getByName("main").output.allOutputs,
        configurations.getByName("jvmRuntimeClasspath"),
    )
}

tasks.register<Sync>("prepareDesktopJpackageInput") {
    group = "distribution"
    description = "Stages Desktop JVM JARs for jpackage portable app-image packaging"
    dependsOn("jvmJar")
    from(tasks.named("jvmJar"))
    from(configurations.named("jvmRuntimeClasspath"))
    into(layout.buildDirectory.dir("jpackage-input"))
}