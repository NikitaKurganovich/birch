import birch.convention.raylibLinkerOpts
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable

plugins {
    id("birch.raylib")
    id("birch.compose")
}

kotlin {
    linuxX64()
    mingwX64()
    macosArm64()

    targets.configureEach {
        if (this is KotlinNativeTarget) {
            binaries.withType<TestExecutable>().configureEach {
                linkerOpts.addAll(raylibLinkerOpts(targetName))
                if (targetName.startsWith("linux")) {
                    linkerOpts.add("--allow-shlib-undefined")
                }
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
