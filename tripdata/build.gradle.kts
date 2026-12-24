plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.mapbox.navigation.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.sdk-versions")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.tripdata"

    defaultConfig {
        // No PNG fallbacks for the vector drawables: AGP can't render their theme attribute colors.
        vectorDrawables.useSupportLibrary = true
    }
}

dependencies {
    api(project(":ui-base"))

    implementation(libs.androidXAppCompat)
    implementation(libs.coroutinesAndroid)
    implementation(project(":utils"))
}

navigationDokka {
    moduleName = "Trip Data"
    suppressedPackages = "com.mapbox.navigation.tripdata.*.internal.*"
}
