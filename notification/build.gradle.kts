plugins {
    id("com.mapbox.navigation.sdk-library")
    id("kotlin-kapt")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.trip.notification"
}

dependencies {
    compileOnly(libs.mapboxAnnotations)
    kapt(libs.mapboxAnnotationsProcessor)

    api(project(":base"))

    implementation(project(":utils"))

    implementation(libs.androidXCore)

    implementation(libs.coroutinesAndroid)
}
