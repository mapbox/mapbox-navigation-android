plugins {
    id("com.mapbox.navigation.android-library")
    id("kotlin-kapt")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.ktlint")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.publish")
    id("com.mapbox.navigation.jacoco")
}

android {
    namespace = "com.mapbox.navigation.trip.notification"
}

dependencies {
    compileOnly(libs.mapboxAnnotations)
    kapt(libs.mapboxAnnotationsProcessor)

    api(project(":base"))

    implementation(libs.kotlinStdLib)
    implementation(project(":utils"))

    implementation(libs.androidXCore)

    implementation(libs.coroutinesAndroid)
}
