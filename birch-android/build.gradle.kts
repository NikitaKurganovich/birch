plugins {
    id("birch.android.library.kotlin")
    id("birch.compose")
}

dependencies {
    api(project(":birch-core"))

    implementation(platform(libs.compose.bom))
    // api: setBirchContent is an extension on ComponentActivity, so hosts need
    // activity-compose on their compile classpath.
    api(libs.compose.activity)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
}
