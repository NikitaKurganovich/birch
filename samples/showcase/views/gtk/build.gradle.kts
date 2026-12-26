import dev.babananick.birch.convention.gtkLinkerOpts
import dev.babananick.birch.convention.isHostNativeTarget

plugins {
    id("birch.kmp")
    id("birch.compose")
    id("dev.babananick.birch.resources")
}

kotlin {
    val gtkTargets = listOf(linuxX64(), macosArm64(), mingwX64())
    gtkTargets.forEach { target ->
        val hostLinkerOpts = if (isHostNativeTarget(target)) gtkLinkerOpts(target.targetName) else emptyList()
        target.binaries.executable {
            entryPoint = "dev.babananick.birch.showcase.views.gtk.main"
            if (hostLinkerOpts.isNotEmpty()) {
                linkerOpts.addAll(hostLinkerOpts)
            }
        }
    }

    sourceSets {
        nativeMain.dependencies {
            implementation(projects.birchGtk)
            implementation(projects.samples.showcase.views.app)
        }
    }
}

birchResources {
    packageName.set("dev.babananick.birch.showcase.views.gtk.resources")
    visibility.set("internal")
}

dependencies {
    add("birchDesktopResources", projects.samples.showcase.views.app)
}
