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
    implementation(projects.birchCore)
    implementation(projects.birchInterop)
    implementation(projects.birchAndroid)
    implementation(projects.birchCompose)
    implementation(projects.samples.showcase.interop.shared)
    implementation(projects.samples.showcase.interop.app)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.activity)
    implementation(libs.compose.material3)
}
