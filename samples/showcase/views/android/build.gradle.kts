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
    implementation(projects.birchCore)
    implementation(projects.birchAndroid)
    implementation(projects.samples.showcase.views.app)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.activity)
    implementation(libs.compose.material3)
}
