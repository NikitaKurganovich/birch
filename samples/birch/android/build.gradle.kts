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
    implementation(project(":birch-core"))
    implementation(project(":birch-android"))
    implementation(project(":samples:birch:app"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.activity)
    implementation(libs.compose.material3)
}
