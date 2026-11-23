plugins {
    id("birch.raylib")
    id("birch.compose")
}

kotlin {
    linuxX64()
    mingwX64()
    macosX64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
        }
    }
}
