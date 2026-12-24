plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.mapbox.navigation.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.sdk-versions")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.ui.base"
}

dependencies {
    api(project(":base"))
    api(project(":navigation"))
    api(project(":ui-utils"))
    api(libs.mapboxSdkGeoJSON)
    api(libs.androidXCore)
    api(libs.androidXAnnotation)
    implementation(libs.androidXAppCompat)
    implementation(libs.androidXConstraintLayout)
}

navigationDokka {
    moduleName = "UI Base"
    suppressedPackages = "com.mapbox.navigation.ui.base.internal.*"
}
