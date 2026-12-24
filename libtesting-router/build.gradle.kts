plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.mapbox.navigation.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.track-public-apis")
}

group = "com.mapbox.testing"

android {
    namespace = "com.mapbox.navigation.testing.router"
}

dependencies {
    api(project(":libnavigation-android"))

    implementation(libs.multidex)
    api(libs.androidxTestJunit)
    api(libs.junit)
    api(libs.androidXConstraintLayout)
    api(libs.mapboxCommonNative)
    api(libs.coroutinesAndroid)
    testImplementation(project(":libtesting-navigation-base"))
    testImplementation(project(":libtesting-utils"))
}

navigationDokka {
    moduleName = "Test Router"
    suppressedPackages = "com.mapbox.navigation.testing.router.internal.*"
}
