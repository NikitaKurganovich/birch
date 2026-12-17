plugins {
    `java-platform`
    id("birch.publish")
}

description = "Bill of Materials (BOM) aligning all Birch multiplatform UI artifact versions."

dependencies {
    constraints {
        api(project(":birch-core"))
        api(project(":birch-animation"))
        api(project(":birch-interop"))
        api(project(":birch-web"))
        api(project(":birch-ios"))
        api(project(":birch-gtk"))
        api(project(":birch-compose"))
        api(project(":birch-android"))
        api(project(":birch-resources-core"))
        api(project(":birch-resources"))
        api(project(":birch-test"))
    }
}
