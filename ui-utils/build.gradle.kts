plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.sdk-versions")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.ui.utils"
}

dependencies {
    api(project(":utils"))
    api(libs.svgParser)
    implementation(libs.androidXCoreKtx)
    implementation(libs.androidXAnnotation)
    implementation(libs.androidXLifecycleRuntime)
    implementation(libs.androidXDataStore)

    testImplementation(libs.androidXLifecycleTesting)
    testImplementation(libs.androidXArchCoreTesting)
}
