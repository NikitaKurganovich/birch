plugins {
    id("birch.android.app")
    id("birch.compose")
}

android {
    namespace = "birch.sample.views"

    defaultConfig {
        applicationId = "birch.sample.views"
    }
}

dependencies {
    implementation(project(":birch-core"))
    implementation(project(":birch-android"))
    implementation(project(":samples:showcase:views:app"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.activity)
    implementation(libs.compose.material3)
}
