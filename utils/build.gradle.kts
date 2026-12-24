plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.utils"

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(libs.coroutinesAndroid)
    implementation(libs.androidXCore)
    api(libs.mapboxSdkDirectionsModels)
    api(libs.mapboxCommonNative)
    api(libs.mapboxAndroidCommon)
    implementation(libs.mapboxAnnotations)
    implementation(libs.mapboxSdkServices)
}
