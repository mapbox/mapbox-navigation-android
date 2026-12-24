plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.instrumentation-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.navigator"
}

dependencies {
    implementation(project(":base"))
    implementation(project(":utils"))

    // mapbox-java GeoJSON
    api(libs.mapboxSdkGeoJSON)
    implementation(libs.mapboxSdkRefreshModels)

    // The on-device planner is the separate ev-offline artifact.
    api(libs.mapboxNavigator)

    implementation(libs.mapboxAndroidCommon)

    implementation(libs.androidXAnnotation)

    implementation(libs.coroutinesCore)

    // instrumentation tests
    androidTestImplementation(project(":libtesting-ui"))
}
