plugins {
    id("birch.android.library.kotlin")
    id("birch.compose")
    id("birch.publish")
}

description = "Android Activity and Jetpack Compose compatibility facade for Birch."

dependencies {
    api(projects.birchCore)
    api(projects.birchInterop)
    api(projects.birchCompose)

    implementation(platform(libs.compose.bom))
    implementation(projects.birchResourcesCore)
    // api: setBirchContent is an extension on ComponentActivity, so hosts need
    // activity-compose on their compile classpath.
    api(libs.compose.activity)
    implementation(libs.compose.material3)
}
