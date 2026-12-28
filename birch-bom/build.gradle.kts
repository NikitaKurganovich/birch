plugins {
    `java-platform`
    id("birch.publish")
}

description = "Bill of Materials (BOM) aligning all Birch multiplatform UI artifact versions."

dependencies {
    constraints {
        api(projects.birchCore)
        api(projects.birchLayoutFlex)
        api(projects.birchAnimation)
        api(projects.birchInterop)
        api(projects.birchWeb)
        api(projects.birchIos)
        api(projects.birchGtk)
        api(projects.birchCompose)
        api(projects.birchAndroid)
        api(projects.birchResourcesCore)
        api(projects.birchResources)
        api(projects.birchTest)
    }
}
