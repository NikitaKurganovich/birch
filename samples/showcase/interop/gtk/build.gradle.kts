import dev.babananick.birch.convention.gtkLinkerOpts
import dev.babananick.birch.convention.isHostNativeTarget

plugins {
    id("birch.kmp")
    id("birch.compose")
}

kotlin {
    val gtkTargets = listOf(linuxX64(), macosArm64(), mingwX64())
    gtkTargets.forEach { target ->
        val hostLinkerOpts = if (isHostNativeTarget(target)) gtkLinkerOpts(target.targetName) else emptyList()
        target.binaries.sharedLib {
            baseName = "birch_interop_gtk"
            if (hostLinkerOpts.isNotEmpty()) {
                linkerOpts.addAll(hostLinkerOpts)
            }
        }
        target.binaries.staticLib {
            baseName = "birch_interop_gtk"
        }
    }

    sourceSets {
        nativeMain.dependencies {
            implementation(projects.birchGtk)
            implementation(projects.samples.showcase.interop.shared)
        }
    }
}
