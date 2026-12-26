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
            api(projects.birchCore)
            api(projects.birchInterop)
        }
        commonTest.dependencies {
            implementation(projects.birchTest)
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
    }

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget> {
        binaries.framework {
            baseName = "BirchKit"
            isStatic = false
            export(projects.birchCore)
            export(projects.birchInterop)
        }
    }
}
