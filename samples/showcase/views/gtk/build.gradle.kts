import birch.convention.gtkLinkerOpts

plugins {
    id("birch.kmp")
    id("birch.compose")
}

kotlin {
    val gtkTargets = listOf(linuxX64(), macosArm64(), mingwX64())
    gtkTargets.forEach { target ->
        target.binaries.executable {
            entryPoint = "birch.showcase.views.gtk.main"
            linkerOpts.addAll(gtkLinkerOpts(target.targetName))
        }
    }

    sourceSets {
        nativeMain.dependencies {
            implementation(project(":birch-gtk"))
            implementation(project(":samples:showcase:views:app"))
        }
    }
}
