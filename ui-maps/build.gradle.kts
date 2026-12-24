plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.mapbox.navigation.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.sdk-versions")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.ui.maps"

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    api(project(":ui-base"))

    api(libs.mapboxMapSdk)
    api(libs.mapboxSdkTurf)

    implementation(libs.androidXAppCompat)

    implementation(libs.coroutinesAndroid)

    testImplementation(project(":libtesting-navigation-base"))
    testImplementation(libs.mapboxNavigator)
    testImplementation(libs.androidXAsyncInflater)
}

navigationDokka {
    moduleName = "UI Maps"
    suppressedPackages = "com.mapbox.navigation.ui.maps.internal.*"
}
