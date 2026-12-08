import dev.babananick.birch.convention.gtkLinkerOpts
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable

plugins {
    id("birch.gtk")
    id("birch.compose")
    id("birch.publish")
}

description = "Native GTK4 desktop renderer via Kotlin/Native cinterop for Birch."

kotlin {
    linuxX64()
    macosArm64()
    mingwX64()

    targets.configureEach {
        if (this is org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget) {
            binaries.withType<TestExecutable>().configureEach {
                linkerOpts.addAll(gtkLinkerOpts(targetName))
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
            api(project(":birch-interop"))
        }
        commonTest.dependencies {
            implementation(project(":birch-test"))
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
    }
}
