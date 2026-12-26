plugins {
    id("birch.android.app")
    id("birch.compose")
}

android {
    namespace = "dev.babananick.birch.sample.birchandroid"

    defaultConfig {
        applicationId = "dev.babananick.birch.sample.birchandroid"
    }
}

dependencies {
    implementation(projects.birchCore)
    implementation(projects.birchAndroid)
    implementation(projects.samples.birch.app)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.activity)
    implementation(libs.compose.material3)
}
