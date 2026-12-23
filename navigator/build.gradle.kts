plugins {
    id("com.mapbox.navigation.android-library")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.ktlint")
    id("com.mapbox.navigation.publish")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.jacoco")
}

val versionName: String by extra
val mapboxArtifactGroupId: String by extra
version = versionName
group = mapboxArtifactGroupId

android {
    namespace = "com.mapbox.navigation.navigator"

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
    }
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

    implementation(libs.kotlinStdLib)

    implementation(libs.androidXAnnotation)

    implementation(libs.coroutinesCore)

    // instrumentation tests
    androidTestImplementation(project(":libtesting-ui"))
    androidTestImplementation(libs.testRunner)
    androidTestUtil(libs.testOrchestrator)
}
