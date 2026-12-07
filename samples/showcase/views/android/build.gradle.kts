plugins {
    id("birch.android.app")
    id("birch.compose")
}

android {
    namespace = "dev.babananick.birch.sample.views"

    defaultConfig {
        applicationId = "dev.babananick.birch.sample.views"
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
