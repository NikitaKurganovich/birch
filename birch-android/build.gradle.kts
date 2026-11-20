plugins {
    id("birch.android.library.kotlin")
    id("birch.compose")
}

dependencies {
    api(project(":birch-core"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
}
