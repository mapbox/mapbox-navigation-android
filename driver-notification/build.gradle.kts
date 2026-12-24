plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.sdk-versions")
    id("com.mapbox.navigation.dokka")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.driver.notification"
}

dependencies {
    implementation(libs.mapboxSdkTurf)
    implementation(project(":navigation"))
    testImplementation(project(":libtesting-navigation-base"))
}

navigationDokka {
    moduleName = "Driver Notifications"
    suppressedPackages = "com.mapbox.navigation.driver.notification*.internal.*"
}
