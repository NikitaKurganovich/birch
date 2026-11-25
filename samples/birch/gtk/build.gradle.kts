import birch.convention.gtkLinkerOpts

plugins {
    id("birch.kmp")
    id("birch.compose")
}

kotlin {
    val gtkTargets = listOf(linuxX64(), macosArm64(), macosX64(), mingwX64())
    gtkTargets.forEach { target ->
        target.binaries.executable {
            entryPoint = "birch.example.gtk.main"
            linkerOpts.addAll(gtkLinkerOpts(target.targetName))
        }
    }

    sourceSets {
        nativeMain.dependencies {
            implementation(project(":birch-gtk"))
            implementation(project(":samples:birch:app"))
        }
    }
}
