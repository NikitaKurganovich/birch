plugins {
    id("birch.android.app")
    id("birch.compose")
}

android {
    namespace = "dev.babananick.birch.sample.interop"

    defaultConfig {
        applicationId = "dev.babananick.birch.sample.interop"
    }
}

dependencies {
    implementation(project(":birch-core"))
    implementation(project(":birch-interop"))
    implementation(project(":birch-android"))
    implementation(project(":birch-compose"))
    implementation(project(":samples:showcase:interop:shared"))
    implementation(project(":samples:showcase:interop:app"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.activity)
    implementation(libs.compose.material3)
}
