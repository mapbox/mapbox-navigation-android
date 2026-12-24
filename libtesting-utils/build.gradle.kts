plugins {
    id("com.mapbox.navigation.android-library")
}

group = "com.mapbox.testing"

android {
    namespace = "com.mapbox.navigation.testing"
}

dependencies {
    implementation(project(":libtesting-dispatchers"))
    implementation(libs.junit)
    implementation(libs.androidXAnnotation)
    implementation(libs.coroutinesTestAndroid)
    implementation(libs.kotlinReflect)
    implementation(libs.mapboxCommonNative)
    implementation(libs.mockk)
    api(libs.equalsVerifier)
    api(libs.toStringVerifier)
    implementation(libs.orgJson)
}
