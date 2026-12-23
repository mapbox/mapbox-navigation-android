plugins {
    id("com.mapbox.navigation.android-library")
    id("com.mapbox.navigation.ktlint")
    id("com.mapbox.navigation.publish")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.jacoco")
}

// for lint to correctly identify groupId
val mapboxArtifactGroupId: String by extra
group = mapboxArtifactGroupId

android {
    namespace = "com.mapbox.navigation.utils"

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(libs.kotlinStdLib)
    implementation(libs.coroutinesAndroid)
    implementation(libs.androidXCore)
    api(libs.mapboxSdkDirectionsModels)
    api(libs.mapboxCommonNative)
    api(libs.mapboxAndroidCommon)
    implementation(libs.mapboxAnnotations)
    implementation(libs.mapboxSdkServices)
}
