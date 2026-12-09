plugins { `java-gradle-plugin` }

description = "Gradle Stage 1 generator for Birch localized resources."

dependencies {
    implementation(project(":birch-resources-core"))
    testImplementation("junit:junit:4.13.2")
}

gradlePlugin {
    plugins {
        create("birchResources") {
            id = "dev.babananick.birch.resources"
            implementationClass = "dev.babananick.birch.resources.gradle.BirchResourcesPlugin"
        }
    }
}
