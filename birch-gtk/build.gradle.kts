import dev.babananick.birch.convention.gtkLinkerOpts
import dev.babananick.birch.convention.isHostNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeHostTest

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

    targets.withType<KotlinNativeTarget>().configureEach {
        if (isHostNativeTarget(this)) {
            val hostLinkerOpts = gtkLinkerOpts(targetName)
            binaries.withType<TestExecutable>().configureEach {
                linkerOpts.addAll(hostLinkerOpts)
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.birchCore)
            api(projects.birchInterop)
            implementation(projects.birchLayoutFlex)
        }
        commonTest.dependencies {
            implementation(projects.birchTest)
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
    }
}

val gtkTestInputMethod = providers.environmentVariable("GTK_IM_MODULE").orElse("simple")
tasks.withType<KotlinNativeHostTest>().matching { it.name == "linuxX64Test" }.configureEach {
    environment("GTK_IM_MODULE", gtkTestInputMethod.get())
}
