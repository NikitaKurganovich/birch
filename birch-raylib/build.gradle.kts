plugins {
    id("birch.raylib")
    id("birch.compose")
}

kotlin {
    linuxX64()
    mingwX64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
            api(project(":birch-interop"))
        }
    }
}
