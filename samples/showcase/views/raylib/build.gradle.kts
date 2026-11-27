import birch.convention.raylibLinkerOpts

plugins {
    id("birch.kmp")
    id("birch.compose")
}

kotlin {
    val raylibTargets = listOf(linuxX64(), macosArm64(), mingwX64())
    raylibTargets.forEach { target ->
        target.binaries.executable {
            entryPoint = "birch.showcase.views.raylib.main"
            linkerOpts.addAll(raylibLinkerOpts(target.targetName))
        }
    }

    sourceSets {
        nativeMain.dependencies {
            implementation(project(":birch-raylib"))
            implementation(project(":samples:showcase:views:app"))
        }
    }
}
