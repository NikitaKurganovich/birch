plugins {
    `kotlin-dsl`
}

dependencies {
    // Classpath workaround for gradle/gradle#15383: inside this build script the
    // `libs` catalog accessors exist natively, and `libs.javaClass.codeSource` points at
    // the `LibrariesForLibs` accessor class Gradle generated from gradle/libs.versions.toml.
    // Putting it on the compile classpath gives the .kt convention plugins below static,
    // type-safe access to `libs.versions.*` / `libs.plugins.*` — no string lookups.
    compileOnly(files(libs.javaClass.protectionDomain.codeSource.location))

    // AGP / KGP must be on the build-logic runtime classpath so the convention plugins
    // can apply them by id (`pluginManager.apply("com.android.library")`) in consuming builds.
    implementation(libs.agp)
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.compose.compiler.gradle.plugin)
}

gradlePlugin {
    plugins {
        create("birchKmp") {
            id = "birch.kmp"
            implementationClass = "birch.build.BirchKmpPlugin"
        }
        create("birchCompose") {
            id = "birch.compose"
            implementationClass = "birch.build.BirchComposePlugin"
        }
        create("birchAndroidLibrary") {
            id = "birch.android.library"
            implementationClass = "birch.build.BirchAndroidLibraryPlugin"
        }
        create("birchAndroidLibraryKotlin") {
            id = "birch.android.library.kotlin"
            implementationClass = "birch.build.BirchAndroidLibraryKotlinPlugin"
        }
        create("birchAndroidApp") {
            id = "birch.android.app"
            implementationClass = "birch.build.BirchAndroidApplicationPlugin"
        }
        create("birchRaylib") {
            id = "birch.raylib"
            implementationClass = "birch.build.BirchRaylibPlugin"
        }
    }
}
