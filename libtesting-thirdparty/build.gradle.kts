plugins {
    id("com.mapbox.navigation.android-library")
}

group = "com.mapbox.testing"

android {
    namespace = "com.mapbox.navigation.testing"
}

dependencies {
    api(libs.mapboxNavigator)
    api(libs.mapboxSdkDirectionsModels)
    implementation(libs.mockk)
    implementation(libs.androidxTestJunit)
}
