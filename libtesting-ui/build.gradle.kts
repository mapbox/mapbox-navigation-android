plugins {
    id("com.mapbox.navigation.android-library")
}

group = "com.mapbox.testing"

android {
    namespace = "com.mapbox.navigation.testing.ui"
}

dependencies {
    api(project(":libnavigation-android"))

    api(libs.androidxTestJunit)
    api(libs.junit)
    api(libs.barista) {
        exclude(group = "org.jetbrains.kotlin")
        exclude(group = "androidx.annotation")
    }
    api(libs.androidXConstraintLayout)
    api(libs.mockwebserver)
    api(libs.mapboxCommonNative)
    api(libs.coroutinesAndroid)
    compileOnly(libs.gmsLocation)
}
