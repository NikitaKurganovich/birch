plugins {
    id("birch.android.app")
    id("birch.compose")
}

dependencies {
    implementation(project(":birch-core"))
    implementation(project(":birch-android"))
    implementation(project(":samples"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.activity)
    implementation(libs.compose.material3)
}
