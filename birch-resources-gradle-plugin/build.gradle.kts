plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-gradle-plugin`
}

description = "Gradle Stage 1 generator for Birch localized resources."

kotlin {
    jvmToolchain(21)
}

val syncBirchResourcesCoreShared by tasks.registering(Sync::class) {
    from("../birch-resources-core/src/commonMain/kotlin/dev/babananick/birch/resources") {
        include("PlaceholderAst.kt", "PluralCategory.kt")
    }
    into(layout.buildDirectory.dir("generated/sharedCore/kotlin/dev/babananick/birch/resources"))
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir(syncBirchResourcesCoreShared.map { layout.buildDirectory.dir("generated/sharedCore/kotlin").get() })
}

dependencies {
    compileOnly(libs.agp)
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly("com.android.tools:sdk-common:32.0.1")
    testImplementation(libs.kotlin.gradle.plugin)
    testImplementation(libs.agp)
    testImplementation("com.android.tools:sdk-common:32.0.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation(kotlin("test"))
}

gradlePlugin {
    plugins {
        create("birchResources") {
            id = "dev.babananick.birch.resources"
            implementationClass = "dev.babananick.birch.resources.gradle.BirchResourcesPlugin"
        }
    }
}
