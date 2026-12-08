plugins {
    id("birch.kmp")
    id("birch.compose")
    id("birch.publish")
}

description = "Native iOS UIKit renderer and SwiftUI observable bridge for Birch."

kotlin {
    iosArm64()
    iosSimulatorArm64()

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

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget> {
        binaries.framework {
            baseName = "BirchKit"
            isStatic = false
            export(project(":birch-core"))
            export(project(":birch-interop"))
        }
    }
}
