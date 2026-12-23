plugins {
    id("com.mapbox.navigation.android-library")
}

group = "com.mapbox.testing"

android {
    namespace = "com.mapbox.common.dispatchers.test"
}

dependencies {
    implementation(libs.coroutinesTestAndroid)
    implementation(libs.junit)
    implementation(libs.mapboxPlatformAnnotations)

    implementation(libs.mapboxCommonNative)
}
