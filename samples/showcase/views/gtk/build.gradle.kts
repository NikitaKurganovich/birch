import dev.babananick.birch.convention.gtkLinkerOpts

plugins {
    id("birch.kmp")
    id("birch.compose")
    id("dev.babananick.birch.resources")
}

kotlin {
    val gtkTargets = listOf(linuxX64(), macosArm64(), mingwX64())
    gtkTargets.forEach { target ->
        target.binaries.executable {
            entryPoint = "dev.babananick.birch.showcase.views.gtk.main"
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

birchResources {
    packageName.set("dev.babananick.birch.showcase.views.gtk.resources")
    visibility.set("internal")
}

dependencies {
    add("birchDesktopResources", project(":samples:showcase:views:app"))
}
