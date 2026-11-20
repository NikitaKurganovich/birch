plugins {
    id("birch.kmp")
    id("birch.compose")
}

kotlin {
    iosArm64()
    iosX64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
        }
    }

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget> {
        binaries.framework {
            baseName = "BirchKit"
            isStatic = false
            export(project(":birch-core"))
        }
    }
}
