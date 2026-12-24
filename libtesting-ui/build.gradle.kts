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
        // The full Checker Framework jar (via espresso-contrib's accessibility test framework)
        // bundles the checker-qual annotations, which Guava also brings: duplicate classes in a
        // test APK that gets both.
        exclude(group = "org.checkerframework", module = "checker")
    }
    api(libs.androidXConstraintLayout)
    api(libs.mockwebserver)
    api(libs.mapboxCommonNative)
    api(libs.coroutinesAndroid)
    compileOnly(libs.gmsLocation)
}
