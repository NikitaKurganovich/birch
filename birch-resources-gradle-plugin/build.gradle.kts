plugins {
    kotlin("jvm")
    `java-gradle-plugin`
}

description = "Gradle Stage 1 generator for Birch localized resources."

dependencies {
    implementation(project(":birch-resources-core"))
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
