plugins {
    `kotlin-dsl`
}

kotlin {
    jvmToolchain(21)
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
    implementation(libs.compose.multiplatform.gradle.plugin)
    implementation(libs.vanniktech.maven.publish.plugin)
    implementation(libs.dokka.gradle.plugin)
}

gradlePlugin {
    plugins {
        create("birchKmp") {
            id = "birch.kmp"
            implementationClass = "dev.babananick.birch.convention.BirchKmpPlugin"
        }
        create("birchCompose") {
            id = "birch.compose"
            implementationClass = "dev.babananick.birch.convention.BirchComposePlugin"
        }
        create("birchCmp") {
            id = "birch.cmp"
            implementationClass = "dev.babananick.birch.convention.BirchCmpPlugin"
        }
        create("birchAndroidLibrary") {
            id = "birch.android.library"
            implementationClass = "dev.babananick.birch.convention.BirchAndroidLibraryPlugin"
        }
        create("birchAndroidLibraryKotlin") {
            id = "birch.android.library.kotlin"
            implementationClass = "dev.babananick.birch.convention.BirchAndroidLibraryKotlinPlugin"
        }
        create("birchAndroidApp") {
            id = "birch.android.app"
            implementationClass = "dev.babananick.birch.convention.BirchAndroidApplicationPlugin"
        }
        create("birchGtk") {
            id = "birch.gtk"
            implementationClass = "dev.babananick.birch.convention.BirchGtkPlugin"
        }
        create("birchWebLibrary") {
            id = "birch.web.library"
            implementationClass = "dev.babananick.birch.convention.BirchWebLibraryPlugin"
        }
        create("birchPublish") {
            id = "birch.publish"
            implementationClass = "dev.babananick.birch.convention.BirchPublishPlugin"
        }
    }
}
