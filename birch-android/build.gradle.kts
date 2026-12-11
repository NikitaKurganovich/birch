plugins {
    id("birch.android.library.kotlin")
    id("birch.compose")
    id("birch.publish")
}

description = "Android Activity and Jetpack Compose compatibility facade for Birch."

dependencies {
    api(project(":birch-core"))
    api(project(":birch-interop"))
    api(project(":birch-compose"))

    implementation(platform(libs.compose.bom))
    implementation(project(":birch-resources-core"))
    // api: setBirchContent is an extension on ComponentActivity, so hosts need
    // activity-compose on their compile classpath.
    api(libs.compose.activity)
    implementation(libs.compose.material3)
}
