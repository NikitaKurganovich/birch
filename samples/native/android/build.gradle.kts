plugins {
    id("birch.android.app")
    id("birch.compose")
}

android {
    namespace = "dev.babananick.birch.sample.nativeandroid"

    defaultConfig {
        applicationId = "dev.babananick.birch.sample.nativeandroid"
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.activity)
}
