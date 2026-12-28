plugins {
    id("birch.kmp")
    id("birch.compose")
    id("birch.publish")
}

description = "Shared flex layout engine for desktop renderers and JVM previews."

kotlin {
    jvm()
    linuxX64()
    macosArm64()
    mingwX64()

    sourceSets {
        commonMain.dependencies {
            api(projects.birchCore)
        }
        commonTest.dependencies {
            implementation(projects.birchTest)
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
    }
}
